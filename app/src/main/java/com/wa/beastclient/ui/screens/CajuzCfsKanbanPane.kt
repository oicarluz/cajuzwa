package com.wa.beastclient.ui.screens
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.cfs.CfsBoard
import com.wa.beastclient.domain.cfs.CfsConnection
import com.wa.beastclient.domain.cfs.CfsConnectionStore
import com.wa.beastclient.domain.cfs.CfsPerson
import com.wa.beastclient.domain.cfs.CfsResult
import com.wa.beastclient.domain.cfs.CfsTask
import com.wa.beastclient.domain.cfs.CfsTaskDraft
import com.wa.beastclient.domain.cfs.CfsTasksClient
import com.wa.beastclient.ui.components.ExpressiveSegmentedActionRow
import com.wa.beastclient.ui.components.ExpressiveSegmentPosition
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CajuzCfsTasksPane(
    accountScope: String,
    accountGeneration: Long,
    isActive: Boolean,
    bottomPadding: Dp,
    onOpenProfile: () -> Unit = {},
    onOpenGoogleProfile: () -> Unit = onOpenProfile,
) {
    if (!isActive) return
    GoogleDriveEntry(accountScope, accountGeneration, notes = false, bottom = bottomPadding, onOpenSettings = onOpenGoogleProfile) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text(stringResource(R.string.cajuz_personal_kanban_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CajuzCfsTasksPreviousPane(
    accountScope: String, accountGeneration: Long, bottomPadding: Dp, onOpenProfile: () -> Unit,
) {
    key(accountScope, accountGeneration) {
        var refresh by remember { mutableStateOf(0) }
        val connection = rememberCfsConnection(accountScope, accountGeneration)
        val client = remember(connection) { connection?.let { CfsTasksClient(it) } }
        var items by remember(client) { mutableStateOf(emptyList<CfsTask>()) }
        var busy by remember(client) { mutableStateOf(client != null) }
        var error by remember(client) { mutableStateOf(false) }
        var editor by remember(client) { mutableStateOf(false) }
        var board by remember(client) { mutableStateOf<CfsBoard?>(null) }
        var move by remember(client) { mutableStateOf<CfsTask?>(null) }
        var moving by remember(client) { mutableStateOf(false) }
        var moveError by remember(client) { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        var confirmed by remember(client) { mutableStateOf(emptyList<CfsTask>()) }
        LaunchedEffect(client, refresh) {
            if (client == null) return@LaunchedEffect
            busy = true
            error = false
            when (val result = client.listTasks()) {
                is CfsResult.Ok -> {
                    val ids = result.value.mapTo(mutableSetOf()) { it.id }
                    confirmed = confirmed.filterNot { it.id in ids }
                    // Keep acknowledged tasks visible until the server list includes them.
                    items = confirmed + result.value
                    error = confirmed.isNotEmpty()
                }
                is CfsResult.Error -> error = true
            }
            when (val result = client.readBoard()) {
                is CfsResult.Ok -> board = result.value
                is CfsResult.Error -> { board = null; error = true }
            }
            busy = false
        }
        val canPoll = client != null && !busy && !moving && !editor && move == null && !error
        LaunchedEffect(canPoll, refresh) {
            if (canPoll) {
                delay(90_000L)
                refresh++
            }
        }
        if (editor && client != null) {
            CajuzCfsTaskEditor(
                client = client,
                onDismiss = { editor = false },
                onCreated = { created ->
                    items = listOf(created) + items.filterNot { it.id == created.id }
                    confirmed = listOf(created) + confirmed.filterNot { it.id == created.id }
                    editor = false
                    refresh++
                },
            )
        }
        val currentBoard = board
        if (client != null && currentBoard != null) move?.let { task ->
            AlertDialog(
                onDismissRequest = { if (!moving) move = null },
                title = { Text(stringResource(R.string.cajuz_kanban_move)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        currentBoard.columns.filterNot { it.id == task.status }.forEach { column ->
                            TextButton(enabled = !moving, onClick = {
                                if (!moving) {
                                    moving = true
                                    moveError = false
                                    scope.launch {
                                        when (val result = client.moveTask(task, currentBoard, column)) {
                                            is CfsResult.Ok -> items = items.map { if (it.id == task.id) result.value else it }
                                            is CfsResult.Error -> moveError = true
                                        }
                                        move = null
                                        moving = false
                                        refresh++
                                    }
                                }
                            }) { Text(column.name) }
                        }
                    }
                },
                confirmButton = { TextButton(enabled = !moving, onClick = { move = null }) { Text(stringResource(R.string.common_cancel)) } },
            )
        }

        if (client == null) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.cajuz_cfs_no_connection))
                    TextButton(onClick = onOpenProfile) { Text(stringResource(R.string.cajuz_cfs_open_profile)) }
                }
        } else {
        CajuzPullRefreshBox(
            refreshing = busy,
            canRefresh = !busy && !moving && !editor && move == null,
            onRefresh = { moveError = false; refresh++ },
            modifier = Modifier.fillMaxSize().testTag("cajuz-cfs-tasks"),
        ) {
          Column(Modifier.fillMaxSize()) {
            if (moving) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (moveError || error) {
                Text(stringResource(when {
                    moveError -> R.string.cajuz_kanban_conflict
                    confirmed.isNotEmpty() -> R.string.cajuz_cfs_created
                    else -> R.string.cajuz_cfs_list_error
                }), modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val ungrouped = items.filter { item -> currentBoard?.columns?.none { it.id == item.status } == true }
            if (currentBoard == null) {
                // Graceful list fallback: a failed board request must not hide saved tasks.
                CfsKanbanItems(items, bottomPadding + 64.dp, showEmpty = !busy && !error, canMove = false, onMove = {})
            } else {
                val columns = currentBoard.columns
                val pager = rememberPagerState { columns.size + if (ungrouped.isEmpty()) 0 else 1 }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 0 until pager.pageCount) {
                        FilterChip(selected = pager.currentPage == i, onClick = { scope.launch { pager.animateScrollToPage(i) } },
                            label = { Text(columns.getOrNull(i)?.name ?: stringResource(R.string.cajuz_cfs_tasks)) })
                    }
                }
                val rank = remember(currentBoard.order) { currentBoard.order.withIndex().associate { it.value to it.index } }
                HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { index ->
                    val column = columns.getOrNull(index)
                    val shown = (if (column == null) ungrouped else items.filter { it.status == column.id })
                        .sortedBy { rank[it.id] ?: Int.MAX_VALUE }
                    CfsKanbanItems(shown, bottomPadding + 64.dp, !busy && !error, column != null && !busy && !moving) { move = it }
                }
            }
          }
          if (!busy && !moving) {
            FloatingActionButton(
                onClick = { editor = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = bottomPadding + 12.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.cajuz_cfs_new_task))
            }
          }
        }
        }
    }
}

@Composable
private fun CfsKanbanItems(tasks: List<CfsTask>, bottomPadding: Dp, showEmpty: Boolean, canMove: Boolean, onMove: (CfsTask) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding + 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showEmpty && tasks.isEmpty()) item {
            Text(stringResource(R.string.cajuz_kanban_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(tasks, key = { it.id }) { task ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(task.title, fontWeight = FontWeight.SemiBold)
                    task.dueDate?.let { Text(stringResource(R.string.cajuz_cfs_due_value, it)) }
                    if (canMove) TextButton(onClick = { onMove(task) }) { Text(stringResource(R.string.cajuz_kanban_move)) }
                }
            }
        }
    }
}

