package com.wa.beastclient.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.domain.lists.FollowUpState
import com.wa.beastclient.domain.lists.canonicalFollowUpJid
import com.wa.beastclient.domain.lists.followUpFor

@Composable
private fun followUpLabel(state: FollowUpState): String = stringResource(when (state) {
    FollowUpState.NONE -> R.string.cajuz_follow_none
    FollowUpState.OPEN -> R.string.cajuz_follow_open
    FollowUpState.WAITING -> R.string.cajuz_follow_waiting
    FollowUpState.RESOLVED -> R.string.cajuz_follow_resolved
})

@Composable
fun FollowUpDialog(
    chats: List<ChatEntity>,
    states: Map<String, FollowUpState>,
    aliases: Map<String, String>,
    onSet: (String, FollowUpState) -> Unit,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<FollowUpState?>(FollowUpState.OPEN) }
    var filterMenu by remember { mutableStateOf(false) }
    val rows = chats.sortedByDescending { it.lastMessageTimestamp }
        .distinctBy { canonicalFollowUpJid(it.jid, aliases) }
        .filter { chat ->
            (filter == null || followUpFor(chat.jid, states, aliases) == filter) &&
                (query.isBlank() || chat.name.contains(query.trim(), ignoreCase = true) || chat.jid.contains(query.trim(), ignoreCase = true))
        }
    CajuzExpandedDialog(scrollBody = false, 
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cajuz_follow_ups)) },
        text = {
            Column {
                Text(stringResource(R.string.cajuz_follow_help))
                OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text(stringResource(R.string.chat_lists_search_chats)) }, modifier = Modifier.fillMaxWidth())
                androidx.compose.foundation.layout.Box {
                    TextButton(onClick = { filterMenu = true }) {
                        Text(filter?.let { followUpLabel(it) } ?: stringResource(R.string.home_filter_all))
                    }
                    DropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.home_filter_all)) }, onClick = { filter = null; filterMenu = false })
                        FollowUpState.entries.forEach { state ->
                            DropdownMenuItem(text = { Text(followUpLabel(state)) }, onClick = { filter = state; filterMenu = false })
                        }
                    }
                }
                if (rows.isEmpty()) Text(stringResource(R.string.cajuz_follow_empty))
                LazyColumn(Modifier.weight(1f)) {
                    items(rows, key = { it.jid }) { chat ->
                        var menu by remember(chat.jid) { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(chat.name.ifBlank { chat.jid.substringBefore("@") }, Modifier.weight(1f).clickable { onOpen(chat.jid) }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            androidx.compose.foundation.layout.Box {
                                TextButton(onClick = { menu = true }) { Text(followUpLabel(followUpFor(chat.jid, states, aliases))) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    FollowUpState.entries.forEach { state ->
                                        DropdownMenuItem(text = { Text(followUpLabel(state)) }, onClick = { onSet(chat.jid, state); menu = false })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { filter = null }) { Text(stringResource(R.string.cajuz_follow_add)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } }
    )
}
