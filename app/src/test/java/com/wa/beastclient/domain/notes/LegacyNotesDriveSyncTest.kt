package com.wa.beastclient.domain.notes

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID
import com.wa.beastclient.ui.screens.noteToChecklist
import com.wa.beastclient.ui.screens.noteIsChecklist

class LegacyNotesDriveSyncTest {
    private fun note(title: String = "Test", owner: String? = null) =
        CajuzNote(UUID.randomUUID().toString(), title, "", true, 0L, owner)

    @Test fun migrationNeverExposesAnAdoptedNoteToAnotherGoogleAccount() {
        val first = note(owner = "a")
        val second = note(owner = "b")
        val fresh = note()
        assertEquals(listOf(first, fresh), eligibleLegacyNotes(listOf(first, second, fresh, note(" ")), "a"))
    }

    @Test fun historyIncludingTombstonesAndQueuedOperationsSuppressesTheLegacyDuplicate() {
        val alreadyKnown = note()
        val fresh = note()
        assertEquals(listOf(fresh), legacyNotesNotInDrive(listOf(alreadyKnown, fresh), setOf(alreadyKnown.id)))
    }
    @Test fun convertsTextWithoutRemovingExistingCheckedItems() {
        val list = noteToChecklist("Primeiro\n- [x] Segundo")
        assertEquals("- [ ] Primeiro\n- [x] Segundo", list)
        assertEquals(true, noteIsChecklist(list))
    }
}
