package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.mail.LegacyMailReplyDraft
import com.wa.beastclient.domain.mail.MailAccountVault
import com.wa.beastclient.domain.mail.OfflineMailCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Optional, local-only recovery. There is no mail login, sync, send, export or deletion here. */
@Composable
internal fun CajuzLegacyMailDraftRecovery(profile: String) {
    val context = LocalContext.current.applicationContext
    var drafts by remember(profile) { mutableStateOf(emptyList<LegacyMailReplyDraft>()) }
    var open by remember(profile) { mutableStateOf(false) }
    LaunchedEffect(profile) {
        drafts = withContext(Dispatchers.IO) {
            if (profile.isBlank()) emptyList() else runCatching {
                MailAccountVault(context, profile).load().flatMap { account ->
                    OfflineMailCache(context, profile, account).legacyReplyDrafts()
                }
            }.getOrDefault(emptyList())
        }
    }
    if (drafts.isEmpty()) return
    val title = stringResource(R.string.carluz_legacy_mail_drafts)
    TextButton(onClick = { open = true }) { Text(title) }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(drafts) { draft ->
                    SelectionContainer {
                        Column {
                            Text(draft.subject, style = MaterialTheme.typography.titleSmall)
                            Text(draft.address, style = MaterialTheme.typography.labelMedium)
                            Text(draft.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.common_done)) }
        }
    )
}
