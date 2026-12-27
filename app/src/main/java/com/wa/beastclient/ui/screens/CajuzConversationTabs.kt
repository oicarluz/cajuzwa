package com.wa.beastclient.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.ui.draw.clip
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
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WaColors
import com.wa.beastclient.ui.theme.blendRgb
import com.wa.beastclient.ui.theme.paletteContrast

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
            // Wait for the first measured list: an empty initial layout is not a hidden item.
            val layout = snapshotFlow { strip.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }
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
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(fixed, key = { it.second }) { (target, title) ->
            val selected = !lockedSelected && active == target
            CajuzConversationSegment(
                title = stringResource(title),
                selected = selected,
                first = target == fixed.first().first,
                last = target == fixed.last().first && onOpenLocked == null && labels.isEmpty(),
                reducedMotion = reducedMotion,
                modifier = Modifier.selectable(selected = selected, role = Role.Tab, onClick = { onSelect(target) })
            )
        }
        if (onOpenLocked != null) {
            item(key = "cajuz-protected-folder") {
                CajuzConversationSegment(
                    title = stringResource(R.string.home_filter_locked),
                    selected = lockedSelected,
                    first = false,
                    last = labels.isEmpty(),
                    reducedMotion = reducedMotion,
                    modifier = Modifier.testTag("cajuz-locked-folder")
                        .selectable(selected = lockedSelected, role = Role.Tab, onClick = onOpenLocked)
                )
            }
        }
        items(labels, key = { "chat_list_${it.id}" }) { label ->
            val target = ConversationDestination.Label(label.id)
            val selected = !lockedSelected && active == target
            val labelAccent = if (label.color == LabelColor.DEFAULT) accent else Color(label.color.argb)
            val unread = unreadByLabel[label.id] ?: 0
            val nativeLabel = isRemoteChatListId(label.id)
            CajuzConversationSegment(
                title = if (unread > 0) stringResource(R.string.home_filter_with_count, label.name, unread) else label.name,
                selected = selected,
                first = false,
                last = label.id == labels.lastOrNull()?.id,
                reducedMotion = reducedMotion,
                labelTint = labelAccent.takeIf { label.color != LabelColor.DEFAULT },
                modifier = Modifier.semantics { this.selected = selected }
                    .combinedClickable(
                        role = Role.Tab,
                        onClick = { onSelect(target) },
                        onLongClick = if (nativeLabel) null else { { onEditLabel(label) } },
                        onLongClickLabel = if (nativeLabel) null else stringResource(R.string.chat_lists_edit_title)
                    )
            )
        }
    }
}

/** Muted, near-neutral conversation surfaces; saturated colors are reserved for actions and unread counts. */
internal fun cajuzConversationListSurface(colors: WaColors): Color =
    if (colors.isDark) blendRgb(colors.appSurface, colors.textPrimary, 0.075f)
    else blendRgb(colors.appSurface, colors.textPrimary, 0.045f)

internal fun cajuzConversationSegmentSurface(colors: WaColors): Color =
    if (colors.isDark) blendRgb(colors.appSurface, colors.accentGreen, 0.19f)
    else blendRgb(colors.appSurface, colors.accentGreen, 0.17f)

/** The selected segment is a capsule; adjacent unselected segments share smaller inside corners. */
@Composable
internal fun CajuzConversationSegment(
    title: String,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    labelTint: Color? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = LocalWaColors.current
    val inactiveSurface = cajuzConversationSegmentSurface(colors)
    val outer = 24.dp
    val inner by animateDpAsState(if (selected) outer else 4.dp,
        animationSpec = if (reducedMotion) snap() else spring(), label = "conversation.segment.corner")
    val fill by animateColorAsState(if (selected) scheme.primary else inactiveSurface,
        animationSpec = if (reducedMotion) snap() else spring(), label = "conversation.segment.fill")
    val baseText = if (selected) scheme.onPrimary else colors.textPrimary
    val textColor = if (!selected && labelTint != null &&
        paletteContrast(labelTint, inactiveSurface) >= 4.5f) labelTint else baseText
    val shape = RoundedCornerShape(
        topStart = if (first) outer else inner, bottomStart = if (first) outer else inner,
        topEnd = if (last) outer else inner, bottomEnd = if (last) outer else inner
    )
    Box(modifier.heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.padding(vertical = 2.dp).clip(shape).background(fill)
                .heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selected) Icon(Icons.Rounded.Check, contentDescription = null,
                tint = textColor, modifier = Modifier.size(16.dp))
            Text(title, color = textColor, fontSize = WuppTextSize.BodySmall,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 142.dp))
        }
    }
}
