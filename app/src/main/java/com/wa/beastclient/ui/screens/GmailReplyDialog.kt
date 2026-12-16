package com.wa.beastclient.ui.screens

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.Alignment
import com.wa.beastclient.ui.theme.LocalWaColors
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.mail.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
internal fun GmailReplyBar(
    source: ImapMailSource,
    binding: String,
    original: MailHeader,
    drafts: MailReplyDrafts? = null,
    explicitReply: Boolean = false,
    onDismiss: () -> Unit,
    onAccepted: (String) -> Unit,
    onSendingChanged: (Boolean) -> Unit,
    onUncertain: () -> Unit,
) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    var body by remember { mutableStateOf("") }
    var edited by remember { mutableStateOf(false) }
    LaunchedEffect(drafts, binding, original.id) {
        val previous = drafts?.read(binding, original.id)
        if (!edited && previous != null) body = previous
    }
    LaunchedEffect(body, edited) {
        if (edited && drafts != null) {
            delay(300)
            drafts.enqueue(binding, original.id, body)
        }
    }
    DisposableEffect(drafts, binding, original.id) {
        onDispose {
            if (edited) drafts?.enqueue(binding, original.id, body)
        }
    }
    var target by remember { mutableStateOf<GmailReplyTarget?>(null) }
    var attachment by remember { mutableStateOf<GmailAttachment?>(null) }
    var issue by remember { mutableStateOf<Int?>(null) }
    var active by remember { mutableStateOf(explicitReply) }
    var loading by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var picking by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    LaunchedEffect(binding, original.id, active, retry) {
        if (!active || target != null) return@LaunchedEffect
        loading = true
        issue = null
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
    val colors = LocalWaColors.current
    BackHandler(enabled = explicitReply) { if (!sending && !picking) onDismiss() }
    Surface(color = colors.appSurface, contentColor = colors.textPrimary) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (active) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    if (resolved != null) {
                        Text(resolved.subject, style = MaterialTheme.typography.titleSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.cajuz_mail_reply_from, resolved.from),
                            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.cajuz_mail_reply_to, resolved.to),
                            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else Text(stringResource(R.string.cajuz_mail_reply))
                }
                if (explicitReply) IconButton(onClick = onDismiss, enabled = !sending && !picking) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.common_cancel))
                }
            }
            issue?.let {
                Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            attachment?.let { file ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(file.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { attachment = null }, enabled = !sending) {
                        Text(stringResource(R.string.cajuz_mail_remove_attachment))
                    }
                }
            }
            if (loading || picking || sending) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (active && resolved == null && !loading && issue != null) {
                TextButton(onClick = { retry++ }) { Text(stringResource(R.string.cajuz_mail_retry)) }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                IconButton(enabled = !sending && !picking, onClick = {
                    active = true
                    runCatching { pick.launch("*/*") }.onFailure { issue = R.string.cajuz_mail_attach_failed }
                }) { Icon(Icons.Rounded.Add, stringResource(R.string.cajuz_mail_attach)) }
                OutlinedTextField(body, { edited = true; body = it.take(MAX_MAIL_REPLY_TEXT); active = true }, Modifier.weight(1f)
                    .testTag("cajuz-mail-reply-input").onFocusChanged { if (it.isFocused) active = true },
                    enabled = !sending, placeholder = { Text(stringResource(R.string.cajuz_mail_reply_body)) },
                    shape = CircleShape, maxLines = 4)
                IconButton(enabled = resolved != null && body.isNotBlank() && issue != R.string.cajuz_mail_attach_large &&
                    issue != R.string.cajuz_mail_attach_failed && !sending && !picking, onClick = {
                    if (sending || picking) return@IconButton
                    val safeTarget = resolved ?: return@IconButton
                    val text = body
                    val file = attachment
                    edited = false
                    sending = true; onSendingChanged(true); issue = null
                    scope.launch {
                        try {
                            drafts?.persist(binding, original.id, "")
                            when (source.sendGmailReply(safeTarget, text, file)) {
                                GmailSendResult.ACCEPTED -> { body = ""; attachment = null; onAccepted(text) }
                                GmailSendResult.UNCERTAIN -> onUncertain()
                                GmailSendResult.AUTH_FAILED -> {
                                    drafts?.enqueue(binding, original.id, text)
                                    issue = R.string.cajuz_mail_auth_error
                                }
                                GmailSendResult.UNAVAILABLE -> {
                                    drafts?.enqueue(binding, original.id, text)
                                    issue = R.string.cajuz_mail_send_failed
                                }
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (_: MailException) {
                            // The reply target is revalidated before opening the SMTP connection.
                            drafts?.enqueue(binding, original.id, text)
                            issue = R.string.cajuz_mail_reply_unavailable
                        }
                        catch (_: Exception) { issue = R.string.cajuz_mail_reply_unavailable }
                        finally { sending = false; onSendingChanged(false) }
                    }
                }) { Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.common_send), tint = colors.accentGreen) }
            }
        }
    }
}
