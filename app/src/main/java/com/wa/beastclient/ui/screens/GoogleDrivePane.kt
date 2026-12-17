package com.wa.beastclient.ui.screens

import com.wa.beastclient.ui.components.CajuzFab
import com.wa.beastclient.ui.components.cajuzFabInset

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class DriveEdit(val kind: String, val data: Map<String, Any>, val basis: List<DriveOp> = emptyList())
private fun DriveOp.field(key: String) = data?.get(key) as? String ?: ""
private fun drivePosition(op: DriveOp) = (op.data?.get("position") as? Number)?.toDouble() ?: 0.0

@Composable
internal fun GoogleDrivePane(
    accountScope: String,
    owner: GoogleOwner,
    notes: Boolean,
    bottomPadding: Dp,
    onConnect: () -> Unit,
    verified: VerifiedGoogleAccess?,
    isCurrent: suspend (GoogleOwner) -> Boolean,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val currentAccount by rememberUpdatedState(isCurrent)
    val journal = remember(accountScope, owner.subject) { EncryptedDriveJournal(context, accountScope, owner.subject) }
    val sync = remember(journal) { DriveSync(journal) }
    var records by remember(journal) { mutableStateOf<List<DriveRecord>?>(null) }
    var error by remember(journal) { mutableStateOf(false) }
    var busy by remember(journal) { mutableStateOf(false) }
    var board by remember(journal) { mutableStateOf<String?>(null) }
    var edit by remember(journal) { mutableStateOf<DriveEdit?>(null) }
    var deletion by remember(journal) { mutableStateOf<DriveEdit?>(null) }
    var conflict by remember(journal) { mutableStateOf<List<DriveOp>?>(null) }
    suspend fun guard() { check(currentAccount(owner)) }
    suspend fun update(access: VerifiedGoogleAccess?) {
        withContext(Dispatchers.IO) {
            guard()
            if (access != null) {
                check(access.owner.subject == owner.subject)
                sync.sync(GoogleDriveTransport(access.token), ::guard)
            }
        }
    }
    suspend fun reload() {
        records = withContext(Dispatchers.IO) {
            guard()
            journal.records().also { driveHeads(it.map(DriveRecord::op)) }
        }
    }
    suspend fun refresh(access: VerifiedGoogleAccess?) {
        busy = true
        error = false
        try { reload(); update(access); reload() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
        finally { busy = false }
    }
    LaunchedEffect(sync, verified) {
        refresh(verified)
        if (verified != null) while (true) {
            delay(30_000)
            if (!busy && !error && edit == null && deletion == null && conflict == null) refresh(verified)
        }
    }

    val heads = remember(records) { records?.let { driveHeads(it.map(DriveRecord::op)) }.orEmpty() }
    val active = heads.mapNotNull { versions -> versions.singleOrNull()?.takeUnless { it.deleted } }
    val boards = active.filter { it.kind == "board" }.sortedBy { it.field("title") }
    val selectedBoard = boards.firstOrNull { it.entityId == board } ?: boards.firstOrNull()
    val columns = active.filter { it.kind == "column" && it.field("boardId") == selectedBoard?.entityId }
        .sortedWith(compareBy(::drivePosition, DriveOp::entityId))
    val allCards = active.filter { it.kind == "card" && it.field("boardId") == selectedBoard?.entityId }
    val activeNotes = active.filter { it.kind == "note" }.sortedBy { it.field("title") }
    val disputes = heads.filter { it.size > 1 && if (notes) it.first().kind == "note" else it.first().kind != "note" }
    val pending = records?.any { it.pending } == true

    fun commit(draft: DriveEdit, data: Map<String, Any>?) {
        scope.launch {
            if (busy) return@launch
            busy = true
            error = false
            try {
                val op = draft.basis.firstOrNull()?.let { base ->
                    DriveOp.create(draft.kind, base.entityId, draft.basis.map(DriveOp::opId), data)
                } ?: DriveOp.create(draft.kind, data = data)
                withContext(Dispatchers.IO) { guard(); sync.enqueue(op) }
                edit = null
                deletion = null
                conflict = null
                reload()
                update(verified)
                reload()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    fun revise(op: DriveOp) { edit = DriveEdit(op.kind, op.data.orEmpty(), listOf(op)) }

    Box(Modifier.fillMaxSize()) {
        CajuzPullRefreshBox(busy, !busy, {
            if (verified == null || error) onConnect() else scope.launch { refresh(verified) }
        }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding + 76.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (busy) item("loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (error || pending || verified == null) item("state") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (error) R.string.carluz_drive_error else R.string.carluz_drive_pending),
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        if (verified == null || error) onConnect() else scope.launch { refresh(verified) }
                    }, enabled = !busy) {
                        Text(stringResource(if (verified == null || error) R.string.carluz_drive_connect else R.string.carluz_drive_sync))
                    }
                }
            }
            items(disputes, key = { "versions:${it.first().entityId}" }) { versions ->
                OutlinedCard(onClick = { conflict = versions }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.carluz_drive_conflict), Modifier.padding(12.dp))
                }
            }
            if (notes) {
                items(activeNotes, key = { it.entityId }) { note ->
                    OutlinedCard(onClick = { revise(note) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            if (note.field("title").isNotBlank()) Text(note.field("title"), style = MaterialTheme.typography.titleMedium)
                            Text(note.field("body"), maxLines = 6)
                        }
                    }
                }
            } else {
                item("boards") {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        boards.forEach { entry ->
                            FilterChip(selectedBoard?.entityId == entry.entityId, onClick = { board = entry.entityId },
                                label = { Text(entry.field("title")) })
                        }
                    }
                    if (selectedBoard != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { revise(selectedBoard) }, enabled = !busy) { Text(stringResource(R.string.carluz_drive_edit_board)) }
                        TextButton(onClick = {
                            edit = DriveEdit("column", mapOf("boardId" to selectedBoard.entityId, "title" to "",
                                "position" to ((columns.maxOfOrNull(::drivePosition) ?: 0.0) + 1024)))
                        }, enabled = !busy) { Text(stringResource(R.string.carluz_drive_new_column)) }
                    }
                }
                items(columns, key = { it.entityId }) { column ->
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            TextButton(onClick = { revise(column) }, enabled = !busy) {
                                Text(column.field("title"), style = MaterialTheme.typography.titleMedium)
                            }
                            val cards = allCards.filter { it.field("columnId") == column.entityId }
                                .sortedWith(compareBy(::drivePosition, DriveOp::entityId))
                            cards.forEach { card ->
                                Card(onClick = { revise(card) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    Text(card.field("title").ifBlank { card.field("body") }, Modifier.padding(10.dp), maxLines = 3)
                                }
                            }
                            TextButton(onClick = {
                                edit = DriveEdit("card", mapOf("boardId" to column.field("boardId"),
                                    "columnId" to column.entityId, "title" to "", "body" to "",
                                    "position" to ((cards.maxOfOrNull(::drivePosition) ?: 0.0) + 1024)))
                            }, enabled = !busy) { Text(stringResource(R.string.carluz_drive_new_card)) }
                        }
                    }
                }
            }
        }
        }
        CajuzFab(onClick = {
            val kind = if (notes) "note" else "board"
            edit = DriveEdit(kind, if (notes) mapOf("title" to "", "body" to "") else mapOf("title" to ""))
        }, modifier = Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottomPadding)) {
            Icon(Icons.Rounded.Add, stringResource(if (notes) R.string.carluz_drive_new_note else R.string.carluz_drive_new_board))
        }
    }
    edit?.let { draft ->
        key(draft) {
            var title by remember { mutableStateOf(draft.data["title"] as? String ?: "") }
            var body by remember { mutableStateOf(draft.data["body"] as? String ?: "") }
            var column by remember { mutableStateOf(draft.data["columnId"] as? String ?: "") }
            val canDelete = draft.basis.size == 1 || draft.basis.any { it.deleted }
            AlertDialog(onDismissRequest = { if (!busy) edit = null },
                title = { Text(stringResource(if (draft.basis.isEmpty()) R.string.carluz_drive_new else R.string.carluz_drive_edit)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(title, { title = it.take(300) }, label = { Text(stringResource(R.string.carluz_drive_title)) }, singleLine = true)
                        if (draft.data.containsKey("body")) {
                            OutlinedTextField(body, { body = it.take(100_000) }, label = { Text(stringResource(R.string.carluz_drive_body)) }, minLines = 3)
                        }
                        if (draft.kind == "card" && columns.isNotEmpty()) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                columns.forEach { item ->
                                    FilterChip(column == item.entityId, onClick = { column = item.entityId }, label = { Text(item.field("title")) })
                                }
                            }
                        }
                        if (draft.basis.isNotEmpty() && canDelete) TextButton(onClick = { deletion = draft; edit = null }, enabled = !busy) {
                            Text(stringResource(R.string.carluz_drive_delete))
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val data = draft.data.toMutableMap()
                        data["title"] = title
                        if ("body" in data) data["body"] = body
                        if (draft.kind == "card" && column != draft.data["columnId"]) {
                            data["columnId"] = column
                            data["position"] = (allCards.filter { it.field("columnId") == column }.maxOfOrNull(::drivePosition) ?: 0.0) + 1024
                        }
                        commit(draft, data)
                    }, enabled = !busy && (title.isNotBlank() || body.isNotBlank())) { Text(stringResource(R.string.carluz_drive_save)) }
                },
                dismissButton = { TextButton(onClick = { edit = null }, enabled = !busy) { Text(stringResource(R.string.common_cancel)) } })
        }
    }
    deletion?.let { draft ->
        AlertDialog(onDismissRequest = { if (!busy) deletion = null },
            title = { Text(stringResource(R.string.carluz_drive_delete_question)) },
            confirmButton = { TextButton(onClick = { commit(draft, null) }, enabled = !busy) { Text(stringResource(R.string.carluz_drive_delete)) } },
            dismissButton = { TextButton(onClick = { deletion = null }, enabled = !busy) { Text(stringResource(R.string.common_cancel)) } })
    }
    conflict?.let { versions ->
        AlertDialog(onDismissRequest = { conflict = null },
            title = { Text(stringResource(R.string.carluz_drive_conflict)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    versions.forEach { selected ->
                        TextButton(onClick = {
                            conflict = null
                            val draft = DriveEdit(selected.kind, selected.data.orEmpty(), versions)
                            if (selected.deleted) deletion = draft else edit = draft
                        }) { Text(if (selected.deleted) stringResource(R.string.carluz_drive_delete)
                        else listOf(selected.field("title"), selected.field("body")).filter(String::isNotBlank).joinToString("\n")) }
                    }
                }
            }, confirmButton = { TextButton(onClick = { conflict = null }) { Text(stringResource(R.string.common_cancel)) } })
    }
}
