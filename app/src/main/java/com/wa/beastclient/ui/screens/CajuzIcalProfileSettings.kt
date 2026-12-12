package com.wa.beastclient.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.agenda.CajuzCalendarSource
import com.wa.beastclient.domain.agenda.CajuzCalendarSubscription
import com.wa.beastclient.domain.agenda.DeviceCajuzCalendarSource
import com.wa.beastclient.domain.agenda.IcalProblem
import com.wa.beastclient.domain.agenda.MAX_ICAL_NAME
import com.wa.beastclient.domain.agenda.MAX_ICAL_SUBSCRIPTIONS
import com.wa.beastclient.domain.agenda.icalProblem
import com.wa.beastclient.domain.agenda.updateCalendarSubscription
import com.wa.beastclient.ui.components.ExpressiveSegmentedGroup
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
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
    IcalProblem.DUPLICATE -> R.string.cajuz_ical_duplicate
    IcalProblem.LIMIT -> R.string.cajuz_ical_limit
    IcalProblem.NAME -> R.string.cajuz_ical_invalid_name
}

@Composable
internal fun CajuzIcalProfileSettings(
    accountScope: String,
    accountGeneration: Long,
    isActive: Boolean = true,
    sourceOverride: CajuzCalendarSource? = null,
    embedded: Boolean = false,
) {
    val context = LocalContext.current.applicationContext
    if (!isActive || (sourceOverride == null && accountScope.isBlank())) return
    key(accountScope, accountGeneration) {
        val source = remember(context, sourceOverride) { sourceOverride ?: DeviceCajuzCalendarSource(context, accountScope) }
        if (embedded) IcalProfileContent(source) else {
            ExpressiveSegmentedGroup(stringResource(R.string.cajuz_nav_agenda)) { IcalProfileContent(source) }
        }
    }
}

@Composable
private fun IcalProfileContent(source: CajuzCalendarSource) {
    val colors = LocalWaColors.current
    val jobs = rememberCoroutineScope()
    val legacyName = stringResource(R.string.cajuz_ical_legacy_name)
    var calendars by remember(source) { mutableStateOf<List<CajuzCalendarSubscription>>(emptyList()) }
    var editing by remember(source) { mutableStateOf(false) }
    var editingId by remember(source) { mutableStateOf<String?>(null) }
    var loading by remember(source) { mutableStateOf(true) }
    var storageFailed by remember(source) { mutableStateOf(false) }
    var saving by remember(source) { mutableStateOf(false) }
    var confirmingRemoval by remember(source) { mutableStateOf(false) }
    var status by remember(source) { mutableStateOf<IcalProblem?>(null) }
    val current = calendars.firstOrNull { it.id == editingId }
    // Private input is never pre-populated with the connected URL or placed in saved instance state.
    var address by remember(editing, editingId) { mutableStateOf("") }
    var name by remember(editing, editingId) { mutableStateOf(current?.name?.ifBlank { legacyName }.orEmpty()) }
    LaunchedEffect(source) {
        try {
            calendars = source.configuredCalendars()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            status = icalProblem(error)
            storageFailed = true
        } finally {
            loading = false
        }
    }
    fun dismiss() { editing = false; editingId = null; status = null }
    BackHandler(enabled = editing && !saving && !confirmingRemoval) { dismiss() }
    if (confirmingRemoval && current != null) AlertDialog(
        onDismissRequest = { confirmingRemoval = false },
        title = { Text(stringResource(R.string.cajuz_ical_disconnect)) },
        text = { Text(stringResource(R.string.cajuz_ical_remove_confirm, current.name.ifBlank { legacyName })) },
        dismissButton = {
            TextButton(onClick = { confirmingRemoval = false }) { Text(stringResource(R.string.common_cancel)) }
        },
        confirmButton = {
            TextButton(modifier = Modifier.testTag("cajuz-ical-confirm-remove"), onClick = {
                confirmingRemoval = false
                saving = true
                jobs.launch {
                    try {
                        source.removeCalendar(current.id)
                        calendars = source.configuredCalendars()
                        dismiss()
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: Exception) {
                        status = icalProblem(error)
                    } finally { saving = false }
                }
            }) { Text(stringResource(R.string.cajuz_ical_disconnect), color = colors.antiDeleteRed) }
        },
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (!editing) {
            if (loading) Text(stringResource(R.string.cajuz_ical_loading), color = colors.textSecondary)
            if (!loading && !storageFailed && calendars.isEmpty()) Text(stringResource(R.string.cajuz_ical_empty_source),
                color = colors.textSecondary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            calendars.forEach { calendar ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .testTag("cajuz-ical-row-${calendar.id}")
                        .clickable(role = Role.Button) { editingId = calendar.id; editing = true; status = null }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(calendar.name.ifBlank { legacyName }, color = colors.textPrimary, fontSize = WuppTextSize.Body,
                        fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.cajuz_ical_edit_source), color = colors.textSecondary, fontSize = WuppTextSize.BodySmall)
                }
                HorizontalDivider(color = colors.divider)
            }
            TextButton(
                enabled = !loading && !storageFailed && calendars.size < MAX_ICAL_SUBSCRIPTIONS,
                modifier = Modifier.testTag("cajuz-ical-profile"),
                onClick = { editingId = null; editing = true; status = null },
            ) { Text(stringResource(R.string.cajuz_ical_add_source), color = colors.accentGreen) }
            if (calendars.size >= MAX_ICAL_SUBSCRIPTIONS) Text(stringResource(R.string.cajuz_ical_limit), color = colors.textSecondary)
        } else {
            Text(stringResource(R.string.cajuz_ical_direct_hint), color = colors.textSecondary)
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(MAX_ICAL_NAME); status = null },
                label = { Text(stringResource(R.string.cajuz_ical_source_name)) },
                modifier = Modifier.fillMaxWidth().testTag("cajuz-ical-name"), enabled = !saving,
                singleLine = true, isError = status == IcalProblem.NAME,
            )
            OutlinedTextField(
                value = address, onValueChange = { address = it.take(4096); status = null },
                label = { Text(stringResource(R.string.cajuz_ical_url)) },
                supportingText = if (current != null) ({ Text(stringResource(R.string.cajuz_ical_keep_address)) }) else null,
                modifier = Modifier.fillMaxWidth().testTag("cajuz-ical-url"), enabled = !saving, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                isError = status == IcalProblem.ADDRESS || status == IcalProblem.DUPLICATE,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(enabled = !saving, onClick = { dismiss() }) { Text(stringResource(R.string.common_cancel)) }
                TextButton(enabled = !saving, modifier = Modifier.testTag("cajuz-ical-submit"), onClick = {
                    saving = true
                    status = null
                    jobs.launch {
                        try {
                            updateCalendarSubscription(source, editingId, name, address, ZoneId.systemDefault())
                            calendars = source.configuredCalendars()
                            dismiss()
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (error: Exception) {
                            status = icalProblem(error)
                        } finally { saving = false }
                    }
                }) { Text(stringResource(if (saving) R.string.cajuz_ical_loading else R.string.common_save)) }
            }
            if (current != null) TextButton(enabled = !saving, onClick = { confirmingRemoval = true },
                modifier = Modifier.testTag("cajuz-ical-remove")) {
                Text(stringResource(R.string.cajuz_ical_disconnect), color = colors.antiDeleteRed)
            }
        }
        status?.let { Text(stringResource(it.asIcalMessage()), color = colors.textSecondary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
    }
}
