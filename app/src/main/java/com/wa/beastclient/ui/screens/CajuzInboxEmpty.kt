package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.service.BridgeStatus
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize

internal enum class CajuzInboxEmpty { LOADING, WAITING, FAILED, CAUGHT_UP }

internal fun resolveCajuzInboxEmpty(
    status: BridgeStatus,
    loaded: Boolean,
    failed: Boolean,
    hasCachedThreads: Boolean
): CajuzInboxEmpty = when {
    failed || status.historySyncFailed || !status.lastError.isNullOrBlank() ||
        status.connectionState in setOf("CONNECT_FAILURE", "CLIENT_OUTDATED", "STREAM_REPLACED", "TEMPORARY_BAN") ->
        CajuzInboxEmpty.FAILED
    status.isSyncing || status.connectionState in setOf("INITIALIZING", "CONNECTING", "SYNCING", "PAIRED", "RECONNECTING") ->
        CajuzInboxEmpty.LOADING
    !status.isLoggedIn || status.connectionState != "CONNECTED" -> CajuzInboxEmpty.WAITING
    !loaded || (!status.historySyncCommitted && !hasCachedThreads) -> CajuzInboxEmpty.LOADING
    else -> CajuzInboxEmpty.CAUGHT_UP
}

@Composable
internal fun CajuzInboxEmptyContent(state: CajuzInboxEmpty, onShowAll: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalWaColors.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (state == CajuzInboxEmpty.LOADING) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = colors.accentGreen,
                strokeWidth = 2.dp
            )
        }
        Text(
            text = stringResource(when (state) {
                CajuzInboxEmpty.LOADING -> R.string.home_syncing_your_conversations
                CajuzInboxEmpty.WAITING -> R.string.cajuz_inbox_waiting_connection
                CajuzInboxEmpty.FAILED -> R.string.cajuz_inbox_sync_failed
                CajuzInboxEmpty.CAUGHT_UP -> R.string.cajuz_inbox_caught_up
            }),
            color = if (state == CajuzInboxEmpty.CAUGHT_UP) colors.textPrimary else colors.textSecondary,
            fontSize = WuppTextSize.Body,
            fontWeight = if (state == CajuzInboxEmpty.CAUGHT_UP) FontWeight.SemiBold else FontWeight.Normal
        )
        if (state == CajuzInboxEmpty.CAUGHT_UP) {
            TextButton(onClick = onShowAll) {
                Text(stringResource(R.string.cajuz_inbox_see_all), color = colors.accentGreen)
            }
        }
    }
}
