package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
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

/** Shared Gregorian date picker used by Agenda and Finance; date-only conversion stays in UTC. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CajuzMaterialDateDialog(
    initial: LocalDate,
    title: String,
    onDismiss: () -> Unit,
    onDate: (LocalDate) -> Unit,
    enabled: Boolean = true,
    pickerModifier: Modifier = Modifier,
) {
    val state = rememberDatePickerState(initialSelectedDateMillis = agendaPickerMillis(initial))
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = enabled && state.selectedDateMillis != null,
                onClick = {
                    val chosen = agendaPickerDate(requireNotNull(state.selectedDateMillis))
                    onDate(chosen)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.carluz_google_event_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.carluz_google_event_cancel)) }
        },
    ) {
        DatePicker(state = state, modifier = pickerModifier,
            title = { Text(title, Modifier.padding(start = 24.dp, top = 16.dp)) })
    }
}

@Composable
internal fun BrazilianDateButton(value: String, label: Int, enabled: Boolean, onDate: (String) -> Unit, modifier: Modifier = Modifier) {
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
            enabled = enabled,
        )
    }
}
