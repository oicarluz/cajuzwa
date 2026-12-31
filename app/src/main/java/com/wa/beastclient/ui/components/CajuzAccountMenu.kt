package com.wa.beastclient.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import com.wa.beastclient.core.links.WhatsAppLinks
import com.wa.beastclient.ui.icons.WuppGlyphs

/** Relocated from the redundant Account menu to Privacy and Integrations respectively. */
@Composable
internal fun CajuzAccountPrivacyEntry(onPrivacy:()->Unit) {
    ExpressiveSegmentedActionRow(icon=WuppGlyphs.PrivacyKey,
        title=stringResource(R.string.carluz_account_privacy_label),
        position=ExpressiveSegmentPosition.SINGLE,onClick=onPrivacy)
}
@Composable
internal fun CajuzLinkPreferenceEntry(linkHostCount:Int,onLinks:()->Unit) {
    ExpressiveSegmentedActionRow(icon=WuppGlyphs.LinkOpen,
        title=stringResource(R.string.carluz_account_links_label),
        subtitle=if(linkHostCount<0) stringResource(R.string.carluz_account_links_unknown)
            else stringResource(R.string.carluz_account_links_count,linkHostCount,WhatsAppLinks.HOSTS.size),
        position=ExpressiveSegmentPosition.SINGLE,onClick=onLinks)
}
