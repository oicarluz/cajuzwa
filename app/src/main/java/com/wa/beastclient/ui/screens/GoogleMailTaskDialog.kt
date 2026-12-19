package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.domain.mail.MailHeader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun DriveOp.mailTaskField(key: String) = data?.get(key) as? String ?: ""
private fun activeTaskRecords(records: List<DriveRecord>) =
    driveHeads(records.map(DriveRecord::op)).mapNotNull { it.singleOrNull()?.takeUnless(DriveOp::deleted) }

@Composable
internal fun GoogleMailTaskDialog(profile: String, owner: GoogleOwner, message: MailHeader, plain: String?,
    onClose: () -> Unit, onOpenGoogleSettings: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val activity = context.googleActivity()
    val auth = remember(activity) { activity?.let(::GoogleAccess) }
    val binding = remember(profile) { GoogleOwnerBinding(app, profile) }
    val journal = remember(profile, owner.subject) { EncryptedDriveJournal(app, profile, owner.subject) }
    val sync = remember(journal) { DriveSync(journal) }
    val scope = rememberCoroutineScope()
    var active by remember(journal) { mutableStateOf<List<DriveOp>>(emptyList()) }
    var configured by remember(journal) { mutableStateOf<Boolean?>(null) }
    var busy by remember(journal) { mutableStateOf(true) }
    var failed by remember(journal) { mutableStateOf(false) }
    var title by remember(message.id) { mutableStateOf(message.subject.take(300)) }
    val link = "https://mail.google.com/mail/u/?authuser=" + android.net.Uri.encode(owner.email) + "#all/" + message.threadId.orEmpty()
    var body by remember(message.id) { mutableStateOf((message.sender + "\n" + link + "\n\n" + (plain ?: message.snippet.orEmpty())).take(100_000)) }
    var selectedBoard by remember { mutableStateOf<String?>(null) }
    var selectedColumn by remember { mutableStateOf<String?>(null) }
    suspend fun guard() {
        val value = binding.settings()
        check(value?.owner?.subject == owner.subject && GoogleModule.DRIVE in value.modules)
    }
    suspend fun pull() {
        guard()
        val access = auth?.let { it.verified(it.request(GoogleModule.DRIVE, owner), owner) } ?: return
        sync.sync(GoogleDriveTransport(access.token), ::guard)
    }
    LaunchedEffect(journal) {
        try {
            val value = binding.settings()
            configured = value?.owner?.subject == owner.subject && GoogleModule.DRIVE in value.modules
            if (configured == true) {
                active = withContext(Dispatchers.IO) { activeTaskRecords(journal.records()) }
                try { withContext(Dispatchers.IO) { pull() } }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { /* Existing local boards remain available offline. */ }
                active = withContext(Dispatchers.IO) { activeTaskRecords(journal.records()) }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        finally { busy = false }
    }
    val boards = active.filter { it.kind == "board" }.sortedBy { it.mailTaskField("title") }
    val board = boards.firstOrNull { it.entityId == selectedBoard }
    val columns = active.filter { it.kind == "column" && it.mailTaskField("boardId") == board?.entityId }
        .sortedBy { (it.data?.get("position") as? Number)?.toDouble() ?: 0.0 }
    val column = columns.firstOrNull { it.entityId == selectedColumn }
    AlertDialog(onDismissRequest = { if (!busy) onClose() },
        title = { Text(stringResource(R.string.cajuz_google_task)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (configured == false) {
                    Text(stringResource(R.string.cajuz_google_task_connect))
                    TextButton(onClick = onOpenGoogleSettings) { Text(stringResource(R.string.cajuz_google_integrations)) }
                } else if (configured == true) {
                    OutlinedTextField(title, { title = it.take(300) }, enabled = !busy,
                        label = { Text(stringResource(R.string.cajuz_google_draft_subject)) })
                    OutlinedTextField(body, { body = it.take(100_000) }, enabled = !busy,
                        label = { Text(stringResource(R.string.cajuz_mail_reply_body)) }, maxLines = 6)
                    Text(stringResource(R.string.cajuz_google_task_choose))
                    if (boards.isEmpty() && !busy) Text(stringResource(R.string.cajuz_google_task_empty))
                    for (item in boards) FilterChip(item.entityId == selectedBoard,
                        onClick = { selectedBoard = item.entityId; selectedColumn = null }, enabled = !busy,
                        label = { Text(item.mailTaskField("title")) })
                    for (item in columns) FilterChip(item.entityId == selectedColumn,
                        onClick = { selectedColumn = item.entityId }, enabled = !busy,
                        label = { Text(item.mailTaskField("title")) })
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Text(stringResource(R.string.cajuz_google_task_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && configured == true && board != null && column != null && title.isNotBlank(), onClick = {
                if (board != null && column != null && !busy) {
                    busy = true; failed = false
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                guard()
                                val current = activeTaskRecords(journal.records())
                                check(current.any { it.kind == "board" && it.entityId == board.entityId })
                                check(current.any { it.kind == "column" && it.entityId == column.entityId && it.mailTaskField("boardId") == board.entityId })
                                val position = (current.filter { it.kind == "card" && it.mailTaskField("columnId") == column.entityId }
                                    .maxOfOrNull { (it.data?.get("position") as? Number)?.toDouble() ?: 0.0 } ?: 0.0) + 1024
                                sync.enqueue(DriveOp.create("card", data = mapOf("boardId" to board.entityId,
                                    "columnId" to column.entityId, "title" to title.trim(), "body" to body, "position" to position)))
                            }
                            // The durable pending record is sufficient; next Drive pane sync publishes it.
                            android.widget.Toast.makeText(app, R.string.cajuz_google_task_pending, android.widget.Toast.LENGTH_SHORT).show()
                            onClose()
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { failed = true }
                        finally { busy = false }
                    }
                }
            }) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text(stringResource(R.string.common_cancel)) } }
    )
}
