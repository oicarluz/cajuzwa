package com.wa.beastclient.domain.google

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TravelAgendaTest {
    private val trip = "10000000-0000-4000-8000-000000000000"
    private fun item(name: String = "Hotel") = DriveAgendaItem(
        "20000000-0000-4000-8000-000000000000", "destination", "stay", name,
        "Rua A", "https://example.invalid/hotel", "2026-12-26T01:00", "-03:00",
        "", "", false,
    )

    @Test fun wireAndValidation() {
        val first = agendaOperation(trip, null, listOf(item()))
        val decoded = DriveOp.read(first.json())
        assertTrue(first.sameContent(decoded))
        assertEquals(listOf(item()), projectDriveAgenda(listOf(DriveRecord(decoded, true)), trip).versions.single().items)
        assertFalse(validDriveAgendaItem(item().copy(link = "https://user:pass@example.invalid")))
        assertFalse(validDriveAgendaItem(item().copy(link = "javascript:alert(1)")))
        assertFalse(validDriveAgendaItem(item().copy(startLocal = "2026-02-30")))
        assertFalse(validDriveAgendaItem(item().copy(startOffset = "-00:00")))
        assertFalse(validDriveAgendaItem(item().copy(endLocal = "2026-12-25", endOffset = "-03:00")))
        assertTrue(validDriveAgendaItem(item().copy(endLocal = "2026-12-26", endOffset = "-03:00")))
        assertTrue(runCatching { agendaOperation(trip, null, listOf(item(), item("Outro"))) }.exceptionOrNull() is DriveIntegrityException)
    }

    @Test fun dayOnlyBoundaryAndDoneItems() {
        val a = item()
        assertEquals(listOf(a), tripAgendaDays(listOf(a), Instant.parse("2026-12-27T02:59:59Z")).current)
        assertEquals(listOf(a), tripAgendaDays(listOf(a), Instant.parse("2026-12-27T03:00:00Z")).pastByDay["2026-12-26"])
        val overnight = a.copy(endLocal = "2026-12-27T01:00", endOffset = "+02:00")
        assertEquals(listOf(overnight), tripAgendaDays(listOf(overnight), Instant.parse("2026-12-26T23:00:00Z")).pastByDay["2026-12-27"])
        assertEquals(a, tripAgendaDays(listOf(a), Instant.parse("2026-12-26T03:59:59Z")).next)
        assertEquals(a, tripAgendaDays(listOf(a), Instant.parse("2026-12-26T04:00:00Z")).underway)
        val undated = a.copy(startLocal = "", startOffset = "", done = true)
        assertEquals(listOf(undated), tripAgendaDays(listOf(undated), Instant.EPOCH).pastByDay[""])
    }

    @Test fun encryptedJournalOperationsStayOnOwnTripAndNeverOverwriteConflicts() = runBlocking {
        val rows = linkedMapOf<String, DriveRecord>()
        val journal = object : DriveJournal {
            override fun records() = rows.values.toList()
            override fun put(record: DriveRecord) { rows[record.op.opId] = record }
        }
        val sync = DriveSync(journal)
        sync.editAgenda(null, trip, null, listOf(item())) {}
        val first = rows.values.single().op
        sync.editAgenda(null, trip, first.opId, listOf(item("Local"))) {}
        val local = projectDriveAgenda(journal.records(), trip).versions.single()
        assertTrue(local.pending)
        assertEquals("Local", local.items.single().title)
        val competing = agendaOperation(trip, first.opId, listOf(item("Remota")))
        journal.put(DriveRecord(competing, false))
        val conflict = projectDriveAgenda(journal.records(), trip)
        assertEquals(setOf("Local", "Remota"), conflict.versions.map { it.items.single().title }.toSet())
        assertFalse(conflict.editable)
        assertTrue(runCatching { sync.editAgenda(null, trip, local.opId, listOf(item("Não salvar"))) {} }.exceptionOrNull() is DriveTripStaleException)
        assertTrue(projectDriveAgenda(journal.records(), "10000000-0000-4000-8000-000000000001").versions.isEmpty())
    }
}
