package com.wa.beastclient.ui.screens

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.domain.lists.LabelColor
import com.wa.beastclient.ui.theme.LocalWaColors

@Composable
internal fun CajuzConversationTabs(
    active: ConversationDestination?,
    labels: List<ChatList>,
    unreadByLabel: Map<String, Int>,
    accent: Color,
    reducedMotion: Boolean,
    onSelect: (ConversationDestination) -> Unit,
    onEditLabel: (ChatList) -> Unit
) {
    val colors = LocalWaColors.current
    val labelStrip = rememberLazyListState()
    val activeLabelIndex = labels.indexOfFirst { it.id == (active as? ConversationDestination.Label)?.id }
    LaunchedEffect(activeLabelIndex, reducedMotion) {
        if (activeLabelIndex >= 0 && labelStrip.layoutInfo.visibleItemsInfo.none { it.index == activeLabelIndex }) {
            if (reducedMotion) labelStrip.scrollToItem(activeLabelIndex) else labelStrip.animateScrollToItem(activeLabelIndex)
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                ConversationDestination.Inbox to R.string.cajuz_inbox,
                ConversationDestination.All to R.string.home_filter_all,
                ConversationDestination.Communities to R.string.nav_communities
            ).forEach { (target, title) ->
                val selected = active == target
                Surface(
                    modifier = Modifier.weight(1f),
                    color = if (selected) accent.copy(alpha = 0.18f) else colors.elevatedBar,
                    shape = RoundedCornerShape(if (selected) 12.dp else 20.dp)
                ) {
                    Text(
                        text = stringResource(title),
                        modifier = Modifier.fillMaxWidth()
                            .selectable(selected = selected, onClick = { onSelect(target) }, role = Role.Tab)
                            .padding(horizontal = 4.dp, vertical = 12.dp),
                        color = if (selected) accent else colors.textPrimary,
                        textAlign = TextAlign.Center,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (labels.isNotEmpty()) {
            LazyRow(
                state = labelStrip,
                modifier = Modifier.fillMaxWidth().testTag("cajuz-label-strip").selectableGroup(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(labels, key = { it.id }) { label ->
                    val target = ConversationDestination.Label(label.id)
                    val selected = active == target
                    val labelAccent = if (label.color == LabelColor.DEFAULT) accent else Color(label.color.argb)
                    Surface(
                        color = if (selected) labelAccent.copy(alpha = 0.18f) else colors.elevatedBar,
                        shape = RoundedCornerShape(if (selected) 12.dp else 20.dp)
                    ) {
                        val unread = unreadByLabel[label.id] ?: 0
                        Text(
                            text = if (unread > 0) stringResource(R.string.home_filter_with_count, label.name, unread) else label.name,
                            modifier = Modifier.widthIn(max = 180.dp).defaultMinSize(minHeight = 44.dp)
                                .semantics { this.selected = selected }
                                .combinedClickable(
                                    role = Role.Tab,
                                    onClick = { onSelect(target) },
                                    onLongClick = { onEditLabel(label) },
                                    onLongClickLabel = stringResource(R.string.chat_lists_edit_title)
                                )
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            color = if (selected || label.color != LabelColor.DEFAULT) labelAccent else colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
