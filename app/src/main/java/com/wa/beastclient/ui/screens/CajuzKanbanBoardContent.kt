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
import kotlinx.coroutines.flow.first
import java.text.Normalizer
import java.util.Locale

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

/** A merged stage is only a presentation: all task and column IDs stay unmodified. */
internal data class CajuzKanbanStage(
    val key: String,
    val title: String,
    val members: List<DriveOp>,
    val cards: List<DriveOp>,
)

private fun normalizedKanbanStageTitle(title: String): String =
    Normalizer.normalize(title.trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .replace(Regex("\\s+"), " ")
        .lowercase(Locale.ROOT)

/**
 * Match stages by normalized name in All, but never collapse duplicate same-name stages
 * within one board. Occurrence number within that board disambiguates them.
 * Ordering is stable by stage position, board order and real entity ID.
 */
internal fun projectKanbanWorkspace(
    boards: List<DriveOp>,
    selectedBoard: DriveOp?,
    columns: List<DriveOp>,
    allCards: List<DriveOp>,
): List<CajuzKanbanStage> {
    val boardOrder = boards.mapIndexed { index, board -> board.entityId to index }.toMap()
    val activeColumns = columns.filter { col ->
        col.kanbanField("boardId") in boardOrder &&
            (selectedBoard == null || col.kanbanField("boardId") == selectedBoard.entityId)
    }.sortedWith(compareBy(DriveOp::kanbanPosition, { boardOrder[it.kanbanField("boardId")] ?: Int.MAX_VALUE }, DriveOp::entityId))
    val cardsByColumn = allCards.groupBy { it.kanbanField("columnId") }
    val occurrences = mutableMapOf<Pair<String, String>, Int>()
    val groups = linkedMapOf<Pair<String, Int>, MutableList<DriveOp>>()
    activeColumns.forEach { column ->
        val normalized = normalizedKanbanStageTitle(column.kanbanField("title"))
        val counter = column.kanbanField("boardId") to normalized
        val occurrence = occurrences[counter] ?: 0
        occurrences[counter] = occurrence + 1
        val key = if (selectedBoard == null) normalized to occurrence else column.entityId to 0
        groups.getOrPut(key) { mutableListOf() }.add(column)
    }
    return groups.values.map { memberColumns ->
        val representative = memberColumns.first()
        val cards = memberColumns.flatMap { col ->
            cardsByColumn[col.entityId].orEmpty()
                .filter { it.kanbanField("boardId") == col.kanbanField("boardId") }
                .sortedWith(compareBy(DriveOp::kanbanPosition, DriveOp::entityId))
        }
        CajuzKanbanStage(representative.entityId, representative.kanbanField("title").trim(), memberColumns, cards)
    }
}

/**
 * The Drive pane owns creation, filtering, mutation, and the single screen FAB.
 * All may visually merge equivalent stages; each card still navigates its own board.
 */
@Composable
internal fun CajuzKanbanWorkspaceContent(
    boards: List<DriveOp>,
    selectedBoard: DriveOp?,
    columns: List<DriveOp>,
    allCards: List<DriveOp>,
    ready: Boolean,
    busy: Boolean,
    onManage: () -> Unit,
    onNewColumn: () -> Unit,
    onEditColumn: (DriveOp) -> Unit,
    onEditCard: (DriveOp) -> Unit,
    onMoveCard: (DriveOp, DriveOp) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stages = remember(boards, selectedBoard, columns, allCards) {
        projectKanbanWorkspace(boards, selectedBoard, columns, allCards)
    }
    val boardTitles = remember(boards) { boards.associate { it.entityId to it.kanbanField("title") } }
    val columnsByBoard = remember(columns) {
        columns.groupBy { it.kanbanField("boardId") }
            .mapValues { (_, entries) -> entries.sortedWith(compareBy(DriveOp::kanbanPosition, DriveOp::entityId)) }
    }
    Column(modifier.testTag("kanban-board-content")) {
        if (stages.isEmpty()) {
            if (ready) Column(
                Modifier.fillMaxWidth().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (boards.isEmpty()) Text(
                    stringResource(R.string.carluz_workspace_empty), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = if (selectedBoard != null) onNewColumn else onManage,
                    enabled = !busy,
                    modifier = Modifier.testTag(if (selectedBoard != null) "kanban-new-column" else "kanban-manage"),
                ) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (selectedBoard != null) R.string.carluz_drive_new_column else R.string.carluz_workspace_manage))
                }
            }
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val columnWidth = (maxWidth * 0.72f).coerceIn(200.dp, 294.dp)
                // Reset the horizontal scroll when switching between All and one workspace.
                key(selectedBoard?.entityId) {
                    LazyRow(
                        Modifier.fillMaxSize().testTag("kanban-columns"),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(stages, key = { it.key }) { stage ->
                            Column(
                                Modifier.width(columnWidth).fillMaxHeight().testTag("kanban-column-${stage.key}"),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CajuzKanbanStageHeader(
                                    stage = stage, editable = selectedBoard != null && stage.members.size == 1,
                                    busy = busy, onEditColumn = onEditColumn, onNewColumn = onNewColumn,
                                )
                                LazyColumn(
                                    Modifier.weight(1f).fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(bottom = 88.dp),
                                ) {
                                    items(stage.cards, key = { it.entityId }) { card ->
                                        val ownColumns = columnsByBoard[card.kanbanField("boardId")].orEmpty()
                                        val ownIndex = ownColumns.indexOfFirst { it.entityId == card.kanbanField("columnId") }
                                        CajuzKanbanCard(
                                            card = card, busy = busy,
                                            workspaceTitle = if (selectedBoard == null) boardTitles[card.kanbanField("boardId")] else null,
                                            previous = ownColumns.getOrNull(ownIndex - 1).takeIf { ownIndex >= 0 },
                                            next = ownColumns.getOrNull(ownIndex + 1).takeIf { ownIndex >= 0 },
                                            onEdit = { onEditCard(card) },
                                            onMove = { target -> onMoveCard(card, target) },
                                        )
                                    }
                                    if (stage.cards.isEmpty()) item {
                                        Text(
                                            stringResource(R.string.carluz_kanban_no_cards),
                                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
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
private fun CajuzKanbanStageHeader(
    stage: CajuzKanbanStage,
    editable: Boolean,
    busy: Boolean,
    onEditColumn: (DriveOp) -> Unit,
    onNewColumn: () -> Unit,
) {
    var menu by remember(stage.key) { mutableStateOf(false) }
    LaunchedEffect(editable, busy) { if (!editable || busy) menu = false }
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = if (editable) 4.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(stage.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Surface(shape = CircleShape, color = colors.surfaceContainerLowest, contentColor = colors.onSurface) {
                Text(stage.cards.size.toString(), Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium)
            }
            if (editable) Box {
                IconButton(onClick = { menu = true }, enabled = !busy,
                    modifier = Modifier.size(48.dp).testTag("kanban-column-menu-${stage.key}")) {
                    Icon(Icons.Rounded.MoreVert, stringResource(R.string.carluz_drive_edit))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.carluz_drive_edit)) },
                        onClick = { menu = false; onEditColumn(stage.members.single()) },
                        modifier = Modifier.testTag("kanban-edit-column-${stage.key}"),
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.carluz_drive_new_column)) },
                        leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
                        onClick = { menu = false; onNewColumn() },
                        modifier = Modifier.testTag("kanban-new-column"),
                    )
                }
            }
        }
    }
}

@Composable
private fun CajuzKanbanCard(
    card: DriveOp,
    busy: Boolean,
    workspaceTitle: String?,
    previous: DriveOp?,
    next: DriveOp?,
    onEdit: () -> Unit,
    onMove: (DriveOp) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onEdit, enabled = !busy,
        modifier = Modifier.fillMaxWidth().testTag("kanban-card-${card.entityId}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer, contentColor = colors.onSurface),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(card.kanbanField("title").ifBlank { card.kanbanField("body") },
                style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (card.kanbanField("body").isNotBlank() && card.kanbanField("title").isNotBlank()) {
                Text(card.kanbanField("body"), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (!workspaceTitle.isNullOrBlank() || previous != null || next != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.weight(1f)) {
                        if (!workspaceTitle.isNullOrBlank()) Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        ) {
                            Text(workspaceTitle, Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("kanban-card-workspace-${card.entityId}"),
                                style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (previous != null) IconButton(
                        onClick = { onMove(previous) }, enabled = !busy,
                        modifier = Modifier.size(48.dp).testTag("kanban-card-prev-${card.entityId}"),
                    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.carluz_kanban_move_previous)) }
                    if (next != null) IconButton(
                        onClick = { onMove(next) }, enabled = !busy,
                        modifier = Modifier.size(48.dp).testTag("kanban-card-next-${card.entityId}"),
                    ) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.carluz_kanban_move_next)) }
                }
            }
        }
    }
}
