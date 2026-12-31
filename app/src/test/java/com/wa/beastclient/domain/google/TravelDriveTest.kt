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

    @Test fun stopsUseSharedOrderedFixtureAndBlockIncompleteOrConflictingEdit() = runBlocking {
        val fixture = checkNotNull(javaClass.getResourceAsStream("/carluz-travel-stops.json"))
            .bufferedReader().use { JSONObject(it.readText()) }
        val first = DriveOp.read(fixture.getJSONObject("origin"))
        val reorder = DriveOp.read(fixture.getJSONObject("reorderedFromOtherClient"))
        val remove = DriveOp.read(fixture.getJSONObject("removedConcurrently"))
        assertTrue(reorder.sameContent(DriveOp.read(reorder.json())))
        val trip = DriveOp.read(fixture.getJSONObject("trip"))
        assertEquals(trip.entityId, first.entityId)
        assertEquals("travel-stops-1", DriveNamespace.TRAVEL_STOPS.schema)
        assertFalse(DriveNamespace.TRAVEL.accepts(first.kind))
        assertFalse(DriveNamespace.TRAVEL_STOPS.accepts(trip.kind))
        val otherTripId = DriveTrip("Outra viagem", "Recife", "Natal").operation().entityId
        val incomplete = projectDriveStops(listOf(DriveRecord(reorder, false)), trip.entityId)
        assertTrue(incomplete.incomplete)
        assertFalse(incomplete.editable)
        val journal = MemoryJournal()
        journal.put(DriveRecord(first, true))
        journal.put(DriveRecord(reorder, false))
        val group = projectDriveStops(journal.records(), trip.entityId)
        assertEquals(listOf("Fortaleza", "Recife"), group.versions.single().stops.map { it.place })
        assertTrue(group.versions.single().pending)
        assertTrue(projectDriveStops(journal.records(), otherTripId).versions.isEmpty())
        journal.put(DriveRecord(remove, false))
        val conflict = projectDriveStops(journal.records(), trip.entityId)
        assertEquals(2, conflict.versions.size)
        assertFalse(conflict.editable)
    }


    @Test fun rejectsMalformedStopsAndStopsTombstones() {
        val tripId = trip.operation().entityId
        val one = checkNotNull(DriveStop.draft("Recife"))
        assertThrows(DriveIntegrityException::class.java) {
            stopOrderOperation(tripId, null, listOf(one, one.copy(place = "Natal")))
        }
        assertThrows(DriveIntegrityException::class.java) {
            stopOrderOperation(tripId, null, listOf(one.copy(place = " Recife ")))
        }
        assertThrows(DriveIntegrityException::class.java) {
            DriveOp.create("tripStops", tripId, data = null)
        }
        assertThrows(DriveIntegrityException::class.java) {
            DriveOp.read(stopOrderOperation(tripId, null, listOf(one)).json().apply {
                getJSONObject("data").getJSONArray("stops").getJSONObject(0).put("photo", "no")
            })
        }
    }

    @Test fun timingValidatesOvernightAcrossOffsetsWithStrictCalendar() {
        val overnight = DriveLegTiming("origin", "destination", "2026-12-24T23:50", "-03:00",
            "2026-12-25T01:30", "-02:00")
        assertTrue(overnight.valid())
        assertTrue(overnight.copy(departLocal = "2024-02-29T23:59", arriveLocal = "2024-03-01T05:00").valid())
        assertFalse(overnight.copy(departLocal = "2025-02-29T23:59").valid())
        assertFalse(overnight.copy(departLocal = "0000-12-24T00:00").valid())
        assertFalse(overnight.copy(arriveLocal = "2026-12-25T24:00").valid())
        assertFalse(overnight.copy(arriveOffset = "+14:15").valid())
        assertFalse(overnight.copy(arriveOffset = "+01:10").valid())
        assertFalse(overnight.copy(arriveOffset = "-00:00").valid())
        assertFalse(overnight.copy(arriveLocal = "2026-12-25T00:50").valid()) // same UTC instant
        assertFalse(overnight.copy(from = "destination").valid())
        val tripId = trip.operation().entityId
        val op = timingOrderOperation(tripId, null, listOf(overnight))
        assertTrue(op.sameContent(DriveOp.read(op.json())))
        assertTrue(DriveNamespace.TRAVEL_TIMING.accepts(op.kind))
        assertFalse(DriveNamespace.TRAVEL_STOPS.accepts(op.kind))
        assertThrows(DriveIntegrityException::class.java) {
            timingOrderOperation(tripId, null, listOf(overnight, overnight))
        }
        assertThrows(DriveIntegrityException::class.java) {
            DriveOp.read(op.json().apply {
                getJSONObject("data").getJSONArray("legs").getJSONObject(0).put("hotel", "x")
            })
        }
    }

    @Test fun orderedStopIdsBindOnlyToCurrentAdjacentLegs() {
        val a = checkNotNull(DriveStop.draft("Recife"))
        val b = checkNotNull(DriveStop.draft("Natal"))
        val tripId = trip.operation().entityId
        val first = stopOrderOperation(tripId, null, listOf(a, b))
        val second = stopOrderOperation(tripId, first.opId, listOf(b, a))
        fun route(vararg ops: DriveOp) = travelRouteLegs(trip, projectDriveStops(ops.map { DriveRecord(it, false) }, tripId))
        assertEquals(listOf(DriveLegKey("origin", a.id), DriveLegKey(a.id, b.id), DriveLegKey(b.id, "destination")),
            route(first)?.map { it.key })
        assertFalse(DriveLegKey(a.id, b.id) in route(first, second).orEmpty().map { it.key })
        assertNull(route(second))
        assertNull(route(first, second, stopOrderOperation(tripId, first.opId, listOf(b))))
    }




    @Test fun allTravelNamespacesRoundTripExplicitMergeAndRejectIncompleteHistory() {
        val tripId = "cccccccc-cccc-cccc-cccc-cccccccccccc"
        for ((kind, field) in listOf("tripStops" to "stops", "tripTiming" to "legs", "tripAgenda" to "items")) {
            val data = mapOf(field to emptyList<Any>())
            val first = DriveOp.create(kind, tripId, emptyList(), data)
            val second = DriveOp.create(kind, tripId, emptyList(), data)
            val orphan = DriveOp.create(kind, tripId, listOf("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"), data)
            val rows = listOf(first, second).map { DriveRecord(it, pending = false) }
            val heads = listOf(first.opId, second.opId)
            assertTrue(runCatching {
                travelConflictOperation(rows + DriveRecord(orphan, false), kind, tripId, heads, first.opId)
            }.exceptionOrNull() is DriveTripStaleException)
            val merge = travelConflictOperation(rows, kind, tripId, heads, first.opId)
            val decoded = DriveOp.read(merge.json())
            assertTrue(merge.sameContent(decoded))
            assertEquals(decoded.opId, driveHeads(listOf(first, second, decoded)).single().single().opId)
        }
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
