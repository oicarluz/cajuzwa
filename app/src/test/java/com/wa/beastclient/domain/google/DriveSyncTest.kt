package com.wa.beastclient.domain.google

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DriveSyncTest {
    private class Journal : DriveJournal {
        private val rows = linkedMapOf<String, DriveRecord>()
        override fun records() = rows.values.toList()
        override fun put(record: DriveRecord) { rows[record.op.opId] = record }
    }
    private class Cloud(private val omitList: Boolean = false) : DriveRemote {
        val files = linkedMapOf<String, DriveOp>()
        var reservations = 0
        var loseFirstResult = false
        override suspend fun list(page: String?): DrivePage {
            if (omitList) return DrivePage(emptyList(), null)
            val values = files.entries.map { DriveRemoteFile(it.key, it.value.opId) }
            return if (page == null && values.size > 1) DrivePage(values.take(1), "next")
                else DrivePage(if (page == null) values else values.drop(1), null)
        }
        override suspend fun fetch(fileId: String) = files.getValue(fileId)
        override suspend fun reserve() = "reserved-${++reservations}"
        override suspend fun create(fileId: String, op: DriveOp): Boolean {
            if (files.containsKey(fileId)) return false
            files[fileId] = op
            if (loseFirstResult) { loseFirstResult = false; throw IOException() }
            return true
        }
    }
    private fun note(title: String, previous: DriveOp? = null): DriveOp =
        if (previous == null) DriveOp.create("note", data = mapOf("title" to title, "body" to "Exemplo"))
        else DriveOp.create("note", previous.entityId, listOf(previous.opId),
            mapOf("title" to title, "body" to "Exemplo"))

    @Test fun deletingTripQueuesTombstoneAndSyncsWithoutRecreatingTrip() = runBlocking {
        val journal = Journal()
        val cloud = Cloud()
        val sync = DriveSync(journal)
        val trip = DriveTrip("Belém", "Aracaju", "Belém").operation()
        sync.enqueue(trip)
        sync.sync(cloud) {}
        sync.deleteTrip(null, trip.entityId, trip.opId) {}
        assertTrue(projectDriveTrips(journal.records()).isEmpty())
        assertTrue(journal.records().any { it.pending && it.op.deleted })
        sync.sync(cloud) {}
        val second = Journal()
        DriveSync(second).sync(cloud) {}
        assertTrue(projectDriveTrips(second.records()).isEmpty())
        assertTrue(second.records().any { it.op.deleted })
    }

    @Test fun staleTripCannotBeDeleted() = runBlocking {
        val journal = Journal()
        val sync = DriveSync(journal)
        val trip = DriveTrip("Belém", "Aracaju", "Belém").operation()
        sync.enqueue(trip)
        sync.editTrip(null, trip.entityId, trip.opId, DriveTrip("Férias", "Aracaju", "Belém")) {}
        assertTrue(runCatching { sync.deleteTrip(null, trip.entityId, trip.opId) {} }.exceptionOrNull() is DriveTripStaleException)
        assertEquals("Férias", projectDriveTrips(journal.records()).single().trip.title)
    }

    @Test fun directReturnKeepsOutboundTimingAndUsesCompatibleWireIds() = runBlocking {
        val trip = DriveTrip("Belém", "Aracaju", "Belém")
        val id = trip.operation().entityId
        val stopOrder = DriveStopOrder(emptyList(), false)
        val legs = travelRouteWithReturn(trip, stopOrder)!!
        assertEquals(listOf("Aracaju" to "Belém", "Belém" to "Aracaju"), legs.map { it.from to it.to })
        val outbound = DriveLegTiming("origin", "destination", "2026-12-24T08:00", "-03:00", "2026-12-24T12:00", "-03:00")
        val back = DriveLegTiming(directReturnKey.from, directReturnKey.to, "2026-12-27T12:00", "-03:00", "2026-12-27T16:00", "-03:00")
        assertTrue(back.valid())
        val op = timingOrderOperation(id, null, listOf(outbound, back))
        val projected = projectDriveTiming(listOf(DriveRecord(DriveOp.read(op.json()), true)), id)
        assertEquals(listOf(outbound, back), projected.versions.single().legs)
    }

    @Test fun kanbanMovePreservesCardContentAcrossSync() = runBlocking {
        val board = DriveOp.create("board", data = mapOf("title" to "Projetos"))
        val todo = DriveOp.create("column", data = mapOf("boardId" to board.entityId, "title" to "A fazer", "position" to 1024))
        val done = DriveOp.create("column", data = mapOf("boardId" to board.entityId, "title" to "Concluído", "position" to 2048))
        val card = DriveOp.create("card", data = mapOf("boardId" to board.entityId, "columnId" to todo.entityId,
            "title" to "Enviar proposta", "body" to "Revisar valores", "position" to 1024))
        val move = DriveOp.create("card", card.entityId, listOf(card.opId), card.data!! + mapOf("columnId" to done.entityId, "position" to 2048))
        val journal = Journal()
        val sync = DriveSync(journal)
        for (op in listOf(board, todo, done, card, move)) sync.enqueue(op)
        val cloud = Cloud()
        sync.sync(cloud) {}
        val restored = Journal()
        DriveSync(restored).sync(cloud) {}
        val result = driveHeads(restored.records().map(DriveRecord::op)).flatten().single { it.kind == "card" }
        assertEquals(done.entityId, result.data?.get("columnId"))
        assertEquals("Revisar valores", result.data?.get("body"))
    }

    @Test fun personalFinanceCannotBeSentThroughNotesTransport() = runBlocking {
        val entry = DriveOp.create("financeEntry", data = mapOf(
            "title" to "Cafe", "day" to "2026-12-18", "direction" to "expense", "cents" to "101"))
        assertTrue(entry.sameContent(DriveOp.read(entry.json())))
        val fileId = "not-a-real-file"
        assertTrue(runCatching { GoogleDriveTransport("unused").create(fileId, entry) }
            .exceptionOrNull() is DriveIntegrityException)
        assertTrue(runCatching { GoogleDriveTransport("unused", finance = true).create(fileId, note("test")) }
            .exceptionOrNull() is DriveIntegrityException)
    }

    @Test fun strictPayloadAndSharedFixture() {
        val raw = JSONObject("""{"schema":1,"opId":"cf22d680-3574-4782-9aab-9c2be8e8ca5e","entityId":"5038231c-b969-4af5-b622-4421d4775ab0","kind":"note","parents":[],"deleted":false,"data":{"title":"Anotação fictícia","body":"Texto de exemplo"}}""")
        val op = DriveOp.read(raw)
        assertTrue(op.sameContent(DriveOp.read(op.json())))
        raw.getJSONObject("data").put("color", JSONObject.NULL)
        assertThrows(DriveIntegrityException::class.java) { DriveOp.read(raw) }
    }

    @Test fun noteStyleRoundTripsAndKeepsChecklistTextCompatible() {
        val previous = note("Anotação anterior")
        assertNull(previous.noteStyle)
        val style = DriveNoteStyle(pinned = true, tone = "lilac")
        val revision = DriveOp.create(
            "note", previous.entityId, listOf(previous.opId), mapOf("title" to "Hoje", "body" to "- [x] Conferir"), style,
        )
        val copy = DriveOp.read(revision.json())
        assertEquals(style, copy.noteStyle)
        assertEquals("- [x] Conferir", copy.data?.get("body"))
        assertTrue(revision.sameContent(copy))
        assertEquals(revision.opId, driveHeads(listOf(previous, copy)).single().single().opId)
        val malformed = revision.json()
        malformed.getJSONObject("noteStyle").put("tone", "unknown")
        assertThrows(DriveIntegrityException::class.java) { DriveOp.read(malformed) }
    }

    @Test fun delayedParentAndConcurrentDeleteDoNotLoseEdit() {
        val base = note("Raiz")
        val edit = note("Edição", base)
        val deleted = DriveOp.create("note", base.entityId, listOf(base.opId), null)
        assertTrue(driveHeads(listOf(edit)).isEmpty())
        assertEquals(setOf(edit.opId, deleted.opId), driveHeads(listOf(edit, base, deleted)).single().map { it.opId }.toSet())
        val merged = DriveOp.create("note", base.entityId, listOf(edit.opId, deleted.opId), edit.data)
        assertEquals(merged.opId, driveHeads(listOf(merged, deleted, edit, base)).single().single().opId)
    }

    @Test fun interruptedResponseUsesSameFileAndConfirms409BeforeRemoval() = runBlocking {
        val journal = Journal()
        val remote = Cloud(omitList = true).apply { loseFirstResult = true }
        val op = note("Sem duplicatas")
        DriveSync(journal).enqueue(op)
        assertTrue(runCatching { DriveSync(journal).sync(remote) {} }.exceptionOrNull() is IOException)
        assertTrue(journal.records().single().pending)
        val id = journal.records().single().fileId
        assertNotNull(id)
        DriveSync(journal).sync(remote) {}
        assertFalse(journal.records().single().pending)
        assertEquals(id, remote.files.keys.single())
        assertEquals(1, remote.reservations)
    }

    @Test fun accountSwitchPreventsUploadAndPreservesLocalQueue() = runBlocking {
        val journal = Journal(); val remote = Cloud(); val sync = DriveSync(journal)
        sync.enqueue(note("Privado"))
        assertTrue(runCatching { sync.sync(remote) { error("Conta mudou") } }.isFailure)
        assertTrue(remote.files.isEmpty())
        assertTrue(journal.records().single().pending)
    }

    @Test fun rejectsDuplicateOperationWithDifferentContentAcrossPages() = runBlocking {
        val journal = Journal(); val remote = Cloud(); val sync = DriveSync(journal)
        val op = note("Original")
        remote.files["1"] = op
        val changed = op.json().also { it.getJSONObject("data").put("title", "Alterado") }
        remote.files["2"] = DriveOp.read(changed)
        assertTrue(runCatching { sync.sync(remote) {} }.exceptionOrNull() is DriveIntegrityException)
        assertTrue(journal.records().single().op.sameContent(op))
    }
}
