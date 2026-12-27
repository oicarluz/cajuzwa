package com.wa.beastclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.LocalWaColors

internal data class CajuzConversationAction(
    val title: String,
    val checked: Boolean = false,
    val enabled: Boolean = true,
    val statusTint: Color? = null,
    val switchOn: Boolean? = null,
    val run: () -> Unit = {},
)

@Composable
internal fun CajuzConversationHeader(
    actions: List<CajuzConversationAction>,
    tabs: @Composable (Modifier) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs(Modifier.weight(1f))
        CajuzConversationOverflow(actions)
    }
}

@Composable
internal fun CajuzConversationOverflow(actions: List<CajuzConversationAction>) {
    val colors = LocalWaColors.current
    var menuOpen by remember { mutableStateOf(false) }
    if (actions.isNotEmpty()) Box {
        IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("cajuz-conversation-overflow")) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.cajuz_conversations_menu),
                tint = colors.textPrimary,
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.title, maxLines = 1) },
                    modifier = Modifier.height(if (action.switchOn == null) 44.dp else 48.dp).semantics {
                        action.switchOn?.let { checked ->
                            role = Role.Switch
                            toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    enabled = action.enabled,
                    trailingIcon = if (action.switchOn != null) {
                        { Switch(checked = action.switchOn, onCheckedChange = null) }
                    } else if (action.checked) {
                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                    } else action.statusTint?.let { tint ->
                        { Box(Modifier.size(7.dp).background(tint, CircleShape)) }
                    },
                    onClick = { if (action.switchOn == null) menuOpen = false; action.run() },
                )
            }
        }
    }
}
