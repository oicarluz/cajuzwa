package com.wa.beastclient.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.media.MediaThumbs
import com.wa.beastclient.ui.screens.MessageBubbleRow
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class CajuzAttachmentPresentationTest(private val dark: Boolean) {
    @get:Rule val rule = createComposeRule()
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun params(): List<Array<Any>> = listOf(arrayOf<Any>(true), arrayOf<Any>(false))
    }
    private val base = MessageEntity(id="photo1", chatJid="test@s.whatsapp.net", senderJid="test@s.whatsapp.net",
        timestamp=1_700_000_000_000L, body="", msgType="IMAGE", mimeType="image/jpeg", mediaWidth=720, mediaHeight=1280)
    @Test fun visualGroupingNeverAbsorbsOtherMessagesOrPrivacyMedia() {
        val b=base.copy(id="video2",msgType="VIDEO",mimeType="video/mp4",timestamp=base.timestamp+1500)
        assertTrue(canJoinAttachmentRun(base,b))
        assertTrue(canJoinAttachmentRun(b,b.copy(id="doc3",msgType="DOCUMENT",body="video.mp4")))
        assertFalse(canJoinAttachmentRun(base,b.copy(senderJid="other@s.whatsapp.net")))
        assertFalse(canJoinAttachmentRun(base,b.copy(isFromMe=true)))
        assertFalse(canJoinAttachmentRun(base,b.copy(timestamp=base.timestamp+61_000)))
        assertFalse(canJoinAttachmentRun(base,b.copy(isViewOnce=true)))
        assertFalse(canJoinAttachmentRun(base,b.copy(quotedId="q")))
        assertFalse(canJoinAttachmentRun(base,b.copy(body="Legenda")))
        assertFalse(canJoinAttachmentRun(base,b.copy(msgType="TEXT")))
        assertEquals(AttachmentRunPosition.FIRST,attachmentRunPosition(false,true))
        assertEquals(AttachmentRunPosition.LAST,attachmentRunPosition(true,false))
    }
    @Test fun albumPlanKeepsChronologicalTilesAndJumpTargetsAcrossMixedMedia() {
        val sequence = (0..4).map { i ->
            base.copy(id = "media$i", timestamp = base.timestamp + (4-i)*1000L,
                isFromMe = true, senderJid = if(i == 0) "me@s.whatsapp.net" else "me@lid",
                msgType = if (i == 1) "DOCUMENT" else if (i == 2) "VIDEO" else "IMAGE",
                body = if (i == 1) "original.mp4" else "",
                mimeType = if (i in 1..2) "video/mp4" else "image/jpeg")
        }
        val plan = buildAttachmentAlbumPlan(sequence, null, { _, _ -> true })
        val rows = sequence.indices.reversed().mapNotNull(plan::row)
        assertEquals(listOf(listOf(4,3), listOf(2,1), listOf(0)), rows.map { it.positions })
        assertEquals(setOf("media4"), rows.map { it.albumId }.toSet())
        assertTrue(rows.first().first)
        assertTrue(rows.last().last)
        assertEquals(1, rows.count { it.first })
        assertEquals(1, rows.count { it.last })
        assertEquals(1, plan.anchor(2))
        assertEquals(3, plan.anchor(4))
        val divider = buildAttachmentAlbumPlan(sequence, "media1", { _, _ -> true })
        assertEquals(listOf(1,0), divider.row(0)?.positions)
        assertEquals(listOf(4,3), divider.row(3)?.positions)
        assertNotEquals(divider.row(0)?.albumId,divider.row(3)?.albumId)
        val missing = buildAttachmentAlbumPlan(listOf(sequence[0], null, sequence[2]), null, { _, _ -> true })
        assertNull(missing.row(0))
        assertNull(missing.row(2))
        val duplicate = buildAttachmentAlbumPlan(listOf(sequence[0], sequence[1], sequence[0]), null, { _, _ -> true })
        assertNull(duplicate.row(0))
        val otherDay = buildAttachmentAlbumPlan(sequence.take(2), null, { _, _ -> false })
        assertNull(otherDay.row(0))
    }

    @Test fun longSequencesHaveNoCountLimitAndEveryTileKeepsItsAddress() {
        for (count in listOf(2,3,4,5,7,8,9,25,100,101)) {
            val sequence = List(count) { i -> base.copy(id="long$i", timestamp=base.timestamp+(count-i)*1000L) }
            val plan = buildAttachmentAlbumPlan(sequence, null, { _, _ -> true })
            val rows = sequence.indices.reversed().mapNotNull(plan::row)
            assertEquals("one album for $count items",1,rows.map { it.albumId }.distinct().size)
            assertEquals(sequence.indices.reversed().toList(),rows.flatMap { it.positions })
            assertEquals(1,rows.count { it.first })
            assertEquals(1,rows.count { it.last })
            assertTrue(rows.all { it.positions.size <= 2 })
            sequence.indices.forEach { index ->
                assertTrue(plan.row(plan.anchor(index))!!.positions.contains(index))
            }
            assertEquals((count+1)/2,rows.size)
        }
    }

    @Test fun actualAlbumGridPlacesTilesSideBySideAndKeepsActions() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h1000dp-xxhdpi")
        val context = RuntimeEnvironment.getApplication()
        val messages = (0..6).map { i ->
            base.copy(id="album$i", timestamp=base.timestamp+i*1000L,
                msgType=if(i==1)"VIDEO" else "IMAGE", durationSec=if(i==1)12 else 0)
        }
        messages.forEachIndexed { i, m ->
            MediaThumbs.cacheBlurredPreview(m.id, fixture(MediaThumbs.file(context,m.id),
                listOf(0xff82c7f0,0xff8d8bbb,0xffca956c,0xff6ca9b5,0xffbc718b,0xff87af79,0xff8295dc)[i].toInt()))
        }
        val newestFirst = messages.reversed()
        val plan = buildAttachmentAlbumPlan(newestFirst, null, { _, _ -> true })
        val bounds=mutableMapOf<String,Rect>()
        val clicks=mutableListOf<String>()
        try {
            rule.setContent {
                WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT, assetManager=LocalContext.current.assets) {
                    LazyColumn(
                        Modifier.fillMaxSize().background(LocalWaColors.current.chatCanvas).padding(16.dp),
                        reverseLayout=true
                    ) {
                        items(count=newestFirst.size,key={newestFirst[it].id}) { index ->
                            val row = plan.row(index) ?: return@items
                            Column {
                                Spacer(Modifier.height(if(row.first)8.dp else 3.dp))
                                CajuzAttachmentAlbumGrid(row.positions.map { newestFirst[it] },
                                    Modifier.width(276.dp), firstRow=row.first,lastRow=row.last) { msg,height ->
                                    MessageBubbleRow(msg=msg,isGroup=false,showTail=false,ghostPlayedActive=false,
                                        onClickEditBadge={},onManualSendPlayedReceipt={},onOpenMedia={},
                                        onRequestDownload={clicks.add(msg.id)},onLongPress={},
                                        albumTileHeight=height,onBubbleBoundsChanged={bounds[msg.id]=it})
                                }
                            }
                        }
                    }
                }
            }
            rule.waitUntil(10000){ bounds.size==7 }
            rule.waitForIdle()
            rule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_attachment_album_${if(dark)"dark" else "light"}.png")
            rule.runOnIdle {
                val a=bounds.getValue("album0");val b=bounds.getValue("album1")
                val c=bounds.getValue("album2");val d=bounds.getValue("album3")
                val e=bounds.getValue("album4");val f=bounds.getValue("album5");val g=bounds.getValue("album6")
                assertEquals(a.top,b.top,2f)
                assertTrue(a.right<b.left)
                assertEquals(c.top,d.top,2f)
                assertEquals(e.top,f.top,2f)
                assertTrue(c.top>a.bottom)
                assertEquals(c.top-a.bottom,e.top-c.bottom,2f)
                assertEquals(e.top-c.bottom,g.top-e.bottom,2f)
                assertEquals(a.width,b.width,2f)
                assertEquals(a.height,c.height,2f)
                assertEquals(a.left,g.left,2f)
                assertEquals(b.right,g.right,2f)
            }
            val target=bounds.getValue("album6").center
            rule.onRoot().performTouchInput { click(target) }
            rule.runOnIdle { assertEquals(listOf("album6"),clicks) }
        } finally { messages.forEach {MediaThumbs.delete(context,it.id)} }
    }
    private fun fixture(file: File, color: Int): ImageBitmap {
        file.parentFile?.mkdirs()
        val bmp=Bitmap.createBitmap(180,320,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bmp); canvas.drawColor(color)
        canvas.drawCircle(125f,75f,29f,Paint().apply{this.color=0xffffd285.toInt()})
        canvas.drawRect(0f,196f,180f,320f,Paint().apply{this.color=0xff277968.toInt()})
        file.outputStream().use{bmp.compress(Bitmap.CompressFormat.JPEG,92,it)}
        return bmp.asImageBitmap()
    }
    @Test fun actualBubbleMediaAndFileWithQuote() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h1100dp-xxhdpi")
        val context=RuntimeEnvironment.getApplication()
        val portrait=MediaThumbs.file(context,base.id)
        val video=MediaThumbs.file(context,"video2")
        val doc=MediaThumbs.file(context,"doc3")
        // Use the actual cache-hit path for photo/video: native Robolectric bitmap JNI aborts
        // when the blurred-thumbnail pixel conversion is first initialized on Dispatchers.IO.
        MediaThumbs.cacheBlurredPreview(base.id, fixture(portrait,0xff82c7f0.toInt()))
        MediaThumbs.cacheBlurredPreview("video2", fixture(video,0xff8d8bbb.toInt()))
        fixture(doc,0xffca956c.toInt())
        val second=base.copy(id="video2",msgType="VIDEO",mimeType="video/mp4",isFromMe=true,
            quotedId="text-q",quotedBody="Confira essa foto",quotedSender="Marina",quotedType="TEXT",durationSec=24,deliveryStatus="DELIVERED")
        val third=base.copy(id="doc3",msgType="DOCUMENT",body="foto_original.jpg",fileSize=1900000)
        val bounds=mutableMapOf<String,Rect>()
        try {
            rule.setContent {
                WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT, assetManager=LocalContext.current.assets) {
                    val colors=LocalWaColors.current
                    Column(Modifier.fillMaxSize().background(colors.chatCanvas).padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                        for((msg,group) in listOf(base to AttachmentRunPosition.FIRST,third to AttachmentRunPosition.LAST, second to AttachmentRunPosition.SINGLE)) {
                            MessageBubbleRow(msg=msg,isGroup=false,showTail=true,ghostPlayedActive=false,
                                onClickEditBadge={},onManualSendPlayedReceipt={},onOpenMedia={},onLongPress={},
                                mediaRunPosition=group,onBubbleBoundsChanged={bounds[msg.id]=it})
                        }
                    }
                }
            }
            rule.waitUntil(10000){bounds.size==3}
            rule.waitForIdle()
            rule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_attachment_presentation_${if(dark)"dark" else "light"}.png")
            rule.runOnIdle{
                val a=bounds.getValue(base.id);val b=bounds.getValue(third.id);val c=bounds.getValue(second.id)
                assertEquals(a.width,b.width,2f)
                assertTrue("portrait quote must not stretch media to max width", c.width<a.width)
            }
        } finally { MediaThumbs.delete(context,base.id);MediaThumbs.delete(context,"video2");MediaThumbs.delete(context,"doc3") }
    }
}
