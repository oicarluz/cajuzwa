package com.wa.beastclient.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException

@Composable
internal fun GoogleDriveEntry(
    account: String, generation: Long, notes: Boolean, bottom: Dp,
    onOpenSettings: () -> Unit = {}, legacy: @Composable () -> Unit,
) {
    if (account.isBlank()) { legacy(); return }
    key(account, generation, notes) {
        val context = LocalContext.current
        val activity = context.googleActivity()
        val binding = remember(context, account) { GoogleOwnerBinding(context, account) }
        val auth = remember(activity) { activity?.let(::GoogleAccess) }
        var ready by remember { mutableStateOf(false) }
        var config by remember { mutableStateOf<GoogleIntegrationSettings?>(null) }
        var token by remember { mutableStateOf<VerifiedGoogleAccess?>(null) }
        var error by remember { mutableStateOf(false) }
        LaunchedEffect(binding, auth) {
            try {
                config = binding.settings()
                val selected = config
                if (selected != null && GoogleModule.DRIVE in selected.modules && auth != null) {
                    val result = auth.request(GoogleModule.DRIVE, selected.owner)
                    if (!result.hasResolution()) token = auth.verified(result, selected.owner)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { ready = true }
        }
        val selected = config
        var showLocal by remember { mutableStateOf(false) }
        BackHandler(enabled = showLocal) { showLocal = false }
        Column(Modifier.fillMaxSize()) {
            if (!ready) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (selected != null && GoogleModule.DRIVE in selected.modules) {
                if (error) Text(stringResource(R.string.carluz_drive_error))
                if (notes) TextButton(onClick = { showLocal = !showLocal }) {
                    Text(stringResource(if (showLocal) R.string.carluz_notes_show_drive else R.string.carluz_notes_show_local))
                }
                if (showLocal && notes) Box(Modifier.weight(1f)) { legacy() }
                else Box(Modifier.weight(1f)) {
                    GoogleDrivePane(account, selected.owner, notes, bottom, onOpenSettings, token) { expected ->
                        val latest = binding.settings()
                        latest?.owner?.subject == expected.subject && GoogleModule.DRIVE in latest.modules
                    }
                }
            } else {
                TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.cajuz_google_integrations)) }
                Box(Modifier.weight(1f)) { legacy() }
            }
        }
    }
}
