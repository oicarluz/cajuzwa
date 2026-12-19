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
