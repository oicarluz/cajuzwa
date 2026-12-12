package com.wa.beastclient.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import com.wa.beastclient.ui.components.ExpressiveSegmentPosition
import com.wa.beastclient.ui.components.ExpressiveSegmentedActionRow
import com.wa.beastclient.ui.components.ExpressiveSegmentedGroup

@Composable
internal fun CajuzProfileIntegrationLinks(
    showAgenda: Boolean = true,
    showTasks: Boolean = true,
    onAgenda: () -> Unit,
    onTasks: () -> Unit,
) {
    if (!showAgenda && !showTasks) return
    ExpressiveSegmentedGroup(title = stringResource(R.string.cajuz_profile_integrations)) {
        if (showAgenda) ExpressiveSegmentedActionRow(
            icon = Icons.Rounded.DateRange,
            title = stringResource(R.string.cajuz_nav_agenda),
            subtitle = stringResource(R.string.cajuz_profile_agenda_subtitle),
            position = if (showTasks) ExpressiveSegmentPosition.TOP else ExpressiveSegmentPosition.SINGLE,
            onClick = onAgenda,
        )
        if (showTasks) ExpressiveSegmentedActionRow(
            icon = Icons.Rounded.TaskAlt,
            title = stringResource(R.string.cajuz_cfs_tasks),
            subtitle = stringResource(R.string.cajuz_profile_tasks_subtitle),
            position = if (showAgenda) ExpressiveSegmentPosition.BOTTOM else ExpressiveSegmentPosition.SINGLE,
            onClick = onTasks,
        )
    }
}
