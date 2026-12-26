package com.wa.beastclient.ui.screens

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.domain.lists.LabelColor
import com.wa.beastclient.domain.lists.isRemoteChatListId
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppClassicUi
import com.wa.beastclient.ui.theme.WuppTextSize

@Composable
internal fun CajuzConversationTabs(
    active: ConversationDestination?,
    labels: List<ChatList>,
    unreadByLabel: Map<String, Int>,
    accent: Color,
    reducedMotion: Boolean,
    onSelect: (ConversationDestination) -> Unit,
    onEditLabel: (ChatList) -> Unit,
    modifier: Modifier = Modifier,
    lockedSelected: Boolean = false,
    onOpenLocked: (() -> Unit)? = null,
) {
    val colors = LocalWaColors.current
    val classic = LocalWuppClassicUi.current
    val outline = colors.textSecondary.copy(alpha = 0.28f)
    val strip = rememberLazyListState()
    val fixed = listOf(
        ConversationDestination.Inbox to R.string.cajuz_inbox,
        ConversationDestination.All to R.string.home_filter_all,
        ConversationDestination.Communities to R.string.nav_communities,
        ConversationDestination.Groups to R.string.nav_groups
    )
    val activeIndex = when {
        lockedSelected && onOpenLocked != null -> fixed.size
        active is ConversationDestination.Label -> labels.indexOfFirst { it.id == active.id }
            .let { if (it < 0) -1 else fixed.size + (if (onOpenLocked != null) 1 else 0) + it }
        else -> fixed.indexOfFirst { it.first == active }
    }
    LaunchedEffect(activeIndex, reducedMotion) {
        if (activeIndex >= 0) {
            val layout = strip.layoutInfo
            val item = layout.visibleItemsInfo.find { it.index == activeIndex }
            if (item == null || item.offset < layout.viewportStartOffset ||
                item.offset + item.size > layout.viewportEndOffset) {
                if (reducedMotion) strip.scrollToItem(activeIndex) else strip.animateScrollToItem(activeIndex)
            }
        }
    }
    LazyRow(
        state = strip,
        modifier = modifier.testTag("cajuz-label-strip").selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(fixed, key = { it.second }) { (target, title) ->
            val selected = !lockedSelected && active == target
            Box(compactTabHighlight(selected, accent, outline, reducedMotion, squareSelected = !classic)
                .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(target) })
                .padding(horizontal = 10.dp, vertical = 7.dp)) {
                Text(stringResource(title), fontSize = WuppTextSize.BodySmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) colors.pillActiveText else colors.textPrimary, maxLines = 1)
            }
        }
        if (onOpenLocked != null) {
            item(key = "cajuz-protected-folder") {
                Box(
                    Modifier.testTag("cajuz-locked-folder")
                        .then(compactTabHighlight(lockedSelected, accent, outline, reducedMotion, squareSelected = !classic))
                        .selectable(selected = lockedSelected, role = Role.Tab, onClick = onOpenLocked)
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    Text(stringResource(R.string.home_filter_locked), fontSize = WuppTextSize.BodySmall,
                        fontWeight = if (lockedSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (lockedSelected) colors.pillActiveText else colors.textPrimary, maxLines = 1)
                }
            }
        }
        items(labels, key = { "chat_list_${it.id}" }) { label ->
            val target = ConversationDestination.Label(label.id)
            val selected = !lockedSelected && active == target
            val labelAccent = if (label.color == LabelColor.DEFAULT) accent else Color(label.color.argb)
            val unread = unreadByLabel[label.id] ?: 0
            val nativeLabel = isRemoteChatListId(label.id)
            Box(compactTabHighlight(selected, labelAccent, outline, reducedMotion)
                .semantics { this.selected = selected }
                .combinedClickable(
                    role = Role.Tab,
                    onClick = { onSelect(target) },
                    onLongClick = if (nativeLabel) null else { { onEditLabel(label) } },
                    onLongClickLabel = if (nativeLabel) null else stringResource(R.string.chat_lists_edit_title)
                )
                .padding(horizontal = 10.dp, vertical = 7.dp)) {
                Text(
                    text = if (unread > 0) stringResource(R.string.home_filter_with_count, label.name, unread) else label.name,
                    fontSize = WuppTextSize.BodySmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (label.color != LabelColor.DEFAULT && com.wa.beastclient.ui.theme.paletteContrast(labelAccent, if (selected) colors.pillActiveBg else colors.pillInactiveBg) >= 4.5f) labelAccent else if (selected) colors.pillActiveText else colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 128.dp)
                )
            }
        }
    }
}
