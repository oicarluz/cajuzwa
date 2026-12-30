package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
@Composable
internal fun CajuzLockedPinSheet(
    pin:String, confirmation:String, legacy:String, enrolling:Boolean, needsLegacy:Boolean,
    busy:Boolean,error:Int?, onPin:(String)->Unit,onConfirmation:(String)->Unit,onLegacy:(String)->Unit,
    onDismiss:()->Unit,onSubmit:()->Unit,
) {
    val scheme=MaterialTheme.colorScheme
    CajuzExpandedDialog(
        onDismissRequest=onDismiss,
        secureWindow=true,
        showClose=false,
        title={Text(stringResource(if(enrolling) R.string.cajuz_locked_pin_create else R.string.home_filter_locked))},
        icon={Icon(Icons.Rounded.Lock,null,tint=scheme.primary)},
        text={
            Column(Modifier.fillMaxWidth().padding(top=8.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                OutlinedTextField(
                    value=pin,onValueChange={onPin(it.filter{ch->ch in '0'..'9'}.take(4))},
                    label={Text(stringResource(R.string.cajuz_locked_pin_label))},
                    modifier=Modifier.fillMaxWidth().testTag("locked-pin-input"),
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),
                    visualTransformation=PasswordVisualTransformation(),singleLine=true,enabled=!busy
                )
                if(enrolling) OutlinedTextField(
                    value=confirmation,onValueChange={onConfirmation(it.filter{ch->ch in '0'..'9'}.take(4))},
                    label={Text(stringResource(R.string.cajuz_locked_pin_repeat))},
                    modifier=Modifier.fillMaxWidth().testTag("locked-pin-confirmation"),
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),
                    visualTransformation=PasswordVisualTransformation(),singleLine=true,enabled=!busy
                )
                if(needsLegacy) OutlinedTextField(
                    value=legacy,onValueChange={onLegacy(it.take(32))},
                    label={Text(stringResource(R.string.cajuz_locked_pin_legacy))},
                    modifier=Modifier.fillMaxWidth().testTag("locked-pin-legacy"),
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),
                    visualTransformation=PasswordVisualTransformation(),singleLine=true,enabled=!busy
                )
                error?.let{Text(stringResource(it),color=scheme.error,modifier=Modifier.testTag("locked-pin-error"))}
                if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton={
            Button(onClick=onSubmit,enabled=!busy && pin.length==4 &&
                (!enrolling || pin==confirmation) && (!needsLegacy || legacy.isNotBlank()),
                modifier=Modifier.testTag("locked-pin-submit")){
                Text(stringResource(R.string.cajuz_locked_pin_continue))
            }
        },
        dismissButton={TextButton(onClick=onDismiss,modifier=Modifier.testTag("locked-pin-cancel")){
            Text(stringResource(R.string.common_cancel))
        }}
    )
}
