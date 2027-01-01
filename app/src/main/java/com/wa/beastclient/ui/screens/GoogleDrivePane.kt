package com.wa.beastclient.ui.screens

import com.wa.beastclient.ui.components.CajuzFab
import com.wa.beastclient.ui.components.cajuzFabInset
import com.wa.beastclient.ui.components.CajuzPinnedChrome
import com.wa.beastclient.ui.components.LocalCajuzScrollTop
import com.wa.beastclient.ui.components.cajuzFormScrollPadding
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
    val workspaceId: String? = null,
    val stageId: String? = null,
    val kanbanToken: Set<String>? = null,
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
    workspaces: CajuzWorkspaceFilterState? = null,
    manageWorkspaces: Boolean = false,
    onManageWorkspaces: () -> Unit = onConnect,
    searchTarget:GlobalSearchTarget?=null,onSearchTargetConsumed:()->Unit={},openStagesInitially:Boolean=false,
) {
    val context = LocalContext.current.applicationContext
    DisposableEffect(accountScope, owner.subject, notes) {
        val release = PersonalDriveForeground.presence.enter(accountScope, owner.subject, if (notes) PersonalDriveLane.NOTES else PersonalDriveLane.KANBAN)
        onDispose { release() }
    }
    val scope = rememberCoroutineScope()
    val currentAccount by rememberUpdatedState(isCurrent)
    val journal = remember(accountScope, owner.subject) { EncryptedDriveJournal(context, accountScope, owner.subject) }
    val sync = remember(journal) { DriveSync(journal) }
    var records by remember(journal) { mutableStateOf<List<DriveRecord>?>(null) }
    var error by remember(journal) { mutableStateOf(false) }
    var busy by remember(journal) { mutableStateOf(false) }
    // Loading the local encrypted snapshot must not depend on the OAuth/network effect.
    var noteReadAttempt by remember(journal) { mutableIntStateOf(0) }
    var noteReadFailed by remember(journal) { mutableStateOf(false) }
    var noteReading by remember(journal) { mutableStateOf(true) }
    var noteSyncing by remember(journal) { mutableStateOf(false) }
    var noteRefreshRequest by remember(journal) { mutableIntStateOf(0) }
    var noteManualRequest by remember(journal) { mutableIntStateOf(-1) }
    var syncNotice by remember(journal){mutableIntStateOf(0)}
    val localFilters=remember(journal){CajuzWorkspaceFilterState()}
    val filters=workspaces?:localFilters
    var edit by remember(journal) { mutableStateOf<DriveEdit?>(null) }
    var deletion by remember(journal) { mutableStateOf<DriveEdit?>(null) }
    var legacyNotes by remember(journal) { mutableStateOf(emptyList<CajuzNote>()) }
    val localStore = remember(context) { CajuzNotesStore(context) }
    var conflict by remember(journal) { mutableStateOf<List<DriveOp>?>(null) }
    val defaultColumns = listOf(
        stringResource(R.string.carluz_kanban_todo),
        stringResource(R.string.carluz_kanban_doing),
        stringResource(R.string.carluz_kanban_done),
    )
    suspend fun guard() { check(currentAccount(owner)) }
    suspend fun update(access: VerifiedGoogleAccess?) {
        withContext(Dispatchers.IO) {
            guard()
            if (access != null) {
                check(access.owner.subject == owner.subject)
                val remote = GoogleDriveTransport(access.token)
                if (notes) sync.syncNotesAndImportLegacy(remote, localStore, accountScope, owner.subject,
                    checkAccount = ::guard)
                else sync.syncSharedKanban(remote, defaultColumns, ::guard)
            }
        }
    }
    suspend fun reload() {
        val snapshot = withContext(Dispatchers.IO) {
            guard()
            val rows = journal.records().also { driveHeads(it.map(DriveRecord::op)) }
            val local = if (notes) localStore.load(accountScope).getOrThrow()
                .filter { it.driveOwner == null || it.driveOwner == owner.subject } else emptyList()
            guard()
            rows to local
        }
        // Publish both together; never show a transient empty wall between reads.
        records = snapshot.first
        if (notes) legacyNotes = snapshot.second
    }
    suspend fun refresh(access: VerifiedGoogleAccess?) {
        busy = true
        error = false
        try {
            reload()
            update(access)
            reload()
        }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            error = true
            if (e is DriveHttpException && e.status == 401) onRenewAuthorization()
        }
        finally { busy = false }
    }
    if (notes) {
        LaunchedEffect(journal, noteReadAttempt) {
            noteReading = true
            noteReadFailed = false
            try { reload() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { noteReadFailed = true }
            finally { noteReading = false }
        }
        val blockedByEditor = busy || edit != null || deletion != null || conflict != null
        val readyForSync = records != null && !noteReading && !noteReadFailed
        LaunchedEffect(sync, verified, online, readyForSync, blockedByEditor, noteRefreshRequest) {
            if (!readyForSync || blockedByEditor || !online || verified == null) {
                if (noteManualRequest == noteRefreshRequest) noteManualRequest = -1
                return@LaunchedEffect
            }
            val runningRequest = noteRefreshRequest
            var retry = 2_000L
            // A token refresh or connectivity change cancels only the remote worker,
            // not the independent local snapshot. Do not hide/disable cached notes.
            while (true) {
                noteSyncing = true
                error = false
                try {
                    update(verified)
                    reload()
                    if (noteManualRequest == runningRequest && records.orEmpty().none { it.pending } &&
                        driveHeads(records.orEmpty().map(DriveRecord::op)).none { it.size > 1 }) syncNotice++
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    error = true
                    if (e is DriveHttpException && e.status == 401) onRenewAuthorization()
                } finally {
                    noteSyncing = false
                    if (noteManualRequest == runningRequest) noteManualRequest = -1
                }
                if (!error) retry = 2_000L
                delay(if (error) retry else 30_000L)
                if (error) retry = (retry * 2).coerceAtMost(60_000L)
            }
        }
    } else {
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
    }

    val heads = remember(records) { records?.let { driveHeads(it.map(DriveRecord::op)) }.orEmpty() }
    val active = heads.mapNotNull { versions -> versions.singleOrNull()?.takeUnless { it.deleted } }
    val boards = active.filter { it.kind == "board" }.sortedBy { it.field("title") }
    LaunchedEffect(owner.subject,boards,records!=null) {
        if(currentAccount(owner)) {
            filters.bind(owner.subject)
            if(records!=null)filters.publish(owner.subject,boards)
        }
    }
    val selectedBoard=boards.firstOrNull{it.entityId==filters.selectedId}
    val boardIds=boards.map{it.entityId}.toSet()
    val columns=active.filter{it.kind=="column"&&it.field("boardId") in boardIds}.sortedWith(compareBy(::drivePosition,DriveOp::entityId))
    val allCards=active.filter{it.kind=="card"&&it.field("boardId") in boardIds}
    val operations=remember(records){records.orEmpty().map(DriveRecord::op)}
    val workspaceIndex=remember(operations){NoteWorkspaceIndex(operations)}
    val stageSnapshot=remember(operations,notes){if(notes)null else sharedKanbanSnapshot(operations)}
    val stageCatalog=stageSnapshot?.catalog
    val retiredColumns=stageCatalog?.retired?.keys.orEmpty()
    val usableColumns=columns.filter{it.entityId !in retiredColumns}
    val stageToken=remember(operations,notes){if(notes)emptySet() else sharedKanbanToken(operations)}
    val structureReady=records!=null && online && verified!=null && !error && stageSnapshot?.blocked==false &&
        (boards.isEmpty() || stageCatalog!=null)
    val noteWorkspaceIds=remember(active,workspaceIndex){active.filter{it.kind=="note"}.associate{it.entityId to workspaceIndex.resolve(it).workspaceId}}
    val boardTitles=boards.associate{it.entityId to it.field("title")}
    val activeNotes = active.filter { it.kind == "note" }.sortedBy { it.field("title") }
    val disputes = heads.filter { it.size > 1 && if (manageWorkspaces) it.first().kind in setOf("board", "column") else if (notes) it.first().kind == "note" else it.first().kind in setOf("board", "column", "card") }
    val visibleLegacy = remember(legacyNotes, records) {
        val known = records.orEmpty().map { it.op.entityId }.toSet()
        legacyNotesNotInDrive(legacyNotes, known).associateBy { it.id }
    }
    val pending = records?.any { it.pending } == true
    val pendingNotes = remember(records) {
        records.orEmpty().filter { it.pending && it.op.kind == "note" }.map { it.op.entityId }.toSet()
    }

    fun canRemove(draft: DriveEdit): Boolean {
        if(draft.kind=="shared-stage") {
            val stage=stageCatalog?.stages?.firstOrNull{it.id==draft.stageId} ?: return false
            return structureReady && heads.flatten().none{!it.deleted && it.kind=="card" && it.field("columnId") in stage.members.values}
        }
        val id = draft.basis.firstOrNull()?.entityId ?: return draft.local != null
        return when (draft.kind) {
            // The anchor's lineage retains the catalog even with no live stages.
            "board" -> !boardCarriesSharedKanbanCatalog(operations,id) && heads.flatten().none { !it.deleted && it.field("boardId") == id } && !workspaceIndex.referencesWorkspace(id,heads.flatten())
            "column" -> heads.flatten().none { !it.deleted && it.field("columnId") == id }
            else -> true
        }
    }
    fun commit(draft: DriveEdit, data: Map<String, Any>?, noteStyle: DriveNoteStyle? = null, noteWorkspace: String? = null) {
        scope.launch {
            if (busy) return@launch
            busy = true
            error = false
            var stored=false
            try {
                val local = draft.local
                if (local != null) {
                    withContext(Dispatchers.IO) {
                        guard()
                        sync.editLegacyNote(localStore, accountScope, owner.subject, local, data, noteStyle, ::guard)
                        NotesPendingSync.changed()
                    }
                    stored=true
                    edit = null
                    deletion = null
                    reload()
                    noteRefreshRequest++
                    cajuzToast(context, context.getString(R.string.carluz_toast_saved_pending))
                    return@launch
                }
                if (draft.kind=="shared-stage" || (draft.kind=="board" && draft.basis.isEmpty() && data!=null)) {
                    val access=verified?.takeIf{online&&it.owner.subject==owner.subject} ?: throw SharedKanbanUnavailableException()
                    val change=when {
                        draft.kind=="board" -> SharedKanbanChange.NewBoard(data?.get("title") as String, java.util.UUID.randomUUID().toString())
                        data==null -> SharedKanbanChange.Remove(requireNotNull(draft.stageId))
                        draft.stageId!=null -> SharedKanbanChange.Rename(draft.stageId,data["title"] as String)
                        else -> SharedKanbanChange.Add(data["title"] as String)
                    }
                    withContext(Dispatchers.IO) {
                        guard()
                        sync.editSharedKanban(GoogleDriveTransport(access.token),defaultColumns,change,requireNotNull(draft.kanbanToken),::guard)
                    }
                    stored=true
                    edit=null; deletion=null
                    reload()
                    update(access)
                    reload()
                    cajuzToast(context,context.getString(if(records.orEmpty().any{it.pending})R.string.carluz_toast_saved_pending else R.string.carluz_toast_saved))
                    return@launch
                }
                val op = draft.basis.firstOrNull()?.let { base ->
                    DriveOp.create(draft.kind, base.entityId, draft.basis.map(DriveOp::opId), data, noteStyle,
                        noteWorkspace = noteWorkspace.takeIf { data != null && draft.kind == "note" })
                } ?: DriveOp.create(draft.kind, data = data, noteStyle = noteStyle,
                    noteWorkspace = noteWorkspace.takeIf { data != null && draft.kind == "note" })
                withContext(Dispatchers.IO) {
                    guard()
                    // Keep the journal wire contract: boards, columns and cards are independent operations.
                    sync.enqueue(op)
                    if (draft.kind == "note") NotesPendingSync.changed()
                     guard()
                }
                stored=true
                if(draft.kind=="board"&&data==null&&filters.selectedId==op.entityId)filters.select(null)
                edit = null
                deletion = null
                conflict = null
                reload()
                if (notes) {
                    noteRefreshRequest++
                    cajuzToast(context, context.getString(R.string.carluz_toast_saved_pending))
                } else {
                    update(verified.takeIf { online })
                    reload()
                    cajuzToast(context,context.getString(if(records.orEmpty().any{it.pending} || !online || verified==null)
                        R.string.carluz_toast_saved_pending else R.string.carluz_toast_saved))
                }
            } catch (e: CancellationException) { throw e }
            catch (_: SharedKanbanOccupiedException) {
                deletion=null
                reload()
                cajuzToast(context,context.getString(R.string.carluz_workspace_move_tasks_first))
            }
            catch (_: SharedKanbanUnavailableException) {
                edit=null; deletion=null
                reload()
                cajuzToast(context,context.getString(R.string.carluz_kanban_refresh_stages))
            }
            catch (_: Exception) {
                error = true
                cajuzToast(context,context.getString(if(stored)R.string.carluz_toast_saved_pending else R.string.carluz_toast_save_failed))
            }
            finally { busy = false }
        }
    }
    fun draftFor(op: DriveOp) = DriveEdit(op.kind, op.data.orEmpty(), listOf(op), op.noteStyle ?: DriveNoteStyle(),
        workspaceId=if(op.kind=="note")workspaceIndex.resolve(op).workspaceId else null)
    fun noteDraft(id: String): DriveEdit = visibleLegacy[id]?.let {
        DriveEdit("note", mapOf("title" to it.title, "body" to it.body),
            noteStyle = DriveNoteStyle(tone = it.tone, pinned = it.pinned), local = it)
    } ?: draftFor(activeNotes.first { it.entityId == id })
    fun revise(op: DriveOp) { edit = draftFor(op) }
    LaunchedEffect(searchTarget,records,busy,owner.subject,manageWorkspaces) {
        val target=searchTarget ?: return@LaunchedEffect
        if(manageWorkspaces || (notes && target.module!=GlobalSearchModule.NOTES) ||
            (!notes&&target.module!=GlobalSearchModule.KANBAN) || records==null || busy) return@LaunchedEffect
        val current=try{currentAccount(owner)}catch(e:CancellationException){throw e}catch(_:Exception){false}
        if(target.owner!=owner.subject || !current) {
            cajuzToast(context,context.getString(R.string.carluz_search_not_available));onSearchTargetConsumed();return@LaunchedEffect
        }
        val draft=if(notes) {
            if(target.id in visibleLegacy || activeNotes.any{it.entityId==target.id})noteDraft(target.id)else null
        } else allCards.firstOrNull{it.entityId==target.id && columns.any{c->c.entityId==it.field("columnId")}}?.let(::draftFor)
        if(draft!=null){
            filters.select(null)
            edit=draft
        }else cajuzToast(context,context.getString(R.string.carluz_search_not_available))
        onSearchTargetConsumed()
    }
    val refreshFromScreen = {
        if (notes) {
            if (!busy) {
                when {
                    records == null || noteReadFailed || !online -> {
                        if (!noteReading) { noteReading = true; noteReadAttempt++ }
                    }
                    verified == null -> onConnect()
                    else -> { noteRefreshRequest++; noteManualRequest = noteRefreshRequest }
                }
            }
        } else if (verified == null || error) onConnect() else if(!busy&&online) scope.launch {
            refresh(verified)
            if (online&&!error&&runCatching{records?.let{rows->rows.none{it.pending}&&driveHeads(rows.map(DriveRecord::op)).none{it.size>1}}==true}.getOrDefault(false))syncNotice++
        }
        Unit
    }

    Box(Modifier.fillMaxSize()) {
        CajuzPullRefreshBox(busy || (notes && noteSyncing && noteManualRequest == noteRefreshRequest), !busy, refreshFromScreen, Modifier.fillMaxSize()) {
            if (manageWorkspaces) {
                Column(Modifier.fillMaxSize().padding(top=LocalCajuzScrollTop.current,bottom=bottomPadding+8.dp)) {
                    if (!online || busy || pending) CajuzSyncInline(if(!online)CajuzSyncTone.OFFLINE else if(busy)CajuzSyncTone.WORKING else CajuzSyncTone.PENDING, Modifier.padding(horizontal=16.dp))
                    if(error || (online && verified == null)) TextButton(onClick=refreshFromScreen,enabled=!busy) { Text(stringResource(R.string.carluz_drive_connect)) }
                    disputes.forEach { versions -> TextButton(onClick={conflict=versions},enabled=!busy) { Text(stringResource(R.string.carluz_drive_conflict)+" · "+versions.first().field("title")) } }
                    fun stageDraft(stage:SharedKanbanStage)=DriveEdit("shared-stage",mapOf("title" to stage.title),
                        columns.filter{it.entityId in stage.members.values},stageId=stage.id,kanbanToken=stageToken)
                    CajuzWorkspaceManagement(boards,records!=null,busy,
                        onNew={edit=DriveEdit("board",mapOf("title" to ""),kanbanToken=stageToken)},onEdit=::revise,modifier=Modifier.weight(1f),
                        stages=stageCatalog?.stages.orEmpty(),cards=heads.flatten().filter{it.kind=="card"&&!it.deleted},
                        structureReady=structureReady,initialOpenStages=openStagesInitially,
                        onNewStage={edit=DriveEdit("shared-stage",mapOf("title" to ""),kanbanToken=stageToken)},
                        onEditStage={edit=stageDraft(it)},
                        onDeleteStage={stage->
                            val draft=stageDraft(stage)
                            if(canRemove(draft))deletion=draft
                            else cajuzToast(context,context.getString(R.string.carluz_workspace_move_tasks_first))
                        })
                }
            } else if (notes) {
                CajuzNotesWall(
                    notes = activeNotes.filter { selectedBoard==null || noteWorkspaceIds[it.entityId]==selectedBoard.entityId }.map { op ->
                        val status = when {
                            !online -> NoteDriveStatus.OFFLINE
                            verified == null || (error && op.entityId in pendingNotes) -> NoteDriveStatus.STALLED
                            op.entityId in pendingNotes -> NoteDriveStatus.PENDING
                            else -> NoteDriveStatus.CONFIRMED
                        }
                        CajuzWallNote(op.entityId, op.field("title"), op.field("body"), op.noteStyle ?: DriveNoteStyle(), status,
                            workspaceTitle=if(workspaceIndex.resolve(op).ambiguous) stringResource(R.string.carluz_workspace_conflict) else boardTitles[noteWorkspaceIds[op.entityId]])
                    } + visibleLegacy.values.filter { selectedBoard==null }.map { note ->
                        CajuzWallNote(note.id, note.title, note.body, DriveNoteStyle(tone = note.tone, pinned = note.pinned),
                            if (online) NoteDriveStatus.PENDING else NoteDriveStatus.OFFLINE)
                    },
                    bottom = bottomPadding, ready = records != null, busy = busy || noteReading || noteReadFailed,showSearch=false,
                    loadFailed = noteReadFailed, onRetry = { if (!noteReading) { noteReading = true; noteReadAttempt++ } },
                    onNew = { checklist -> edit = DriveEdit("note", mapOf("title" to "", "body" to if (checklist) "- [ ] " else ""), workspaceId=selectedBoard?.entityId) },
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
                    if (records != null && (!online || busy || noteSyncing || pending)) item("note-loading", span = StaggeredGridItemSpan.FullLine) {
                        CajuzSyncInline(if(!online)CajuzSyncTone.OFFLINE else if(busy || noteSyncing)CajuzSyncTone.WORKING else CajuzSyncTone.PENDING)
                    }
                    if (records != null && (error || (online && verified == null && !noteSyncing))) item("note-state", span = StaggeredGridItemSpan.FullLine) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(if (error) R.string.carluz_drive_error else R.string.carluz_drive_pending),
                                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = refreshFromScreen, enabled = !busy) {
                                Text(stringResource(if (verified == null) R.string.carluz_drive_connect else R.string.carluz_drive_sync))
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
                val immersive = LocalCajuzScrollTop.current > 0.dp
                CajuzPinnedChrome(modifier=Modifier.fillMaxSize()
                    .then(if(immersive)Modifier else Modifier.padding(top=6.dp,bottom=bottomPadding+8.dp))
                    .testTag("kanban-board"), fixed = {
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
                },body = {
                    CajuzKanbanWorkspaceContent(
                        boards=boards,selectedBoard=selectedBoard,columns=columns,allCards=allCards,retiredColumns=retiredColumns,
                        ready=records!=null,busy=busy,onManage=onManageWorkspaces,
                        onEditCard=::revise,
                        onMoveCard={card,target->
                            if(card.field("boardId")==target.field("boardId")&&target.entityId !in retiredColumns) {
                                val position=(allCards.filter{it.field("columnId")==target.entityId}.maxOfOrNull(::drivePosition)?:0.0)+1024
                                val draft=draftFor(card)
                                commit(draft,draft.data+mapOf("columnId" to target.entityId,"position" to position))
                            }
                        },
                        modifier=Modifier.weight(1f).fillMaxWidth(),
                        bottomPadding=if(immersive)bottomPadding else 0.dp,
                    )
                })
            }
        }
        if (!notes && !manageWorkspaces && records != null) {
            CajuzFab(onClick={
                if(boards.isEmpty()||usableColumns.isEmpty())onManageWorkspaces()
                else {
                    val boardId=selectedBoard?.entityId ?: boards.singleOrNull()?.entityId.orEmpty()
                    val first=usableColumns.firstOrNull{it.field("boardId")==boardId}
                    edit=DriveEdit("card",mapOf("boardId" to boardId,"columnId" to first?.entityId.orEmpty(),
                        "title" to "","body" to "","position" to 0.0))
                }
            },modifier=Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottomPadding).testTag("kanban-new-task-fab")) {
                Icon(Icons.Rounded.Add,stringResource(R.string.carluz_workspace_add_task))
            }
        }
        CajuzSyncNotice(syncNotice,Modifier.align(Alignment.TopCenter).padding(top=LocalCajuzScrollTop.current+4.dp))

    }
    edit?.let { draft ->
        key(draft) {
            var title by remember { mutableStateOf(draft.data["title"] as? String ?: "") }
            var body by remember { mutableStateOf(draft.data["body"] as? String ?: "") }
            var style by remember { mutableStateOf(draft.noteStyle) }
            val isNote = draft.kind == "note"
            var column by remember { mutableStateOf(draft.data["columnId"] as? String ?: "") }
            var taskBoard by remember { mutableStateOf(draft.data["boardId"] as? String ?: "") }
            var noteWorkspace by remember { mutableStateOf(draft.workspaceId) }
            var workspaceTouched by remember {mutableStateOf(false)}
            val taskColumns=columns.filter{it.field("boardId")==taskBoard &&
                (it.entityId !in retiredColumns || it.entityId==draft.data["columnId"] && draft.basis.isNotEmpty())}
            val validTask=draft.kind!="card" || (taskBoard in boardIds && taskColumns.any{it.entityId==column})
            val canDelete = (draft.stageId!=null || draft.local != null || draft.basis.size == 1 || draft.basis.any { it.deleted }) && canRemove(draft)
            val validStage=draft.kind!="shared-stage" || structureReady && stageCatalog?.stages?.none{
                it.id!=draft.stageId && sharedKanbanStageKey(it.title)==sharedKanbanStageKey(title)
            }==true
            val noteEditor = draft.kind == "note"
            if (noteEditor) CajuzCompactNoteEditor(
                title, body, style, 300, 100_000, busy,
                onTitle = { title = it }, onBody = { body = it }, onStyle = { style = it },
                onBack = {
                    if (!busy) {
                        val clean = cleanNoteBody(body)
                        val changed = title != draft.data["title"] ||
                            clean != cleanNoteBody(draft.data["body"] as? String ?: "") || style != draft.noteStyle || workspaceTouched
                        if ((title.isNotBlank() || clean.isNotBlank()) && (changed || draft.basis.size > 1)) {
                            commit(draft, mapOf("title" to title, "body" to clean), style,
                                if(draft.local==null && (draft.basis.isEmpty() || workspaceTouched)) noteWorkspace.orEmpty() else null)
                        } else edit = null
                    }
                },
                onDelete = if (canDelete) ({ deletion = draft; edit = null }) else null,
                error = error,
                workspaceControl = if(draft.local == null) ({
                    CajuzWorkspaceChoice(boards,noteWorkspace,true,!busy,{noteWorkspace=it;workspaceTouched=true},
                        Modifier.fillMaxWidth().testTag("note-workspace-control"))
                }) else null,
            ) else if(draft.kind=="card") CajuzKanbanTaskEditor(
                title=title,body=body,boardId=taskBoard.takeIf{it.isNotBlank()},columnId=column,
                boards=boards,columns=taskColumns,existing=draft.basis.isNotEmpty(),busy=busy,
                canSave=validTask&&(title.isNotBlank()||body.isNotBlank()),
                onTitle={title=it},onBody={body=it},onWorkspace={id->
                    taskBoard=id.orEmpty()
                    column=usableColumns.firstOrNull{it.field("boardId")==taskBoard}?.entityId.orEmpty()
                },onColumn={column=it.entityId},onSave={
                    if(validTask&&(title.isNotBlank()||body.isNotBlank())){
                        val data=draft.data.toMutableMap()
                        data["title"]=title;data["body"]=body;data["boardId"]=taskBoard;data["columnId"]=column
                        if(draft.basis.isEmpty()||taskBoard!=draft.data["boardId"]||column!=draft.data["columnId"])
                            data["position"]=(allCards.filter{it.field("columnId")==column}.maxOfOrNull(::drivePosition)?:0.0)+1024
                        commit(draft,data)
                    }
                },onDismiss={if(!busy)edit=null},
                onDelete=if(canDelete)({deletion=draft;edit=null})else null,error=error,
            ) else CajuzDriveEditor(noteEditor, onDismissRequest = { if (!busy) edit = null },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(if (isNote && draft.basis.isEmpty()) R.string.carluz_drive_new_note
                            else if (draft.kind=="shared-stage" && draft.stageId==null) R.string.carluz_drive_new_column
                            else if (draft.basis.isEmpty() && draft.stageId==null) R.string.carluz_drive_new else R.string.carluz_drive_edit),
                            Modifier.weight(1f))
                        if (isNote) IconToggleButton(style.pinned, { style = style.copy(pinned = it) }, enabled = !busy) {
                            Icon(Icons.Rounded.PushPin, stringResource(if (style.pinned) R.string.cajuz_notes_unpin else R.string.cajuz_notes_pin))
                        }
                    }
                },
                shape = if (isNote) cajuzNoteShape else AlertDialogDefaults.shape,
                containerColor = if (isNote) noteToneColor(style.tone) else AlertDialogDefaults.containerColor,
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()).then(if(noteEditor)Modifier.cajuzFormScrollPadding() else Modifier), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val fieldColors = TextFieldDefaults.colors(
                            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            disabledIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                        TextField(title, { title = it.take(300) }, Modifier.fillMaxWidth(), enabled = !busy,
                            label = { Text(stringResource(R.string.carluz_drive_title)) }, singleLine = true,
                            colors = fieldColors, shape = RoundedCornerShape(18.dp))
                        if (draft.data.containsKey("body")) {
                            if (isNote) CajuzNoteBodyField(body, { body = it }, 100_000, !busy)
                            else TextField(body, { body = it.take(100_000) }, Modifier.fillMaxWidth(),
                                enabled = !busy, label = { Text(stringResource(R.string.carluz_drive_body)) }, minLines = 3, maxLines = 9,
                                colors = fieldColors, shape = RoundedCornerShape(18.dp))
                        }
                        if (isNote) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                DriveNoteStyle.tones.forEach { tone ->
                                    FilterChip(style.tone == tone, { style = style.copy(tone = tone) },
                                        label = { Text(stringResource(noteToneLabel(tone))) }, enabled = !busy)
                                }
                            }
                        }
                        if(draft.kind=="card") {
                            CajuzWorkspaceChoice(boards,taskBoard.takeIf{it.isNotBlank()},false,!busy,{id->
                                taskBoard=id.orEmpty()
                                column=usableColumns.firstOrNull{it.field("boardId")==taskBoard}?.entityId.orEmpty()
                            },Modifier.fillMaxWidth())
                            if(taskColumns.isNotEmpty()) CajuzKanbanEntitySelector(taskColumns,column,{column=it.entityId},
                                modifier=Modifier.fillMaxWidth(),enabled=!busy)
                            else if(taskBoard.isNotBlank()) Text(stringResource(R.string.carluz_workspace_no_columns),style=MaterialTheme.typography.bodySmall)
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
                        if(draft.kind=="card") {
                            if(!validTask)return@TextButton
                            data["boardId"]=taskBoard
                            data["columnId"]=column
                            if(draft.basis.isEmpty() || taskBoard != draft.data["boardId"] || column != draft.data["columnId"])
                                data["position"]=(allCards.filter{it.field("columnId")==column}.maxOfOrNull(::drivePosition)?:0.0)+1024
                        }
                        commit(draft, data, style.takeIf { isNote })
                    }, enabled = !busy && validTask && validStage && (title.isNotBlank() || (if (isNote) cleanNoteBody(body) else body).isNotBlank())) { Text(stringResource(R.string.carluz_drive_save)) }
                },
                dismissButton = { TextButton(onClick = { edit = null }, enabled = !busy) { Text(stringResource(R.string.common_cancel)) } })
        }
    }
    deletion?.let { draft ->
        AlertDialog(onDismissRequest = { if (!busy) deletion = null },
            title = { Text(stringResource(if(draft.kind=="shared-stage")R.string.carluz_kanban_remove_global_stage else R.string.carluz_drive_delete_question)) },
            confirmButton = { TextButton(onClick = { commit(draft, null) }, enabled = !busy && canRemove(draft)) { Text(stringResource(R.string.carluz_drive_delete)) } },
            dismissButton = { TextButton(onClick = { deletion = null }, enabled = !busy) { Text(stringResource(R.string.common_cancel)) } })
    }
    conflict?.let { versions ->
        com.wa.beastclient.ui.components.CajuzExpandedDialog(scrollBody = false, onDismissRequest = { conflict = null },
            title = { Text(stringResource(R.string.carluz_drive_conflict)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val stageConflict=versions.firstOrNull()?.kind=="board" && divergentSharedKanbanCatalogs(operations,versions)
                    if(stageConflict) Text(stringResource(R.string.carluz_kanban_catalog_conflict),style=MaterialTheme.typography.bodyMedium)
                    else versions.forEach { selected ->
                        TextButton(onClick = {
                            conflict = null
                            val draft = DriveEdit(selected.kind, selected.data.orEmpty(), versions, selected.noteStyle ?: DriveNoteStyle(),
                                workspaceId=if(selected.kind=="note")workspaceIndex.resolve(selected).workspaceId else null)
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
    else com.wa.beastclient.ui.components.CajuzExpandedDialog(scrollBody = false, onDismissRequest = onDismissRequest, title = title, text = text,
        confirmButton = confirmButton, dismissButton = dismissButton, containerColor = containerColor)
}
