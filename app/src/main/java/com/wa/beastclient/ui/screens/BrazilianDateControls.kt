package com.wa.beastclient.ui.screens

import android.app.DatePickerDialog
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDate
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

@Composable
internal fun BrazilianDateButton(value: String, label: Int, enabled: Boolean, onDate: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    OutlinedButton(modifier = modifier.heightIn(min = 48.dp), enabled = enabled, onClick = {
        val date = runCatching { LocalDate.parse(value) }.getOrElse { LocalDate.now() }
        val pickerContext = ContextThemeWrapper(context, context.theme).apply {
            applyOverrideConfiguration(Configuration(context.resources.configuration).apply { setLocale(brazilDateLocale) })
        }
        DatePickerDialog(pickerContext, { _, year, month, day -> onDate(LocalDate.of(year, month + 1, day).toString()) },
            date.year, date.monthValue - 1, date.dayOfMonth).show()
    }) {
        Icon(Icons.Rounded.DateRange, null, Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(value.takeIf(String::isNotBlank)?.let(::brazilianDateLabel) ?: stringResource(label))
    }
}

