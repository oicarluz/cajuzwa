package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.lists.*
import com.wa.bridge.whatsbridge.Whatsbridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SyncedLabelsPreviewDialog(visibleChats: List<ChatEntity>, aliases: Map<String, String>, onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val account by AccountManager.activeAccountId.collectAsStateWithLifecycle()
    val generation by AccountManager.accountGeneration.collectAsStateWithLifecycle()
    var refresh by remember(account, generation) { mutableIntStateOf(0) }
    var snapshot by remember(account, generation) { mutableStateOf(RemoteLabelSnapshot(RemoteLabelState.LOADING)) }
    LaunchedEffect(account, generation, refresh) {
        val expectedAccount = account
        val expectedGeneration = generation
        snapshot = RemoteLabelSnapshot(RemoteLabelState.LOADING)
        val result = withContext(Dispatchers.IO) {
            val dir = AccountManager.dataDir(context, expectedAccount).absolutePath
            decodeRemoteLabels(runCatching { Whatsbridge.getChatLabelsJson(dir) }.getOrDefault(""))
        }
        if (AccountManager.activeAccountId.value == expectedAccount &&
            AccountManager.accountGeneration.value == expectedGeneration) snapshot = result
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cajuz_labels_remote_title)) },
        text = {
            Column {
                Text(stringResource(R.string.cajuz_labels_remote_preview))
                val status = when (snapshot.state) {
                    RemoteLabelState.LOADING -> R.string.cajuz_labels_remote_loading
                    RemoteLabelState.PARTIAL, RemoteLabelState.UNINITIALIZED -> R.string.cajuz_labels_remote_incomplete
                    RemoteLabelState.ERROR -> R.string.cajuz_labels_remote_failed
                    RemoteLabelState.SYNCED -> if (snapshot.labels.isEmpty()) R.string.cajuz_labels_remote_empty else R.string.cajuz_labels_remote_verified
                }
                Text(stringResource(status), Modifier.padding(vertical = 12.dp))
                if (snapshot.state == RemoteLabelState.SYNCED) {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(snapshot.labels, key = { it.id }) { label ->
                            val (total, unread) = countLabelChats(ChatList(label.id, label.name, label.chatJids), visibleChats, aliases)
                            Column(Modifier.padding(vertical = 8.dp)) {
                                Text(label.name)
                                Text(stringResource(R.string.cajuz_label_counts, total, unread))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { refresh++ }, enabled = snapshot.state != RemoteLabelState.LOADING) {
            Text(stringResource(R.string.cajuz_labels_remote_refresh))
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } }
    )
}
