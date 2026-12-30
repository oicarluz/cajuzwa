package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.DriveOp
import com.wa.beastclient.ui.components.CajuzExpressiveSearchField
import kotlinx.coroutines.flow.first

private fun DriveOp.kanbanField(key: String): String = data?.get(key) as? String ?: ""
private fun DriveOp.kanbanPosition(): Double = (data?.get("position") as? Number)?.toDouble() ?: 0.0

/** Same expressive selector as the conversation filters. Board and column IDs remain the source of truth. */
@Composable
internal fun CajuzKanbanEntitySelector(
    entries: List<DriveOp>,
    selectedId: String?,
    onSelect: (DriveOp) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val state = rememberLazyListState()
    val activeIndex = entries.indexOfFirst { it.entityId == selectedId }
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            val layout = snapshotFlow { state.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }
            val item = layout.visibleItemsInfo.find { it.index == activeIndex }
            if (item == null || item.offset < layout.viewportStartOffset ||
                item.offset + item.size > layout.viewportEndOffset) {
                state.scrollToItem(activeIndex)
            }
        }
    }
    LazyRow(
        state = state,
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(entries, key = { it.entityId }) { entry ->
            val selected = entry.entityId == selectedId
            CajuzConversationSegment(
                title = entry.kanbanField("title"),
                selected = selected,
                first = entry == entries.first(),
                last = entry == entries.last(),
                reducedMotion = false,
                modifier = Modifier.testTag("kanban-selector-${entry.entityId}")
                    .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = { onSelect(entry) }),
            )
        }
    }
}

/**
 * Presentation only. The Drive pane owns all edit, selection, ordering, and mutation callbacks.
 * Keep menus and the add-card action outside the scrolling card contents.
 */
@Composable
internal fun CajuzKanbanBoardContent(
    boards: List<DriveOp>,
    selectedBoard: DriveOp?,
    columns: List<DriveOp>,
    allCards: List<DriveOp>,
    query: String,
    onQueryChange: (String) -> Unit,
    ready: Boolean,
    busy: Boolean,
    onSelectBoard: (DriveOp) -> Unit,
    onNewBoard: () -> Unit,
    onEditBoard: (DriveOp) -> Unit,
    onNewColumn: () -> Unit,
    onEditColumn: (DriveOp) -> Unit,
    onNewCard: (DriveOp) -> Unit,
    onEditCard: (DriveOp) -> Unit,
    onMoveCard: (DriveOp, DriveOp) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.testTag("kanban-board-content"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (selectedBoard == null) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.carluz_kanban_empty), style = MaterialTheme.typography.titleMedium)
                Button(onClick = onNewBoard, enabled = !busy && ready, modifier = Modifier.testTag("kanban-new-board")) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.carluz_drive_new_board))
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CajuzKanbanEntitySelector(
                    entries = boards, selectedId = selectedBoard.entityId, onSelect = onSelectBoard,
                    modifier = Modifier.weight(1f).testTag("kanban-board-selector"),
                )
                FilledTonalIconButton(onClick = onNewBoard, enabled = !busy && ready,
                    modifier = Modifier.size(48.dp).testTag("kanban-new-board")) {
                    Icon(Icons.Rounded.Add, stringResource(R.string.carluz_drive_new_board))
                }
            }
            // The selected board already supplies its name. Keep the two controls next to search.
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CajuzExpressiveSearchField(
                    value = query, onValueChange = onQueryChange,
                    placeholder = stringResource(R.string.carluz_kanban_search),
                    modifier = Modifier.weight(1f).testTag("kanban-search"),
                )
                IconButton(onClick = onNewColumn, enabled = !busy,
                    modifier = Modifier.size(48.dp).testTag("kanban-new-column")) {
                    Icon(Icons.Rounded.PlaylistAdd, stringResource(R.string.carluz_drive_new_column))
                }
                IconButton(onClick = { onEditBoard(selectedBoard) }, enabled = !busy,
                    modifier = Modifier.size(48.dp).testTag("kanban-edit-board")) {
                    Icon(Icons.Rounded.MoreVert, stringResource(R.string.carluz_drive_edit_board))
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val columnWidth = (maxWidth - 50.dp).coerceIn(180.dp, 318.dp)
                LazyRow(Modifier.fillMaxSize().testTag("kanban-columns"), contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(columns, key = { it.entityId }) { column ->
                        val index = columns.indexOf(column)
                        val cards = allCards.filter { it.kanbanField("columnId") == column.entityId }
                            .sortedWith(compareBy(DriveOp::kanbanPosition, DriveOp::entityId))
                        val visibleCards = cards.filter { query.isBlank() ||
                            it.kanbanField("title").contains(query.trim(), true) ||
                            it.kanbanField("body").contains(query.trim(), true) }
                        Surface(
                            Modifier.width(columnWidth).fillMaxHeight().testTag("kanban-column-${column.entityId}"),
                            shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(column.kanbanField("title"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                                        Text(cards.size.toString(), Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            style = MaterialTheme.typography.labelMedium)
                                    }
                                    IconButton(onClick = { onEditColumn(column) }, enabled = !busy,
                                        modifier = Modifier.size(48.dp).testTag("kanban-edit-column-${column.entityId}")) {
                                        Icon(Icons.Rounded.MoreVert, stringResource(R.string.carluz_drive_edit))
                                    }
                                }
                                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp),
                                    contentPadding = PaddingValues(bottom = 4.dp)) {
                                    items(visibleCards, key = { it.entityId }) { card ->
                                        CajuzKanbanCard(
                                            card = card, busy = busy, compactWidth = columnWidth < 260.dp,
                                            previous = columns.getOrNull(index - 1),
                                            next = columns.getOrNull(index + 1),
                                            onEdit = { onEditCard(card) },
                                            onMove = { target -> onMoveCard(card, target) },
                                        )
                                    }
                                    if (visibleCards.isEmpty()) item {
                                        Text(stringResource(if (query.isBlank()) R.string.carluz_kanban_no_cards else R.string.carluz_kanban_no_match),
                                            Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                FilledTonalButton(
                                    onClick = { onNewCard(column) }, enabled = !busy,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("kanban-new-card-${column.entityId}"),
                                ) {
                                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.carluz_drive_new_card))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CajuzKanbanCard(
    card: DriveOp,
    busy: Boolean,
    compactWidth: Boolean,
    previous: DriveOp?,
    next: DriveOp?,
    onEdit: () -> Unit,
    onMove: (DriveOp) -> Unit,
) {
    Card(
        onClick = onEdit, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("kanban-card-${card.entityId}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        val cardText: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(card.kanbanField("title").ifBlank { card.kanbanField("body") }, style = MaterialTheme.typography.titleSmall,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (card.kanbanField("body").isNotBlank() && card.kanbanField("title").isNotBlank()) {
                    Text(card.kanbanField("body"), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val moves: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { previous?.let(onMove) }, enabled = !busy && previous != null,
                    modifier = Modifier.size(48.dp).testTag("kanban-card-prev-${card.entityId}")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.carluz_kanban_move_previous))
                }
                IconButton(onClick = { next?.let(onMove) }, enabled = !busy && next != null,
                    modifier = Modifier.size(48.dp).testTag("kanban-card-next-${card.entityId}")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.carluz_kanban_move_next))
                }
            }
        }
        if (compactWidth) {
            Column(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, end = 4.dp, bottom = 4.dp)) {
                cardText(Modifier.fillMaxWidth().padding(end = 8.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { moves() }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                cardText(Modifier.weight(1f))
                moves()
            }
        }
    }
}
