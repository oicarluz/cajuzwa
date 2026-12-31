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

/** Drain durable pending work while another screen is open. No interactive
 * consent, no remote work without pending operations, no extra pane polling. */
@Composable
internal fun PersonalDrivePendingSyncEffect(profile: String, generation: Long, isCurrent: () -> Boolean) {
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
                        fun hidden(lane: PersonalDriveLane) =
                            !PersonalDriveForeground.presence.visible(profile, owner.subject, lane)
                        val journal = EncryptedDriveJournal(app, profile, owner.subject)
                        val localStore = CajuzNotesStore(app)
                        val finance = activeFinanceNamespaces.associateWith { namespace ->
                            EncryptedDriveJournal(app, profile, owner.subject, namespace)
                        }

                        // A fault in one lane must not starve the other lane.
                        val hasWorkspacePending = if (!hidden(PersonalDriveLane.NOTES)) false else try {
                            withContext(Dispatchers.IO) {
                                guard()
                                val records = journal.records()
                                val eligible = eligibleLegacyNotes(localStore.load(profile).getOrThrow(), owner.subject)
                                (hidden(PersonalDriveLane.KANBAN) && workspacePending(records)) || eligible.any { it.driveOwner == null } ||
                                    legacyNotesNotInDrive(eligible, records.map { it.op.entityId }.toSet()).isNotEmpty()
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { failed = true; false }
                        val financePending = if (!hidden(PersonalDriveLane.FINANCE)) false else try {
                            withContext(Dispatchers.IO) {
                                PersonalDriveForeground.finance(profile, owner.subject) {
                                    guard()
                                    finance.any { (namespace, journal) ->
                                        journal.records().also { rows ->
                                            if (rows.any { !namespace.accepts(it.op.kind) }) throw DriveIntegrityException()
                                        }.any { it.pending }
                                    }
                                }
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { failed = true; false }

                        if (hasWorkspacePending || financePending) {
                            guard()
                            val requested = auth.request(GoogleModule.DRIVE, owner)
                            val verified = if (requested.hasResolution()) null else auth.verified(requested, owner)
                            if (verified == null) failed = true
                            else {
                                if (hasWorkspacePending && hidden(PersonalDriveLane.NOTES)) try {
                                    withContext(Dispatchers.IO) {
                                        guard()
                                        DriveSync(journal).syncNotesAndImportLegacy(GoogleDriveTransport(verified.token), localStore,
                                            profile, owner.subject, pendingOnly = true, checkAccount = ::guard)
                                    }
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { failed = true }
                                if (financePending && hidden(PersonalDriveLane.FINANCE)) try {
                                    withContext(Dispatchers.IO) {
                                        PersonalDriveForeground.finance(profile, owner.subject) {
                                            guard()
                                            if (hidden(PersonalDriveLane.FINANCE)) drainPendingFinance(finance,
                                                { financeNamespaceRemote(verified.token, it) }, ::guard)
                                        }
                                    }
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { failed = true }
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
                    NotesPendingSync.changes.first { it != signal }
                }
            }
        }
    }
}
