package com.wa.beastclient.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.wa.beastclient.R
import com.wa.beastclient.core.links.*

/** Guide the user through the two system pages without pretending to own domain approvals. */
@Composable
internal fun CajuzLinkSetupSheet(onDismiss: () -> Unit) {
    val context=LocalContext.current
    var snapshot by remember { mutableStateOf(readLinkSetup(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { snapshot=readLinkSetup(context) }
    CajuzLinkSetupContent(snapshot,context.packageName,onDismiss) { target ->
        if(!openLinkDefaultsSettings(context,target)) {
            com.wa.beastclient.ui.screens.CajuzActionToast.makeText(context,R.string.carluz_link_settings_unavailable,Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
internal fun CajuzLinkSetupContent(snapshot: LinkSetupSnapshot, ownPackage: String, onDismiss: () -> Unit,
    onOpenSettings: (String) -> Unit) {
    val scheme=MaterialTheme.colorScheme
    CajuzExpandedDialog(
        onDismissRequest=onDismiss,
        title={Text(stringResource(R.string.links_settings_title))},
        text={
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text(when{
                    snapshot.enabledCount<0->stringResource(R.string.carluz_link_unknown)
                    snapshot.allEnabled->stringResource(R.string.links_settings_on)
                    else->stringResource(R.string.carluz_link_enabled_count,snapshot.enabledCount,WhatsAppLinks.HOSTS.size)
                },style=MaterialTheme.typography.titleMedium,color=scheme.onSurface,modifier=Modifier.testTag("carluz-link-count"))
                if(!snapshot.allEnabled) {
                    Text(stringResource(R.string.carluz_link_one_handler),color=scheme.onSurfaceVariant)
                    snapshot.officialApps.filter{ it.approvedHosts==null || it.approvedHosts.isNotEmpty() }.forEach{ app ->
                        val label=if(app.packageName=="com.whatsapp.w4b")
                            R.string.carluz_link_whatsapp_business else R.string.carluz_link_whatsapp
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                Text(stringResource(label),style=MaterialTheme.typography.titleSmall,color=scheme.onSurface)
                                Text(if(app.approvedHosts==null) stringResource(R.string.carluz_link_check_original)
                                    else stringResource(R.string.carluz_link_original_count,app.approvedHosts.size),
                                    style=MaterialTheme.typography.bodySmall,color=scheme.onSurfaceVariant)
                                OutlinedButton(onClick={onOpenSettings(app.packageName)},
                                    modifier=Modifier.fillMaxWidth().testTag("carluz-link-release-${app.packageName}")){
                                    Text(stringResource(R.string.carluz_link_release))
                                }
                            }
                        }
                    }
                    Text(stringResource(R.string.carluz_link_enable_carluz),color=scheme.onSurfaceVariant)
                    Text(stringResource(R.string.carluz_link_account_unchanged),style=MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton={Button(onClick={onOpenSettings(ownPackage)},modifier=Modifier.testTag("carluz-link-open-own")){
            Text(stringResource(R.string.carluz_link_open_own))
        }},
    )
}
