package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import java.time.LocalTime
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import com.wa.beastclient.R
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val brazilDateLocale = Locale.forLanguageTag("pt-BR")
private val brazilDateFormat = DateTimeFormatter.ofPattern("dd/MM/uuuu", brazilDateLocale)
private val brazilDateTimeFormat = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm", brazilDateLocale)

internal fun brazilianDateLabel(date: String): String = runCatching {
    LocalDate.parse(date).format(brazilDateFormat)
}.getOrDefault(date)

internal fun brazilianLocalDateTimeLabel(dateTime: String): String = runCatching {
    LocalDateTime.parse(dateTime).format(brazilDateTimeFormat)
}.getOrDefault(dateTime)

internal fun brazilianPeriodLabel(start: String, end: String): String =
    listOf(start, end).filter { it.isNotBlank() }.distinct().joinToString(" – ", transform = ::brazilianDateLabel)

/** Shared Gregorian picker for all date selection; use UTC date-only conversion, including bounds. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CajuzMaterialDateDialog(
    initial: LocalDate,
    title: String,
    onDismiss: () -> Unit,
    onDate: (LocalDate) -> Unit,
    enabled: Boolean = true,
    pickerModifier: Modifier = Modifier,
    minDate: LocalDate? = null,
    maxDate: LocalDate? = null,
) {
    val selected = initial.let { day -> if (minDate != null && day < minDate) minDate else day }
        .let { day -> if (maxDate != null && day > maxDate) maxDate else day }
    val years = (minDate?.year ?: minOf(1900, selected.year))..(maxDate?.year ?: maxOf(2100, selected.year))
    val allowed = remember(minDate, maxDate) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val day = agendaPickerDate(utcTimeMillis)
                return (minDate == null || day >= minDate) && (maxDate == null || day <= maxDate)
            }
            override fun isSelectableYear(year: Int): Boolean =
                (minDate == null || year >= minDate.year) && (maxDate == null || year <= maxDate.year)
        }
    }
    val state = rememberDatePickerState(initialSelectedDateMillis = agendaPickerMillis(selected),
        yearRange = years, selectableDates = allowed)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                modifier = Modifier.testTag("cajuz-date-picker-confirm"),
                enabled = enabled && state.selectedDateMillis?.let(allowed::isSelectableDate) == true,
                onClick = {
                    val chosen = agendaPickerDate(requireNotNull(state.selectedDateMillis))
                    onDate(chosen)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.carluz_google_event_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("cajuz-date-picker-cancel")) { Text(stringResource(R.string.carluz_google_event_cancel)) }
        },
    ) {
        DatePicker(state = state, modifier = pickerModifier, showModeToggle = false,
            title = { Text(title, Modifier.padding(start = 24.dp, top = 16.dp)) })
    }
}

@Composable
internal fun BrazilianDateButton(value: String, label: Int, enabled: Boolean, onDate: (String) -> Unit,
    modifier: Modifier = Modifier, minDate: LocalDate? = null, maxDate: LocalDate? = null,
    pickerModifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val labelText = stringResource(label)
    FilledTonalButton(
        modifier = modifier.heightIn(min = 48.dp).semantics { contentDescription = labelText },
        enabled = enabled,
        onClick = { open = true },
    ) {
        Icon(Icons.Rounded.DateRange, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(value.takeIf(String::isNotBlank)?.let(::brazilianDateLabel) ?: labelText)
    }
    if (open) {
        CajuzMaterialDateDialog(
            initial = runCatching { LocalDate.parse(value) }.getOrElse { LocalDate.now() },
            title = labelText,
            onDismiss = { open = false },
            onDate = { onDate(it.toString()) },
            enabled = enabled, minDate = minDate, maxDate = maxDate, pickerModifier = pickerModifier,
        )
    }
}


/** The same 24-hour Material clock/numeric control as the Agenda editor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CajuzMaterialTimeDialog(
    initial: LocalTime, title: String, onDismiss: () -> Unit, onTime: (LocalTime) -> Unit,
    enabled: Boolean = true, pickerModifier: Modifier = Modifier,
) {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    val small = LocalConfiguration.current.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.25f
    var numeric by rememberSaveable { mutableStateOf(small) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                if (numeric) TimeInput(state, modifier = pickerModifier)
                else TimePicker(state, modifier = pickerModifier)
                IconButton(onClick = { numeric = !numeric }, enabled = enabled) {
                    Icon(if (numeric) Icons.Rounded.AccessTime else Icons.Rounded.Keyboard,
                        stringResource(if (numeric) R.string.carluz_google_event_clock else R.string.carluz_google_event_keyboard))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = enabled && state.isInputValid, modifier = Modifier.testTag("cajuz-time-picker-confirm"), onClick = {
                onTime(LocalTime.of(state.hour, state.minute))
                onDismiss()
            }) { Text(stringResource(R.string.carluz_google_event_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("cajuz-time-picker-cancel")) { Text(stringResource(R.string.carluz_google_event_cancel)) } },
    )
}

@Composable
internal fun BrazilianTimeButton(value: LocalTime, label: Int, enabled: Boolean, onTime: (LocalTime) -> Unit,
    modifier: Modifier = Modifier, pickerModifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val labelText = stringResource(label)
    FilledTonalButton(
        modifier = modifier.heightIn(min = 48.dp).semantics { contentDescription = labelText },
        enabled = enabled, onClick = { open = true },
    ) {
        Icon(Icons.Rounded.AccessTime, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(agendaTimeLabel(value))
    }
    if (open) CajuzMaterialTimeDialog(value, labelText, { open = false }, onTime,
        enabled = enabled, pickerModifier = pickerModifier)
}
