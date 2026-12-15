package com.wa.beastclient.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.LocalWaColors

internal data class CajuzConversationAction(
    val title: String,
    val checked: Boolean = false,
    val enabled: Boolean = true,
    val statusTint: Color? = null,
    val run: () -> Unit = {},
)

@Composable
internal fun CajuzConversationHeader(
    actions: List<CajuzConversationAction>,
    tabs: @Composable (Modifier) -> Unit,
) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs(Modifier.weight(1f))
        var menuOpen by remember { mutableStateOf(false) }
        if (actions.isNotEmpty()) Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("cajuz-conversation-overflow")) {
                Icon(
                    Icons.Rounded.MoreHoriz,
                    contentDescription = stringResource(R.string.cajuz_conversations_menu),
                    tint = colors.textPrimary,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                actions.forEach { action ->
                    DropdownMenuItem(
                        text = { Text(action.title) },
                        enabled = action.enabled,
                        trailingIcon = if (action.checked) {
                            { Icon(Icons.Rounded.Check, contentDescription = null) }
                        } else action.statusTint?.let { tint ->
                            { Box(Modifier.size(7.dp).background(tint, CircleShape)) }
                        },
                        onClick = { menuOpen = false; action.run() },
                    )
                }
            }
        }
    }
}

@Composable
internal fun CajuzSectionTabTitle(title: String, selected: Boolean, reducedMotion: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalWaColors.current
    val tint by animateColorAsState(
        if (selected) colors.textPrimary else colors.textSecondary,
        animationSpec = if (reducedMotion) snap() else spring(),
        label = "cajuz_header_section_tint",
    )
    Text(
        text = title,
        color = tint,
        fontSize = 24.sp,
        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
        letterSpacing = (-0.5).sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
