package com.wa.beastclient.data.media

import android.app.Application
import android.graphics.Bitmap
import android.media.ExifInterface
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class OriginalVisualSendPolicyTest {
    @Test fun incompatibleOriginalsAreDocumentsNotTranscodes() {
        val h264 = VideoProbe("video/mp4", "mp4", "video/avc", "audio/mp4a-latm", false, 1920,1080,0,30)
        assertFalse(OriginalVisualSendPolicy.videoNeedsDocument(h264, 1_000_000L))
        assertTrue(OriginalVisualSendPolicy.videoNeedsDocument(h264.copy(width=3840,height=2160,frameRate=60), 1_000_000L))
        assertTrue(OriginalVisualSendPolicy.videoNeedsDocument(h264.copy(videoCodecMime="video/hevc"), 1_000_000L))
        assertTrue(OriginalVisualSendPolicy.videoNeedsDocument(h264, OriginalVisualSendPolicy.INLINE_VIDEO_MAX_BYTES+1))
        assertFalse(OriginalVisualSendPolicy.imageNeedsDocument("image/jpeg", 1_000_000L, false))
        assertTrue(OriginalVisualSendPolicy.imageNeedsDocument("image/heic", 1_000_000L, false))
        assertTrue(OriginalVisualSendPolicy.imageNeedsDocument("image/jpeg", 1_000_000L, true))
        assertTrue(OriginalVisualSendPolicy.imageNeedsDocument("image/png", OriginalVisualSendPolicy.INLINE_IMAGE_MAX_BYTES+1, false))
    }

    @Test fun originalPreparationKeepsExactBytesAndExifEvenForOversizedImage() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val file = File(context.cacheDir, "original-rotated.jpg")
        val bitmap = Bitmap.createBitmap(72, 96, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bitmap.recycle()
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val before = EagerMediaVault.computeSha256(file)
        val result = EagerMediaVault.prepareOutboundMedia(context, file, "image/jpeg", OutboundQualityMode.ORIGINAL)
        try {
            assertEquals(before, result.sha256)
            assertEquals(file.length(), result.fileSize)
            assertTrue(file.readBytes().contentEquals(result.file.readBytes()))
            assertTrue(EagerMediaVault.hasNonIdentityExifOrientation(result.file))
        } finally { result.file.delete(); file.delete() }

        val large = File(context.cacheDir, "original-large.png")
        large.outputStream().use { out -> repeat(16) { out.write(ByteArray(1024*1024) { 42 }) } }
        val largeHash = EagerMediaVault.computeSha256(large)
        val untouched = EagerMediaVault.prepareOutboundMedia(context, large, "image/png", OutboundQualityMode.ORIGINAL)
        try {
            assertEquals(largeHash, untouched.sha256)
            assertEquals(large.length(), untouched.fileSize)
            assertEquals("image/png", untouched.mimeType)
        } finally { untouched.file.delete(); large.delete() }
    }
}
