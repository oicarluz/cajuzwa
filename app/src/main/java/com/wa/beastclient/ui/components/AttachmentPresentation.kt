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

/** A row of a single logical album. It is rendered lazily (at most two previews),
 * but only the outside edges of the whole run have large corner radii. */
internal data class AttachmentAlbumRow(
    val positions: List<Int>,
    val albumId: String,
    val first: Boolean,
    val last: Boolean
)

/** Original paged indices stay stable, including the target of every individual message. */
internal class AttachmentAlbumPlan(
    private val anchors: Map<Int, Int>,
    private val rows: Map<Int, AttachmentAlbumRow>
) {
    fun anchor(index: Int): Int = anchors[index] ?: index
    fun row(index: Int): AttachmentAlbumRow? = rows[index]
}

internal fun buildAttachmentAlbumPlan(
    items: List<MessageEntity?>,
    dividerId: String?,
    sameDay: (Long, Long) -> Boolean,
    eligible: (MessageEntity) -> Boolean = { true }
): AttachmentAlbumPlan {
    val anchors = mutableMapOf<Int, Int>()
    val rows = mutableMapOf<Int, AttachmentAlbumRow>()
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
        if (end - start >= 2) {
            // The entire run is ONE album, regardless of length. Only its rendering is
            // distributed into lazy rows, avoiding eager composition of hundreds of images.
            // Pair oldest to newest so sending another attachment doesn't rearrange existing rows.
            val albumId = items[end - 1]!!.id
            var cursor = end - 1
            while (cursor >= start) {
                val positions = if (cursor > start) listOf(cursor, cursor - 1) else listOf(cursor)
                val anchor = positions.last()
                rows[anchor] = AttachmentAlbumRow(
                    positions = positions,
                    albumId = albumId,
                    first = cursor == end - 1,
                    last = anchor == start
                )
                positions.forEach { anchors[it] = anchor }
                cursor = anchor - 1
            }
        }
        start = end
    }
    return AttachmentAlbumPlan(anchors, rows)
}

@Composable
internal fun CajuzAttachmentAlbumGrid(
    messages: List<MessageEntity>,
    modifier: Modifier = Modifier,
    firstRow: Boolean = true,
    lastRow: Boolean = true,
    tile: @Composable (MessageEntity, Dp) -> Unit
) {
    val gap = 3.dp
    BoxWithConstraints(modifier) {
        val side = (maxWidth - gap) / 2
        val height = side.coerceAtLeast(72.dp)
        val outerTop = if (firstRow) 16.dp else 5.dp
        val outerBottom = if (lastRow) 16.dp else 5.dp
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(
                topStart = outerTop, topEnd = outerTop,
                bottomStart = outerBottom, bottomEnd = outerBottom
            )),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            val rows = messages.chunked(2)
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
