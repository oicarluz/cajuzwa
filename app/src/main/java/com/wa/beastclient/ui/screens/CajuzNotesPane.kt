package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import com.wa.beastclient.ui.components.LocalCajuzScrollTop
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.notes.CajuzNote
import com.wa.beastclient.domain.notes.CajuzNotesStore
import com.wa.beastclient.domain.google.*
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CajuzNotesPane(account: String, generation: Long, bottomPadding: Dp, onOpenProfile: () -> Unit,
    onOpenGoogleProfile: () -> Unit = onOpenProfile,workspaces:CajuzWorkspaceFilterState?=null,
    onManageWorkspaces:()->Unit=onOpenGoogleProfile,searchTarget:GlobalSearchTarget?=null,onSearchTargetConsumed:()->Unit={}) {
    GoogleDriveEntry(account, generation, notes = true, bottom = bottomPadding, onOpenSettings = onOpenGoogleProfile,workspaces=workspaces,onManageWorkspaces=onManageWorkspaces,searchTarget=searchTarget,onSearchTargetConsumed=onSearchTargetConsumed) {
        CajuzLocalNotesPane(account, generation, bottomPadding,searchTarget,onSearchTargetConsumed)
    }
}

@Composable
internal fun CajuzLocalNotesPane(account: String, generation: Long, bottomPadding: Dp,searchTarget:GlobalSearchTarget?=null,onSearchTargetConsumed:()->Unit={}) {
    if (account.isBlank()) {
        Text(stringResource(R.string.cajuz_notes_no_account), Modifier.padding(top=LocalCajuzScrollTop.current).padding(16.dp))
        return
    }
    key(account, generation) {
        val context = LocalContext.current.applicationContext
        val store = remember(context) { CajuzNotesStore(context) }
        val scope = rememberCoroutineScope()
        var notes by remember { mutableStateOf<List<CajuzNote>>(emptyList()) }
        var boundOwner by remember { mutableStateOf<String?>(null) }
        var knownDriveIds by remember { mutableStateOf(emptySet<String>()) }
        // A retired local migration copy must never be resurrected when Drive is disabled.
        fun visibleLocal(rows: List<CajuzNote>) = rows.filter { note ->
            note.id !in knownDriveIds && (note.driveOwner == null || note.driveOwner == boundOwner)
        }
        val binding = remember(context, account) { GoogleOwnerBinding(context, account) }
        val online = rememberValidatedDriveConnection(context)
        var loaded by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var attempt by remember { mutableIntStateOf(0) }
        var editor by remember { mutableStateOf<CajuzNote?>(null) }
        var delete by remember { mutableStateOf<CajuzNote?>(null) }

        LaunchedEffect(attempt) {
            busy = true
            val result: Result<List<CajuzNote>> = try {
                boundOwner = binding.load()?.subject
                knownDriveIds = withContext(Dispatchers.IO) {
                    boundOwner?.let { owner ->
                        EncryptedDriveJournal(context, account, owner).records().map { it.op.entityId }.toSet()
                    }.orEmpty()
                }
                withContext(Dispatchers.IO) { store.load(account) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            result.onSuccess { notes = visibleLocal(it); loaded = true }.onFailure { failed = true }
            busy = false
        }

        LaunchedEffect(searchTarget,loaded,busy,boundOwner,notes) {
            val target=searchTarget?:return@LaunchedEffect
            if(target.module!=GlobalSearchModule.NOTES || !loaded || busy)return@LaunchedEffect
            val current=try{binding.settings()?.owner?.subject}catch(e:CancellationException){throw e}catch(_:Exception){onSearchTargetConsumed();return@LaunchedEffect}
            val note=notes.firstOrNull{it.id==target.id && (it.driveOwner==null||it.driveOwner==current)}
            if(current==target.owner && note!=null){failed=false;editor=note}
            else cajuzToast(context,context.getString(R.string.carluz_search_not_available))
            onSearchTargetConsumed()
        }

        val commit: ((List<CajuzNote>) -> List<CajuzNote>) -> Unit = { edit ->
            if (!busy) {
                busy = true
                failed = false
                scope.launch {
                    val result = withContext(Dispatchers.IO) { store.update(account, edit) }
                    result.onSuccess {
                        notes = visibleLocal(it); editor = null
                        cajuzToast(context,context.getString(R.string.carluz_toast_saved_pending))
                    }.onFailure {
                        failed = true
                        cajuzToast(context,context.getString(R.string.carluz_toast_save_failed))
                    }
                    busy = false
                }
            }
        }
        editor?.let { note ->
            key(note.id) {
                var title by remember { mutableStateOf(note.title) }
                var body by remember { mutableStateOf(note.body) }
                val existing = notes.any { it.id == note.id }
                var style by remember { mutableStateOf(DriveNoteStyle(tone = note.tone, pinned = note.pinned)) }
                CajuzCompactNoteEditor(
                    title, body, style, 300, 100_000, busy,
                    onTitle = { title = it }, onBody = { body = it }, onStyle = { style = it },
                    onBack = {
                        val clean = cleanNoteBody(body)
                        val changed = title != note.title || clean != cleanNoteBody(note.body) ||
                            style.pinned != note.pinned || style.tone != note.tone
                        if (!changed || (title.isBlank() && clean.isBlank())) editor = null
                        else commit { list -> listOf(note.copy(title = title.trim(), body = clean,
                            pinned = style.pinned, tone = style.tone, updated = System.currentTimeMillis())) +
                            list.filterNot { it.id == note.id } }
                    },
                    onDelete = if (existing) ({ delete = note; editor = null }) else null,
                    error = failed,
                )
            }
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
        val byId = notes.associateBy { it.id }
        CajuzNotesWall(
            notes = notes.sortedByDescending { it.updated }.map {
                CajuzWallNote(it.id, it.title, it.body, DriveNoteStyle(tone = it.tone, pinned = it.pinned),
                    if (online) NoteDriveStatus.STALLED else NoteDriveStatus.OFFLINE)
            },
            bottom = bottomPadding, ready = loaded, busy = busy,showSearch=false,
            loadFailed = failed && !loaded, onRetry = { failed = false; attempt++ },
            onNew = { list ->
                failed = false
                editor = CajuzNote(UUID.randomUUID().toString(), "", if (list) "- [ ] " else "", false, 0L, driveOwner = boundOwner)
            },
            onOpen = { failed = false; editor = byId[it.id] },
            onPin = { note ->
                commit { list -> list.map { if (it.id == note.id) it.copy(pinned = !it.pinned) else it } }
            },
            onToggle = { note, body ->
                if (body.length <= 100_000) commit { list ->
                    list.map { if (it.id == note.id) it.copy(body = body, updated = System.currentTimeMillis()) else it }
                }
            },
        ) {
            if (failed && loaded && editor == null) item(span = StaggeredGridItemSpan.FullLine) {
                Column {
                    Text(stringResource(R.string.cajuz_notes_problem))
                    TextButton(onClick = { failed = false; attempt++ }, enabled = !busy) { Text(stringResource(R.string.cajuz_mail_retry)) }
                }
            }
        }
    }
}

/** Capture into the same note journal and the same full-screen editor used by Notas. */
@Composable
internal fun CajuzNoteFromMessageDialog(
    account: String, message: String, isCurrent: () -> Boolean, onClose: () -> Unit,
) {
    key(account, message) {
        val app = LocalContext.current.applicationContext
        val store = remember(app) { CajuzNotesStore(app) }
        val binding = remember(app, account) { GoogleOwnerBinding(app, account) }
        val current by rememberUpdatedState(isCurrent)
        var configuration by remember { mutableStateOf<GoogleIntegrationSettings?>(null) }
        var configured by remember { mutableStateOf(false) }
        var configError by remember { mutableStateOf(false) }
        var retry by remember { mutableIntStateOf(0) }
        LaunchedEffect(binding, retry) {
            try {
                check(current())
                configuration = binding.settings()
                check(current())
                configured = true
                configError = false
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { configError = true }
        }
        CapturedMessageNoteEditor(message, ready = configured || configError,
            configurationError = configError, onRetry = { configError = false; retry++ },
            onClose = onClose, save = { id, title, body, style ->
                withContext(Dispatchers.IO) {
                    val captured = configuration
                    suspend fun guard() {
                        check(current())
                        val latest = binding.settings()
                        check(latest?.owner?.subject == captured?.owner?.subject &&
                            (latest?.modules?.contains(GoogleModule.DRIVE) == true) ==
                            (captured?.modules?.contains(GoogleModule.DRIVE) == true))
                        check(current())
                    }
                    guard()
                    if (captured != null && GoogleModule.DRIVE in captured.modules) {
                        val journal = EncryptedDriveJournal(app, account, captured.owner.subject)
                        DriveSync(journal).createCapturedNote(id, title, body, style, ::guard)
                        NotesPendingSync.changed()
                    } else {
                        // No Drive authorization: encrypted local note, adopt only to this profile's bound owner.
                        store.update(account) { old ->
                            val prior = old.firstOrNull { it.id == id }
                            check(prior == null || prior.driveOwner == captured?.owner?.subject)
                            listOf(CajuzNote(id, title, body, style.pinned, System.currentTimeMillis(),
                                driveOwner = captured?.owner?.subject, tone = style.tone)) + old.filterNot { it.id == id }
                        }.getOrThrow()
                        NotesPendingSync.changed()
                    }
                    true
                }
            })
    }
}

/** Unlike a normal blank note, the selected message is already a draft worth saving. */
@Composable
internal fun CapturedMessageNoteEditor(
    message: String, ready: Boolean = true, configurationError: Boolean = false,
    onRetry: () -> Unit = {}, onClose: () -> Unit,
    save: suspend (id: String, title: String, body: String, style: DriveNoteStyle) -> Boolean,
) {
    val scope = rememberCoroutineScope()
    val context=LocalContext.current
    val id = remember { UUID.randomUUID().toString() }
    var title by remember { mutableStateOf(message.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().take(65)) }
    var body by remember { mutableStateOf(message) }
    var style by remember { mutableStateOf(DriveNoteStyle()) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    CajuzCompactNoteEditor(title, body, style, 300, 100_000, saving || !ready,
        onTitle = { title = it }, onBody = { body = it }, onStyle = { style = it },
        onBack = {
            if (configurationError) onRetry()
            else if (ready && !saving) {
                val clean = cleanNoteBody(body)
                if (title.isBlank() && clean.isBlank()) onClose()
                else if (clean.length > 100_000) failed = true
                else {
                    saving = true
                    failed = false
                    scope.launch {
                        try {
                            if (save(id, title.trim(), clean, style)) {
                                cajuzToast(context,context.getString(R.string.carluz_toast_saved_pending))
                                onClose()
                            } else {
                                failed = true
                                cajuzToast(context,context.getString(R.string.carluz_toast_save_failed))
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) {
                            failed = true
                            cajuzToast(context,context.getString(R.string.carluz_toast_save_failed))
                        }
                        finally { saving = false }
                    }
                }
            }
        },
        onDelete = onClose, error = failed || configurationError,
    )
}
