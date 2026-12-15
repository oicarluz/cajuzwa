package com.wa.beastclient.ui.screens

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.lists.ChatList

@Suppress("UNUSED_PARAMETER")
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
    includeInstagram: Boolean = false,
) {
    val strip = rememberLazyListState()
    val fixed = listOf(
        ConversationDestination.Inbox to R.string.cajuz_inbox,
        ConversationDestination.All to R.string.home_filter_all,
        ConversationDestination.Communities to R.string.nav_communities,
        ConversationDestination.Groups to R.string.nav_groups
    ) + (if (includeInstagram) listOf(ConversationDestination.Instagram to R.string.cajuz_instagram_label) else emptyList())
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
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(fixed, key = { it.second }) { (target, title) ->
            val selected = !lockedSelected && active == target
            Box(Modifier
                .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(target) })
                .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center) {
                CajuzSectionTabTitle(stringResource(title), selected, reducedMotion)
            }
        }
        if (onOpenLocked != null) {
            item(key = "cajuz-protected-folder") {
                Box(
                    Modifier.testTag("cajuz-locked-folder")
                        .selectable(selected = lockedSelected, role = Role.Tab, onClick = onOpenLocked)
                        .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CajuzSectionTabTitle(stringResource(R.string.home_filter_locked), lockedSelected, reducedMotion)
                }
            }
        }
        items(labels, key = { "chat_list_${it.id}" }) { label ->
            val target = ConversationDestination.Label(label.id)
            val selected = !lockedSelected && active == target
            val unread = unreadByLabel[label.id] ?: 0
            Box(Modifier
                .semantics { this.selected = selected }
                .combinedClickable(
                    role = Role.Tab,
                    onClick = { onSelect(target) },
                    onLongClick = { onEditLabel(label) },
                    onLongClickLabel = stringResource(R.string.chat_lists_edit_title)
                )
                .heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center) {
                CajuzSectionTabTitle(
                    if (unread > 0) stringResource(R.string.home_filter_with_count, label.name, unread) else label.name,
                    selected, reducedMotion, Modifier.widthIn(max = 192.dp),
                )
            }
        }
    }
}
