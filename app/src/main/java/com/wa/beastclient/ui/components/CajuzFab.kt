package com.wa.beastclient.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Single visual contract: the original Notes Material3 FAB, including theme-aware colors,
 * shape, size and elevation. Screens supply only the action, icon and placement.
 */
@Composable
internal fun CajuzFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    FloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        interactionSource = interactionSource,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        elevation = androidx.compose.material3.FloatingActionButtonDefaults.elevation(
            defaultElevation = 0.dp, pressedElevation = 2.dp, focusedElevation = 2.dp, hoveredElevation = 2.dp
        ),
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer,
        contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer,
        content = { content() },
    )
}

internal fun Modifier.cajuzFabInset(bottomPadding: Dp, stackIndex: Int = 0): Modifier =
    padding(end = 16.dp, bottom = bottomPadding + 12.dp + 70.dp * stackIndex)
