package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import com.wa.beastclient.core.links.WhatsAppLinks
import com.wa.beastclient.ui.icons.WuppGlyphs

/** Account privacy and OS link routing. Recovery lives next to the phone in Profile. */
@Composable
internal fun CajuzAccountMenu(linkHostCount:Int,onPrivacy:()->Unit,onLinks:()->Unit) {
    Column(Modifier.fillMaxWidth().testTag("carluz-account-menu")){
        ExpressiveSegmentedActionRow(icon=WuppGlyphs.PrivacyKey,
            title=stringResource(R.string.carluz_account_privacy_label),
            position=ExpressiveSegmentPosition.TOP,onClick=onPrivacy)
        ExpressiveSegmentedActionRow(icon=WuppGlyphs.LinkOpen,
            title=stringResource(R.string.carluz_account_links_label),
            subtitle=if(linkHostCount<0) stringResource(R.string.carluz_account_links_unknown)
                else stringResource(R.string.carluz_account_links_count,linkHostCount,WhatsAppLinks.HOSTS.size),
            position=ExpressiveSegmentPosition.BOTTOM,onClick=onLinks)
    }
}
