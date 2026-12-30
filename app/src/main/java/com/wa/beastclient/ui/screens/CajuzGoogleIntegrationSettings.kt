package com.wa.beastclient.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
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
    var initializing by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<GoogleModule?>(null) }
    suspend fun reload() { settings = binding.settings() }
    LaunchedEffect(binding) {
        try { reload() } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
        finally { initializing = false }
    }
    suspend fun accept(module: GoogleModule, result: AuthorizationResult) {
        val access = auth.verified(result, binding.load())
        if (module == GoogleModule.CALENDAR) GoogleCalendarApi().calendars(access)
        binding.configure(access, module)
        reload()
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
        if (busy || initializing) return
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
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CajuzGoogleIntegrationPanel(settings?.owner?.email, settings?.modules.orEmpty(), busy || initializing, error,
            onManage = ::connect,
            onDisable = { module ->
                if (!busy && !initializing) {
                    busy = true; error = false
                    scope.launch {
                        try { binding.disable(module); reload() }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { error = true }
                        finally { busy = false }
                    }
                }
            })
        CajuzLegacyMailDraftRecovery(profile)
    }
}

/** Compact Material expressive presentation. Authorization and storage remain in the caller. */
@Composable
internal fun CajuzGoogleIntegrationPanel(email: String?, enabledModules: Set<GoogleModule>,
    busy: Boolean, error: Boolean, onManage: (GoogleModule) -> Unit, onDisable: (GoogleModule) -> Unit) {
    val scheme=MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().testTag("google-integration-panel"),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Surface(shape=RoundedCornerShape(28.dp),color=scheme.primaryContainer,contentColor=scheme.onPrimaryContainer,
            modifier=Modifier.fillMaxWidth().testTag("google-integration-account")){
            Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(14.dp)){
                Surface(shape=CircleShape,color=scheme.primary,contentColor=scheme.onPrimary,modifier=Modifier.size(48.dp)){
                    Box(contentAlignment=Alignment.Center){Icon(Icons.Rounded.AccountCircle,null,Modifier.size(30.dp))}
                }
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                    Text(stringResource(R.string.carluz_google_account_label),style=MaterialTheme.typography.labelMedium)
                    Text(email ?: stringResource(R.string.cajuz_google_unbound),
                        style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
            }
        }
        visibleCarluzGoogleModules.forEach { module ->
            key(module) {
                val configured=module in enabledModules
                val label=when(module){
                    GoogleModule.GMAIL->"Gmail"
                    GoogleModule.CALENDAR->"Google Calendar"
                    GoogleModule.DRIVE->"Google Drive"
                    GoogleModule.CONTACTS->stringResource(R.string.cajuz_google_contacts)
                }
                val icon=when(module){
                    GoogleModule.GMAIL->Icons.Rounded.Mail
                    GoogleModule.CALENDAR->Icons.Rounded.DateRange
                    GoogleModule.DRIVE->Icons.Rounded.Folder
                    GoogleModule.CONTACTS->Icons.Rounded.Person
                }
                var menuOpen by remember { mutableStateOf(false) }
                LaunchedEffect(busy,configured) { if(busy || !configured) menuOpen=false }
                Surface(shape=RoundedCornerShape(24.dp),color=scheme.surfaceContainerHigh,
                    contentColor=scheme.onSurface,modifier=Modifier.fillMaxWidth().testTag("google-integration-module-${module.name}")){
                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=12.dp),
                        horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
                        Surface(shape=RoundedCornerShape(16.dp),color=scheme.secondaryContainer,
                            contentColor=scheme.onSecondaryContainer,modifier=Modifier.size(46.dp)){
                            Box(contentAlignment=Alignment.Center){Icon(icon,null,Modifier.size(24.dp))}
                        }
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
                            Text(label,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                                Box(Modifier.size(7.dp).background(if(configured)scheme.primary else scheme.outline,CircleShape))
                                Text(stringResource(if(configured)R.string.carluz_google_configured_short else R.string.carluz_google_unconfigured_short),
                                    color=scheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                            }
                        }
                        if(configured) {
                            Box {
                                IconButton(onClick={menuOpen=true},enabled=!busy,modifier=Modifier.testTag("google-integration-menu-${module.name}")){
                                    Icon(Icons.Rounded.MoreVert,stringResource(R.string.carluz_google_module_options,label))
                                }
                                DropdownMenu(expanded=menuOpen,onDismissRequest={menuOpen=false}){
                                    DropdownMenuItem(text={Text(stringResource(R.string.cajuz_google_manage))},
                                        leadingIcon={Icon(Icons.Rounded.Settings,null)},
                                        onClick={menuOpen=false;onManage(module)},modifier=Modifier.testTag("google-integration-manage-${module.name}"))
                                    DropdownMenuItem(text={Text(stringResource(R.string.cajuz_google_disable))},
                                        leadingIcon={Icon(Icons.Rounded.Close,null,tint=scheme.error)},
                                        onClick={menuOpen=false;onDisable(module)},modifier=Modifier.testTag("google-integration-disable-${module.name}"))
                                }
                            }
                        }else{
                            FilledTonalIconButton(onClick={onManage(module)},enabled=!busy,
                                modifier=Modifier.testTag("google-integration-connect-${module.name}")){
                                Icon(Icons.Rounded.Add,stringResource(R.string.carluz_google_module_connect,label))
                            }
                        }
                    }
                }
            }
        }
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("google-integration-progress"))
        if(error) Text(stringResource(R.string.cajuz_google_settings_error), color=scheme.error,
            style=MaterialTheme.typography.bodySmall, modifier=Modifier.testTag("google-integration-error"))
    }
}
