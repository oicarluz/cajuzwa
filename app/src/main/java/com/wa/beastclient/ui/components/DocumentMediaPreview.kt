package com.wa.beastclient.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.media.MediaThumbs
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

internal enum class DocumentMediaKind { IMAGE, VIDEO }

internal val DOCUMENT_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "avif", "bmp", "tif", "tiff")
internal val DOCUMENT_VIDEO_EXTENSIONS = setOf("mp4", "mov", "mkv", "webm", "m4v", "3gp", "avi", "mpeg", "mpg")

internal fun documentMediaKind(msg: MessageEntity, mime: String): DocumentMediaKind? {
    if (!isDocumentMessage(msg) || msg.isViewOnce || msg.isDeletedBySender) return null
    val normalized = mime.substringBefore(';').trim().lowercase(Locale.ROOT)
    return when {
        normalized.startsWith("image/") -> DocumentMediaKind.IMAGE
        normalized.startsWith("video/") -> DocumentMediaKind.VIDEO
        normalized.isNotEmpty() && normalized != "application/octet-stream" -> null
        else -> {
            val ext = resolveDocumentTitleLine(msg.body).substringAfterLast('.', "").lowercase(Locale.ROOT)
            when (ext) {
                in DOCUMENT_IMAGE_EXTENSIONS -> DocumentMediaKind.IMAGE
                in DOCUMENT_VIDEO_EXTENSIONS -> DocumentMediaKind.VIDEO
                else -> null
            }
        }
    }
}

internal fun formatDocumentVideoDuration(seconds: Int): String {
    if (seconds <= 0) return ""
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    else String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}

internal data class DocumentMediaPreview(val bitmap: ImageBitmap?, val durationSeconds: Int? = null)

// A small, static thumbnail only; limit parallel native decoders while scrolling.
@OptIn(ExperimentalCoroutinesApi::class)
private val documentPreviewDispatcher = Dispatchers.IO.limitedParallelism(2)
private const val SIDE_PX = 320

internal suspend fun loadDocumentMediaPreview(local: File?, embedded: File?, kind: DocumentMediaKind): DocumentMediaPreview? =
    withContext(documentPreviewDispatcher) {
        val localPreview = local?.takeIf { it.isFile && it.length() > 0 }?.let {
            if (kind == DocumentMediaKind.VIDEO) decodeDocumentVideo(it)
            else decodeDocumentImage(it)?.let { b -> DocumentMediaPreview(b.asImageBitmap()) }
        }
        if (localPreview?.bitmap != null) return@withContext localPreview
        // The embedded preview, if present, came with the message. No extra network requests.
        val embeddedBitmap = embedded?.takeIf { it.isFile && it.length() in 1L..(96L * 1024) }
            ?.let(::decodeDocumentImage)?.asImageBitmap()
        if (embeddedBitmap != null) DocumentMediaPreview(embeddedBitmap, localPreview?.durationSeconds)
        else localPreview
    }

private fun decodeDocumentImage(file: File): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val (w, h) = MediaThumbs.fitWithin(info.size.width, info.size.height, SIDE_PX)
            decoder.setTargetSize(w, h)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
            inSampleSize = MediaThumbs.sampleSizeFor(bounds.outWidth, bounds.outHeight, SIDE_PX)
        }) ?: return null
        val (w, h) = MediaThumbs.fitWithin(bitmap.width, bitmap.height, SIDE_PX)
        Bitmap.createScaledBitmap(bitmap, w, h, true).also { if (it !== bitmap) bitmap.recycle() }
    }
}.getOrNull()

private fun decodeDocumentVideo(file: File): DocumentMediaPreview? = runCatching {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(file.absolutePath)
        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val duration = if (durationMs > 0) (durationMs / 1000).coerceIn(1, Int.MAX_VALUE.toLong()).toInt() else null
        val frameUs = minOf(500_000L, (durationMs.coerceIn(0L, 500L) * 1000L / 2))
        val frame = runCatching {
            if (Build.VERSION.SDK_INT >= 27) {
                retriever.getScaledFrameAtTime(frameUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, SIDE_PX, SIDE_PX)
            } else {
                // API 26 has no scaled frame API. Do not allocate full-resolution large frames.
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                if (w in 1..1920 && h in 1..1080) retriever.getFrameAtTime(frameUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                else null
            }
        }.getOrNull()
        val bitmap = frame?.let {
            val (w, h) = MediaThumbs.fitWithin(it.width, it.height, SIDE_PX)
            Bitmap.createScaledBitmap(it, w, h, true).also { scaled -> if (scaled !== it) it.recycle() }.asImageBitmap()
        }
        DocumentMediaPreview(bitmap, duration)
    } finally {
        runCatching { retriever.release() }
    }
}.getOrNull()
