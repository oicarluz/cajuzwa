package com.wa.beastclient.domain.google

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TravelDriveTest {
    private val trip = DriveTrip("Belém", "Recife", "Belém")

    @Test fun sharedWireFixtureRoundTrips() {
        val fixture = JSONObject("""{"schema":1,"opId":"cf22d680-3574-4782-9aab-9c2be8e8ca5e","entityId":"5038231c-b969-4af5-b622-4421d4775ab0","kind":"trip","parents":[],"deleted":false,"data":{"title":"Belém","origin":"Recife","destination":"Belém"}}""")
        val op = DriveOp.read(fixture)
        assertTrue(op.sameContent(DriveOp.read(op.json())))
        assertEquals(trip, projectDriveTrips(listOf(DriveRecord(op, false))).single().trip)
        fixture.getJSONObject("data").put("notes", "")
        assertThrows(DriveIntegrityException::class.java) { DriveOp.read(fixture) }
    }

    @Test fun draftTrimsAndValidatesJsUtf16Limits() {
        assertEquals(trip, DriveTrip.draft("\u00a0Belém\ufeff", " Recife ", "Belém\n"))
        assertNull(DriveTrip.draft("", "Recife", "Belém"))
        assertNull(DriveTrip.draft("Belém", "Recife", " "))
        assertNotNull(DriveTrip.draft("😀".repeat(80), "Recife", "Belém"))
        assertNull(DriveTrip.draft("😀".repeat(81), "Recife", "Belém"))
        assertThrows(DriveIntegrityException::class.java) { trip.copy(origin = " Recife ").operation() }
    }

    @Test fun privateTripAndOtherNamespacesRejectMixingBeforeNetwork() = runBlocking {
        val op = trip.operation()
        val note = DriveOp.create("note", data = mapOf("title" to "", "body" to ""))
        assertEquals("travel-1", DriveNamespace.TRAVEL.schema)
        assertTrue(runCatching { GoogleDriveTransport("unused").create("test", op) }
            .exceptionOrNull() is DriveIntegrityException)
        assertTrue(runCatching { GoogleDriveTransport("unused", finance = true).create("test", op) }
            .exceptionOrNull() is DriveIntegrityException)
        assertTrue(runCatching { GoogleDriveTransport("unused", travel = true).create("test", note) }
            .exceptionOrNull() is DriveIntegrityException)
        assertThrows(DriveIntegrityException::class.java) { projectDriveTrips(listOf(DriveRecord(note, false))) }
        Unit
    }

    @Test fun journalUploadsAndSecondClientReadsExactlyOnce() = runBlocking {
        val android = MemoryJournal()
        val web = MemoryJournal()
        val anotherAccount = MemoryDrive()
        val drive = MemoryDrive()
        val op = trip.operation()
        DriveSync(android).enqueue(op)
        assertTrue(projectDriveTrips(android.records()).single().pending)
        DriveSync(android).sync(drive) {}
        DriveSync(android).sync(drive) {}
        DriveSync(web).sync(drive) {}
        DriveSync(web).sync(drive) {}
        assertFalse(projectDriveTrips(android.records()).single().pending)
        assertEquals(trip, projectDriveTrips(web.records()).single().trip)
        assertEquals(1, drive.records.size)
        val outsider = MemoryJournal()
        DriveSync(outsider).sync(anotherAccount) {}
        assertTrue(projectDriveTrips(outsider.records()).isEmpty())
    }

    @Test fun androidAndWebEditsKeepOneStableTrip() = runBlocking {
        val android = MemoryJournal()
        val drive = MemoryDrive()
        val sync = DriveSync(android)
        val original = DriveTrip("Roteiro", "Aracaju", "Belém").operation()
        val androidEdit = DriveTrip("Roteiro", "Recife", "Belém")
        sync.enqueue(original)
        sync.sync(drive) {}
        sync.editTrip(drive, original.entityId, original.opId, androidEdit) {}
        val queued = android.records().single { it.pending }.op
        assertEquals(original.entityId, queued.entityId)
        assertNotEquals(original.opId, queued.opId)
        assertEquals(listOf(original.opId), queued.parents)
        sync.sync(drive) {}

        val webEdit = DriveOp.read(JSONObject("""{"schema":1,"opId":"7ab6771a-4578-44ba-af65-a428541a026e","entityId":"${original.entityId}","kind":"trip","parents":["${queued.opId}"],"deleted":false,"data":{"title":"Roteiro","origin":"Recife","destination":"Fortaleza"}}"""))
        drive.create(drive.reserve(), webEdit)
        sync.sync(drive) {}
        sync.sync(drive) {}
        val result = projectDriveTrips(android.records()).single()
        assertEquals(original.entityId, result.key)
        assertEquals(webEdit.opId, result.editableVersion?.key)
        assertEquals(androidEdit.copy(destination = "Fortaleza"), result.trip)
        assertEquals(3, drive.records.size)
        val reversed = projectDriveTrips(listOf(DriveRecord(webEdit, false), DriveRecord(queued, false)))
        assertTrue(reversed.isEmpty())
    }

    @Test fun staleEditRejectedAndConflictingVersionsRetained() = runBlocking {
        val journal = MemoryJournal()
        val drive = MemoryDrive()
        val sync = DriveSync(journal)
        val original = trip.operation()
        sync.enqueue(original)
        sync.sync(drive) {}
        val webBranch = trip.copy(origin = "Natal").editOperation(original.entityId, original.opId)
        drive.create(drive.reserve(), webBranch)
        val stale = runCatching { sync.editTrip(drive, original.entityId, original.opId, trip.copy(title = "Nova")) {} }
        assertTrue(stale.exceptionOrNull() is DriveTripStaleException)
        assertEquals(webBranch.opId, projectDriveTrips(journal.records()).single().editableVersion?.key)
        assertEquals(2, drive.records.size)
        assertFalse(journal.records().any { it.pending })

        val racingBranch = trip.copy(origin = "Aracaju").editOperation(original.entityId, original.opId)
        drive.create(drive.reserve(), racingBranch)
        sync.sync(drive) {}
        val conflict = projectDriveTrips(journal.records()).single()
        assertTrue(conflict.conflict)
        assertNull(conflict.editableVersion)
        assertEquals(setOf(webBranch.opId, racingBranch.opId), conflict.versions.map { it.key }.toSet())
        val rejected = runCatching { sync.editTrip(drive, original.entityId, webBranch.opId, trip) {} }
        assertTrue(rejected.exceptionOrNull() is DriveTripStaleException)
        assertEquals(3, drive.records.size)
    }

    @Test fun offlineEditsSurviveRestartAndReconnectionWithoutDuplicateTrips() = runBlocking {
        val file = java.io.File.createTempFile("carluz-travel", ".json")
        try {
            val journal = FileJournal(file)
            val drive = MemoryDrive()
            val original = trip.operation()
            val first = trip.copy(origin = "Aracaju")
            val last = first.copy(destination = "Fortaleza")
            val sync = DriveSync(journal)
            sync.enqueue(original)
            sync.sync(drive) {}
            sync.editTrip(null, original.entityId, original.opId, first) {}
            val firstQueued = projectDriveTrips(journal.records()).single().editableVersion!!
            assertTrue(firstQueued.pending)
            sync.editTrip(null, original.entityId, firstQueued.key, last) {}
            val restarted = FileJournal(file)
            val local = projectDriveTrips(restarted.records()).single()
            assertEquals(last, local.trip)
            assertTrue(local.pending)
            assertEquals(1, drive.records.size)
            assertEquals(listOf(firstQueued.key), restarted.records().single { it.op.opId == local.editableVersion!!.key }.op.parents)

            val reopened = DriveSync(restarted)
            reopened.sync(drive) {}
            reopened.sync(drive) {}
            val web = MemoryJournal()
            DriveSync(web).sync(drive) {}
            assertEquals(3, drive.records.size)
            assertFalse(projectDriveTrips(restarted.records()).single().pending)
            assertEquals(last, projectDriveTrips(web.records()).single().trip)
            assertEquals(original.entityId, projectDriveTrips(web.records()).single().key)
        } finally { file.delete() }
    }

    @Test fun offlineEditKeepsBothBranchesAndRefusesAChangedBinding() = runBlocking {
        val journal = MemoryJournal()
        val sync = DriveSync(journal)
        val original = trip.operation()
        val drive = MemoryDrive()
        sync.enqueue(original)
        sync.sync(drive) {}

        val forbidden = runCatching {
            sync.editTrip(null, original.entityId, original.opId, trip.copy(origin = "Natal")) {
                error("Google binding no longer active")
            }
        }
        assertTrue(forbidden.isFailure)
        assertFalse(journal.records().any { it.pending })

        val offlineDraft = trip.copy(destination = "Fortaleza")
        sync.editTrip(null, original.entityId, original.opId, offlineDraft) {}
        val stale = runCatching {
            sync.editTrip(null, original.entityId, original.opId, trip.copy(title = "Antigo")) {}
        }
        assertTrue(stale.exceptionOrNull() is DriveTripStaleException)
        val webDraft = trip.copy(origin = "Aracaju")
        drive.create(drive.reserve(), webDraft.editOperation(original.entityId, original.opId))
        val anotherAccount = MemoryDrive()
        val abandoned = runCatching { sync.sync(anotherAccount) { error("Google binding no longer active") } }
        assertTrue(abandoned.isFailure)
        assertTrue(anotherAccount.records.isEmpty())
        assertTrue(projectDriveTrips(journal.records()).single().pending)

        DriveSync(journal).sync(drive) {}
        val after = projectDriveTrips(journal.records()).single()
        assertTrue(after.conflict)
        assertFalse(after.pending)
        assertNull(after.editableVersion)
        assertEquals(setOf(offlineDraft, webDraft), after.versions.map { it.trip }.toSet())
        assertEquals(3, drive.records.size)
    }

    @Test fun headStaysPendingWhenAnAncestorIsNotConfirmed() {
        val original = trip.operation()
        val head = trip.copy(origin = "Aracaju").editOperation(original.entityId, original.opId)
        val state = projectDriveTrips(listOf(DriveRecord(head, false), DriveRecord(original, true))).single()
        assertEquals(head.opId, state.editableVersion?.key)
        assertTrue(state.pending)
    }

    /** Exercise rehydration with a new instance and real serialization, without Android Keystore. */
    private class FileJournal(private val file: java.io.File) : DriveJournal {
        override fun records(): List<DriveRecord> {
            val contents = file.readText()
            if (contents.isEmpty()) return emptyList()
            val rows = org.json.JSONArray(contents)
            return (0 until rows.length()).map { index ->
                val row = rows.getJSONObject(index)
                DriveRecord(DriveOp.read(row.getJSONObject("op")), row.getBoolean("pending"), row.opt("fileId") as? String)
            }
        }
        override fun put(record: DriveRecord) {
            val merged = records().associateBy { it.op.opId } + (record.op.opId to record)
            val rows = org.json.JSONArray()
            for (row in merged.values) rows.put(JSONObject().put("op", row.op.json())
                .put("pending", row.pending).put("fileId", row.fileId ?: JSONObject.NULL))
            file.writeText(rows.toString())
        }
    }

    private class MemoryJournal : DriveJournal {
        private val rows = linkedMapOf<String, DriveRecord>()
        override fun records() = rows.values.toList()
        override fun put(record: DriveRecord) { rows[record.op.opId] = record }
    }

    private class MemoryDrive : DriveRemote {
        val records = linkedMapOf<String, DriveOp>()
        private var reserved = 0
        override suspend fun list(page: String?) =
            DrivePage(records.map { DriveRemoteFile(it.key, it.value.opId) }, null)
        override suspend fun fetch(fileId: String) = records.getValue(fileId)
        override suspend fun reserve() = "fake-${++reserved}"
        override suspend fun create(fileId: String, op: DriveOp) =
            records.putIfAbsent(fileId, DriveOp.read(op.json())) == null
    }
}
