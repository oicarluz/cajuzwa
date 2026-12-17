package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.GoogleGmailSource
import com.wa.beastclient.domain.google.draftRecipient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun GoogleNewDraftDialog(source: GoogleGmailSource, onClose: () -> Unit, onSaved: () -> Unit,
    initialSubject: String = "", initialBody: String = "") {
    val scope = rememberCoroutineScope()
    var to by remember(source) { mutableStateOf("") }
    var subject by remember(source, initialSubject) { mutableStateOf(initialSubject) }
    var body by remember(source, initialBody) { mutableStateOf(initialBody) }
    var busy by remember(source) { mutableStateOf(false) }
    var uncertain by remember(source) { mutableStateOf(false) }
    val valid = draftRecipient(to) != null && subject.none(Char::isISOControl)
    AlertDialog(onDismissRequest = { if (!busy) onClose() },
        title = { Text(stringResource(R.string.cajuz_google_new_draft)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(to, { to = it.take(254) }, enabled = !busy && !uncertain,
                    label = { Text(stringResource(R.string.cajuz_google_draft_to)) }, singleLine = true)
                OutlinedTextField(subject, { subject = it.take(300) }, enabled = !busy && !uncertain,
                    label = { Text(stringResource(R.string.cajuz_google_draft_subject)) }, singleLine = true)
                OutlinedTextField(body, { body = it.take(24_000) }, enabled = !busy && !uncertain,
                    label = { Text(stringResource(R.string.cajuz_mail_reply_body)) }, minLines = 5)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (uncertain) Text(stringResource(R.string.cajuz_google_draft_uncertain), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !busy && !uncertain, onClick = {
                if (!busy && !uncertain) {
                    busy = true
                    scope.launch {
                        try { source.createDraft(to, subject, body); onSaved() }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { uncertain = true }
                        finally { busy = false }
                    }
                }
            }) { Text(stringResource(R.string.cajuz_google_save_draft)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text(stringResource(R.string.common_cancel)) } }
    )
}
