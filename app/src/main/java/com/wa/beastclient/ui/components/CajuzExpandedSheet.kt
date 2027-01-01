package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.LocalWaColors

/** Shared expanded bottom panel, matching the Message History sheet.
 * It owns its own height and insets; the underlying screen remains mounted.
 * Do not use for destructive confirmations, auth prompts or immersive viewers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CajuzExpandedSheet(
    onDismissRequest: () -> Unit,
    containerColor: Color = LocalWaColors.current.elevatedBar,
    dismissEnabled: Boolean = true,
    contentColor: Color = LocalWaColors.current.textPrimary,
    secureWindow: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val allowDismiss = rememberUpdatedState(dismissEnabled)
    val state = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target -> target != SheetValue.Hidden || allowDismiss.value }
    )
    ModalBottomSheet(
        onDismissRequest = { if (allowDismiss.value) onDismissRequest() },
        sheetState = state,
        containerColor = containerColor,
        contentColor = contentColor,
        properties = cajuzExpandedSheetProperties(secureWindow)
    ) {
        CompositionLocalProvider(LocalCajuzScrollTop provides 0.dp) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.88f).testTag("cajuz-expanded-sheet"), content = content)
        }
    }
}

/** Explicitly preserve FLAG_SECURE for sensitive authentication panels. */
@OptIn(ExperimentalMaterial3Api::class)
internal fun cajuzExpandedSheetProperties(secureWindow: Boolean) =
    ModalBottomSheetProperties(securePolicy = if(secureWindow) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit)

/** Slot-compatible replacement for substantive forms and viewers.
 * Existing lazy/scrollable content opts out of the outer scroll to stay bounded.
 * Actions remain reachable with the IME and large fonts. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CajuzExpandedDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    containerColor: Color = LocalWaColors.current.elevatedBar,
    titleContentColor: Color = LocalWaColors.current.textPrimary,
    textContentColor: Color = LocalWaColors.current.textSecondary,
    scrollBody: Boolean = true,
    dismissEnabled: Boolean = true,
    showClose: Boolean = true,
    secureWindow: Boolean = false
) {
    CajuzExpandedSheet(onDismissRequest, containerColor, dismissEnabled, secureWindow = secureWindow) {
        Row(
            Modifier.fillMaxWidth().padding(start=16.dp,end=8.dp,bottom=8.dp),
            verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp)
        ) {
            icon?.invoke()
            Box(Modifier.weight(1f)) {
                CompositionLocalProvider(LocalContentColor provides titleContentColor) {
                    ProvideTextStyle(MaterialTheme.typography.titleLarge) { title?.invoke() }
                }
            }
            if(showClose) IconButton(onClick=onDismissRequest,enabled=dismissEnabled) {
                Icon(Icons.Rounded.Close,stringResource(R.string.common_close),tint=titleContentColor)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal=16.dp).testTag("cajuz-expanded-body")) {
            CompositionLocalProvider(LocalContentColor provides textContentColor) {
                ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                    val body = text
                    if(body!=null) {
                        if(scrollBody) Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { body() }
                        else body()
                    }
                }
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),
            horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.End),
            verticalArrangement=Arrangement.spacedBy(4.dp)
        ) {
            dismissButton?.invoke()
            confirmButton()
        }
    }
}
