package com.wa.beastclient.domain.google

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteWorkspaceTest {
    private val workspaceA = "b78179d1-25a4-4d38-8a00-bb997073b693"
    private val workspaceB = "c46eba14-9e47-4251-910a-9498027cda36"

    private fun root(workspace: String? = null) =
        DriveOp.create("note", data = mapOf("title" to "Nota", "body" to "Conteúdo"),
            noteWorkspace = workspace)

    private fun revision(vararg parents: DriveOp, workspace: String? = null) =
        DriveOp.create("note", parents.first().entityId, parents.map(DriveOp::opId),
            mapOf("title" to "Nota editada", "body" to "Revisão"), noteWorkspace = workspace)

    @Test fun topLevelMetadataRoundTripsWithoutChangingContract() {
        val note = root(workspaceA)
        val raw = note.json()
        assertEquals(workspaceA, raw.getString("noteWorkspace"))
        assertEquals(setOf("title", "body"), raw.getJSONObject("data").keys().asSequence().toSet())
        assertEquals(1, raw.getInt("schema"))
        val read = DriveOp.read(JSONObject(raw.toString()))
        assertEquals(workspaceA, read.noteWorkspace)
        assertTrue(note.sameContent(read))
        assertFalse(root().json().has("noteWorkspace"))
        assertEquals("", root("").json().getString("noteWorkspace"))
        assertFalse(note.sameContent(DriveOp.read(JSONObject(raw.toString()).put("noteWorkspace", workspaceB))))
    }

    @Test fun rejectsMalformedMetadataAndNonNotePayloads() {
        val valid = root(workspaceA).json()
        listOf("Nome do cliente", "not-a-uuid", 42, JSONObject.NULL).forEach { value ->
            assertTrue(runCatching { DriveOp.read(JSONObject(valid.toString()).put("noteWorkspace", value)) }
                .exceptionOrNull() is DriveIntegrityException)
        }
        val board = DriveOp.create("board", data = mapOf("title" to "Espaço")).json()
        assertTrue(runCatching { DriveOp.read(board.put("noteWorkspace", workspaceA)) }
            .exceptionOrNull() is DriveIntegrityException)
        val removed = DriveOp.create("note", data = null).json()
        assertTrue(runCatching { DriveOp.read(removed.put("noteWorkspace", workspaceA)) }
            .exceptionOrNull() is DriveIntegrityException)
    }

    @Test fun ordinaryLegacyEditsInheritAndExplicitClearingPersists() {
        val tagged = root(workspaceA)
        val legacy = revision(tagged) // Old Web/Android write no top-level metadata.
        val edited = revision(legacy)
        val cleared = revision(edited, workspace = "")
        val legacyAfterClear = revision(cleared)
        val moved = revision(legacyAfterClear, workspace = workspaceB)
        val all = listOf(tagged, legacy, edited, cleared, legacyAfterClear, moved)
        val parsed = all.map { DriveOp.read(JSONObject(it.json().toString())) }
        val index = NoteWorkspaceIndex(parsed)
        assertNull(legacy.noteWorkspace)
        assertEquals(workspaceA, index.workspaceOf(edited))
        assertNull(index.workspaceOf(cleared))
        assertFalse(index.resolve(cleared).ambiguous)
        assertNull(index.workspaceOf(legacyAfterClear))
        assertEquals(workspaceB, index.workspaceOf(moved))
        assertEquals(workspaceB, noteWorkspaceOf(driveHeads(parsed).single().single(), parsed))
    }

    @Test fun legacyConflictMergeDoesNotInventAnAssignment() {
        val initial = root(workspaceA)
        val bodyEdit = revision(initial)
        val retagged = revision(initial, workspace = workspaceB)
        val mergedWithoutMetadata = revision(bodyEdit, retagged)
        val resolved = revision(mergedWithoutMetadata, workspace = workspaceA)
        val history = listOf(initial, bodyEdit, retagged, mergedWithoutMetadata, resolved)
        val index = NoteWorkspaceIndex(history)
        val disputed = index.resolve(mergedWithoutMetadata)
        assertEquals(setOf(workspaceA, workspaceB), disputed.candidates)
        assertTrue(disputed.ambiguous)
        assertNull(disputed.workspaceId)
        assertTrue(index.referencesWorkspace(workspaceA, listOf(mergedWithoutMetadata)))
        assertTrue(index.referencesWorkspace(workspaceB, listOf(mergedWithoutMetadata)))
        assertEquals(workspaceA, index.workspaceOf(resolved))
        assertFalse(index.referencesWorkspace(workspaceB, listOf(resolved)))

        val same1 = revision(initial)
        val same2 = revision(initial)
        val sameMerge = revision(same1, same2)
        assertEquals(workspaceA, noteWorkspaceOf(sameMerge, listOf(initial, same1, same2, sameMerge)))

        val plain = revision(initial, workspace = "")
        val disagreement = revision(bodyEdit, plain)
        val plainIndex = NoteWorkspaceIndex(listOf(initial, bodyEdit, plain, disagreement))
        assertTrue(plainIndex.resolve(disagreement).ambiguous)
        assertEquals(setOf(workspaceA, null), plainIndex.resolve(disagreement).candidates)
    }

    @Test fun incompleteAndDeletedHistoryCannotInventLiveWorkspace() {
        val initial = root(workspaceA)
        val missing = DriveOp.create("note", initial.entityId,
            listOf(initial.opId, UUID.randomUUID().toString()), mapOf("title" to "Nota", "body" to "Incompleta"))
        val removed = DriveOp.create("note", initial.entityId, listOf(initial.opId), data = null)
        val index = NoteWorkspaceIndex(listOf(initial, missing, removed))
        assertTrue(index.resolve(missing).ambiguous)
        assertNull(index.resolve(missing).workspaceId)
        assertTrue(index.referencesWorkspace(workspaceA, listOf(missing)))
        assertFalse(index.referencesWorkspace(workspaceA, listOf(removed)))
        assertNull(index.workspaceOf(root(workspaceA)))
    }
}
