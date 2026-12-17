package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import android.widget.Toast
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.cfs.CajuzNote
import com.wa.beastclient.domain.google.DriveNoteStyle
import com.wa.beastclient.domain.cfs.CajuzNotesStore
import com.wa.beastclient.domain.cfs.CfsTasksClient
import com.wa.beastclient.domain.cfs.CfsConnection
import com.wa.beastclient.domain.cfs.CfsNotesClient
import com.wa.beastclient.domain.cfs.CfsError
import com.wa.beastclient.domain.cfs.CfsResult
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CajuzNotesPane(account: String, generation: Long, bottomPadding: Dp, onOpenProfile: () -> Unit,
    onOpenGoogleProfile: () -> Unit = onOpenProfile) {
    GoogleDriveEntry(account, generation, notes = true, bottom = bottomPadding, onOpenSettings = onOpenGoogleProfile) {
        CajuzNotesPreviousPane(account, generation, bottomPadding, onOpenProfile)
    }
}

@Composable
private fun CajuzNotesPreviousPane(account: String, generation: Long, bottomPadding: Dp, onOpenProfile: () -> Unit) {
    if (account.isBlank()) {
        Text(stringResource(R.string.cajuz_notes_no_account), Modifier.padding(16.dp))
        return
    }
    key(account, generation) {
        val connection = rememberCfsConnection(account, generation)
        if (connection == null) {
            Column(Modifier.fillMaxSize()) {
                TextButton(onClick = onOpenProfile) { Text(stringResource(R.string.cajuz_school_notes_connect)) }
                Box(Modifier.weight(1f)) { CajuzLocalNotesPane(account, generation, bottomPadding) }
            }
        } else {
            CajuzSyncedNotesPane(account, connection, bottomPadding)
        }
    }
}

@Composable
internal fun CajuzLocalNotesPane(account: String, generation: Long, bottomPadding: Dp) {
    if (account.isBlank()) {
        Text(stringResource(R.string.cajuz_notes_no_account), Modifier.padding(16.dp))
        return
    }
    key(account, generation) {
        val context = LocalContext.current.applicationContext
        val store = remember(context) { CajuzNotesStore(context) }
        val scope = rememberCoroutineScope()
        val connection = rememberCfsConnection(account, generation)
        val client = remember(connection) { connection?.let { CfsTasksClient(it) } }
        var notes by remember { mutableStateOf<List<CajuzNote>>(emptyList()) }
        var loaded by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var attempt by remember { mutableIntStateOf(0) }
        var editor by remember { mutableStateOf<CajuzNote?>(null) }
        var conversion by remember { mutableStateOf<CajuzNote?>(null) }
        val notesClient = remember(connection) { connection?.let { CfsNotesClient(it) } }
        var publish by remember(connection) { mutableStateOf<CajuzNote?>(null) }
        var delete by remember { mutableStateOf<CajuzNote?>(null) }

        LaunchedEffect(attempt) {
            busy = true
            val result = withContext(Dispatchers.IO) { store.load(account) }
            result.onSuccess { notes = it; loaded = true }.onFailure { failed = true }
            busy = false
        }

        val commit: ((List<CajuzNote>) -> List<CajuzNote>) -> Unit = { edit ->
            if (!busy) {
                busy = true
                failed = false
                scope.launch {
                    val result = withContext(Dispatchers.IO) { store.update(account, edit) }
                    result.onSuccess { notes = it; editor = null }.onFailure { failed = true }
                    busy = false
                }
            }
        }
        editor?.let { note ->
            key(note.id) {
                var title by remember { mutableStateOf(note.title) }
                var body by remember { mutableStateOf(note.body) }
                val existing = notes.any { it.id == note.id }
                AlertDialog(
                    onDismissRequest = { if (!busy) editor = null },
                    title = { Text(stringResource(R.string.cajuz_notes_title)) },
                    shape = cajuzNoteShape,
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(title, { title = it.take(120) }, enabled = !busy,
                                label = { Text(stringResource(R.string.cajuz_notes_title)) }, singleLine = true)
                            CajuzNoteBodyField(body, { body = it }, 3800, !busy)
                            if (failed) Text(stringResource(R.string.cajuz_notes_problem), color = MaterialTheme.colorScheme.error)
                            if (existing) {
                                TextButton(enabled = !busy, onClick = {
                                    commit { list -> list.map { if (it.id == note.id) it.copy(pinned = !it.pinned) else it } }
                                }) { Text(stringResource(if (note.pinned) R.string.cajuz_notes_unpin else R.string.cajuz_notes_pin)) }
                                TextButton(enabled = !busy, onClick = { delete = note; editor = null }) {
                                    Text(stringResource(R.string.cajuz_notes_delete))
                                }
                                if (notesClient != null) TextButton(enabled = !busy && (note.title.isNotBlank() || note.body.isNotBlank()), onClick = {
                                    editor = null
                                    publish = note
                                }) { Text(stringResource(R.string.cajuz_school_notes_save_online)) }
                                if (client != null) TextButton(enabled = !busy, onClick = {
                                    editor = null
                                    conversion = note
                                }) { Text(stringResource(R.string.cajuz_notes_convert)) }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(enabled = !busy && (title.isNotBlank() || cleanNoteBody(body).isNotBlank()), onClick = {
                            commit { list -> listOf(note.copy(title = title.trim(), body = cleanNoteBody(body),
                                updated = System.currentTimeMillis())) + list.filterNot { it.id == note.id } }
                        }) { Text(stringResource(R.string.common_save)) }
                    },
                    dismissButton = { TextButton(enabled = !busy, onClick = { editor = null }) { Text(stringResource(R.string.common_cancel)) } },
                )
            }
        }
        publish?.let { note ->
            if (notesClient != null) CajuzNoteSaveDialog(
                initialBody = note.body, initialTitle = note.title, noteId = note.id,
                destinationHost = notesClient.destinationHost,
                save = { id, title, body -> notesClient.createTextNote(id, title, body).noteSaveFailure() },
                onClose = { publish = null },
                onSaved = { Toast.makeText(context, R.string.cajuz_school_notes_saved_online, Toast.LENGTH_SHORT).show() },
            )
        }
        delete?.let { note ->
            AlertDialog(
                onDismissRequest = { delete = null },
                title = { Text(stringResource(R.string.cajuz_notes_delete_confirm)) },
                confirmButton = {
                    TextButton(enabled = !busy, onClick = {
                        delete = null
                        commit { list -> list.filterNot { it.id == note.id } }
                    }) { Text(stringResource(R.string.cajuz_notes_delete)) }
                },
                dismissButton = { TextButton(onClick = { delete = null }) { Text(stringResource(R.string.common_cancel)) } },
            )
        }
        if (client != null) conversion?.let { note ->
            CajuzCfsTaskEditor(client, listOf(note.title, note.body).filter { it.isNotBlank() }.joinToString("\n"),
                onDismiss = { conversion = null }, onCreated = { conversion = null })
        }
        val byId = notes.associateBy { it.id }
        CajuzNotesWall(
            notes = notes.sortedByDescending { it.updated }.map {
                CajuzWallNote(it.id, it.title, it.body, DriveNoteStyle(pinned = it.pinned))
            },
            bottom = bottomPadding, ready = loaded, busy = busy,
            onNew = { list ->
                failed = false
                editor = CajuzNote(UUID.randomUUID().toString(), "", if (list) "- [ ] " else "", false, 0L)
            },
            onOpen = { failed = false; editor = byId[it.id] },
            onPin = { note ->
                commit { list -> list.map { if (it.id == note.id) it.copy(pinned = !it.pinned) else it } }
            },
            onToggle = { note, body ->
                if (body.length <= 3800) commit { list ->
                    list.map { if (it.id == note.id) it.copy(body = body, updated = System.currentTimeMillis()) else it }
                }
            },
        ) {
            if (busy && !loaded) item(span = { GridItemSpan(maxLineSpan) }) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (failed && editor == null) item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text(stringResource(R.string.cajuz_notes_problem))
                    TextButton(onClick = { failed = false; attempt++ }, enabled = !busy) { Text(stringResource(R.string.cajuz_cfs_retry)) }
                }
            }
        }
    }
}

private fun CfsResult<*>.noteSaveFailure(): CfsError? = when (this) {
    is CfsResult.Ok -> null
    is CfsResult.Error -> reason
}

@Composable
internal fun CajuzNoteFromMessageDialog(
    account: String, connection: CfsConnection?, message: String, onClose: () -> Unit,
) {
    key(account, connection, message) {
        val app = LocalContext.current.applicationContext
        val store = remember(app) { CajuzNotesStore(app) }
        val client = remember(connection) { connection?.let { CfsNotesClient(it) } }
        CajuzNoteSaveDialog(
            initialBody = message,
            initialTitle = message.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().take(65),
            localOnly = client == null,
            destinationHost = client?.destinationHost,
            onClose = onClose,
            onSaved = {
                Toast.makeText(app, if (client == null) R.string.cajuz_school_notes_saved_local
                    else R.string.cajuz_school_notes_saved_online, Toast.LENGTH_SHORT).show()
            },
            save = { id, title, body ->
                if (client != null) client.createTextNote(id, title, body).noteSaveFailure()
                else withContext(Dispatchers.IO) {
                    store.update(account) { old ->
                        listOf(CajuzNote(id, title, body, false, System.currentTimeMillis())) + old.filterNot { it.id == id }
                    }.exceptionOrNull()?.let { CfsError.REJECTED }
                }
            },
        )
    }
}

@Composable
internal fun CajuzNoteSaveDialog(
    initialBody: String,
    initialTitle: String,
    save: suspend (id: String, title: String, body: String) -> CfsError?,
    onClose: () -> Unit,
    onSaved: () -> Unit,
    noteId: String? = null,
    localOnly: Boolean = false,
    destinationHost: String? = null,
    displayInDialog: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val limit = if (localOnly) 3800 else 16000
    var title by remember { mutableStateOf(initialTitle.take(120)) }
    var body by remember { mutableStateOf(initialBody) }
    var saving by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<CfsError?>(null) }
    val id = remember(noteId) { noteId ?: UUID.randomUUID().toString() }
    val fields: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (localOnly) Text(stringResource(R.string.cajuz_school_notes_local_notice),
                style = MaterialTheme.typography.bodySmall)
            else if (destinationHost != null) Text(destinationHost, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(title, { title = it.take(120) }, enabled = !saving,
                label = { Text(stringResource(R.string.cajuz_notes_title)) }, singleLine = true)
            OutlinedTextField(body, { body = it }, enabled = !saving,
                label = { Text(stringResource(R.string.cajuz_notes_body)) }, minLines = 3, maxLines = 6,
                modifier = Modifier.testTag("cajuz-message-note-body"), isError = body.length > limit)
            if (body.length > limit) Text(stringResource(R.string.cajuz_school_notes_too_long, limit),
                color = MaterialTheme.colorScheme.error)
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            failure?.let { error ->
                Text(stringResource(when {
                    localOnly -> R.string.cajuz_notes_problem
                    error == CfsError.CONFLICT -> R.string.cajuz_school_notes_conflict
                    error == CfsError.UNAUTHORIZED || error == CfsError.FORBIDDEN ->
                        R.string.cajuz_school_notes_access
                    else -> R.string.cajuz_school_notes_write_failed
                }), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    val submit: @Composable () -> Unit = {
        TextButton(enabled = !saving && body.length <= limit && (title.isNotBlank() || body.isNotBlank()), onClick = {
            if (!saving) {
                val subject = title.trim()
                val content = body.trim()
                saving = true
                failure = null
                scope.launch {
                    val error = save(id, subject, content)
                    saving = false
                    if (error == null) {
                        onClose()
                        onSaved()
                    } else failure = error
                }
            }
        }) {
            Text(stringResource(if (localOnly) R.string.cajuz_school_notes_save_local else R.string.cajuz_school_notes_save_online))
        }
    }
    val heading: @Composable () -> Unit = { Text(stringResource(R.string.cajuz_notes_from_message)) }
    val cancel: @Composable () -> Unit = {
        TextButton(enabled = !saving, onClick = onClose) { Text(stringResource(R.string.common_cancel)) }
    }
    if (displayInDialog) {
        AlertDialog(onDismissRequest = { if (!saving) onClose() },
            title = heading, text = fields, confirmButton = submit, dismissButton = cancel)
    } else {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            heading()
            fields()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { cancel(); submit() }
        }
    }
}
