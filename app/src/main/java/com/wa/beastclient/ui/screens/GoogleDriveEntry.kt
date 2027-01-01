package com.wa.beastclient.ui.screens

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.wa.beastclient.ui.components.LocalCajuzScrollTop
import com.wa.beastclient.ui.components.CajuzPinnedChrome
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.time.YearMonth

@Composable
internal fun GoogleDriveEntry(
    account: String, generation: Long, notes: Boolean, bottom: Dp,
    onOpenSettings: () -> Unit = {}, finance: Boolean = false,
    financeMonth: MutableState<YearMonth>? = null, financeManagement:Boolean = false, financeManagementStart:FinanceManagementSection = FinanceManagementSection.BANKS, onFinanceManage:(FinanceManagementSection)->Unit = {},
    workspaces:CajuzWorkspaceFilterState?=null,manageWorkspaces:Boolean=false,onManageWorkspaces:()->Unit=onOpenSettings,
    searchTarget:GlobalSearchTarget?=null,onSearchTargetConsumed:()->Unit={},openStagesInitially:Boolean=false,
    legacy: @Composable () -> Unit,
) {
    if (account.isBlank()) { legacy(); return }
    key(account, generation, notes, finance, financeManagement,manageWorkspaces) {
        val context = LocalContext.current
        val activity = context.googleActivity()
        val binding = remember(context, account) { GoogleOwnerBinding(context, account) }
        val auth = remember(activity) { activity?.let(::GoogleAccess) }
        var ready by remember { mutableStateOf(false) }
        var config by remember { mutableStateOf<GoogleIntegrationSettings?>(null) }
        var token by remember { mutableStateOf<VerifiedGoogleAccess?>(null) }
        var error by remember { mutableStateOf(false) }
        val online = rememberValidatedDriveConnection(context)
        var renewal by remember(binding) { mutableIntStateOf(0) }
        var configError by remember(binding) { mutableStateOf(false) }
        var configAttempt by remember(binding) { mutableIntStateOf(0) }
        LaunchedEffect(binding, configAttempt) {
            ready = false
            configError = false
            try { config = binding.settings() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { configError = true; error = true }
            finally { ready = true }
        }
        LaunchedEffect(binding, auth, online, config, renewal) {
            val selected = config
            if (!online || auth == null || selected == null || GoogleModule.DRIVE !in selected.modules) {
                token = null
                return@LaunchedEffect
            }
            var wait = 2_000L
            if (renewal > 0) { token = null; delay(2_000L) }
            while (true) {
                try {
                    val result = auth.request(GoogleModule.DRIVE, selected.owner)
                    val verified = if (result.hasResolution()) null else auth.verified(result, selected.owner)
                    token = verified
                    error = verified == null
                    if (verified != null) { wait = 2_000L; delay(35 * 60_000L); continue }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { token = null; error = true }
                delay(wait)
                wait = (wait * 2).coerceAtMost(60_000L)
            }
        }
        val selected = config
        LaunchedEffect(ready,selected,searchTarget){
            if(ready&&!notes&&searchTarget!=null&&(selected==null||GoogleModule.DRIVE !in selected.modules)){
                cajuzToast(context,context.getString(R.string.carluz_search_not_available));onSearchTargetConsumed()
            }
        }
        LaunchedEffect(ready,selected) {
            if(ready)workspaces?.bind(selected?.takeIf{GoogleModule.DRIVE in it.modules}?.owner?.subject)
        }
        Column(Modifier.fillMaxSize()) {
            if (!ready) {
                Box(Modifier.padding(top=LocalCajuzScrollTop.current)) {
                    if (notes) CajuzNotesLoadState(false) {} else CajuzSyncInline(CajuzSyncTone.WORKING)
                }
            } else if (notes && configError) {
                // A failed identity read is not proof that Drive is unconfigured.
                // Keep the account boundary intact and let the user retry locally.
                Box(Modifier.padding(top=LocalCajuzScrollTop.current)) { CajuzNotesLoadState(true) { configAttempt++ } }
            } else if (selected != null && GoogleModule.DRIVE in selected.modules) {
                CajuzPinnedChrome(modifier=Modifier.weight(1f), fixed={
                    if (error && !notes) Text(stringResource(R.string.carluz_drive_error))
                }, body={
                Box(Modifier.weight(1f)) {
                    val isCurrent: suspend (GoogleOwner) -> Boolean = { expected ->
                        val latest = binding.settings()
                        latest?.owner?.subject == expected.subject && GoogleModule.DRIVE in latest.modules
                    }
                    when {
                        finance -> FinancePersonalPane(account, selected.owner, bottom, token, online,
                            onOpenSettings, isCurrent, requireNotNull(financeMonth), financeManagement, financeManagementStart, onFinanceManage,searchTarget,onSearchTargetConsumed, onRenewAuthorization = { renewal++ })
                        else -> GoogleDrivePane(account, selected.owner, notes, bottom, onOpenSettings,
                            token, online, { renewal++ }, isCurrent,workspaces,manageWorkspaces,onManageWorkspaces,searchTarget,onSearchTargetConsumed,openStagesInitially)
                    }
                }
                })
            } else {
                CajuzPinnedChrome(modifier=Modifier.weight(1f),fixed={
                    TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.cajuz_google_integrations)) }
                },body={ Box(Modifier.weight(1f)) { legacy() } })
            }
        }
    }
}


@Composable
internal fun rememberValidatedDriveConnection(context: Context): Boolean {
    val manager = remember(context) { context.getSystemService(ConnectivityManager::class.java) }
    fun validated(): Boolean = manager?.let {
        it.getNetworkCapabilities(it.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } == true
    var online by remember(manager) { mutableStateOf(validated()) }
    val events = remember(manager) { Channel<Unit>(Channel.CONFLATED) }
    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { events.trySend(Unit) }
            override fun onLost(network: Network) { events.trySend(Unit) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { events.trySend(Unit) }
        }
        val registered = runCatching { manager?.registerDefaultNetworkCallback(callback); manager != null }.getOrDefault(false)
        onDispose { if (registered) runCatching { manager?.unregisterNetworkCallback(callback) } }
    }
    LaunchedEffect(manager, events) {
        while (true) {
            online = validated()
            withTimeoutOrNull(15_000L) { events.receive() }
        }
    }
    return online
}
