package com.wa.beastclient.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.domain.lists.LabelColor
import com.wa.beastclient.domain.lists.countLabelChats
import com.wa.beastclient.ui.theme.LocalWaColors

@Composable
fun LabelManagerDialog(
    lists: List<ChatList>,
    visibleChats: List<ChatEntity>,
    aliases: Map<String, String>,
    onMove: (String, Int) -> Unit,
    onColor: (String, LabelColor) -> Unit,
    onEdit: (ChatList?) -> Unit,
    onDismiss: () -> Unit,
    onReadSynced: () -> Unit = {}
) {
    val colors = LocalWaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cajuz_labels_manage)) },
        text = {
            Column {
                TextButton(onClick = onReadSynced) { Text(stringResource(R.string.cajuz_labels_read_remote)) }
                if (lists.isEmpty()) Text(stringResource(R.string.cajuz_labels_empty))
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(lists, key = { _, list -> list.id }) { index, list ->
                        val (total, unread) = countLabelChats(list, visibleChats, aliases)
                        var menu by remember(list.id) { mutableStateOf(false) }
                        val tint = if (list.color == LabelColor.DEFAULT) colors.accentGreen else Color(list.color.argb)
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box {
                                    TextButton(onClick = { menu = true }) {
                                        Box(Modifier.size(18.dp).background(tint, CircleShape))
                                    }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        LabelColor.entries.forEach { color ->
                                            val label = when (color) {
                                                LabelColor.DEFAULT -> R.string.cajuz_color_default
                                                LabelColor.RED -> R.string.cajuz_color_red
                                                LabelColor.GREEN -> R.string.cajuz_color_green
                                                LabelColor.BLUE -> R.string.cajuz_color_blue
                                                LabelColor.PURPLE -> R.string.cajuz_color_purple
                                                LabelColor.AMBER -> R.string.cajuz_color_amber
                                                LabelColor.TEAL -> R.string.cajuz_color_teal
                                            }
                                            DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { menu = false; onColor(list.id, color) })
                                        }
                                    }
                                }
                                Column(Modifier.weight(1f).clickable { onEdit(list) }) {
                                    Text(list.name, color = colors.textPrimary)
                                    Text(stringResource(R.string.cajuz_label_counts, total, unread), color = colors.textSecondary)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = { onMove(list.id, -1) }, enabled = index > 0) { Text(stringResource(R.string.cajuz_label_up)) }
                                TextButton(onClick = { onMove(list.id, 1) }, enabled = index < lists.lastIndex) { Text(stringResource(R.string.cajuz_label_down)) }
                                TextButton(onClick = { onEdit(list) }) { Text(stringResource(R.string.chat_lists_edit_title)) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onEdit(null) }) { Text(stringResource(R.string.chat_lists_new_title)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } }
    )
}
