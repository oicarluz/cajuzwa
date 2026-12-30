package com.wa.beastclient.ui.screens

import android.app.Activity
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.wa.beastclient.domain.google.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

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

@Composable
internal fun NotesVisibleBackupButton(enabled: Boolean, owner: GoogleOwner, ownerGuard: suspend () -> Boolean,
                                      snapshot: () -> List<BackupNote>) {
    val activity = LocalContext.current.googleActivity()
    val auth = remember(activity) { activity?.let(::GoogleAccess) }
    val scope = rememberCoroutineScope()
    val latestGuard by rememberUpdatedState(ownerGuard)
    var pending by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    suspend fun accept(authorization: AuthorizationResult) {
        val content = checkNotNull(pending)
        check(latestGuard())
        val access = checkNotNull(auth).verified(authorization, owner)
        uploadNotesVisibleBackup(access, content) { latestGuard() }
        result = R.string.carluz_notes_backup_saved
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { response ->
        scope.launch {
            try {
                if (response.resultCode == Activity.RESULT_OK && response.data != null) {
                    accept(checkNotNull(auth).resolve(checkNotNull(response.data)))
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { result = R.string.carluz_notes_backup_failed }
            finally { pending = null; working = false }
        }
    }
    TextButton(enabled = enabled && auth != null && !working && pending == null, onClick = { confirm = true }) {
        Text(stringResource(R.string.carluz_notes_backup))
    }
    if (result != 0) Text(stringResource(result), style = MaterialTheme.typography.bodySmall)
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.carluz_notes_backup)) },
        text = { Text(stringResource(R.string.carluz_notes_backup_explain)) },
        confirmButton = { TextButton(onClick = {
            confirm = false
            val notes = snapshot()
            if (notes.isEmpty()) { result = R.string.carluz_notes_backup_empty }
            else {
                pending = notesVisibleMarkdown(notes)
                result = 0
                working = true
                scope.launch {
                    var delegated = false
                    try {
                        check(latestGuard())
                        val authorization = checkNotNull(auth).requestSocial(owner)
                        if (authorization.hasResolution()) {
                            val intent = checkNotNull(authorization.pendingIntent)
                            launcher.launch(IntentSenderRequest.Builder(intent.intentSender).build())
                            delegated = true
                        } else accept(authorization)
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { result = R.string.carluz_notes_backup_failed }
                    finally { if (!delegated) { pending = null; working = false } }
                }
            }
        }) { Text(stringResource(R.string.carluz_notes_backup)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.common_cancel)) } },
    )
}
