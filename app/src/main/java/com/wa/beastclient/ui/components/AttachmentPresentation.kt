package com.wa.beastclient.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.data.db.MessageEntity

/** A visual run only; each message keeps its own identity, actions, receipt and paging address. */
internal enum class AttachmentRunPosition { SINGLE, FIRST, MIDDLE, LAST }

internal fun isVisualAttachment(message: MessageEntity): Boolean {
    if (message.isDeletedBySender || message.isViewOnce || message.viewOnceState == "STRIPPED") return false
    return message.msgType in setOf("IMAGE", "VIDEO", "GIF") ||
        (isDocumentMessage(message) && documentMediaKind(message, message.mimeType) != null)
}

internal fun canJoinAttachmentRun(a: MessageEntity?, b: MessageEntity?): Boolean {
    if (a == null || b == null || a.id == b.id || !isVisualAttachment(a) || !isVisualAttachment(b)) return false
    if (a.chatJid != b.chatJid || a.isFromMe != b.isFromMe || a.senderJid.isBlank() || a.senderJid != b.senderJid) return false
    if (a.timestamp <= 0 || b.timestamp <= 0 || kotlin.math.abs(a.timestamp - b.timestamp) > 60_000L) return false
    if (!a.quotedId.isNullOrBlank() || !b.quotedId.isNullOrBlank()) return false
    fun caption(m: MessageEntity) = if (isDocumentMessage(m)) resolveDocumentCaptionLine(m.body) else m.body
    return caption(a).isBlank() && caption(b).isBlank()
}

internal fun attachmentRunPosition(joinsAbove: Boolean, joinsBelow: Boolean): AttachmentRunPosition = when {
    joinsAbove && joinsBelow -> AttachmentRunPosition.MIDDLE
    joinsAbove -> AttachmentRunPosition.LAST
    joinsBelow -> AttachmentRunPosition.FIRST
    else -> AttachmentRunPosition.SINGLE
}

internal fun attachmentRunShape(position: AttachmentRunPosition, radius: Dp): RoundedCornerShape {
    val inner = 5.dp.coerceAtMost(radius)
    val top = if (position == AttachmentRunPosition.MIDDLE || position == AttachmentRunPosition.LAST) inner else radius
    val bottom = if (position == AttachmentRunPosition.FIRST || position == AttachmentRunPosition.MIDDLE) inner else radius
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}
