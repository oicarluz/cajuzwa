package com.wa.beastclient.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun Context.driveActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.takeUnless { it === this }?.driveActivity()
    else -> null
}

@Composable
internal fun GoogleDriveEntry(
    account: String, generation: Long, notes: Boolean, bottom: Dp, legacy: @Composable () -> Unit,
) {
    if (account.isBlank()) { legacy(); return }
    key(account, generation, notes) {
        val context = LocalContext.current
        val activity = context.driveActivity()
        val binding = remember(context, account) { GoogleOwnerBinding(context, account) }
        val auth = remember(activity) { activity?.let(::GoogleAccess) }
        val scope = rememberCoroutineScope()
        var personal by remember { mutableStateOf(false) }
        var owner by remember { mutableStateOf<GoogleOwner?>(null) }
        var token by remember { mutableStateOf<VerifiedGoogleAccess?>(null) }
        var error by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }

        suspend fun verified(result: AuthorizationResult) {
            val session = requireNotNull(auth).verified(result, binding.load())
            owner = binding.bind(session)
            token = session
        }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            scope.launch {
                try {
                    val data = result.data
                    if (result.resultCode == Activity.RESULT_OK && data != null && auth != null) verified(auth.resolve(data))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = true }
                finally { busy = false }
            }
        }
        suspend fun request(allowUi: Boolean) {
            if (busy || auth == null) return
            var delegated = false
            busy = true
            error = false
            try {
                val expected = binding.load()
                owner = expected
                if (expected == null && !allowUi) return
                val result = auth.request(GoogleModule.DRIVE, expected)
                val pending = result.pendingIntent
                if (result.hasResolution() && pending != null) {
                    if (allowUi) {
                        launcher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                        delegated = true
                    }
                } else verified(result)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true; token = null }
            finally { if (!delegated) busy = false }
        }
        LaunchedEffect(personal) {
            if (personal) request(false) else token = null
        }
        val connect = { scope.launch { request(true) }; Unit }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { personal = !personal }, enabled = !busy) {
                    Text(stringResource(if (personal) R.string.carluz_drive_previous else R.string.carluz_drive_personal))
                }
                if (personal && owner == null) TextButton(onClick = connect, enabled = !busy) {
                    Text(stringResource(R.string.carluz_drive_connect))
                }
            }
            if (personal && error) Text(stringResource(R.string.carluz_drive_error),
                Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error)
            if (!personal) Box(Modifier.weight(1f)) { legacy() }
            else owner?.let { selected ->
                Box(Modifier.weight(1f)) {
                    GoogleDrivePane(account, selected, notes, bottom, connect, token) { expected ->
                        binding.load()?.subject == expected.subject
                    }
                }
            }
        }
    }
}
