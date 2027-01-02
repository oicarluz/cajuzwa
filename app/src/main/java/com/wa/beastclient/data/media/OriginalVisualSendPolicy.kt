package com.wa.beastclient.data.media

/** Original means no local transcode, resize or JPEG rewrite. Use a document when native
 * media compatibility is uncertain; never silently fall back to lower quality. */
internal object OriginalVisualSendPolicy {
    const val INLINE_IMAGE_MAX_BYTES = 15L * 1024 * 1024
    const val INLINE_VIDEO_MAX_BYTES = 64L * 1024 * 1024

    fun imageNeedsDocument(mime: String, byteCount: Long, rotatedExif: Boolean): Boolean =
        rotatedExif || byteCount !in 1..INLINE_IMAGE_MAX_BYTES ||
            mime.lowercase() !in setOf("image/jpeg", "image/jpg", "image/png")

    fun videoNeedsDocument(probe: VideoProbe, byteCount: Long): Boolean =
        byteCount !in 1..INLINE_VIDEO_MAX_BYTES || VideoSendPolicy.decide(probe) != VideoSendAction.SEND_AS_IS
}
