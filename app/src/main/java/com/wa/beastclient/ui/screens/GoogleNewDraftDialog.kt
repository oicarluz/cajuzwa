package com.wa.beastclient.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun loadMailAttachments(context: Context, uris: List<Uri>, existing: List<GoogleMailAttachment>): List<GoogleMailAttachment> {
    require(uris.size + existing.size <= 10)
    val resolver = context.contentResolver
    var remaining = MAIL_ATTACHMENT_LIMIT - existing.sumOf { it.bytes.size }
    val added = mutableListOf<GoogleMailAttachment>()
    for (uri in uris) {
        require(uri.scheme == "content")
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) {
                if (!it.isNull(1)) require(it.getLong(1) in 0L..remaining.toLong())
                it.getString(0)
            } else null
        } ?: "attachment"
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        resolver.openInputStream(uri)?.use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                require(count <= remaining)
                out.write(buffer, 0, count)
                remaining -= count
            }
        } ?: error("Attachment unavailable")
        added.add(GoogleMailAttachment(name.take(180), resolver.getType(uri) ?: "application/octet-stream", out.toByteArray()))
    }
    return existing + added
}

@Composable
internal fun GoogleNewDraftDialog(source: GoogleGmailSource, onClose: () -> Unit, onSaved: () -> Unit,
    initialSubject: String = "", initialBody: String = "", profile: String = "") {
    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false, dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
            GoogleMailComposer(source, onClose, onSaved, initialSubject, initialBody, profile)
        }
    }
}

@Composable
private fun GoogleMailComposer(source: GoogleGmailSource, onClose: () -> Unit, onSaved: () -> Unit,
    initialSubject: String, initialBody: String, profile: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val app = context.applicationContext
    val activity = context.googleActivity()
    var to by remember(source) { mutableStateOf("") }
    var cc by remember(source) { mutableStateOf("") }
    var subject by remember(source, initialSubject) { mutableStateOf(initialSubject) }
    var body by remember(source, initialBody) { mutableStateOf(initialBody) }
    var attachments by remember(source) { mutableStateOf<List<GoogleMailAttachment>>(emptyList()) }
    var busy by remember(source) { mutableStateOf(false) }
    var attachmentError by remember(source) { mutableStateOf(false) }
    var uncertain by remember(source) { mutableStateOf(false) }
    var savedId by remember(source) { mutableStateOf<String?>(null) }
    var discardConfirm by remember(source) { mutableStateOf(false) }
    var sendConfirm by remember(source) { mutableStateOf(false) }
    var activeField by remember(source) { mutableStateOf("to") }
    var contactsAvailable by remember(source) { mutableStateOf(false) }
    var contactsFailed by remember(source) { mutableStateOf(false) }
    var results by remember(source) { mutableStateOf<List<GoogleMailContact>>(emptyList()) }
    val owner = source.googleOwner
    val binding = remember(profile) { if (profile.isBlank()) null else GoogleOwnerBinding(app, profile) }
    val auth = remember(activity) { activity?.let(::GoogleAccess) }
    val contacts = remember(binding, owner, auth) {
        if (binding == null || auth == null) null else GoogleMailContacts(owner) {
            val configured = binding.settings()
            check(configured?.owner?.subject == owner.subject && GoogleModule.CONTACTS in configured.modules)
            auth.verified(auth.request(GoogleModule.CONTACTS, owner), owner)
        }
    }
    LaunchedEffect(binding, owner) {
        try {
            val configured = binding?.settings()
            contactsAvailable = configured?.owner?.subject == owner.subject && GoogleModule.CONTACTS in configured.modules
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { contactsFailed = true }
    }
    val query = (if (activeField == "cc") cc else to).substringAfterLast(',').substringAfterLast(';').trim()
    LaunchedEffect(contacts, contactsAvailable, activeField, query) {
        results = emptyList()
        if (contactsAvailable && contacts != null && query.length >= 2) {
            delay(350)
            try { results = contacts.search(query); contactsFailed = false }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { contactsFailed = true }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty() && !busy && !uncertain) {
            busy = true
            attachmentError = false
            scope.launch {
                try { attachments = withContext(Dispatchers.IO) { loadMailAttachments(app, uris, attachments) } }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { attachmentError = true }
                finally { busy = false }
            }
        }
    }
    val validTo = draftRecipients(to)
    val validCc = draftRecipients(cc)
    val dirty = to.isNotBlank() || cc.isNotBlank() || subject.isNotBlank() || body.isNotBlank() || attachments.isNotEmpty()
    val valid = validTo != null && validCc != null && subject.none(Char::isISOControl)
    val canEdit = !busy && !uncertain
    fun close() {
        if (!busy) {
            if (dirty && !uncertain) discardConfirm = true else onClose()
        }
    }
    fun submit(send: Boolean) {
        if (!canEdit || !valid || !dirty || (send && validTo.isNullOrEmpty() && validCc.isNullOrEmpty())) return
        busy = true
        scope.launch {
            try {
                val id = source.createDraft(to, subject, body, cc, attachments)
                savedId = id
                if (send) source.sendDraft(id)
                onSaved()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { uncertain = true }
            finally { busy = false }
        }
    }
    BackHandler { close() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::close, enabled = !busy) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.cajuz_mail_back)) }
            Text(stringResource(R.string.cajuz_google_compose), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = canEdit && attachments.size < 10) {
                Icon(Icons.Rounded.AttachFile, stringResource(R.string.cajuz_google_attachment))
            }
            IconButton(onClick = { submit(false) }, enabled = canEdit && valid && dirty) {
                Icon(Icons.Rounded.Save, stringResource(R.string.cajuz_google_save_draft))
            }
            IconButton(onClick = { sendConfirm = true }, enabled = canEdit && valid && dirty && (!validTo.isNullOrEmpty() || !validCc.isNullOrEmpty())) {
                Icon(Icons.Rounded.Send, stringResource(R.string.cajuz_google_send))
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        HorizontalDivider()
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(to, { to = it.take(12_800); activeField = "to" }, enabled = canEdit,
                modifier = Modifier.fillMaxWidth().testTag("cajuz-compose-to").then(androidx.compose.ui.Modifier),
                label = { Text(stringResource(R.string.cajuz_google_draft_to)) }, maxLines = 3,
                isError = to.isNotBlank() && validTo == null)
            TextField(cc, { cc = it.take(12_800); activeField = "cc" }, enabled = canEdit,
                modifier = Modifier.fillMaxWidth().testTag("cajuz-compose-cc"),
                label = { Text("CC") }, maxLines = 3, isError = cc.isNotBlank() && validCc == null)
            if (canEdit && results.isNotEmpty()) {
                for (contact in results.take(8)) TextButton(onClick = {
                    val old = if (activeField == "cc") cc else to
                    val index = maxOf(old.lastIndexOf(','), old.lastIndexOf(';'))
                    val value = (if (index >= 0) old.substring(0, index + 1) + " " else "") + contact.address + ", "
                    if (activeField == "cc") cc = value else to = value
                    results = emptyList()
                }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(contact.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(contact.address, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (!contactsAvailable || contactsFailed) Text(stringResource(if (contactsFailed) R.string.cajuz_google_contacts_failed else R.string.cajuz_google_contacts_enable),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            TextField(subject, { subject = it.take(300) }, enabled = canEdit, modifier = Modifier.fillMaxWidth().testTag("cajuz-compose-subject"),
                label = { Text(stringResource(R.string.cajuz_google_draft_subject)) }, singleLine = true)
            TextField(body, { body = it.take(24_000) }, enabled = canEdit, modifier = Modifier.fillMaxWidth().testTag("cajuz-compose-body"),
                placeholder = { Text(stringResource(R.string.cajuz_mail_reply_body)) }, minLines = 10)
            for ((index, file) in attachments.withIndex()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AttachFile, null)
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${(file.bytes.size + 1023) / 1024} KB", style = MaterialTheme.typography.bodySmall)
                }
                IconButton(enabled = canEdit, onClick = { attachments = attachments.filterIndexed { n, _ -> n != index } }) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.cajuz_google_remove_attachment))
                }
            }
            if (attachmentError) Text(stringResource(R.string.cajuz_google_attachment_error), color = MaterialTheme.colorScheme.error)
            if (uncertain) Text(stringResource(if (savedId != null) R.string.cajuz_google_send_check else R.string.cajuz_google_draft_uncertain),
                color = MaterialTheme.colorScheme.error)
        }
    }
    if (discardConfirm) AlertDialog(onDismissRequest = { discardConfirm = false },
        title = { Text(stringResource(R.string.cajuz_google_discard_confirm)) },
        confirmButton = { TextButton(onClick = { discardConfirm = false; submit(false) }, enabled = valid) { Text(stringResource(R.string.cajuz_google_save_draft)) } },
        dismissButton = { Row {
            TextButton(onClick = { discardConfirm = false; onClose() }) { Text(stringResource(R.string.cajuz_google_discard)) }
            TextButton(onClick = { discardConfirm = false }) { Text(stringResource(R.string.common_cancel)) }
        } })
    if (sendConfirm) AlertDialog(onDismissRequest = { sendConfirm = false },
        title = { Text(stringResource(R.string.cajuz_google_send_confirm)) },
        confirmButton = { TextButton(onClick = { sendConfirm = false; submit(true) }) { Text(stringResource(R.string.cajuz_google_send)) } },
        dismissButton = { TextButton(onClick = { sendConfirm = false }) { Text(stringResource(R.string.common_cancel)) } })
}
