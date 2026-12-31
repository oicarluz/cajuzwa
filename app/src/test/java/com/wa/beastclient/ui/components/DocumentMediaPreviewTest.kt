package com.wa.beastclient.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import com.wa.beastclient.data.db.MessageEntity
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DocumentMediaPreviewTest {
    private fun doc(body: String, mime: String, fromMe: Boolean = false) = MessageEntity(
        id = "doc", chatJid = "test@s.whatsapp.net", senderJid = "test@s.whatsapp.net",
        timestamp = 0L, body = body, mimeType = mime, msgType = "DOCUMENT", isFromMe = fromMe
    )

    @Test fun onlyVisualDocumentsArePreviewed() {
        for (sent in listOf(false, true)) {
            assertEquals(DocumentMediaKind.IMAGE, documentMediaKind(doc("foto.JPG", "image/jpeg", sent), "image/jpeg"))
            assertEquals(DocumentMediaKind.VIDEO, documentMediaKind(doc("filme.MOV\nLegenda", "application/octet-stream", sent), "application/octet-stream"))
        }
        val photo = doc("foto.jpg", "image/jpeg")
        assertNull(documentMediaKind(photo.copy(msgType = "IMAGE"), photo.mimeType))
        assertNull(documentMediaKind(photo.copy(isViewOnce = true), photo.mimeType))
        assertNull(documentMediaKind(photo.copy(isDeletedBySender = true), photo.mimeType))
        assertNull(documentMediaKind(doc("foto.jpg", "application/pdf"), "application/pdf"))
        assertNull(documentMediaKind(doc("relatorio.pdf", "application/octet-stream"), "application/octet-stream"))
        assertEquals("image/jpeg", resolveDocumentMimeType(doc("foto.jpg", "application/octet-stream")))
        assertEquals("0:24", formatDocumentVideoDuration(24))
        assertEquals("1:02:03", formatDocumentVideoDuration(3723))
        assertEquals("", formatDocumentVideoDuration(0))
    }

    @Test fun localImageIsBoundedAndOriginalIsUnmodified() = runBlocking {
        val file = File.createTempFile("document-image", ".bin")
        try {
            Bitmap.createBitmap(1500, 750, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.BLUE)
                file.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }
                recycle()
            }
            val original = file.readBytes()
            val preview = loadDocumentMediaPreview(file, null, DocumentMediaKind.IMAGE)
            assertNotNull(preview?.bitmap)
            assertEquals(320, preview!!.bitmap!!.width)
            assertEquals(160, preview.bitmap!!.height)
            assertArrayEquals(original, file.readBytes())
        } finally { file.delete() }
    }

    @Test fun embeddedPreviewWorksWithoutDownloadingAndCorruptMediaFallsBack() = runBlocking {
        val thumb = File.createTempFile("document-thumb", ".jpg")
        val bad = File.createTempFile("document-bad", ".mp4")
        try {
            Bitmap.createBitmap(96, 64, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.GREEN)
                thumb.outputStream().use { compress(Bitmap.CompressFormat.JPEG, 80, it) }
                recycle()
            }
            bad.writeText("invalid")
            assertNotNull(loadDocumentMediaPreview(null, thumb, DocumentMediaKind.VIDEO)?.bitmap)
            assertNotNull(loadDocumentMediaPreview(bad, thumb, DocumentMediaKind.VIDEO)?.bitmap)
            assertNull(loadDocumentMediaPreview(bad, null, DocumentMediaKind.VIDEO)?.bitmap)
            assertNull(loadDocumentMediaPreview(null, null, DocumentMediaKind.IMAGE))
        } finally { thumb.delete(); bad.delete() }
    }
}
