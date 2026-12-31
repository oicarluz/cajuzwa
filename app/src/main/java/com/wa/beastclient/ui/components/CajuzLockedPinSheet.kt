package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import com.wa.beastclient.ui.theme.LocalWaColors
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R

/**
 * Presentation only: the owner of the PIN, account/session guards and rate limit stays HomeScreen.
 * No rememberSaveable, logging, clipboard, or persistence of credentials in this surface.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CajuzLockedPinSheet(
    pin:String, confirmation:String, legacy:String, enrolling:Boolean, needsLegacy:Boolean,
    busy:Boolean,error:Int?, onPin:(String)->Unit,onConfirmation:(String)->Unit,onLegacy:(String)->Unit,
    onDismiss:()->Unit,onSubmit:()->Unit,
) {
    val scheme=MaterialTheme.colorScheme
    val colors=LocalWaColors.current
    val sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)
    val focus=remember { FocusRequester() }
    val keyboard=LocalSoftwareKeyboardController.current
    val valid=!busy && pin.length==4 && (!enrolling || pin==confirmation) && (!needsLegacy || legacy.isNotBlank())
    val dismiss={keyboard?.hide();onDismiss()}
    LaunchedEffect(sheetState,busy) {
        if(!busy) {
            // Wait for the window and sheet animation before requesting the input method.
            snapshotFlow { sheetState.currentValue }.first { it==SheetValue.Expanded }
            withFrameNanos { }
            focus.requestFocus()
            keyboard?.show()
        }
    }
    ModalBottomSheet(onDismissRequest=dismiss,sheetState=sheetState,
        containerColor=colors.elevatedBar, contentColor=colors.textPrimary,
        properties=cajuzExpandedSheetProperties(true)) {
        Column(Modifier.fillMaxWidth().testTag("locked-pin-panel")
            .verticalScroll(rememberScrollState()).padding(horizontal=20.dp).padding(bottom=12.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Icon(Icons.Rounded.Lock,null,tint=scheme.primary,modifier=Modifier.size(24.dp))
                Text(stringResource(if(enrolling) R.string.cajuz_locked_pin_create else R.string.home_filter_locked),
                    style=MaterialTheme.typography.titleLarge)
            }
            OutlinedTextField(
                value=pin,onValueChange={onPin(it.filter{ch->ch in '0'..'9'}.take(4))},
                label={Text(stringResource(R.string.cajuz_locked_pin_label))},
                modifier=Modifier.fillMaxWidth().focusRequester(focus).testTag("locked-pin-input"),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword,
                    imeAction=if(enrolling) ImeAction.Next else ImeAction.Done),
                keyboardActions=KeyboardActions(onDone={if(valid)onSubmit()}),
                visualTransformation=PasswordVisualTransformation(),singleLine=true,enabled=!busy
            )
            if(enrolling) OutlinedTextField(
                value=confirmation,onValueChange={onConfirmation(it.filter{ch->ch in '0'..'9'}.take(4))},
                label={Text(stringResource(R.string.cajuz_locked_pin_repeat))},
                modifier=Modifier.fillMaxWidth().testTag("locked-pin-confirmation"),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword,
                    imeAction=if(needsLegacy) ImeAction.Next else ImeAction.Done),
                keyboardActions=KeyboardActions(onDone={if(valid)onSubmit()}),
                visualTransformation=PasswordVisualTransformation(),singleLine=true,enabled=!busy
            )
            if(needsLegacy) OutlinedTextField(
                value=legacy,onValueChange={onLegacy(it.take(32))},
                label={Text(stringResource(R.string.cajuz_locked_pin_legacy))},
                modifier=Modifier.fillMaxWidth().testTag("locked-pin-legacy"),
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,imeAction=ImeAction.Done),
                keyboardActions=KeyboardActions(onDone={if(valid)onSubmit()}),
                visualTransformation=PasswordVisualTransformation(),singleLine=true,enabled=!busy
            )
            error?.let{Text(stringResource(it),color=scheme.error,modifier=Modifier.testTag("locked-pin-error"))}
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.End),
                verticalArrangement=Arrangement.spacedBy(4.dp)){
                TextButton(onClick=dismiss,modifier=Modifier.testTag("locked-pin-cancel")){
                    Text(stringResource(R.string.common_cancel))
                }
                Button(onClick=onSubmit,enabled=valid,modifier=Modifier.testTag("locked-pin-submit")){
                    Text(stringResource(R.string.cajuz_locked_pin_continue))
                }
            }
        }
    }
}
