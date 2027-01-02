package com.wa.beastclient.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    if (a.chatJid != b.chatJid || a.isFromMe != b.isFromMe || (!a.isFromMe && (a.senderJid != b.senderJid ||
        (a.senderJid.isBlank() && a.chatJid.endsWith("@g.us"))))) return false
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

/** Original paged indices stay stable; a group occupies its newest slot, with older slots
 * represented inside the same grid. Never bridge unloaded items, dividers or another sender. */
internal class AttachmentAlbumPlan(
    private val anchors: Map<Int, Int>,
    private val members: Map<Int, List<Int>>
) {
    fun anchor(index: Int): Int = anchors[index] ?: index
    fun members(index: Int): List<Int>? = members[index]
}

internal fun buildAttachmentAlbumPlan(
    items: List<MessageEntity?>,
    dividerId: String?,
    sameDay: (Long, Long) -> Boolean,
    eligible: (MessageEntity) -> Boolean = { true }
): AttachmentAlbumPlan {
    val anchors = mutableMapOf<Int, Int>()
    val members = mutableMapOf<Int, List<Int>>()
    // Repeated paging records may occur when history shifts. Keep them out of albums;
    // the ordinary row renderer already suppresses the duplicate itself.
    val counts = items.filterNotNull().groupingBy { it.id }.eachCount()
    fun valid(m: MessageEntity) = counts[m.id] == 1 && eligible(m)
    var start = 0
    while (start < items.size) {
        val first = items[start]
        if (first == null || !isVisualAttachment(first) || !valid(first)) {
            start++
            continue
        }
        var end = start + 1
        val seen = mutableSetOf(first.id)
        while (end < items.size) {
            val older = items[end] ?: break
            val newer = items[end - 1] ?: break
            if (newer.id == dividerId || !valid(older) ||
                !sameDay(older.timestamp, newer.timestamp) ||
                !canJoinAttachmentRun(older, newer) || !seen.add(older.id)) break
            end++
        }
        // Bound decoding/composition to four previews per lazy row. Avoid an orphan
        // when the sequence is 5, 9, ... items (3+2, 4+3+2, etc.).
        var cursor = start
        while (end - cursor >= 2) {
            val left = end - cursor
            val size = if (left == 5) 3 else minOf(4, left)
            val positions = (cursor until cursor + size).toList()
            members[cursor] = positions.reversed() // chronological, top-left to bottom-right
            positions.forEach { anchors[it] = cursor }
            cursor += size
        }
        start = end
    }
    return AttachmentAlbumPlan(anchors, members)
}

@Composable
internal fun CajuzAttachmentAlbumGrid(
    messages: List<MessageEntity>,
    modifier: Modifier = Modifier,
    tile: @Composable (MessageEntity, Dp) -> Unit
) {
    val gap = 3.dp
    BoxWithConstraints(modifier) {
        val side = (maxWidth - gap) / 2
        val height = side.coerceAtLeast(72.dp)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            val rows = if (messages.size == 3) listOf(messages.take(2), messages.drop(2))
                else messages.chunked(2)
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { msg ->
                        key(msg.id) {
                            Box(Modifier.weight(1f).clip(RoundedCornerShape(5.dp))) {
                                tile(msg, height)
                            }
                        }
                    }
                }
            }
        }
    }
}
