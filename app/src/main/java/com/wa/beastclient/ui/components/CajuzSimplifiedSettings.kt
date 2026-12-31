package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.domain.stealth.AutoDownloadNetwork
import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.domain.stealth.ReadPopupScope
import com.wa.beastclient.domain.stealth.ReadPopupPosition
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.icons.WuppGlyphs

/** Project the existing flags without mutating data on open. After-reply wins in the old engine. */
internal enum class CajuzReceiptMode(val labelRes:Int,val hide:Boolean,val afterReply:Boolean) {
    NORMAL(R.string.carluz_receipt_normal,false,false),
    AFTER_REPLY(R.string.carluz_receipt_after_reply,false,true),
    NEVER(R.string.carluz_receipt_never,true,false);
    companion object { fun fromFlags(hide:Boolean,afterReply:Boolean)=when{
        afterReply->AFTER_REPLY;hide->NEVER;else->NORMAL
    } }
}
internal enum class CajuzVisualMaskMode(val labelRes:Int,val names:Boolean,val photos:Boolean) {
    NONE(R.string.carluz_mask_none,false,false),
    NAMES(R.string.carluz_mask_names,true,false),
    PHOTOS(R.string.carluz_mask_photos,false,true),
    BOTH(R.string.carluz_mask_both,true,true);
    companion object { fun fromFlags(names:Boolean,photos:Boolean)=entries.first{it.names==names&&it.photos==photos} }
}

/** Keep scope and position in the same place. The stored position is kept when disabled. */
@Composable
internal fun CajuzReadPopupPanel(scope:ReadPopupScope,position:ReadPopupPosition,onScope:(ReadPopupScope)->Unit,
    onPosition:(ReadPopupPosition)->Unit,onDismiss:()->Unit) {
    CajuzExpandedDialog(onDismissRequest=onDismiss,
        title={Text(stringResource(R.string.settings_read_popup_title))},
        text={
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Column(Modifier.fillMaxWidth().selectableGroup().testTag("read-popup-scope")){
                    ReadPopupScope.entries.forEach { item ->
                        CompactChoiceRow(item.title,item==scope,Modifier.testTag("read-popup-scope-${item.name}")){onScope(item)}
                    }
                }
                if(scope!=ReadPopupScope.OFF){
                    Text(stringResource(R.string.settings_read_popup_position_title),style=MaterialTheme.typography.titleSmall)
                    Column(Modifier.fillMaxWidth().selectableGroup().testTag("read-popup-position")){
                        ReadPopupPosition.entries.forEach{item->
                            CompactChoiceRow(item.title,item==position,Modifier.testTag("read-popup-position-${item.name}")){onPosition(item)}
                        }
                    }
                }
            }
        },
        confirmButton={TextButton(onClick=onDismiss){Text(stringResource(R.string.common_done))}}
    )
}
@Composable
private fun CompactChoiceRow(label:String,selected:Boolean,modifier:Modifier=Modifier,onClick:()->Unit){
    Row(modifier.fillMaxWidth().heightIn(min=48.dp).selectable(selected=selected,role=Role.RadioButton,onClick=onClick),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        RadioButton(selected=selected,onClick=null)
        Text(label,style=MaterialTheme.typography.bodyLarge)
    }
}

/** Download network masks are deliberately not reset by turning the master off. */
@Composable
internal fun CajuzMediaDownloadPanel(config:GlobalStealthConfig,onEnabled:(Boolean)->Unit,
    onNetwork:(AutoDownloadNetwork)->Unit,onDismiss:()->Unit) {
    CajuzExpandedDialog(onDismissRequest=onDismiss,
        title={Text(appString(R.string.ui_contact_info_media_auto_download))},
        text={
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(stringResource(R.string.carluz_auto_download_toggle),Modifier.weight(1f))
                    Switch(config.autoDownloadEnabled,onCheckedChange=onEnabled,modifier=Modifier.testTag("media-download-toggle"))
                }
                if(config.autoDownloadEnabled) {
                    ExpressiveSegmentedActionRow(icon=WuppGlyphs.Signal,
                        title=appString(R.string.home_when_using_mobile_data),
                        subtitle=StealthMatrixManager.formatAutoDownloadSummary(config.autoDownloadMobileMask),
                        position=ExpressiveSegmentPosition.TOP,onClick={onNetwork(AutoDownloadNetwork.MOBILE)})
                    ExpressiveSegmentedActionRow(icon=WuppGlyphs.Wifi,
                        title=appString(R.string.home_when_connected_on_wi_fi),
                        subtitle=StealthMatrixManager.formatAutoDownloadSummary(config.autoDownloadWifiMask),
                        position=ExpressiveSegmentPosition.MIDDLE,onClick={onNetwork(AutoDownloadNetwork.WIFI)})
                    ExpressiveSegmentedActionRow(icon=WuppGlyphs.Globe,
                        title=appString(R.string.home_when_roaming),
                        subtitle=StealthMatrixManager.formatAutoDownloadSummary(config.autoDownloadRoamingMask),
                        position=ExpressiveSegmentPosition.BOTTOM,onClick={onNetwork(AutoDownloadNetwork.ROAMING)})
                }
            }
        },
        confirmButton={TextButton(onClick=onDismiss){Text(stringResource(R.string.common_done))}}
    )
}

@Composable
internal fun CajuzBackupChoicePanel(onSelect:(SettingsBackupMode)->Unit,onDismiss:()->Unit){
    CajuzExpandedDialog(onDismissRequest=onDismiss,
        title={Text(stringResource(R.string.carluz_backup_restore_title))},
        text={
            Column(Modifier.fillMaxWidth()){
                ExpressiveSegmentedActionRow(icon=WuppGlyphs.CloudUp,
                    title=stringResource(R.string.settings_backup_row_title),
                    subtitle=stringResource(R.string.settings_backup_row_subtitle),
                    position=ExpressiveSegmentPosition.TOP,onClick={onSelect(SettingsBackupMode.BACKUP)})
                ExpressiveSegmentedActionRow(icon=WuppGlyphs.CloudDown,
                    title=stringResource(R.string.settings_restore_row_title),
                    subtitle=stringResource(R.string.settings_restore_row_subtitle),
                    position=ExpressiveSegmentPosition.BOTTOM,onClick={onSelect(SettingsBackupMode.RESTORE)})
            }
        },
        confirmButton={TextButton(onClick=onDismiss){Text(stringResource(R.string.common_close))}}
    )
}
