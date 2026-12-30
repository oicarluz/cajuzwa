package com.wa.beastclient.ui.screens

internal data class BackupNote(val id: String, val revision: String, val title: String, val body: String)

internal fun notesVisibleMarkdown(notes: List<BackupNote>): String = buildString {
    append("# Carluz — Backup de anotações\n\n")
    append("Cópia de segurança; não sincroniza alterações de volta ao aplicativo.\n\n")
    notes.sortedWith(compareBy(BackupNote::id, BackupNote::revision)).distinctBy { it.id to it.revision }.forEach { note ->
        append("## ").append(note.title.replace(Regex("[\\r\\n]"), " ").ifBlank { "Sem título" }).append("\n\n")
        append("Nota: ").append(note.id).append(" · Revisão: ").append(note.revision).append("\n\n")
        append(note.body).append("\n\n---\n\n")
    }
}

