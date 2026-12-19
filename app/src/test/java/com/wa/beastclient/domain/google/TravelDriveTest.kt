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

    @Test fun summaryChoosesOnlyCurrentRouteAndComparesUtcInstants() {
        val stop = DriveStop("one", "Escala")
        val route = DriveStopOrder(listOf(DriveStopVersion("route", listOf(stop), true)), false)
        val inProgress = DriveLegTiming("origin", stop.id,
            "2026-12-24T22:00", "-03:00", "2026-12-25T01:00", "-02:00")
        val next = DriveLegTiming(stop.id, "destination",
            "2026-12-25T01:50", "-02:00", "2026-12-25T03:00", "-03:00")
        val offRoute = DriveLegTiming("origin", "destination",
            "2026-12-24T23:00", "-03:00", "2026-12-25T05:00", "-02:00")
        val timing = DriveTimingOrder(listOf(DriveTimingVersion("hours", listOf(next, offRoute, inProgress), false)), false)
        val summary = projectTravelSummary(trip, route, timing, null,
            java.time.Instant.parse("2026-12-25T02:00:00Z"), false)
        assertEquals(listOf("Recife", "Escala", "Belém"), summary.waypoints)
        assertEquals(inProgress, summary.leg?.timing)
        assertTrue(summary.leg?.underway == true)
        assertTrue(summary.pending)
        assertEquals(TravelSummaryStatus.Missing, summary.agendaStatus)
        val afterArrival = projectTravelSummary(trip, route, timing, null,
            java.time.Instant.parse("2026-12-25T03:00:00Z"), false)
        assertEquals(next, afterArrival.leg?.timing)
        assertFalse(afterArrival.leg?.underway == true)
    }

    @Test fun summaryDoesNotGuessConflictsOrListPastAndRemovedAppointments() {
        val route = DriveStopOrder(listOf(DriveStopVersion("left", emptyList(), false),
            DriveStopVersion("right", emptyList(), false)), false)
        val values = listOf("check-in" to "destination", "removido" to "removed", "passado" to "origin").map { (id, location) ->
            DriveAgendaItem(id, location, "flightCheckIn", id, "", "",
                "2026-12-25T04:00", "-03:00", "", "", id == "passado")
        }
        val agenda = DriveAgendaVersions(listOf(DriveAgendaVersion("agenda", values, false)), false)
        val now = java.time.Instant.parse("2026-12-25T03:00:00Z")
        val summary = projectTravelSummary(trip, route, null, agenda, now, false)
        assertNull(summary.leg)
        assertNull(summary.waypoints)
        assertEquals(TravelSummaryStatus.Conflict, summary.routeStatus)
        assertEquals(listOf("check-in"), summary.appointments.map { it.id })
        assertEquals(TravelSummaryStatus.Incomplete,
            projectTravelSummary(trip, null, null, agenda.copy(incomplete = true), now, false).agendaStatus)
    }

    private val labels = TravelCopyLabels(
        "Trajeto", "Trechos programados", "Saída", "Chegada", "Próximos compromissos",
        "Alterações pendentes", "Dados indisponíveis", "Conflito não resolvido",
        "Dados incompletos", "Nenhum trecho programado", "Nenhum compromisso próximo",
    )

    @Test fun copyPreservesAllAdjacentTimesAndOmitsPrivateFields() {
        val stop = DriveStop("one", "Escala")
        val route = DriveStopOrder(listOf(DriveStopVersion("route", listOf(stop), false)), false)
        val first = DriveLegTiming("origin", stop.id,
            "2026-12-24T22:00", "-03:00", "2026-12-25T01:00", "-02:00")
        val second = DriveLegTiming(stop.id, "destination",
            "2026-12-25T01:50", "-02:00", "2026-12-25T03:00", "-03:00")
        val offRoute = DriveLegTiming("origin", "destination",
            "2026-12-24T23:00", "-03:00", "2026-12-25T05:00", "-02:00")
        val timing = DriveTimingOrder(listOf(DriveTimingVersion("hours", listOf(second, offRoute, first), false)), false)
        val items = (1..4).map { n ->
            DriveAgendaItem("c$n", "destination", "stay", "Compromisso $n", "Endereço privado", "https://example.com",
                "2026-12-25T0${n + 3}:00", "-03:00", "", "", false)
        }
        val agenda = DriveAgendaVersions(listOf(DriveAgendaVersion("agenda", items, false)), false)
        val summary = projectTravelSummary(trip, route, timing, agenda,
            java.time.Instant.parse("2026-12-25T03:00:00Z"), true)
        val copy = formatTravelSummaryCopy("Viagem a Belém", summary, labels)
        assertTrue(copy.startsWith("Viagem a Belém\nAlterações pendentes\n\nTrajeto\nRecife → Escala → Belém"))
        assertTrue(copy.contains("Recife → Escala\nSaída: 2026-12-24 22:00 (UTC-03:00)\nChegada: 2026-12-25 01:00 (UTC-02:00)"))
        assertTrue(copy.contains("Escala → Belém\nSaída: 2026-12-25 01:50 (UTC-02:00)"))
        assertTrue(copy.contains("Próximos compromissos\nCompromisso 1 · 2026-12-25 04:00 (UTC-03:00)"))
        assertFalse(copy.contains("Compromisso 4"))
        assertFalse(copy.contains("Recife → Belém"))
        assertFalse(copy.contains("Endereço privado"))
        assertFalse(copy.contains("https://"))
    }

    @Test fun copyMarksConflictsAndMissingDataWithoutGuessing() {
        val route = DriveStopOrder(listOf(DriveStopVersion("left", emptyList(), false),
            DriveStopVersion("right", emptyList(), false)), false)
        val summary = projectTravelSummary(trip, route, null, null, java.time.Instant.EPOCH, false)
        val copy = formatTravelSummaryCopy("Roteiro", summary, labels)
        assertTrue(copy.contains("Trajeto\nConflito não resolvido"))
        assertTrue(copy.contains("Trechos programados\nConflito não resolvido"))
        assertTrue(copy.contains("Próximos compromissos\nDados indisponíveis"))
        assertFalse(copy.contains("Recife"))
        assertFalse(copy.contains("Belém"))
    }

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
        assertFailsStale {
            DriveSync(journal).editStops(null, trip.entityId, reorder.opId, emptyList()) {}
        }
    }

    @Test fun offlineListChainingAndRetriesPreserveOrderAndKeepOneTrip() = runBlocking {
        val tripId = trip.operation().entityId
        val recife = checkNotNull(DriveStop.draft(" Recife "))
        val natal = checkNotNull(DriveStop.draft("Natal"))
        val client = MemoryJournal()
        val sync = DriveSync(client)
        sync.editStops(null, tripId, null, listOf(recife, natal)) {}
        val original = projectDriveStops(client.records(), tripId).versions.single()
        sync.editStops(null, tripId, original.opId, listOf(natal, recife)) {}
        val reordered = projectDriveStops(client.records(), tripId).versions.single()
        sync.editStops(null, tripId, reordered.opId, listOf(natal)) {}
        val removed = projectDriveStops(client.records(), tripId).versions.single()
        assertTrue(removed.pending)
        val drive = MemoryDrive()
        repeat(2) { sync.sync(drive) {} }
        assertEquals(3, drive.records.size)
        val otherClient = MemoryJournal()
        DriveSync(otherClient).sync(drive) {}
        val synced = projectDriveStops(otherClient.records(), tripId).versions.single()
        assertEquals(listOf(natal), synced.stops)
        assertFalse(synced.pending)
        assertEquals(removed.opId, synced.opId)
        sync.editStops(null, tripId, synced.opId, emptyList()) {}
        sync.sync(drive) {}
        val last = projectDriveStops(client.records(), tripId).versions.single()
        assertTrue(last.stops.isEmpty())
        assertFalse(last.pending)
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

    @Test fun timingOfflineRetryPreservesHiddenAndConcurrentLegRecords() = runBlocking {
        val tripId = trip.operation().entityId
        val stop = checkNotNull(DriveStop.draft("Recife"))
        val outbound = DriveLegTiming("origin", stop.id, "2026-12-24T23:00", "-03:00",
            "2026-12-25T01:30", "-03:00")
        val next = outbound.copy(from = stop.id, to = "destination", departLocal = "2026-12-25T04:00",
            arriveLocal = "2026-12-25T06:00")
        val journal = MemoryJournal()
        val sync = DriveSync(journal)
        sync.editTiming(null, tripId, null, outbound.key, outbound, {}, {})
        val first = projectDriveTiming(journal.records(), tripId).versions.single()
        assertTrue(first.pending)
        sync.editTiming(null, tripId, first.opId, next.key, next, {}, {})
        val second = projectDriveTiming(journal.records(), tripId).versions.single()
        assertEquals(setOf(outbound, next), second.legs.toSet())
        assertTrue(projectDriveTiming(journal.records(), trip.operation().entityId).versions.isEmpty())
        val drive = MemoryDrive()
        repeat(2) { sync.sync(drive) {} }
        assertEquals(2, drive.records.size)
        assertFalse(projectDriveTiming(journal.records(), tripId).versions.single().pending)
        val alternate = timingOrderOperation(tripId, first.opId, listOf(outbound))
        drive.create(drive.reserve(), alternate)
        sync.sync(drive) {}
        val conflict = projectDriveTiming(journal.records(), tripId)
        assertEquals(2, conflict.versions.size)
        assertFalse(conflict.editable)
        assertFailsStale { sync.editTiming(null, tripId, second.opId, outbound.key, null, {}, {}) }
    }

    @Test fun removingOneFlightAndHotelKeepsOtherTripDetailsAndRejectsStaleDeletes() = runBlocking {
        val tripId = trip.operation().entityId
        val hotelId = DriveAgendaItem.newId()
        val otherHotelId = DriveAgendaItem.newId()
        val outbound = mapOf("from" to "origin", "to" to "destination", "company" to "A", "details" to "123")
        val inbound = mapOf("from" to directReturnKey.from, "to" to directReturnKey.to, "company" to "B", "details" to "456")
        val selectedHotel = mapOf("itemId" to hotelId, "amountMinor" to 10000L, "currency" to "BRL")
        val otherHotel = mapOf("itemId" to otherHotelId, "amountMinor" to 20000L, "currency" to "BRL")
        val journal = MemoryJournal()
        val sync = DriveSync(journal)
        val initial = tripDetailsOperation(tripId, emptyList(), mapOf(
            "startDate" to "2026-12-24", "endDate" to "2026-12-27",
            "transports" to listOf(outbound, inbound), "hotels" to listOf(selectedHotel, otherHotel)))
        sync.enqueue(initial)
        sync.removeTripDetailsReference(tripId, listOf(initial.opId), leg = directReturnKey) {}
        val noReturn = tripDetailsHeads(journal.records(), tripId).single()
        assertEquals(listOf(outbound), noReturn.data?.get("transports"))
        assertEquals(listOf(selectedHotel, otherHotel), noReturn.data?.get("hotels"))
        assertFailsStale { sync.removeTripDetailsReference(tripId, listOf(initial.opId), hotelId = hotelId) {} }
        sync.removeTripDetailsReference(tripId, listOf(noReturn.opId), hotelId = hotelId) {}
        val result = tripDetailsHeads(journal.records(), tripId).single()
        assertEquals(listOf(otherHotel), result.data?.get("hotels"))
        assertEquals(listOf(outbound), result.data?.get("transports"))
        assertEquals("2026-12-24", result.data?.get("startDate"))
        assertEquals("2026-12-27", result.data?.get("endDate"))
    }

    private suspend fun assertFailsStale(block: suspend () -> Unit) {
        assertTrue(runCatching { block() }.exceptionOrNull() is DriveTripStaleException)
    }

    @Test fun conflictKeepsChosenDataAndAttachesAllHeadsWithoutErasingHistory() = runBlocking {
        val journal = MemoryJournal()
        val sync = DriveSync(journal)
        val root = DriveTrip("Roteiro", "Aracaju", "Belém").operation()
        val a = DriveTrip("Ida A", "Aracaju", "Belém").editOperation(root.entityId, root.opId)
        val b = DriveTrip("Ida B", "Recife", "Belém").editOperation(root.entityId, root.opId)
        listOf(root, a, b).forEach { sync.enqueue(it) }
        try {
            sync.resolveTravelConflict(null, "trip", root.entityId, listOf(a.opId, b.opId), b.opId) {
                error("Different account")
            }
            fail("Account guard must block resolution")
        } catch (_: IllegalStateException) {}
        assertEquals(3, journal.records().size)
        sync.resolveTravelConflict(null, "trip", root.entityId, listOf(b.opId, a.opId), b.opId) {}
        val rows = journal.records()
        assertEquals(4, rows.size)
        val selected = driveHeads(rows.map { it.op }).single().single()
        assertEquals(listOf(a.opId, b.opId).sorted(), selected.parents)
        assertEquals(b.data, selected.data)
        assertEquals(root.entityId, selected.entityId)
        assertTrue(projectDriveTrips(rows).single().versions.single().pending)
        assertEquals("Ida B", projectDriveTrips(rows).single().versions.single().trip?.title)
        assertTrue(runCatching {
            sync.resolveTravelConflict(null, "trip", root.entityId, listOf(a.opId, b.opId), a.opId) {}
        }.exceptionOrNull() is DriveTripStaleException)
        assertEquals(rows, journal.records())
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
