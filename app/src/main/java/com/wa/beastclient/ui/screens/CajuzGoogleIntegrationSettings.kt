package com.wa.beastclient.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun CajuzGoogleIntegrationSettings(profile: String, generation: Long) {
    if (profile.isBlank()) return
    val activity = LocalContext.current.googleActivity() ?: return
    key(profile, generation) {
        CajuzGoogleIntegrationContent(profile, activity)
    }
}

@Composable
private fun CajuzGoogleIntegrationContent(profile: String, activity: Activity) {
    val context = LocalContext.current
    val auth = remember(activity) { GoogleAccess(activity) }
    val binding = remember(profile) { GoogleOwnerBinding(context, profile) }
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf<GoogleIntegrationSettings?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<GoogleModule?>(null) }
    var choices by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var calendarAccess by remember { mutableStateOf<VerifiedGoogleAccess?>(null) }
    suspend fun reload() { settings = binding.settings() }
    LaunchedEffect(binding) {
        try { reload() } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
    }
    suspend fun accept(module: GoogleModule, result: AuthorizationResult) {
        val access = auth.verified(result, binding.load())
        if (module == GoogleModule.CALENDAR) {
            choices = GoogleCalendarApi().calendars(access).mapNotNull {
                val id = it.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
                id to it.optString("summary").ifBlank { id }
            }
            calendarAccess = access
        } else {
            binding.configure(access, module)
            reload()
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        scope.launch {
            try {
                val module = pending
                val data = result.data
                if (module != null && result.resultCode == Activity.RESULT_OK && data != null) accept(module, auth.resolve(data))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false; pending = null }
        }
    }
    fun connect(module: GoogleModule) {
        if (busy) return
        busy = true; error = false; pending = module
        scope.launch {
            var delegated = false
            try {
                val result = auth.request(module, binding.load())
                val intent = result.pendingIntent
                if (result.hasResolution() && intent != null) {
                    launcher.launch(IntentSenderRequest.Builder(intent.intentSender).build())
                    delegated = true
                } else accept(module, result)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { if (!delegated) { busy = false; pending = null } }
        }
    }
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(settings?.owner?.email ?: stringResource(R.string.cajuz_google_unbound), style = MaterialTheme.typography.titleMedium)
        for (module in visibleCarluzGoogleModules) {
            val enabled = module in settings?.modules.orEmpty()
            val label = when (module) {
                GoogleModule.GMAIL -> "Gmail"
                GoogleModule.CALENDAR -> "Google Calendar"
                GoogleModule.DRIVE -> "Google Drive"
                GoogleModule.CONTACTS -> stringResource(R.string.cajuz_google_contacts)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(label)
                    Text(if (enabled) stringResource(R.string.cajuz_google_configured) else stringResource(R.string.cajuz_google_unbound),
                        style = MaterialTheme.typography.bodySmall)
                    val selectedCalendar = settings?.calendar?.second
                    if (module == GoogleModule.CALENDAR && selectedCalendar != null) {
                        Text(selectedCalendar, style = MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton(enabled = !busy, onClick = { connect(module) }) {
                    Text(stringResource(if (enabled) R.string.cajuz_google_manage else R.string.cajuz_personal_connect))
                }
            }
            if (enabled) TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try { binding.disable(module); reload() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = true }
                    finally { busy = false }
                }
            }) { Text(stringResource(R.string.cajuz_google_disable)) }
            HorizontalDivider()
        }
        CajuzLegacyMailDraftRecovery(profile)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error) Text(stringResource(R.string.cajuz_google_settings_error), color = MaterialTheme.colorScheme.error)
    }
    val list = choices
    if (list != null) {
        AlertDialog(onDismissRequest = { choices = null; calendarAccess = null },
            title = { Text(stringResource(R.string.carluz_google_calendar_choose)) },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    if (list.isEmpty()) item { Text(stringResource(R.string.carluz_google_calendar_empty)) }
                    for (option in list) item(key = option.first) {
                        TextButton(onClick = {
                            val access = calendarAccess
                            if (access != null && !busy) {
                                choices = null; calendarAccess = null
                                busy = true
                                scope.launch {
                                    try { binding.configure(access, GoogleModule.CALENDAR, option); reload() }
                                    catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { error = true }
                                    finally { busy = false }
                                }
                            }
                        }) { Text(option.second) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choices = null; calendarAccess = null }) { Text(stringResource(R.string.common_cancel)) } })
    }
}
