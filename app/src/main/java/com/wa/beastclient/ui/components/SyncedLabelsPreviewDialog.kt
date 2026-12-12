package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.domain.lists.InboxVisibility
import com.wa.beastclient.domain.lists.RemoteLabelPolicyStore
import com.wa.beastclient.domain.lists.RemoteLabelReader
import com.wa.beastclient.domain.lists.RemoteLabelSnapshot
import com.wa.beastclient.domain.lists.RemoteLabelState
import com.wa.beastclient.domain.lists.countLabelChats
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize

@Composable
internal fun CajuzSyncedLabelsProfileSettings(
    visibleChats: List<ChatEntity>,
    aliases: Map<String, String>,
    active: Boolean,
    onApply: (String, Long, String, RemoteLabelSnapshot, Map<String, InboxVisibility>) -> Boolean,
    onUnavailable: (String, Long) -> Unit,
    onDisable: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val account = AccountManager.activeAccountId.collectAsStateWithLifecycle().value
    val generation = AccountManager.accountGeneration.collectAsStateWithLifecycle().value
    val accounts by AccountManager.accounts.collectAsStateWithLifecycle()
    val identity = accounts.firstOrNull { it.id == account }?.ownJid.orEmpty()
    val policies = remember(account, generation, identity) { RemoteLabelPolicyStore.read(context, account, identity) }
    var failed by remember(account, generation, identity) { mutableStateOf(false) }
    var applied by remember(account, generation, identity) { mutableStateOf(false) }
    var refresh by remember(account, generation, identity) { mutableIntStateOf(0) }
    var snapshot by remember(account, generation, identity) { mutableStateOf(RemoteLabelSnapshot(RemoteLabelState.LOADING)) }
    LaunchedEffect(account, generation, identity, refresh) {
        snapshot = RemoteLabelSnapshot(RemoteLabelState.LOADING)
        failed = false
        applied = false
        val expectedAccount = account
        val expectedGeneration = generation
        val expectedIdentity = identity
        val result = RemoteLabelReader.read(context, expectedAccount, expectedGeneration, rebuild = true)
        if (AccountManager.activeAccountId.value == expectedAccount &&
            AccountManager.accountGeneration.value == expectedGeneration &&
            AccountManager.getActiveAccount().ownJid == expectedIdentity
        ) {
            snapshot = result
            if (result.state != RemoteLabelState.SYNCED) onUnavailable(expectedAccount, expectedGeneration)
        }
    }
    val labelRows = remember(snapshot, visibleChats, aliases) {
        snapshot.labels.map { label ->
            val (total, unread) = countLabelChats(ChatList(label.id, label.name, label.chatJids), visibleChats, aliases)
            SyncedLabelsProfileRow(label.name, total, unread)
        }
    }
    SyncedLabelsProfileContent(
        state = snapshot.state,
        labels = labelRows,
        active = active,
        canApply = !applied && identity.isNotBlank() && snapshot.state == RemoteLabelState.SYNCED,
        failed = failed,
        onApply = {
            applied = onApply(account, generation, identity, snapshot, policies)
            failed = !applied
        },
        onRefresh = { refresh++ },
        onDisable = {
            if (AccountManager.activeAccountId.value == account &&
                AccountManager.accountGeneration.value == generation &&
                AccountManager.getActiveAccount().ownJid == identity
            ) {
                onDisable()
                applied = false
                failed = false
            }
        },
    )
}

internal data class SyncedLabelsProfileRow(val name: String, val total: Int, val unread: Int)

@Composable
internal fun SyncedLabelsProfileContent(
    state: RemoteLabelState,
    labels: List<SyncedLabelsProfileRow>,
    active: Boolean,
    canApply: Boolean,
    failed: Boolean,
    onApply: () -> Unit,
    onRefresh: () -> Unit,
    onDisable: () -> Unit,
) {
    val colors = LocalWaColors.current
    val status = when (state) {
        RemoteLabelState.LOADING -> R.string.cajuz_labels_remote_loading
        RemoteLabelState.PARTIAL, RemoteLabelState.UNINITIALIZED -> R.string.cajuz_labels_remote_incomplete
        RemoteLabelState.ERROR -> R.string.cajuz_labels_remote_failed
        RemoteLabelState.SYNCED -> if (labels.isEmpty()) R.string.cajuz_labels_remote_empty else R.string.cajuz_labels_remote_verified
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(if (failed) R.string.cajuz_productivity_save_failed else status),
            modifier = Modifier.padding(horizontal = 12.dp),
            color = colors.textSecondary,
            fontSize = WuppTextSize.Body,
        )
        Column(Modifier.fillMaxWidth()) {
            ExpressiveSegmentedActionRow(
                icon = Icons.Rounded.CheckCircle,
                title = stringResource(R.string.cajuz_labels_remote_apply),
                position = ExpressiveSegmentPosition.TOP,
                enabled = canApply && state == RemoteLabelState.SYNCED,
                onClick = onApply,
            )
            ExpressiveSegmentedActionRow(
                icon = Icons.Rounded.Refresh,
                title = stringResource(R.string.cajuz_labels_remote_refresh),
                position = if (active) ExpressiveSegmentPosition.MIDDLE else ExpressiveSegmentPosition.BOTTOM,
                enabled = state != RemoteLabelState.LOADING,
                onClick = onRefresh,
            )
            if (active) ExpressiveSegmentedActionRow(
                icon = Icons.Rounded.ViewAgenda,
                title = stringResource(R.string.cajuz_labels_remote_disable),
                position = ExpressiveSegmentPosition.BOTTOM,
                onClick = onDisable,
            )
        }
        if (state == RemoteLabelState.SYNCED && labels.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                labels.forEachIndexed { index, label ->
                    ExpressiveSegmentedContainer(
                        position = when {
                            labels.size == 1 -> ExpressiveSegmentPosition.SINGLE
                            index == 0 -> ExpressiveSegmentPosition.TOP
                            index == labels.lastIndex -> ExpressiveSegmentPosition.BOTTOM
                            else -> ExpressiveSegmentPosition.MIDDLE
                        },
                        highlighted = false
                    ) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp)) {
                            Text(label.name, color = colors.textPrimary, fontSize = WuppTextSize.BodyLarge, fontWeight = FontWeight.Medium)
                            Text(
                                stringResource(R.string.cajuz_label_counts, label.total, label.unread),
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.BodySmall,
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.cajuz_labels_remote_policy_help),
            modifier = Modifier.padding(horizontal = 12.dp),
            color = colors.textSecondary,
            fontSize = WuppTextSize.BodySmall,
        )
    }
}
