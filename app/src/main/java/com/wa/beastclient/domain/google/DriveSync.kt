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

    suspend fun editFinance(remote: DriveRemote?, op: DriveOp, checkAccount: suspend () -> Unit) = editFinanceValidated(remote,op,checkAccount){}

    suspend fun editFinanceValidated(remote: DriveRemote?, op: DriveOp, checkAccount: suspend () -> Unit, validateAdditional:suspend (List<DriveRecord>)->Unit) = mutex.withLock {
        checkAccount()
        if (remote != null) syncLocked(remote, checkAccount)
        validateFinanceEdit(journal.records(), op)
        validateAdditional(journal.records())
        currentCoroutineContext().ensureActive()
        checkAccount()
        journal.put(DriveRecord(op, pending = true))
    }

    suspend fun deleteLegacyFinance(remote:DriveRemote?,op:DriveOp,checkAccount:suspend()->Unit)=mutex.withLock {
        checkAccount()
        if(remote!=null)syncLocked(remote,checkAccount)
        val current=driveHeads(journal.records().map{it.op}).firstOrNull{it.first().entityId==op.entityId&&it.first().kind==op.kind}?.singleOrNull()
        if(op.kind!="financeEntry"||!op.deleted||current==null||current.deleted||op.parents!=listOf(current.opId))throw DriveIntegrityException()
        currentCoroutineContext().ensureActive();checkAccount();journal.put(DriveRecord(op,pending=true))
    }

    suspend fun resolveFinanceConflict(remote:DriveRemote,kind:String,entityId:String,chosenId:String,token:String,confirmDeletion:Boolean,checkAccount:suspend()->Unit)=mutex.withLock {
        currentCoroutineContext().ensureActive();checkAccount()
        syncLocked(remote,checkAccount)
        val op=resolveFinanceConflictOperation(journal.records(),kind,entityId,chosenId,token,confirmDeletion)
        currentCoroutineContext().ensureActive();checkAccount()
        journal.put(DriveRecord(op,pending=true))
    }

    suspend fun editFinanceLedger(remote: DriveRemote?, base: List<DriveRecord>, op: DriveOp,
                                  today: java.time.LocalDate, checkAccount: suspend () -> Unit) = mutex.withLock {
        checkAccount()
        if (remote != null) syncLocked(remote, checkAccount)
        val changes = validateFinanceLedgerEdit(base, journal.records(), op, today)
        for (change in changes) {
            currentCoroutineContext().ensureActive()
            checkAccount()
            journal.put(DriveRecord(change, pending = true))
        }
    }

    suspend fun editFinanceCategory(remote: DriveRemote?, op: DriveOp, checkAccount: suspend () -> Unit) = mutex.withLock {
        checkAccount()
        if (remote != null) syncLocked(remote, checkAccount)
        require(op.kind == "financeCategoryCatalog" && !op.deleted)
        val heads = driveHeads(journal.records().map { it.op })
        if (heads.any { it.size != 1 }) throw DriveIntegrityException()
        val active = heads.map { it.single() }.filterNot { it.deleted }
        val current = active.firstOrNull { it.entityId == op.entityId }
        if (current == null && op.parents.isNotEmpty() || current != null &&
            (op.parents != listOf(current.opId) || current.data?.get("wallet") != op.data?.get("wallet") || current.data?.get("name") != op.data?.get("name"))) throw DriveIntegrityException()
        val data=op.data?:throw DriveIntegrityException()
        fun key(v: Any?) = java.text.Normalizer.normalize(v.toString(), java.text.Normalizer.Form.NFKC).trim().lowercase(java.util.Locale("pt","BR"))
        if (active.any { it.entityId != op.entityId && it.data?.get("wallet")==data["wallet"] &&
                (key(it.data?.get("name"))==key(data["name"]) || key(it.data?.get("label"))==key(data["label"])) }) throw DriveIntegrityException()
        currentCoroutineContext().ensureActive()
        checkAccount()
        journal.put(DriveRecord(op,pending=true))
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

    /** Delete by tombstone, keeping the original history and protecting against stale confirmation. */
    suspend fun deleteTrip(remote: DriveRemote?, entityId: String, expectedParent: String,
                           checkAccount: suspend () -> Unit) = mutex.withLock {
        currentCoroutineContext().ensureActive()
        checkAccount()
        if (remote != null) syncLocked(remote, checkAccount)
        val current = projectDriveTrips(journal.records()).singleOrNull { it.key == entityId }?.editableVersion
        if (current?.key != expectedParent) throw DriveTripStaleException()
        checkAccount()
        journal.put(DriveRecord(DriveOp.create("trip", entityId, listOf(expectedParent), data = null), pending = true))
    }

    /** Store a whole stop list atomically, retaining the parent seen by this editor. */
    suspend fun editStops(
        remote: DriveRemote?, tripId: String, expectedParent: String?, stops: List<DriveStop>,
        checkAccount: suspend () -> Unit,
    ) = editStopsValidated(remote, tripId, expectedParent, stops, checkAccount) { _, _ -> }

    suspend fun editStopsValidated(
        remote: DriveRemote?, tripId: String, expectedParent: String?, stops: List<DriveStop>,
        checkAccount: suspend () -> Unit, validate: suspend (List<DriveStop>, List<DriveStop>) -> Unit,
    ) = mutex.withLock {
        currentCoroutineContext().ensureActive()
        checkAccount()
        if (remote != null) syncLocked(remote, checkAccount)
        val order = projectDriveStops(journal.records(), tripId)
        val latest = order.versions.singleOrNull()
        if (!order.editable || latest?.opId != expectedParent) throw DriveTripStaleException()
        if (latest?.stops.orEmpty() != stops) {
            validate(latest?.stops.orEmpty(), stops)
            val op = stopOrderOperation(tripId, expectedParent, stops)
            if (op.json().toString().encodeToByteArray().size > 262_144) throw DriveStopSizeException()
            currentCoroutineContext().ensureActive()
            checkAccount()
            journal.put(DriveRecord(op, pending = true))
        }
    }

    /** Save one directed edge without dropping saved times for any other (also off-route) edge. */
    suspend fun editTiming(
        remote: DriveRemote?, tripId: String, expectedParent: String?, edge: DriveLegKey, timing: DriveLegTiming?,
        checkAccount: suspend () -> Unit, checkRoute: suspend () -> Unit,
    ) = mutex.withLock {
        currentCoroutineContext().ensureActive()
        checkAccount()
        if (remote != null) syncLocked(remote, checkAccount)
        val order = projectDriveTiming(journal.records(), tripId)
        val latest = order.versions.singleOrNull()
        if (!order.editable || latest?.opId != expectedParent) throw DriveTripStaleException()
        if (timing != null && (timing.key != edge || !timing.valid())) throw DriveIntegrityException()
        checkRoute()
        val old = latest?.legs.orEmpty()
        val other = old.filterNot { it.key == edge }
        if (old.firstOrNull { it.key == edge } != timing) {
            val op = timingOrderOperation(tripId, expectedParent, other + listOfNotNull(timing))
            if (op.json().toString().encodeToByteArray().size > 262_144) throw DriveTimingSizeException()
            currentCoroutineContext().ensureActive()
            checkAccount()
            journal.put(DriveRecord(op, pending = true))
        }
    }

    suspend fun editAgenda(
        remote: DriveRemote?, tripId: String, expectedParent: String?, items: List<DriveAgendaItem>,
        checkAccount: suspend () -> Unit,
    ) = editAgendaValidated(remote, tripId, expectedParent, items, checkAccount) { _, _ -> }

    suspend fun editAgendaValidated(
        remote: DriveRemote?, tripId: String, expectedParent: String?, items: List<DriveAgendaItem>,
        checkAccount: suspend () -> Unit,
        validateSchedule: suspend (List<DriveAgendaItem>, List<DriveAgendaItem>) -> Unit,
    ) = mutex.withLock {
        currentCoroutineContext().ensureActive()
        checkAccount()
        if (remote != null) syncLocked(remote, checkAccount)
        val agenda = projectDriveAgenda(journal.records(), tripId)
        val latest = agenda.versions.singleOrNull()
        if (!agenda.editable || latest?.opId != expectedParent) throw DriveTripStaleException()
        if (latest?.items.orEmpty() != items) {
            validateSchedule(latest?.items.orEmpty(), items)
            val op = agendaOperation(tripId, expectedParent, items)
            if (op.json().toString().encodeToByteArray().size > 262_144) throw DriveAgendaSizeException()
            currentCoroutineContext().ensureActive()
            checkAccount()
            journal.put(DriveRecord(op, pending = true))
        }
    }

    /** Remove only the selected transport or hotel metadata, preserving the trip period and other entries. */
    suspend fun removeTripDetailsReference(
        tripId: String, expectedHeads: List<String>, hotelId: String? = null, leg: DriveLegKey? = null,
        checkAccount: suspend () -> Unit,
    ) = mutex.withLock {
        require((hotelId == null) != (leg == null))
        currentCoroutineContext().ensureActive()
        checkAccount()
        val heads = tripDetailsHeads(journal.records(), tripId)
        if (heads.size > 1 || heads.map(DriveOp::opId).sorted() != expectedHeads.sorted())
            throw DriveTripStaleException()
        val fields = heads.singleOrNull()?.data ?: return@withLock
        val key = if (hotelId != null) "hotels" else "transports"
        val old = (fields[key] as? List<*>)?.filterIsInstance<Map<*, *>>().orEmpty()
        val kept = old.filterNot {
            if (hotelId != null) it["itemId"] == hotelId
            else it["from"] == leg?.from && it["to"] == leg?.to
        }
        if (old != kept) {
            val op = tripDetailsOperation(tripId, expectedHeads, fields + (key to kept))
            currentCoroutineContext().ensureActive()
            checkAccount()
            journal.put(DriveRecord(op, pending = true))
        }
    }

    suspend fun editTripCover(
        remote: DriveRemote?, tripId: String, expectedHeads: List<String>, attachmentId: String?,
        checkAccount: suspend () -> Unit,
    ) = mutex.withLock {
        currentCoroutineContext().ensureActive()
        checkAccount()
        if (remote != null) syncLocked(remote, checkAccount)
        val cover = projectTripCover(journal.records(), tripId)
        if (cover.incomplete || cover.heads != expectedHeads.sorted()) throw DriveTripStaleException()
        if (cover.versions.size > 1 || cover.attachmentId != attachmentId) {
            val op = tripCoverOperation(tripId, cover.heads, attachmentId)
            currentCoroutineContext().ensureActive()
            checkAccount()
            journal.put(DriveRecord(op, pending = true))
        }
    }

    suspend fun resolveTravelConflict(
        remote: DriveRemote?, kind: String, entityId: String,
        expectedHeads: List<String>, chosen: String, checkAccount: suspend () -> Unit,
    ) = mutex.withLock {
        currentCoroutineContext().ensureActive()
        checkAccount()
        if (remote != null) syncLocked(remote, checkAccount)
        val merge = travelConflictOperation(journal.records(), kind, entityId, expectedHeads, chosen)
        currentCoroutineContext().ensureActive()
        checkAccount()
        journal.put(DriveRecord(merge, pending = true))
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
