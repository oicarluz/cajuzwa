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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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

internal fun canDraftCfsTaskFromMessage(
    message: com.wa.beastclient.data.db.MessageEntity,
    isChannel: Boolean,
): Boolean = !isChannel && message.msgType.equals("TEXT", true) && message.body.isNotBlank() &&
    !message.isViewOnce && !message.isEphemeral && !message.isDeletedBySender

internal const val CFS_TASK_TEXT_LIMIT = 4000
internal const val CFS_TASK_TITLE_LIMIT = 180

internal fun cfsDraftTitle(body: String): String =
    body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().take(65)

internal fun cfsTaskDateValid(input: String): Boolean =
    input.isBlank() || (input.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) &&
        runCatching { LocalDate.parse(input).year > 0 }.getOrDefault(false))

@Composable
internal fun rememberCfsConnection(
    accountScope: String,
    accountGeneration: Long,
    refresh: Int = 0,
): CfsConnection? {
    val context = LocalContext.current.applicationContext
    var connection by remember(accountScope, accountGeneration) { mutableStateOf<CfsConnection?>(null) }
    LaunchedEffect(context, accountScope, accountGeneration, refresh) {
        connection = if (accountScope.isBlank()) null else withContext(Dispatchers.IO) {
            CfsConnectionStore(context).load(accountScope)
        }
    }
    return connection
}

@Composable
internal fun CajuzCfsTasksPane(
    accountScope: String,
    accountGeneration: Long,
    isActive: Boolean,
    bottomPadding: Dp,
    onOpenProfile: () -> Unit = {},
) {
    if (!isActive) return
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
        LaunchedEffect(client, busy, moving, editor, move, error, refresh) {
            if (client != null && !busy && !moving && !editor && move == null && !error) {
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
            return@key
        }
        Box(Modifier.fillMaxSize().testTag("cajuz-cfs-tasks")) {
          Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { moveError = false; refresh++ }, enabled = !busy && !moving) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.cajuz_cfs_refresh))
                }
            }
            if (busy || moving) LinearProgressIndicator(Modifier.fillMaxWidth())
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

@Composable
internal fun CajuzCfsTaskEditor(
    client: CfsTasksClient,
    initialBody: String = "",
    onDismiss: () -> Unit,
    onCreated: (CfsTask) -> Unit,
) = CajuzCfsTaskEditorContent(
    client::listPeople, client::createConfirmedTask, initialBody, onDismiss, onCreated,
    destinationHost = client.destinationHost,
)

@Composable
internal fun CajuzCfsTaskEditorContent(
    listPeople: suspend () -> CfsResult<List<CfsPerson>>,
    createTask: suspend (CfsTaskDraft) -> CfsResult<CfsTask>,
    initialBody: String,
    onDismiss: () -> Unit,
    onCreated: (CfsTask) -> Unit,
    displayInDialog: Boolean = true,
    destinationHost: String? = null,
) {
    // The selected text stays in memory; no automatic submission, clipboard or Android saved-state.
    var title by remember { mutableStateOf(cfsDraftTitle(initialBody)) }
    var description by remember { mutableStateOf(initialBody.take(CFS_TASK_TEXT_LIMIT)) }
    var due by remember { mutableStateOf("") }
    var responsible by remember { mutableStateOf<CfsPerson?>(null) }
    var people by remember { mutableStateOf(emptyList<CfsPerson>()) }
    var picker by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    val clientKey = remember { UUID.randomUUID().toString() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        val result = listPeople()
        if (result is CfsResult.Ok) people = result.value
    }
    val fields: @Composable () -> Unit = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                destinationHost?.let {
                    Text(
                        stringResource(R.string.cajuz_cfs_send_destination, it),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(stringResource(R.string.cajuz_cfs_review_before_send))
                OutlinedTextField(
                    value = title, onValueChange = { title = it.take(CFS_TASK_TITLE_LIMIT) },
                    label = { Text(stringResource(R.string.cajuz_cfs_title)) },
                    modifier = Modifier.fillMaxWidth().testTag("cajuz-cfs-task-title"),
                    singleLine = true, enabled = !saving && !attempted,
                )
                OutlinedTextField(
                    value = description, onValueChange = { description = it.take(CFS_TASK_TEXT_LIMIT) },
                    label = { Text(stringResource(R.string.cajuz_cfs_description)) },
                    modifier = Modifier.fillMaxWidth().testTag("cajuz-cfs-task-description"),
                    minLines = 2, maxLines = 6, enabled = !saving && !attempted,
                )
                OutlinedTextField(
                    value = due, onValueChange = { due = it.take(10) },
                    label = { Text(stringResource(R.string.cajuz_cfs_due)) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, isError = !cfsTaskDateValid(due),
                    enabled = !saving && !attempted,
                )
                if (people.isNotEmpty()) {
                    TextButton(onClick = { picker = true }, enabled = !saving && !attempted) {
                        Text(responsible?.name ?: stringResource(R.string.cajuz_cfs_responsible))
                    }
                    DropdownMenu(expanded = picker, onDismissRequest = { picker = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cajuz_cfs_unassigned)) },
                            onClick = { responsible = null; picker = false },
                        )
                        people.forEach { person ->
                            DropdownMenuItem(
                                text = { Text(person.name) },
                                onClick = { responsible = person; picker = false },
                            )
                        }
                    }
                }
                if (error) Text(stringResource(R.string.cajuz_cfs_write_unconfirmed))
            }
    }
    val confirm: @Composable () -> Unit = {
            TextButton(
                enabled = title.isNotBlank() && cfsTaskDateValid(due) && !saving,
                onClick = {
                    if (saving) return@TextButton
                    saving = true
                    attempted = true
                    error = false
                    val task = CfsTaskDraft(
                        clientKey = clientKey, title = title.trim(), description = description,
                        dueDate = due.trim().ifBlank { null }, responsibleId = responsible?.id,
                    )
                    scope.launch {
                        when (val result = createTask(task)) {
                            is CfsResult.Ok -> onCreated(result.value)
                            is CfsResult.Error -> error = true
                        }
                        saving = false
                    }
                },
            ) { Text(stringResource(if (error) R.string.cajuz_cfs_retry else R.string.cajuz_cfs_send)) }
    }
    val dismiss: @Composable () -> Unit = {
        TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.common_cancel)) }
    }
    val heading: @Composable () -> Unit = { Text(stringResource(R.string.cajuz_cfs_new_task)) }
    if (displayInDialog) {
        AlertDialog(onDismissRequest = { if (!saving) onDismiss() },
            title = heading, text = fields, confirmButton = confirm, dismissButton = dismiss)
    } else {
        Column {
            heading()
            fields()
            Row { dismiss(); confirm() }
        }
    }
}

@Composable
internal fun CajuzCfsProfileSettings(
    accountScope: String,
    accountGeneration: Long,
    embedded: Boolean = false,
) {
    if (accountScope.isBlank()) return
    key(accountScope, accountGeneration) {
        val context = LocalContext.current.applicationContext
        val scope = rememberCoroutineScope()
        val store = remember(context) { CfsConnectionStore(context) }
        var refresh by remember { mutableStateOf(0) }
        val existing = rememberCfsConnection(accountScope, accountGeneration, refresh)
        var editing by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var removing by remember { mutableStateOf(false) }
        var feedback by remember { mutableStateOf<Int?>(null) }
        val colors = LocalWaColors.current
        val toggleEditing = { editing = !editing; feedback = null }
        val content: @Composable () -> Unit = {
            if (embedded) {
                val canDisconnect = existing != null && !editing
                ExpressiveSegmentedActionRow(
                    icon = when {
                        editing -> Icons.Rounded.Close
                        existing != null -> Icons.Rounded.Edit
                        else -> Icons.Rounded.Link
                    },
                    title = stringResource(when {
                        editing -> R.string.common_cancel
                        existing != null -> R.string.cajuz_cfs_edit_connection
                        else -> R.string.cajuz_cfs_setup_connection
                    }),
                    subtitle = if (editing) "" else stringResource(
                        if (existing != null) R.string.cajuz_cfs_connected
                        else R.string.cajuz_cfs_disconnected,
                    ),
                    position = if (canDisconnect) ExpressiveSegmentPosition.TOP
                    else ExpressiveSegmentPosition.SINGLE,
                    enabled = !busy,
                    onClick = toggleEditing,
                )
                if (canDisconnect) {
                    ExpressiveSegmentedActionRow(
                        icon = Icons.Rounded.LinkOff,
                        title = stringResource(R.string.cajuz_cfs_disconnect),
                        position = ExpressiveSegmentPosition.BOTTOM,
                        enabled = !busy,
                        onClick = { removing = true },
                    )
                }
            } else {
                TextButton(onClick = toggleEditing, enabled = !busy) {
                    Text(stringResource(R.string.cajuz_cfs_connection_title))
                }
            }
            if (editing) {
                var address by remember { mutableStateOf("") }
                var username by remember { mutableStateOf("") }
                var password by remember { mutableStateOf("") }
                Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.cajuz_cfs_connection_help),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall,
                    )
                    OutlinedTextField(
                        value = address, onValueChange = { address = it.take(400) },
                        label = { Text(stringResource(R.string.cajuz_cfs_site)) },
                        singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = username, onValueChange = { username = it.take(120) },
                        label = { Text(stringResource(R.string.cajuz_cfs_user)) },
                        singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password, onValueChange = { password = it.take(120) },
                        label = { Text(stringResource(R.string.cajuz_cfs_app_password)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        enabled = !busy && address.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
                        onClick = {
                            if (busy) return@TextButton
                            val candidate = CfsConnection(address.trim(), username.trim(), password.trim())
                            busy = true
                            feedback = null
                            scope.launch {
                                val verified = CfsTasksClient(candidate).testConnection() is CfsResult.Ok
                                val saved = verified && withContext(Dispatchers.IO) { store.save(accountScope, candidate) }
                                busy = false
                                feedback = when {
                                    saved -> R.string.cajuz_cfs_connected
                                    verified -> R.string.cajuz_cfs_save_error
                                    else -> R.string.cajuz_cfs_connection_error
                                }
                                if (saved) {
                                    address = ""; username = ""; password = ""
                                    refresh++
                                    editing = false
                                }
                            }
                        },
                    ) { Text(stringResource(R.string.cajuz_cfs_connect)) }
                    if (existing != null && !embedded) {
                        TextButton(enabled = !busy, onClick = { removing = true }) {
                            Text(stringResource(R.string.cajuz_cfs_disconnect))
                        }
                    }
                }
            }
            feedback?.takeUnless { embedded && existing != null && it == R.string.cajuz_cfs_connected }?.let {
                Text(
                    stringResource(it),
                    Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                )
            }
        }
        if (embedded) {
            Column(
                Modifier.fillMaxWidth().testTag("cajuz-cfs-profile-settings"),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) { content() }
        } else {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    content()
                }
            }
        }
        if (removing) {
            AlertDialog(
                onDismissRequest = { removing = false },
                title = { Text(stringResource(R.string.cajuz_cfs_disconnect)) },
                text = { Text(stringResource(R.string.cajuz_cfs_disconnect_prompt)) },
                confirmButton = {
                    TextButton(onClick = {
                        if (busy) return@TextButton
                        busy = true
                        removing = false
                        scope.launch {
                            val cleared = withContext(Dispatchers.IO) { store.clear(accountScope) }
                            busy = false
                            if (cleared) { refresh++; editing = false; feedback = null }
                            else feedback = R.string.cajuz_cfs_save_error
                        }
                    }) { Text(stringResource(R.string.cajuz_cfs_disconnect)) }
                },
                dismissButton = {
                    TextButton(onClick = { removing = false }) { Text(stringResource(R.string.common_cancel)) }
                },
            )
        }
    }
}
