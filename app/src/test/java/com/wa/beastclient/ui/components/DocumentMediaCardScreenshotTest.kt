package com.wa.beastclient.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.media.MediaThumbs
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import java.io.File
import org.junit.Assert.assertEquals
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
class DocumentMediaCardScreenshotTest(private val dark: Boolean) {
    @get:Rule val rule = createComposeRule()
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun params(): List<Array<Any>> = listOf(arrayOf<Any>(true), arrayOf<Any>(false))
    }

    private fun writeFixture(file: File) {
        file.parentFile?.mkdirs()
        val bitmap = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xff82c7f0.toInt())
        canvas.drawRect(0f, 85f, 240f, 160f, Paint().apply { color = 0xff177a74.toInt() })
        canvas.drawCircle(170f, 42f, 19f, Paint().apply { color = 0xffffd285.toInt() })
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
    }

    @Test fun incomingAndOutgoingOriginalFiles() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h760dp-xxhdpi")
        val context = RuntimeEnvironment.getApplication()
        val localPhoto = File(context.cacheDir, "document-sent.jpg")
        val embeddedVideo = MediaThumbs.file(context, "video-received")
        writeFixture(localPhoto)
        writeFixture(embeddedVideo)
        val incoming = MessageEntity(id = "video-received", chatJid = "test@s.whatsapp.net",
            senderJid = "test@s.whatsapp.net", timestamp = 0L, body = "20261231_101821.mp4",
            msgType = "DOCUMENT", mimeType = "video/mp4", fileSize = 19_000_000, durationSec = 24)
        val outgoing = incoming.copy(id = "photo-sent", isFromMe = true, body = "20261231_101603.jpg",
            mimeType = "image/jpeg", fileSize = 1_900_000, durationSec = 0, localMediaPath = localPhoto.absolutePath)
        var downloadCalls = 0
        var openCalls = 0
        try {
            rule.setContent {
                WuppTheme(themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                    assetManager = LocalContext.current.assets) {
                    val colors = LocalWaColors.current
                    Column(Modifier.fillMaxWidth().background(colors.chatCanvas).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((msg, file) in listOf(incoming to null, outgoing to localPhoto)) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = if (msg.isFromMe) Alignment.CenterEnd else Alignment.CenterStart) {
                                Box(Modifier.width(285.dp).clip(RoundedCornerShape(15.dp))
                                    .background(if (msg.isFromMe) colors.outgoingBubble else colors.incomingBubble).padding(6.dp)) {
                                    DocumentMessageCard(msg, file, colors, false, null,
                                        onClick = { if (msg.isFromMe) openCalls++ else downloadCalls++ },
                                        onSaveToDownloads = if (msg.isFromMe) ({}) else null)
                                }
                            }
                        }
                    }
                }
            }
            rule.waitUntil(timeoutMillis = 15000) {
                rule.onAllNodesWithTag("document_media_preview", useUnmergedTree = true).fetchSemanticsNodes().size == 2
            }
            rule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_document_preview_${if (dark) "dark" else "light"}.png")
            rule.onNodeWithText(incoming.body).performClick()
            rule.onNodeWithText(outgoing.body).performClick()
            rule.runOnIdle { assertEquals(1, downloadCalls); assertEquals(1, openCalls) }
        } finally {
            localPhoto.delete()
            embeddedVideo.delete()
        }
    }
}
