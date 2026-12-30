package com.wa.beastclient.ui.screens
import org.junit.Assert.*
import org.junit.Test
class NotesVisibleBackupTest {
    @Test fun snapshotKeepsCompetingVersionsAndDeduplicates() {
        val one=BackupNote("n","a","Título\nLinha","- [x] feito\ntexto")
        val two=one.copy(revision="b",body="outro")
        val output=notesVisibleMarkdown(listOf(two,one,one))
        assertTrue(output.contains("## Título Linha"))
        assertEquals(1,Regex("Revisão: a").findAll(output).count())
        assertTrue(output.contains("Revisão: b"))
        assertTrue(output.contains("- [x] feito\ntexto"))
    }
}
