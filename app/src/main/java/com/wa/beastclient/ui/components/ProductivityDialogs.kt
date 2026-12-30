package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.lists.ProductivityStore
import com.wa.beastclient.domain.lists.QuickReply
import com.wa.beastclient.domain.lists.FollowUpState

@Composable
fun PrivateNoteDialog(initial: String, onSave: (String) -> Boolean, onDismiss: () -> Unit) {
    var note by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf(false) }
    CajuzExpandedDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cajuz_note)) },
        text = {
            Column {
                Text(stringResource(R.string.cajuz_note_help))
                OutlinedTextField(value = note, onValueChange = { note = it.take(ProductivityStore.MAX_NOTE); error = false },
                    modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 8)
                if (error) Text(stringResource(R.string.cajuz_productivity_save_failed))
            }
        },
        confirmButton = { TextButton(onClick = { if (onSave(note)) onDismiss() else error = true }) { Text(stringResource(R.string.chat_lists_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

@Composable
fun QuickRepliesDialog(
    initial: List<QuickReply>,
    onSave: (String?, String, String) -> Boolean,
    onDelete: (String) -> Boolean,
    reload: () -> List<QuickReply>,
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var replies by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<QuickReply?>(null) }
    var deleteTarget by remember { mutableStateOf<QuickReply?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    fun edit(reply: QuickReply?) {
        target = reply
        title = reply?.title.orEmpty()
        body = reply?.body.orEmpty()
        error = false
        editing = true
    }
    CajuzExpandedDialog(scrollBody = false, 
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cajuz_replies)) },
        text = {
            Column {
                Text(stringResource(R.string.cajuz_reply_help))
                OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text(stringResource(R.string.cajuz_reply_search)) }, modifier = Modifier.fillMaxWidth())
                val visible = replies.filter { it.title.contains(query.trim(), true) || it.body.contains(query.trim(), true) }
                if (visible.isEmpty()) Text(stringResource(R.string.cajuz_reply_empty))
                LazyColumn(Modifier.weight(1f)) {
                    items(visible, key = { it.id }) { reply ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(reply.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(reply.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { onInsert(reply.body) }) { Text(stringResource(R.string.cajuz_reply_insert)) }
                                TextButton(onClick = { edit(reply) }) { Text(stringResource(R.string.cajuz_reply_edit)) }
                                TextButton(onClick = { deleteTarget = reply; error = false }) { Text(stringResource(R.string.chat_lists_delete)) }
                            }
                        }
                    }
                }
                if (error && !editing && deleteTarget == null) Text(stringResource(R.string.cajuz_productivity_save_failed))
            }
        },
        confirmButton = { TextButton(onClick = { edit(null) }, enabled = replies.size < ProductivityStore.MAX_REPLIES) { Text(stringResource(R.string.cajuz_reply_new)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } }
    )
    if (editing) CajuzExpandedDialog(
        onDismissRequest = { editing = false; error = false },
        title = { Text(stringResource(if (target == null) R.string.cajuz_reply_new else R.string.cajuz_reply_edit)) },
        text = {
            Column {
                OutlinedTextField(value = title, onValueChange = { title = it.take(ProductivityStore.MAX_TITLE) },
                    label = { Text(stringResource(R.string.cajuz_reply_title)) }, singleLine = true)
                OutlinedTextField(value = body, onValueChange = { body = it.take(ProductivityStore.MAX_BODY) },
                    label = { Text(stringResource(R.string.cajuz_reply_body)) }, minLines = 3, maxLines = 6)
                if (error) Text(stringResource(R.string.cajuz_productivity_save_failed))
            }
        },
        confirmButton = { TextButton(onClick = {
            if (onSave(target?.id, title, body)) { replies = reload(); editing = false; error = false } else error = true
        }, enabled = title.isNotBlank() && body.isNotBlank()) { Text(stringResource(R.string.chat_lists_save)) } },
        dismissButton = { TextButton(onClick = { editing = false; error = false }) { Text(stringResource(R.string.common_cancel)) } }
    )
    deleteTarget?.let { reply ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null; error = false },
            title = { Text(stringResource(R.string.cajuz_reply_delete_confirm)) },
            text = { Column { Text(reply.title); if (error) Text(stringResource(R.string.cajuz_productivity_save_failed)) } },
            confirmButton = { TextButton(onClick = {
                if (onDelete(reply.id)) { replies = reload(); deleteTarget = null; error = false } else error = true
            }) { Text(stringResource(R.string.chat_lists_delete)) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null; error = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

@Composable
fun ChatFollowUpDialog(current: FollowUpState, onSet: (FollowUpState) -> Unit, onDismiss: () -> Unit) {
    CajuzExpandedDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cajuz_follow_ups)) },
        text = { Column {
            FollowUpState.entries.forEach { state ->
                val label = stringResource(when (state) {
                    FollowUpState.NONE -> R.string.cajuz_follow_none
                    FollowUpState.OPEN -> R.string.cajuz_follow_open
                    FollowUpState.WAITING -> R.string.cajuz_follow_waiting
                    FollowUpState.RESOLVED -> R.string.cajuz_follow_resolved
                })
                TextButton(onClick = { onSet(state); onDismiss() }) { Text(if (state == current) "✓  " + label else label) }
            }
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } }
    )
}
