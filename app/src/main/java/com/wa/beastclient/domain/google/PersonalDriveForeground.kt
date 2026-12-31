package com.wa.beastclient.domain.google

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Presence is process-local. The queue itself lives in the encrypted journals. */
internal enum class PersonalDriveLane { NOTES, KANBAN, FINANCE }

internal class PersonalDrivePresence(private val wake: () -> Unit = {}) {
    private data class Key(val profile: String, val owner: String, val lane: PersonalDriveLane)
    private val counts = mutableMapOf<Key, Int>()

    fun visible(profile: String, owner: String, lane: PersonalDriveLane): Boolean = synchronized(counts) {
        (counts[Key(profile, owner, lane)] ?: 0) > 0
    }

    fun enter(profile: String, owner: String, lane: PersonalDriveLane): () -> Unit {
        val key = Key(profile, owner, lane)
        synchronized(counts) { counts[key] = (counts[key] ?: 0) + 1 }
        wake()
        var closed = false
        return {
            val changed = synchronized(counts) {
                if (closed) false else {
                    closed = true
                    val remaining = (counts[key] ?: 1) - 1
                    if (remaining <= 0) counts.remove(key) else counts[key] = remaining
                    true
                }
            }
            if (changed) wake()
        }
    }
}

internal object PersonalDriveForeground {
    val presence = PersonalDrivePresence(NotesPendingSync::changed)
    private val financeLocks = mutableMapOf<Pair<String, String>, Mutex>()

    /** The four finance journals form one logical projection. Keep the existing
     * wallet/legacy/ledger/category order and serialize a pane with the queue. */
    suspend fun <T> finance(profile: String, owner: String, block: suspend () -> T): T {
        val lock = synchronized(financeLocks) { financeLocks.getOrPut(profile to owner) { Mutex() } }
        return lock.withLock { block() }
    }
}

internal val activeFinanceNamespaces = listOf(
    DriveNamespace.FINANCE_WALLETS, DriveNamespace.FINANCE,
    DriveNamespace.FINANCE_LEDGER, DriveNamespace.FINANCE_CATEGORIES,
)

internal fun workspacePending(rows: List<DriveRecord>): Boolean =
    rows.any { it.pending && DriveNamespace.NOTES.accepts(it.op.kind) }

/** Pull and publish only when there is durable work. No idle cloud polling.
 * Recheck under the finance gate; the pane may already have drained the queue. */
internal suspend fun drainPendingFinance(
    journals: Map<DriveNamespace, DriveJournal>,
    remote: (DriveNamespace) -> DriveRemote,
    guard: suspend () -> Unit,
): Boolean {
    guard()
    check(journals.keys == activeFinanceNamespaces.toSet())
    val rows = activeFinanceNamespaces.associateWith { namespace ->
        journals.getValue(namespace).records().also { records ->
            if (records.any { !namespace.accepts(it.op.kind) }) throw DriveIntegrityException()
        }
    }
    if (rows.values.none { records -> records.any { it.pending } }) return false
    for (namespace in activeFinanceNamespaces) {
        guard()
        DriveSync(journals.getValue(namespace)).sync(remote(namespace), guard)
    }
    guard()
    return true
}

internal fun financeNamespaceRemote(token: String, namespace: DriveNamespace): GoogleDriveTransport = when (namespace) {
    DriveNamespace.FINANCE_WALLETS -> GoogleDriveTransport(token, financeWallets = true)
    DriveNamespace.FINANCE -> GoogleDriveTransport(token, finance = true)
    DriveNamespace.FINANCE_LEDGER -> GoogleDriveTransport(token, financeLedger = true)
    DriveNamespace.FINANCE_CATEGORIES -> GoogleDriveTransport(token, financeCategories = true)
    else -> throw DriveIntegrityException()
}
