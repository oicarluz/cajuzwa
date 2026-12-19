package com.wa.beastclient.domain.google

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class DriveRecord(val op: DriveOp, val pending: Boolean, val fileId: String? = null)
internal data class DriveRemoteFile(val id: String, val claimedOpId: String?)
internal data class DrivePage(val files: List<DriveRemoteFile>, val next: String?)
internal interface DriveJournal {
    fun records(): List<DriveRecord>
    fun put(record: DriveRecord)
}
internal interface DriveRemote {
    suspend fun list(page: String?): DrivePage
    suspend fun fetch(fileId: String): DriveOp
    suspend fun reserve(): String
    /** Returns false only when the file ID already exists. */
    suspend fun create(fileId: String, op: DriveOp): Boolean
}

/** Persist first, then use a reserved Drive ID for retry. Never silently resolve or compact. */
internal class DriveSync(private val journal: DriveJournal, private val mutex: Mutex = Mutex()) {
    suspend fun enqueue(op: DriveOp) = mutex.withLock {
        val old = journal.records().singleOrNull { it.op.opId == op.opId }
        if (old != null) {
            if (!old.op.sameContent(op)) throw DriveIntegrityException()
        } else journal.put(DriveRecord(op, pending = true))
    }

    /**
     * With verified network access refresh first; otherwise journal against the same local head
     * the editor displayed. Never reparent an offline edit over a remote revision on reconnect.
     */
    suspend fun editTrip(
        remote: DriveRemote?, entityId: String, expectedParent: String, draft: DriveTrip,
        checkAccount: suspend () -> Unit,
    ) = mutex.withLock {
        currentCoroutineContext().ensureActive()
        checkAccount()
        if (remote != null) syncLocked(remote, checkAccount)
        val current = projectDriveTrips(journal.records()).singleOrNull { it.key == entityId }?.editableVersion
        if (current == null || current.key != expectedParent) throw DriveTripStaleException()
        if (current.trip != draft) {
            currentCoroutineContext().ensureActive()
            checkAccount()
            journal.put(DriveRecord(draft.editOperation(entityId, expectedParent), pending = true))
        }
    }

    suspend fun sync(remote: DriveRemote, checkAccount: suspend () -> Unit) = mutex.withLock {
        syncLocked(remote, checkAccount)
    }

    private suspend fun syncLocked(remote: DriveRemote, checkAccount: suspend () -> Unit) {
        suspend fun guard() {
            currentCoroutineContext().ensureActive()
            checkAccount()
        }
        guard()
        val records = journal.records().associateBy { it.op.opId }.toMutableMap()
        fun save(record: DriveRecord) {
            journal.put(record)
            records[record.op.opId] = record
        }
        val seenPages = mutableSetOf<String>()
        var start: String? = null
        do {
            guard()
            val page = remote.list(start)
            for (file in page.files) {
                guard()
                val cached = file.claimedOpId?.let(records::get)
                if (cached != null && cached.fileId == file.id && !cached.pending) continue
                val op = remote.fetch(file.id)
                if (file.claimedOpId != null && file.claimedOpId != op.opId) throw DriveIntegrityException()
                val current = records[op.opId]
                if (current != null && !current.op.sameContent(op)) throw DriveIntegrityException()
                guard()
                save(DriveRecord(op, pending = false, fileId = file.id))
            }
            start = page.next
        } while (start != null && seenPages.add(start))
        if (start != null) throw DriveIntegrityException()
        driveHeads(records.values.map { it.op }) // reject corrupt cross-entity links, not legitimate conflicts.
        for (pending in records.values.toList().filter { it.pending }) {
            guard()
            val id = pending.fileId ?: remote.reserve().also { reserved ->
                guard()
                save(pending.copy(fileId = reserved))
            }
            guard()
            if (!remote.create(id, pending.op)) {
                guard()
                if (!pending.op.sameContent(remote.fetch(id))) throw DriveIntegrityException()
            }
            guard()
            save(pending.copy(pending = false, fileId = id))
        }
    }
}
