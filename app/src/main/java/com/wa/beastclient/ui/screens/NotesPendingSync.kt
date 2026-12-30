package com.wa.beastclient.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.domain.notes.CajuzNotesStore
import com.wa.beastclient.domain.notes.eligibleLegacyNotes
import com.wa.beastclient.domain.notes.legacyNotesNotInDrive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The queue also drains while Conversations is open, without opening Notas.
 *  Only actual pending note operations trigger Google authorization or remote I/O.
 */
@Composable
internal fun NotesPendingSyncEffect(profile: String, generation: Long, isCurrent: () -> Boolean) {
    if (profile.isBlank()) return
    val context = LocalContext.current
    val app = context.applicationContext
    val activity = context.googleActivity()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val online = rememberValidatedDriveConnection(context)
    val binding = remember(app, profile) { GoogleOwnerBinding(app, profile) }
    val auth = remember(activity) { activity?.let(::GoogleAccess) }
    val current by rememberUpdatedState(isCurrent)
    LaunchedEffect(profile, generation, lifecycle, online, auth) {
        if (!online || auth == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var retry = 2_000L
            while (current()) {
                val signal = NotesPendingSync.changes.value
                var failed = false
                try {
                    val selected = binding.settings()
                    if (selected != null && GoogleModule.DRIVE in selected.modules) {
                        val owner = selected.owner
                        suspend fun guard() {
                            check(current())
                            val latest = binding.settings()
                            check(latest?.owner?.subject == owner.subject && GoogleModule.DRIVE in latest.modules)
                            check(current())
                        }
                        val journal = EncryptedDriveJournal(app, profile, owner.subject)
                        val localStore = CajuzNotesStore(app)
                        val pending = withContext(Dispatchers.IO) {
                            guard()
                            val records = journal.records()
                            val eligible = eligibleLegacyNotes(localStore.load(profile).getOrThrow(), owner.subject)
                            records.any { it.pending && it.op.kind == "note" } ||
                                eligible.any { it.driveOwner == null } ||
                                legacyNotesNotInDrive(eligible, records.map { it.op.entityId }.toSet()).isNotEmpty()
                        }
                        if (pending) {
                            guard()
                            val requested = auth.request(GoogleModule.DRIVE, owner)
                            val verified = if (requested.hasResolution()) null else auth.verified(requested, owner)
                            if (verified == null) failed = true
                            else withContext(Dispatchers.IO) {
                                guard()
                                // Both the Notes pane and this foreground queue share the namespace mutex.
                                DriveSync(journal).syncNotesAndImportLegacy(GoogleDriveTransport(verified.token), localStore,
                                    profile, owner.subject, pendingOnly = true, checkAccount = ::guard)
                            }
                        }
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { failed = true }
                if (!current()) break
                if (failed) {
                    withTimeoutOrNull(retry) { NotesPendingSync.changes.first { it != signal } }
                    retry = (retry * 2).coerceAtMost(60_000L)
                } else {
                    retry = 2_000L
                    // A save, a resumed app or a reconnected network wakes the queue.
                    NotesPendingSync.changes.first { it != signal }
                }
            }
        }
    }
}
