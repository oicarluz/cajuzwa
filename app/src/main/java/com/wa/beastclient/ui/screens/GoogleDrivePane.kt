package com.wa.beastclient.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PushPin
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
import com.wa.beastclient.domain.notes.CajuzNotesStore
import com.wa.beastclient.domain.notes.CajuzNote
import com.wa.beastclient.domain.notes.eligibleLegacyNotes
import com.wa.beastclient.domain.notes.legacyNotesNotInDrive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class DriveEdit(
    val kind: String,
    val data: Map<String, Any>,
    val basis: List<DriveOp> = emptyList(),
    val noteStyle: DriveNoteStyle = DriveNoteStyle(),
    val local: CajuzNote? = null,
)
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
    online: Boolean = true,
    onRenewAuthorization: () -> Unit = {},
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
    var syncNotice by remember(journal){mutableIntStateOf(0)}
    var board by remember(journal) { mutableStateOf<String?>(null) }
    var query by remember(journal) { mutableStateOf("") }
    var edit by remember(journal) { mutableStateOf<DriveEdit?>(null) }
    var deletion by remember(journal) { mutableStateOf<DriveEdit?>(null) }
    var legacyNotes by remember(journal) { mutableStateOf(emptyList<CajuzNote>()) }
    val localStore = remember(context) { CajuzNotesStore(context) }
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
        if (notes) legacyNotes = withContext(Dispatchers.IO) {
            guard()
            localStore.load(accountScope).getOrThrow().filter { it.driveOwner == null || it.driveOwner == owner.subject }
        }
    }
    suspend fun importAfterPull() = withContext(Dispatchers.IO) {
        guard()
        // Never recreate an entity with a remote history (including tombstones or conflicts).
        val local = localStore.load(accountScope).getOrThrow()
        val ids = journal.records().map { it.op.entityId }.toSet()
        val candidates = eligibleLegacyNotes(local, owner.subject)
        val claim = candidates.filter { it.driveOwner == null }.map { it.id }.toSet()
        if (claim.isNotEmpty()) localStore.update(accountScope) { rows ->
            rows.map { if (it.id in claim && it.driveOwner == null) it.copy(driveOwner = owner.subject) else it }
        }.getOrThrow()
        var queued = false
        for (note in legacyNotesNotInDrive(candidates, ids)) {
            guard()
            sync.enqueue(DriveOp.create("note", entityId = note.id,
                data = mapOf("title" to note.title, "body" to note.body), noteStyle = DriveNoteStyle(tone = note.tone, pinned = note.pinned)))
            queued = true
        }
        queued
    }
    suspend fun refresh(access: VerifiedGoogleAccess?) {
        busy = true
        error = false
        try {
            reload()
            update(access)
            if (notes && access != null && importAfterPull()) {
                reload()
                update(access)
            }
            reload()
        }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            error = true
            if (e is DriveHttpException && e.status == 401) onRenewAuthorization()
        }
        finally { busy = false }
    }
    LaunchedEffect(sync, verified, online) {
        // Keep offline journal usable; reconnect and token renewal each request an immediate sync.
        if (!busy) refresh(verified.takeIf { online })
        if (online && verified != null) {
            var retry = 2_000L
            while (true) {
                delay(if (error) retry else 30_000L)
                if (!busy && edit == null && deletion == null && conflict == null) {
                    refresh(verified)
                    retry = if (error) (retry * 2).coerceAtMost(60_000L) else 2_000L
                }
            }
        }
    }

    val heads = remember(records) { records?.let { driveHeads(it.map(DriveRecord::op)) }.orEmpty() }
    val active = heads.mapNotNull { versions -> versions.singleOrNull()?.takeUnless { it.deleted } }
    val boards = active.filter { it.kind == "board" }.sortedBy { it.field("title") }
    val selectedBoard = boards.firstOrNull { it.entityId == board } ?: boards.firstOrNull()
    val columns = active.filter { it.kind == "column" && it.field("boardId") == selectedBoard?.entityId }
        .sortedWith(compareBy(::drivePosition, DriveOp::entityId))
    val allCards = active.filter { it.kind == "card" && it.field("boardId") == selectedBoard?.entityId }
    val defaultColumns = listOf(
        stringResource(R.string.carluz_kanban_todo),
        stringResource(R.string.carluz_kanban_doing),
        stringResource(R.string.carluz_kanban_done),
    )
    val activeNotes = active.filter { it.kind == "note" }.sortedBy { it.field("title") }
    val disputes = heads.filter { it.size > 1 && if (notes) it.first().kind == "note" else it.first().kind != "note" }
    val visibleLegacy = remember(legacyNotes, records) {
        val known = records.orEmpty().map { it.op.entityId }.toSet()
        legacyNotesNotInDrive(legacyNotes, known).associateBy { it.id }
    }
    val pending = records?.any { it.pending } == true
    val pendingNotes = remember(records) {
        records.orEmpty().filter { it.pending && it.op.kind == "note" }.map { it.op.entityId }.toSet()
    }

    fun canRemove(draft: DriveEdit): Boolean {
        val id = draft.basis.firstOrNull()?.entityId ?: return draft.local != null
        return when (draft.kind) {
            "board" -> heads.flatten().none { !it.deleted && it.field("boardId") == id }
            "column" -> heads.flatten().none { !it.deleted && it.field("columnId") == id }
            else -> true
        }
    }
    fun commit(draft: DriveEdit, data: Map<String, Any>?, noteStyle: DriveNoteStyle? = null) {
        scope.launch {
            if (busy) return@launch
            busy = true
            error = false
            try {
                val local = draft.local
                if (local != null) {
                    withContext(Dispatchers.IO) {
                        guard()
                        localStore.update(accountScope) { rows ->
                            rows.mapNotNull { existing ->
                                if (existing.id != local.id) existing
                                else if (data == null) null
                                else existing.copy(title = data.getValue("title") as String,
                                    body = data.getValue("body") as String, pinned = noteStyle?.pinned ?: existing.pinned,
                                    updated = System.currentTimeMillis(), tone = noteStyle?.tone ?: existing.tone)
                            }
                        }.getOrThrow()
                    }
                    edit = null
                    deletion = null
                    refresh(verified.takeIf { online })
                    return@launch
                }
                val op = draft.basis.firstOrNull()?.let { base ->
                    DriveOp.create(draft.kind, base.entityId, draft.basis.map(DriveOp::opId), data, noteStyle)
                } ?: DriveOp.create(draft.kind, data = data, noteStyle = noteStyle)
                withContext(Dispatchers.IO) {
                    guard()
                    // Keep the journal wire contract: boards, columns and cards are independent operations.
                    sync.enqueue(op)
                    if (draft.kind == "board" && draft.basis.isEmpty() && data != null) {
                        defaultColumns.forEachIndexed { index, label ->
                            guard()
                            sync.enqueue(DriveOp.create("column", data = mapOf(
                                "title" to label, "boardId" to op.entityId, "position" to (index + 1) * 1024.0)))
                        }
                    }
                    guard()
                }
                if (draft.kind == "board" && data != null) board = op.entityId
                edit = null
                deletion = null
                conflict = null
                reload()
                update(verified.takeIf { online })
                reload()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    fun draftFor(op: DriveOp) = DriveEdit(op.kind, op.data.orEmpty(), listOf(op), op.noteStyle ?: DriveNoteStyle())
    fun noteDraft(id: String): DriveEdit = visibleLegacy[id]?.let {
        DriveEdit("note", mapOf("title" to it.title, "body" to it.body),
            noteStyle = DriveNoteStyle(tone = it.tone, pinned = it.pinned), local = it)
    } ?: draftFor(activeNotes.first { it.entityId == id })
    fun revise(op: DriveOp) { edit = draftFor(op) }
    val refreshFromScreen = {
        if (verified == null || error) onConnect() else if(!busy&&online) scope.launch {
            refresh(verified)
            if (online&&!error&&runCatching{records?.let{rows->rows.none{it.pending}&&driveHeads(rows.map(DriveRecord::op)).none{it.size>1}}==true}.getOrDefault(false))syncNotice++
        }
        Unit
    }

    Box(Modifier.fillMaxSize()) {
        CajuzPullRefreshBox(busy, !busy, refreshFromScreen, Modifier.fillMaxSize()) {
            if (notes) {
                CajuzNotesWall(
                    notes = activeNotes.map { op ->
                        val status = when {
                            !online -> NoteDriveStatus.OFFLINE
                            verified == null || (error && op.entityId in pendingNotes) -> NoteDriveStatus.STALLED
                            op.entityId in pendingNotes -> NoteDriveStatus.PENDING
                            else -> NoteDriveStatus.CONFIRMED
                        }
                        CajuzWallNote(op.entityId, op.field("title"), op.field("body"), op.noteStyle ?: DriveNoteStyle(), status)
                    } + visibleLegacy.values.map { note ->
                        CajuzWallNote(note.id, note.title, note.body, DriveNoteStyle(tone = note.tone, pinned = note.pinned),
                            if (online) NoteDriveStatus.PENDING else NoteDriveStatus.OFFLINE)
                    },
                    bottom = bottomPadding, ready = records != null, busy = busy,
                    onNew = { checklist -> edit = DriveEdit("note", mapOf("title" to "", "body" to if (checklist) "- [ ] " else "")) },
                    onOpen = { edit = noteDraft(it.id) },
                    onPin = {
                        val draft = noteDraft(it.id)
                        commit(draft, draft.data, it.style.copy(pinned = !it.style.pinned))
                    },
                    onToggle = { item, body ->
                        val draft = noteDraft(item.id)
                        commit(draft, draft.data + ("body" to body), item.style)
                    },
                ) {
                    item("note-backup", span = StaggeredGridItemSpan.FullLine) {
                        NotesVisibleBackupButton(
                            enabled = online && records != null && !busy && edit == null && deletion == null && conflict == null,
                            owner = owner,
                            ownerGuard = { currentAccount(owner) },
                            snapshot = {
                                val cloud = heads.flatten().filter { it.kind == "note" && !it.deleted }.map {
                                    BackupNote(it.entityId, it.opId, it.field("title"), it.field("body"))
                                }
                                val local = visibleLegacy.values.map { BackupNote(it.id, "local", it.title, it.body) }
                                cloud + local
                            },
                        )
                    }
                if (!online || busy || pending) item("note-loading", span = StaggeredGridItemSpan.FullLine) {
                        CajuzSyncInline(if(!online)CajuzSyncTone.OFFLINE else if(busy)CajuzSyncTone.WORKING else CajuzSyncTone.PENDING)
                    }
                    if (error || (online && verified == null)) item("note-state", span = StaggeredGridItemSpan.FullLine) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(if (error) R.string.carluz_drive_error else R.string.carluz_drive_pending),
                                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = refreshFromScreen, enabled = !busy) {
                                Text(stringResource(if (verified == null || error) R.string.carluz_drive_connect else R.string.carluz_drive_sync))
                            }
                        }
                    }
                    disputes.forEach { versions ->
                        item("versions:" + versions.first().entityId, span = StaggeredGridItemSpan.FullLine) {
                            OutlinedCard(onClick = { conflict = versions }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.carluz_drive_conflict), Modifier.padding(12.dp))
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(top = 6.dp, bottom = bottomPadding + 8.dp)
                    .testTag("kanban-board"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!online || busy || pending) CajuzSyncInline(if(!online)CajuzSyncTone.OFFLINE else if(busy)CajuzSyncTone.WORKING else CajuzSyncTone.PENDING,Modifier.padding(horizontal=16.dp))
                    if (error || (online && verified == null)) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(if (error) R.string.carluz_drive_error else R.string.carluz_drive_pending),
                            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = {
                            refreshFromScreen()
                        }, enabled = !busy) { Text(stringResource(if (verified == null || error) R.string.carluz_drive_connect else R.string.carluz_drive_sync)) }
                    }
                    if (disputes.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                        disputes.forEach { versions ->
                            TextButton(onClick = { conflict = versions }, enabled = !busy) {
                                Text(stringResource(R.string.carluz_drive_conflict) + " · " + versions.first().field("title"))
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            boards.forEach { entry ->
                                FilterChip(selectedBoard?.entityId == entry.entityId, onClick = { board = entry.entityId; query = "" },
                                    label = { Text(entry.field("title"), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                            }
                        }
                        IconButton(onClick = { edit = DriveEdit("board", mapOf("title" to "")) }, enabled = !busy && records != null) {
                            Icon(Icons.Rounded.Add, stringResource(R.string.carluz_drive_new_board))
                        }
                    }
                    if (selectedBoard == null) {
                        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.carluz_kanban_empty), style = MaterialTheme.typography.titleMedium)
                            Button(onClick = { edit = DriveEdit("board", mapOf("title" to "")) }, enabled = !busy && records != null) {
                                Text(stringResource(R.string.carluz_drive_new_board))
                            }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(selectedBoard.field("title"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { revise(selectedBoard) }, enabled = !busy) {
                                Icon(Icons.Rounded.MoreVert, stringResource(R.string.carluz_drive_edit_board))
                            }
                            TextButton(onClick = {
                                edit = DriveEdit("column", mapOf("boardId" to selectedBoard.entityId, "title" to "",
                                    "position" to ((columns.maxOfOrNull(::drivePosition) ?: 0.0) + 1024)))
                            }, enabled = !busy) { Text(stringResource(R.string.carluz_drive_new_column)) }
                        }
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            singleLine = true, label = { Text(stringResource(R.string.carluz_kanban_search)) },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) }, shape = RoundedCornerShape(20.dp))
                        LazyRow(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(columns, key = { it.entityId }) { column ->
                                val index = columns.indexOf(column)
                                val cards = allCards.filter { it.field("columnId") == column.entityId }
                                    .sortedWith(compareBy(::drivePosition, DriveOp::entityId))
                                val visibleCards = cards.filter { query.isBlank() || it.field("title").contains(query.trim(), true) || it.field("body").contains(query.trim(), true) }
                                Surface(Modifier.width(290.dp).fillMaxHeight(), shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(column.field("title"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                            Text(cards.size.toString(), style = MaterialTheme.typography.labelLarge)
                                            IconButton(onClick = { revise(column) }, enabled = !busy) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.carluz_drive_edit)) }
                                        }
                                        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            items(visibleCards, key = { it.entityId }) { card ->
                                                Card(onClick = { revise(card) }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                                        Text(card.field("title").ifBlank { card.field("body") }, style = MaterialTheme.typography.titleSmall,
                                                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                                                        if (card.field("body").isNotBlank() && card.field("title").isNotBlank())
                                                            Text(card.field("body"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 3, overflow = TextOverflow.Ellipsis)
                                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                                            fun moveTo(target: DriveOp) {
                                                                val position = (allCards.filter { it.field("columnId") == target.entityId }.maxOfOrNull(::drivePosition) ?: 0.0) + 1024
                                                                val draft = draftFor(card)
                                                                commit(draft, draft.data + mapOf("columnId" to target.entityId, "position" to position))
                                                            }
                                                            IconButton(onClick = { columns.getOrNull(index - 1)?.let(::moveTo) }, enabled = !busy && index > 0) {
                                                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.carluz_kanban_move_previous))
                                                            }
                                                            IconButton(onClick = { columns.getOrNull(index + 1)?.let(::moveTo) }, enabled = !busy && index < columns.lastIndex) {
                                                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.carluz_kanban_move_next))
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            if (visibleCards.isEmpty()) item {
                                                Text(stringResource(if (query.isBlank()) R.string.carluz_kanban_no_cards else R.string.carluz_kanban_no_match),
                                                    Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                        FilledTonalButton(onClick = {
                                            edit = DriveEdit("card", mapOf("boardId" to column.field("boardId"),
                                                "columnId" to column.entityId, "title" to "", "body" to "",
                                                "position" to ((cards.maxOfOrNull(::drivePosition) ?: 0.0) + 1024)))
                                        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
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
        CajuzSyncNotice(syncNotice,Modifier.align(Alignment.TopCenter).padding(top=4.dp))

    }
    edit?.let { draft ->
        key(draft) {
            var title by remember { mutableStateOf(draft.data["title"] as? String ?: "") }
            var body by remember { mutableStateOf(draft.data["body"] as? String ?: "") }
            var style by remember { mutableStateOf(draft.noteStyle) }
            val isNote = draft.kind == "note"
            var column by remember { mutableStateOf(draft.data["columnId"] as? String ?: "") }
            val canDelete = (draft.local != null || draft.basis.size == 1 || draft.basis.any { it.deleted }) && canRemove(draft)
            val noteEditor = draft.kind == "note"
            if (noteEditor) CajuzCompactNoteEditor(
                title, body, style, 300, 100_000, busy,
                onTitle = { title = it }, onBody = { body = it }, onStyle = { style = it },
                onBack = {
                    if (!busy) {
                        val clean = cleanNoteBody(body)
                        val changed = title != draft.data["title"] ||
                            clean != cleanNoteBody(draft.data["body"] as? String ?: "") || style != draft.noteStyle
                        if ((title.isNotBlank() || clean.isNotBlank()) && (changed || draft.basis.size > 1)) {
                            commit(draft, mapOf("title" to title, "body" to clean), style)
                        } else edit = null
                    }
                },
                onDelete = if (canDelete) ({ deletion = draft; edit = null }) else null,
                error = error,
            ) else CajuzDriveEditor(noteEditor, onDismissRequest = { if (!busy) edit = null },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(if (isNote && draft.basis.isEmpty()) R.string.carluz_drive_new_note
                            else if (draft.basis.isEmpty()) R.string.carluz_drive_new else R.string.carluz_drive_edit),
                            Modifier.weight(1f))
                        if (isNote) IconToggleButton(style.pinned, { style = style.copy(pinned = it) }, enabled = !busy) {
                            Icon(Icons.Rounded.PushPin, stringResource(if (style.pinned) R.string.cajuz_notes_unpin else R.string.cajuz_notes_pin))
                        }
                    }
                },
                shape = if (isNote) cajuzNoteShape else AlertDialogDefaults.shape,
                containerColor = if (isNote) noteToneColor(style.tone) else AlertDialogDefaults.containerColor,
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(title, { title = it.take(300) }, Modifier.fillMaxWidth(), enabled = !busy, label = { Text(stringResource(R.string.carluz_drive_title)) }, singleLine = true)
                        if (draft.data.containsKey("body")) {
                            if (isNote) CajuzNoteBodyField(body, { body = it }, 100_000, !busy)
                            else OutlinedTextField(body, { body = it.take(100_000) }, Modifier.fillMaxWidth(),
                                enabled = !busy, label = { Text(stringResource(R.string.carluz_drive_body)) }, minLines = 3, maxLines = 9)
                        }
                        if (isNote) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                DriveNoteStyle.tones.forEach { tone ->
                                    FilterChip(style.tone == tone, { style = style.copy(tone = tone) },
                                        label = { Text(stringResource(noteToneLabel(tone))) }, enabled = !busy)
                                }
                            }
                        }
                        if (draft.kind == "card" && columns.isNotEmpty()) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                columns.forEach { item ->
                                    FilterChip(column == item.entityId, onClick = { column = item.entityId }, label = { Text(item.field("title")) })
                                }
                            }
                        }
                        if (canDelete) TextButton(onClick = { deletion = draft; edit = null }, enabled = !busy) {
                            Text(stringResource(R.string.carluz_drive_delete))
                        } else if (draft.basis.isNotEmpty() && draft.kind in setOf("board", "column") && !canRemove(draft)) {
                            Text(stringResource(R.string.carluz_kanban_remove_children), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val data = draft.data.toMutableMap()
                        data["title"] = title
                        if ("body" in data) data["body"] = if (isNote) cleanNoteBody(body) else body
                        if (draft.kind == "card" && column != draft.data["columnId"]) {
                            data["columnId"] = column
                            data["position"] = (allCards.filter { it.field("columnId") == column }.maxOfOrNull(::drivePosition) ?: 0.0) + 1024
                        }
                        commit(draft, data, style.takeIf { isNote })
                    }, enabled = !busy && (title.isNotBlank() || (if (isNote) cleanNoteBody(body) else body).isNotBlank())) { Text(stringResource(R.string.carluz_drive_save)) }
                },
                dismissButton = { TextButton(onClick = { edit = null }, enabled = !busy) { Text(stringResource(R.string.common_cancel)) } })
        }
    }
    deletion?.let { draft ->
        AlertDialog(onDismissRequest = { if (!busy) deletion = null },
            title = { Text(stringResource(R.string.carluz_drive_delete_question)) },
            confirmButton = { TextButton(onClick = { commit(draft, null) }, enabled = !busy && canRemove(draft)) { Text(stringResource(R.string.carluz_drive_delete)) } },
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
                            val draft = DriveEdit(selected.kind, selected.data.orEmpty(), versions, selected.noteStyle ?: DriveNoteStyle())
                            if (selected.deleted) deletion = draft else edit = draft
                        }) {
                            if (selected.deleted) Text(stringResource(R.string.carluz_drive_delete))
                            else Column {
                                if (selected.field("title").isNotBlank()) Text(selected.field("title"))
                                if (selected.kind == "note") CajuzNotePreview(selected.field("body"))
                                else Text(selected.field("body"))
                            }
                        }
                    }
                }
            }, confirmButton = { TextButton(onClick = { conflict = null }) { Text(stringResource(R.string.common_cancel)) } })
    }
}


@Composable
private fun CajuzDriveEditor(
    note: Boolean, onDismissRequest: () -> Unit, title: @Composable () -> Unit,
    text: @Composable () -> Unit, confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
    shape: androidx.compose.ui.graphics.Shape, containerColor: androidx.compose.ui.graphics.Color,
) {
    if (note) CajuzFullNoteEditor(onDismissRequest, title, text, confirmButton, dismissButton, containerColor)
    else AlertDialog(onDismissRequest = onDismissRequest, title = title, text = text,
        confirmButton = confirmButton, dismissButton = dismissButton, shape = shape, containerColor = containerColor)
}
