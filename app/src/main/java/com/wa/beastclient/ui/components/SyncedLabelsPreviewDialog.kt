package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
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

@Composable
internal fun SyncedLabelsPreviewDialog(
    visibleChats: List<ChatEntity>, aliases: Map<String, String>, active: Boolean,
    onApply: (String, Long, String, RemoteLabelSnapshot, Map<String, InboxVisibility>) -> Boolean,
    onUnavailable: (String, Long) -> Unit,
    onDisable: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current.applicationContext
    val account by AccountManager.activeAccountId.collectAsStateWithLifecycle()
    val generation by AccountManager.accountGeneration.collectAsStateWithLifecycle()
    val accounts by AccountManager.accounts.collectAsStateWithLifecycle()
    val identity = accounts.firstOrNull { it.id == account }?.ownJid.orEmpty()
    var policies by remember(account, generation, identity) { mutableStateOf(RemoteLabelPolicyStore.read(context, account, identity)) }
    var failed by remember(account, generation, identity) { mutableStateOf(false) }
    var refresh by remember(account, generation, identity) { mutableIntStateOf(0) }
    var snapshot by remember(account, generation, identity) { mutableStateOf(RemoteLabelSnapshot(RemoteLabelState.LOADING)) }
    LaunchedEffect(account, generation, identity, refresh) {
        val expectedAccount = account
        val expectedGeneration = generation
        snapshot = RemoteLabelSnapshot(RemoteLabelState.LOADING)
        val expectedIdentity = identity
        val result = RemoteLabelReader.read(context, expectedAccount, expectedGeneration, rebuild = true)
        if (AccountManager.activeAccountId.value == expectedAccount &&
            AccountManager.accountGeneration.value == expectedGeneration &&
            AccountManager.getActiveAccount().ownJid == expectedIdentity) {
            snapshot = result
            if (result.state != RemoteLabelState.SYNCED) onUnavailable(expectedAccount, expectedGeneration)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cajuz_labels_remote_title)) },
        text = {
            Column {
                Text(stringResource(R.string.cajuz_labels_remote_policy_help))
                if (failed) Text(stringResource(R.string.cajuz_productivity_save_failed))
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
                                val current = policies[label.id] ?: InboxVisibility.ALWAYS
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = current != InboxVisibility.ALWAYS, onCheckedChange = {
                                        policies = policies + (label.id to if (it) InboxVisibility.UNREAD else InboxVisibility.ALWAYS)
                                    })
                                    Text(stringResource(R.string.cajuz_remote_hide_on_assignment))
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = current == InboxVisibility.UNREAD,
                                        enabled = current != InboxVisibility.ALWAYS, onCheckedChange = {
                                            policies = policies + (label.id to if (it) InboxVisibility.UNREAD else InboxVisibility.NEVER)
                                        })
                                    Text(stringResource(R.string.cajuz_remote_return_on_message))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Column {
                TextButton(onClick = {
                    if (onApply(account, generation, identity, snapshot, policies)) onDismiss() else failed = true
                }, enabled = snapshot.state == RemoteLabelState.SYNCED && identity.isNotBlank()) {
                    Text(stringResource(R.string.cajuz_labels_remote_apply))
                }
                TextButton(onClick = { refresh++ }, enabled = snapshot.state != RemoteLabelState.LOADING) {
                    Text(stringResource(R.string.cajuz_labels_remote_refresh))
                }
            }
        },
        dismissButton = {
            Column {
                if (active) TextButton(onClick = onDisable) { Text(stringResource(R.string.cajuz_labels_remote_disable)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
            }
        }
    )
}

