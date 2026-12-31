package com.wa.beastclient.domain.google

import com.wa.beastclient.domain.notes.CajuzNote
import com.wa.beastclient.domain.notes.LegacyNoteStore
import com.wa.beastclient.domain.notes.eligibleLegacyNotes
import com.wa.beastclient.domain.notes.legacyNotesNotInDrive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Foreground wake signal for personal Drive work; contains no entity, account, or credential data. */
internal object NotesPendingSync {
    val changes = MutableStateFlow(0L)
    fun changed() { changes.update { it + 1 } }
}

internal data class DriveRecord(val op: DriveOp, val pending: Boolean, val fileId: String? = null)
internal data class DriveRemoteFile(val id: String, val claimedOpId: String?)
internal data class DrivePage(val files: List<DriveRemoteFile>, val next: String?)
internal interface DriveJournal {
    /** All open handles of a persistent namespace share the same sync lock. */
    val synchronizationMutex: Mutex? get() = null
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
internal class DriveSync(private val journal: DriveJournal, private val mutex: Mutex = journal.synchronizationMutex ?: Mutex()) {
    suspend fun enqueue(op: DriveOp) = mutex.withLock {
        val old = journal.records().singleOrNull { it.op.opId == op.opId }
        if (old != null) {
            if (!old.op.sameContent(op)) throw DriveIntegrityException()
        } else journal.put(DriveRecord(op, pending = true))
    }

    /** Create a note with a stable editor ID. A retry cannot produce a second root. */
    suspend fun createCapturedNote(entityId: String, title: String, body: String,
                                   style: DriveNoteStyle, checkAccount: suspend () -> Unit) = mutex.withLock {
        currentCoroutineContext().ensureActive()
        checkAccount()
        val data = mapOf("title" to title, "body" to body)
        val history = journal.records().map(DriveRecord::op).filter { it.entityId == entityId }
        if (history.isNotEmpty()) {
            val previous = history.singleOrNull()
            if (previous?.kind != "note" || previous.deleted || previous.parents.isNotEmpty() ||
                previous.data != data || previous.noteStyle != style) throw DriveIntegrityException()
            return@withLock
        }
        require(title.isNotBlank() || body.isNotBlank())
        val op = DriveOp.create("note", entityId, data = data, noteStyle = style)
        currentCoroutineContext().ensureActive()
        checkAccount()
        journal.put(DriveRecord(op, pending = true))
    }

    suspend fun editFinance(remote: DriveRemote?, op: DriveOp, checkAccount: suspend () -> Unit) = editFinanceValidated(remote,op,checkAccount){}

    suspend fun editFinanceValidated(remote: DriveRemote?, op: DriveOp, checkAccount: suspend () -> Unit, validateAdditional:suspend (List<DriveRecord>)->Unit) = mutex.withLock {
        checkAccount()
        if (remote != null) syncLocked(remote, checkAccount)
        val latest = journal.records()
        validateFinanceEdit(latest, op)
        validateAdditional(latest)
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

    /** Global Kanban stage changes are structural writes. Pull every page and
     * validate fresh heads under the same owner lock before planning. */
    suspend fun syncSharedKanban(remote: DriveRemote, defaults: List<String>, checkAccount: suspend () -> Unit) = mutex.withLock {
        syncLocked(remote, checkAccount)
        val changes = planSharedKanban(journal.records().map(DriveRecord::op), defaults)
        for (op in changes) {
            currentCoroutineContext().ensureActive()
            checkAccount()
            journal.put(DriveRecord(op, pending = true))
        }
        if (changes.isNotEmpty()) syncLocked(remote, checkAccount)
    }

    /** Save the authoritative catalog and mirrors locally first. If remote
     * upload fails the next successful sync can repair any missing mirrors. */
    suspend fun editSharedKanban(remote: DriveRemote, defaults: List<String>, change: SharedKanbanChange,
                                expectedToken: Set<String>, checkAccount: suspend () -> Unit) = mutex.withLock {
        syncLocked(remote, checkAccount)
        val changes = planSharedKanban(journal.records().map(DriveRecord::op), defaults, change, expectedToken)
        for (op in changes) {
            currentCoroutineContext().ensureActive()
            checkAccount()
            journal.put(DriveRecord(op, pending = true))
        }
    }


    /** Same import transaction for the Notes pane and the foreground queue.
     * Pull remote history before adopting a legacy note, even on reconnect.
     */
    suspend fun syncNotesAndImportLegacy(
        remote: DriveRemote, localStore: LegacyNoteStore, profile: String, owner: String,
        pendingOnly: Boolean = false, checkAccount: suspend () -> Unit,
    ) = mutex.withLock {
        currentCoroutineContext().ensureActive()
        checkAccount()
        if (pendingOnly) {
            val before = journal.records()
            val eligible = eligibleLegacyNotes(localStore.load(profile).getOrThrow(), owner)
            if (!workspacePending(before) &&
                legacyNotesNotInDrive(eligible, before.map { it.op.entityId }.toSet()).isEmpty() &&
                eligible.none { it.driveOwner == null }) return@withLock
        }
        syncLocked(remote, checkAccount)
        currentCoroutineContext().ensureActive()
        checkAccount()
        // Read fresh after the pull. Claim only this profile's unbound eligible notes.
        val local = localStore.load(profile).getOrThrow()
        val claim = eligibleLegacyNotes(local, owner).filter { it.driveOwner == null }.map { it.id }.toSet()
        val claimed = if (claim.isEmpty()) local else localStore.update(profile) { rows ->
            val ownable = eligibleLegacyNotes(rows, owner).filter { it.driveOwner == null }.map { it.id }.toSet()
            rows.map { if (it.id in ownable && it.driveOwner == null) it.copy(driveOwner = owner) else it }
        }.getOrThrow()
        val known = journal.records().map { it.op.entityId }.toSet()
        val candidates = legacyNotesNotInDrive(eligibleLegacyNotes(claimed, owner).filter {
            it.driveOwner == owner
        }, known)
        for (note in candidates) {
            currentCoroutineContext().ensureActive()
            checkAccount()
            journal.put(DriveRecord(DriveOp.create("note", entityId = note.id,
                data = mapOf("title" to note.title, "body" to note.body),
                noteStyle = DriveNoteStyle(tone = note.tone, pinned = note.pinned)), pending = true))
        }
        if (candidates.isNotEmpty()) syncLocked(remote, checkAccount)
    }

    /** An open legacy editor may overlap an automatic migration. Never overwrite
     * an independently changed or deleted remote head with stale legacy text.
     */
    suspend fun editLegacyNote(localStore: LegacyNoteStore, profile: String, owner: String,
                               original: CajuzNote, data: Map<String, Any>?, style: DriveNoteStyle?,
                               checkAccount: suspend () -> Unit) = mutex.withLock {
        currentCoroutineContext().ensureActive()
        checkAccount()
        val history = journal.records().map(DriveRecord::op).filter { it.entityId == original.id }
        val nextStyle = style ?: DriveNoteStyle(tone = original.tone, pinned = original.pinned)
        if (history.isNotEmpty()) {
            val head = driveHeads(history).singleOrNull()?.singleOrNull()
            val originalData = mapOf("title" to original.title, "body" to original.body)
            val originalStyle = DriveNoteStyle(tone = original.tone, pinned = original.pinned)
            if (head == null || head.deleted || head.kind != "note" || head.data != originalData ||
                (head.noteStyle ?: DriveNoteStyle()) != originalStyle) throw DriveIntegrityException()
            checkAccount()
            journal.put(DriveRecord(DriveOp.create("note", original.id, listOf(head.opId), data,
                if (data == null) null else nextStyle), pending = true))
        } else {
            localStore.update(profile) { rows ->
                check(rows.any { it.id == original.id && (it.driveOwner == null || it.driveOwner == owner) &&
                    it.title == original.title && it.body == original.body &&
                    it.pinned == original.pinned && it.tone == original.tone })
                rows.mapNotNull { existing ->
                    if (existing.id != original.id) existing
                    else if (data == null) null
                    else existing.copy(title = data.getValue("title") as String,
                        body = data.getValue("body") as String, pinned = nextStyle.pinned,
                        updated = System.currentTimeMillis(), tone = nextStyle.tone)
                }
            }.getOrThrow()
        }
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
