package com.wa.beastclient.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import com.wa.beastclient.ui.components.ExpressiveSegmentPosition
import com.wa.beastclient.ui.components.ExpressiveSegmentedActionRow
import com.wa.beastclient.ui.components.ExpressiveSegmentedGroup

@Composable
internal fun CajuzProfileIntegrationLinks(
    showAgenda: Boolean = true,
    onAgenda: () -> Unit,
) {
    val rowCount = if (showAgenda) 1 else 0
    if (rowCount == 0) return
    fun rowPosition(index: Int) = when {
        rowCount == 1 -> ExpressiveSegmentPosition.SINGLE
        index == 0 -> ExpressiveSegmentPosition.TOP
        index == rowCount - 1 -> ExpressiveSegmentPosition.BOTTOM
        else -> ExpressiveSegmentPosition.MIDDLE
    }
    ExpressiveSegmentedGroup(title = stringResource(R.string.cajuz_profile_integrations)) {
        if (showAgenda) ExpressiveSegmentedActionRow(
            icon = Icons.Rounded.DateRange,
            title = stringResource(R.string.cajuz_nav_agenda),
            subtitle = stringResource(R.string.cajuz_profile_agenda_subtitle),
            position = rowPosition(0),
            onClick = onAgenda,
        )
    }
}
