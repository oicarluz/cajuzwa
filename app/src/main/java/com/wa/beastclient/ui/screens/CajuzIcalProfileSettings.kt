package com.wa.beastclient.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.agenda.CajuzCalendarSource
import com.wa.beastclient.domain.agenda.DeviceCajuzCalendarSource
import com.wa.beastclient.domain.agenda.IcalProblem
import com.wa.beastclient.domain.agenda.icalProblem
import com.wa.beastclient.domain.agenda.validCajuzCalendarUrl
import com.wa.beastclient.ui.theme.LocalWaColors
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@StringRes
internal fun IcalProblem.asIcalMessage(): Int = when (this) {
    IcalProblem.ADDRESS -> R.string.cajuz_ical_invalid
    IcalProblem.ACCESS -> R.string.cajuz_ical_error_access
    IcalProblem.MISSING -> R.string.cajuz_ical_error_missing
    IcalProblem.FORMAT -> R.string.cajuz_ical_error_format
    IcalProblem.REDIRECT -> R.string.cajuz_ical_error_redirect
    IcalProblem.NETWORK -> R.string.cajuz_ical_error_network
    IcalProblem.SERVER -> R.string.cajuz_ical_error_server
    IcalProblem.SIZE -> R.string.cajuz_ical_error_size
    IcalProblem.STORAGE -> R.string.cajuz_ical_error_storage
}

@Composable
internal fun CajuzIcalProfileSettings(
    accountScope: String,
    accountGeneration: Long,
    isActive: Boolean = true,
    sourceOverride: CajuzCalendarSource? = null,
) {
    val context = LocalContext.current.applicationContext
    if (sourceOverride == null && accountScope.isBlank()) return
    key(accountScope, accountGeneration, isActive) {
        val source = remember(context, sourceOverride) { sourceOverride ?: DeviceCajuzCalendarSource(context, accountScope) }
        IcalProfileForm(source, isActive)
    }
}

@Composable
private fun IcalProfileForm(source: CajuzCalendarSource, isActive: Boolean) {
    val colors = LocalWaColors.current
    val jobs = rememberCoroutineScope()
    var configured by remember(source) { mutableStateOf(false) }
    var editing by remember(source) { mutableStateOf(false) }
    var loading by remember(source) { mutableStateOf(true) }
    var saving by remember(source) { mutableStateOf(false) }
    var status by remember(source) { mutableStateOf<IcalProblem?>(null) }
    // Private, write-only input: no saved-state, echo or auto-fill with the stored URL.
    var address by remember(editing) { mutableStateOf("") }
    LaunchedEffect(isActive, source) {
        if (!isActive) return@LaunchedEffect
        try {
            configured = source.configuredAddress() != null
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            status = icalProblem(error)
        } finally {
            loading = false
        }
    }
    BackHandler(enabled = isActive && editing && !saving) {
        editing = false
        status = null
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (status != null) Text(stringResource(requireNotNull(status).asIcalMessage()), color = colors.textSecondary)
            if (!editing) {
                TextButton(enabled = !loading && isActive, modifier = Modifier.testTag("cajuz-ical-profile"),
                    onClick = { editing = true; status = null }) {
                    Text(stringResource(if (configured) R.string.cajuz_ical_manage else R.string.cajuz_ical_connect))
                }
            } else {
                Text(stringResource(R.string.cajuz_ical_direct_hint))
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it.take(4096); status = null },
                    label = { Text(stringResource(R.string.cajuz_ical_url)) },
                    modifier = Modifier.fillMaxWidth().testTag("cajuz-ical-url"),
                    enabled = !saving,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = status != null,
                )
                if (configured) TextButton(enabled = !saving, onClick = {
                    saving = true
                    jobs.launch {
                        try {
                            source.disconnect()
                            configured = false
                            status = null
                            editing = false
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (error: Exception) {
                            status = icalProblem(error)
                        } finally {
                            saving = false
                        }
                    }
                }) { Text(stringResource(R.string.cajuz_ical_disconnect)) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(enabled = !saving, onClick = { editing = false; status = null }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                    TextButton(enabled = !saving, modifier = Modifier.testTag("cajuz-ical-submit"), onClick = {
                        val candidate = validCajuzCalendarUrl(address)?.toString()
                        if (candidate == null) {
                            status = IcalProblem.ADDRESS
                        } else {
                            saving = true
                            status = null
                            jobs.launch {
                                try {
                                    // A failed fetch must never replace the previous working URL.
                                    source.download(candidate, ZoneId.systemDefault())
                                    source.saveAddress(candidate)
                                    configured = true
                                    editing = false
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (error: Exception) {
                                    status = icalProblem(error)
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    }) {
                        Text(stringResource(if (saving) R.string.cajuz_ical_loading else R.string.cajuz_ical_connect))
                    }
                }
            }
        }
    }
}
