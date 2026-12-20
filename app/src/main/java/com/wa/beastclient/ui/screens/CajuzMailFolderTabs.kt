package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.mail.MailFolder
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppClassicUi
import com.wa.beastclient.ui.theme.WuppTextSize

internal val mailFolderOrder = listOf(MailFolder.INBOX, MailFolder.SENT, MailFolder.DRAFT,
    MailFolder.ARCHIVED, MailFolder.LATER, MailFolder.SPAM, MailFolder.TRASH)
internal class MailFolderSlide(val direction: Float)

@Composable
internal fun CajuzMailFolderTabs(active: MailFolder, reducedMotion: Boolean, onSelect: (MailFolder) -> Unit) {
    val colors = LocalWaColors.current
    val accent = colors.accentGreen
    val classic = LocalWuppClassicUi.current
    val outline = colors.textSecondary.copy(alpha = 0.28f)
    val strip = rememberLazyListState()
    val activeIndex = mailFolderOrder.indexOf(active)
    LaunchedEffect(activeIndex, reducedMotion) {
        if (activeIndex >= 0) {
            val layout = strip.layoutInfo
            val item = layout.visibleItemsInfo.find { it.index == activeIndex }
            if (item == null || item.offset < layout.viewportStartOffset ||
                item.offset + item.size > layout.viewportEndOffset) {
                if (reducedMotion) strip.scrollToItem(activeIndex) else strip.animateScrollToItem(activeIndex)
            }
        }
    }
    LazyRow(state = strip, modifier = Modifier.fillMaxWidth().testTag("cajuz-mail-folder-strip").selectableGroup(),
        contentPadding = PaddingValues(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        items(mailFolderOrder, key = { it.name }) { folder ->
            val selected = active == folder
            Box(compactTabHighlight(selected, accent, outline, reducedMotion, squareSelected = !classic)
                .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(folder) })
                .testTag("cajuz-mail-folder-${folder.name}")
                .padding(horizontal = 10.dp, vertical = 7.dp)) {
                Text(stringResource(mailFolderRes(folder)), fontSize = WuppTextSize.BodySmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) accent else colors.textSecondary, maxLines = 1)
            }
        }
    }
}
