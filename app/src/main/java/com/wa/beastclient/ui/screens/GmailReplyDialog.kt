package com.wa.beastclient.ui.screens

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.mail.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private class AttachmentTooLarge : Exception()

private fun loadReplyAttachment(resolver: ContentResolver, uri: Uri): GmailAttachment {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    var name = "anexo"
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val label = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (label >= 0) name = replyAttachmentName(cursor.getString(label).orEmpty())
            val size = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (size >= 0 && !cursor.isNull(size) && cursor.getLong(size) > GMAIL_ATTACHMENT_LIMIT) throw AttachmentTooLarge()
        }
    }
    val bytes = resolver.openInputStream(uri)?.use { input ->
        val buffer = ByteArray(8192)
        val result = ByteArrayOutputStream()
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (result.size() + count > GMAIL_ATTACHMENT_LIMIT) throw AttachmentTooLarge()
            result.write(buffer, 0, count)
        }
        result.toByteArray()
    } ?: error("Attachment unavailable")
    require(bytes.isNotEmpty())
    return GmailAttachment(name, bytes)
}

@Composable
internal fun GmailReplyDialog(
    source: ImapMailSource,
    binding: String,
    original: MailHeader,
    onDismiss: () -> Unit,
    onAccepted: () -> Unit,
    onUncertain: () -> Unit,
) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    var body by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<GmailReplyTarget?>(null) }
    var attachment by remember { mutableStateOf<GmailAttachment?>(null) }
    var issue by remember { mutableStateOf<Int?>(null) }
    var loading by remember { mutableStateOf(true) }
    var picking by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    LaunchedEffect(binding, original.id) {
        try { target = source.prepareGmailReply(binding, original.id) }
        catch (e: CancellationException) { throw e }
        catch (e: MailException) {
            issue = if (e.problem == MailProblem.AUTH) R.string.cajuz_mail_auth_error else R.string.cajuz_mail_reply_unavailable
        } catch (_: Exception) { issue = R.string.cajuz_mail_reply_unavailable }
        finally { loading = false }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && !sending) {
            picking = true; issue = null; attachment = null
            scope.launch {
                try { attachment = withContext(Dispatchers.IO) { loadReplyAttachment(resolver, uri) } }
                catch (e: CancellationException) { throw e }
                catch (_: AttachmentTooLarge) { issue = R.string.cajuz_mail_attach_large }
                catch (_: Exception) { issue = R.string.cajuz_mail_attach_failed }
                finally { picking = false }
            }
        }
    }
    val resolved = target
    AlertDialog(
        onDismissRequest = { if (!sending && !picking) onDismiss() },
        title = { Text(stringResource(R.string.cajuz_mail_reply)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (resolved != null) {
                    Text(stringResource(R.string.cajuz_mail_reply_from, resolved.from), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.cajuz_mail_reply_to, resolved.to), style = MaterialTheme.typography.bodySmall)
                    Text(resolved.subject, style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(body, { body = it.take(24_000) }, Modifier.fillMaxWidth(),
                        enabled = !sending, label = { Text(stringResource(R.string.cajuz_mail_reply_body)) }, minLines = 3)
                    if (attachment == null) TextButton(enabled = !sending && !picking, onClick = {
                        runCatching { pick.launch("*/*") }.onFailure { issue = R.string.cajuz_mail_attach_failed }
                    }) { Text(stringResource(R.string.cajuz_mail_attach)) }
                    attachment?.let { file ->
                        Row {
                            Text(file.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            TextButton(onClick = { attachment = null }, enabled = !sending) {
                                Text(stringResource(R.string.cajuz_mail_remove_attachment))
                            }
                        }
                    }
                }
                issue?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                if (loading || picking || sending) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !sending && !picking) { Text(stringResource(R.string.common_cancel)) } },
        confirmButton = {
            TextButton(enabled = resolved != null && body.isNotBlank() && issue != R.string.cajuz_mail_attach_large &&
                issue != R.string.cajuz_mail_attach_failed && !sending && !picking, onClick = {
                val recipient = resolved ?: return@TextButton
                if (sending || picking) return@TextButton
                val text = body
                val file = attachment
                sending = true; issue = null
                scope.launch {
                    try {
                        when (source.sendGmailReply(recipient, text, file)) {
                            GmailSendResult.ACCEPTED -> onAccepted()
                            GmailSendResult.UNCERTAIN -> onUncertain()
                            GmailSendResult.AUTH_FAILED -> issue = R.string.cajuz_mail_auth_error
                            GmailSendResult.UNAVAILABLE -> issue = R.string.cajuz_mail_send_failed
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { issue = R.string.cajuz_mail_reply_unavailable }
                    finally { sending = false }
                }
            }) { Text(stringResource(R.string.common_send)) }
        },
    )
}
