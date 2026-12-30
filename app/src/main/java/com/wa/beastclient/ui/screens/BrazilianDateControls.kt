package com.wa.beastclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import com.wa.beastclient.ui.components.CajuzExpandedSheet
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.WeekFields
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

/** All date entry uses the same responsive calendar panel, with day-only semantics. */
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
    val lower = minDate ?: LocalDate.of(minOf(1900, initial.year), 1, 1)
    val upper = maxDate ?: LocalDate.of(maxOf(2100, initial.year), 12, 31)
    CajuzDatePickerPanel(initial, title, onDismiss, onDate, enabled, pickerModifier, lower, upper, monthOnly = false)
}

/** Reports select a month rather than requiring an arbitrary day within it. */
@Composable
internal fun CajuzMaterialMonthDialog(initial: YearMonth, title: String,
    onDismiss: () -> Unit, onMonth: (YearMonth) -> Unit, minMonth: YearMonth, maxMonth: YearMonth,
    pickerModifier: Modifier = Modifier) {
    CajuzDatePickerPanel(initial.atDay(1), title, onDismiss, { onMonth(YearMonth.from(it)) },
        true, pickerModifier, minMonth.atDay(1), maxMonth.atEndOfMonth(), monthOnly = true)
}

private enum class DatePanelMode { DAYS, MONTHS, YEARS }

@Composable
private fun CajuzDatePickerPanel(initial: LocalDate, title: String, onDismiss: () -> Unit,
    onDate: (LocalDate) -> Unit, enabled: Boolean, pickerModifier: Modifier,
    lower: LocalDate, upper: LocalDate, monthOnly: Boolean) {
    // Date is deliberately never converted to a local/UTC timestamp.
    val minMonth = YearMonth.from(lower)
    val maxMonth = YearMonth.from(upper)
    val safeInitial = if (lower <= upper) initial.coerceIn(lower, upper) else lower
    var selection by rememberSaveable { mutableStateOf(safeInitial.toString()) }
    var browsing by rememberSaveable { mutableStateOf(YearMonth.from(safeInitial).toString()) }
    var modeName by rememberSaveable { mutableStateOf(if (monthOnly) DatePanelMode.MONTHS.name else DatePanelMode.DAYS.name) }
    var yearPage by rememberSaveable { mutableIntStateOf((safeInitial.year / 12) * 12) }
    val selected = LocalDate.parse(selection)
    val month = YearMonth.parse(browsing)
    val mode = DatePanelMode.valueOf(modeName)
    val scheme = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0] ?: brazilDateLocale
    val today = LocalDate.now()
    val firstWeekday = WeekFields.of(locale).firstDayOfWeek
    val monthLabel = DateTimeFormatter.ofPattern("LLLL", locale)
    val fullDate = DateTimeFormatter.ofPattern("EEEE, dd/MM/uuuu", locale)
    val valid = lower <= upper && selected in lower..upper
    fun allowed(m: YearMonth) = lower <= upper && m in minMonth..maxMonth
    fun browse(m: YearMonth) { if (allowed(m)) browsing = m.toString() }
    fun chooseMonth(m: YearMonth) {
        if (!allowed(m)) return
        browse(m)
        if (monthOnly) selection = m.atDay(1).coerceIn(lower, upper).toString()
        else modeName = DatePanelMode.DAYS.name
    }
    fun pageYears(delta: Int) { yearPage += delta * 12 }

    CajuzExpandedSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().weight(1f).then(pickerModifier).verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant)
            Text(if(monthOnly) YearMonth.from(selected).format(DateTimeFormatter.ofPattern("LLLL uuuu", locale))
                else brazilianDateLabel(selected.toString()), style = MaterialTheme.typography.headlineLarge,
                color = scheme.onSurface, modifier = Modifier.testTag("cajuz-picker-selected"))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val previous = lower <= upper && when(mode) {
                    DatePanelMode.DAYS -> month > minMonth
                    DatePanelMode.MONTHS -> month.year > lower.year
                    DatePanelMode.YEARS -> yearPage > lower.year
                }
                val next = lower <= upper && when(mode) {
                    DatePanelMode.DAYS -> month < maxMonth
                    DatePanelMode.MONTHS -> month.year < upper.year
                    DatePanelMode.YEARS -> yearPage + 11 < upper.year
                }
                IconButton(enabled = previous && enabled, onClick = {
                    when(mode) {
                        DatePanelMode.DAYS -> browse(month.minusMonths(1))
                        DatePanelMode.MONTHS -> browse(YearMonth.of(month.year-1, month.monthValue).coerceIn(minMonth, maxMonth))
                        DatePanelMode.YEARS -> pageYears(-1)
                    }
                }, modifier = Modifier.testTag("cajuz-picker-previous")) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.carluz_finance_previous))
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (mode == DatePanelMode.DAYS) TextButton(enabled = enabled,
                        onClick = { modeName = DatePanelMode.MONTHS.name },
                        modifier = Modifier.weight(1f).testTag("cajuz-picker-month")) {
                        Text(month.format(monthLabel), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    TextButton(enabled = enabled, onClick = {
                        yearPage = (month.year / 12) * 12
                        modeName = DatePanelMode.YEARS.name
                    }, modifier = Modifier.testTag("cajuz-picker-year")) {
                        Text(if(mode == DatePanelMode.YEARS) "${maxOf(yearPage,lower.year)}–${minOf(yearPage+11,upper.year)}" else month.year.toString())
                    }
                }
                IconButton(enabled = next && enabled, onClick = {
                    when(mode) {
                        DatePanelMode.DAYS -> browse(month.plusMonths(1))
                        DatePanelMode.MONTHS -> browse(YearMonth.of(month.year+1, month.monthValue).coerceIn(minMonth, maxMonth))
                        DatePanelMode.YEARS -> pageYears(1)
                    }
                }, modifier = Modifier.testTag("cajuz-picker-next")) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.carluz_finance_next))
                }
            }
            when(mode) {
                DatePanelMode.DAYS -> {
                    Row(Modifier.fillMaxWidth()) {
                        repeat(7) { offset ->
                            Box(Modifier.weight(1f).height(32.dp), contentAlignment = Alignment.Center) {
                                Text(firstWeekday.plus(offset.toLong()).getDisplayName(TextStyle.SHORT_STANDALONE, locale).trimEnd('.'),
                                    style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                    val start = month.atDay(1)
                    val blanks = (start.dayOfWeek.value - firstWeekday.value + 7) % 7
                    val rows = (blanks + month.lengthOfMonth() + 6) / 7
                    repeat(rows) { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            repeat(7) { col ->
                                val number = row * 7 + col - blanks + 1
                                if (number !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f).height(48.dp))
                                else {
                                    val day = month.atDay(number)
                                    CajuzPickerCell(number.toString(), day == selected, enabled && day in lower..upper,
                                        Modifier.weight(1f).testTag("cajuz-picker-day-$day"), description = day.format(fullDate),
                                        outlined = day == today, onClick = { selection = day.toString() })
                                }
                            }
                        }
                    }
                }
                DatePanelMode.MONTHS -> repeat(4) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(3) { col ->
                            val candidate = YearMonth.of(month.year, row*3 + col + 1)
                            CajuzPickerCell(candidate.month.getDisplayName(TextStyle.SHORT_STANDALONE,locale).trimEnd('.'),
                                if (monthOnly) candidate == YearMonth.from(selected) else candidate == month,
                                enabled && allowed(candidate), Modifier.weight(1f).testTag("cajuz-picker-month-$candidate"),
                                description = candidate.format(DateTimeFormatter.ofPattern("LLLL uuuu",locale)),
                                onClick = { chooseMonth(candidate) })
                        }
                    }
                }
                DatePanelMode.YEARS -> repeat(4) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(3) { col ->
                            val candidate = yearPage + row*3 + col
                            CajuzPickerCell(candidate.toString(), candidate == month.year, enabled && candidate in lower.year..upper.year,
                                Modifier.weight(1f).testTag("cajuz-picker-year-$candidate"), onClick = {
                                    browse(YearMonth.of(candidate, month.monthValue).coerceIn(minMonth,maxMonth))
                                    modeName = DatePanelMode.MONTHS.name
                                })
                        }
                    }
                }
            }
            if (enabled && today in lower..upper) TextButton(onClick = {
                selection = (if(monthOnly) today.withDayOfMonth(1).coerceIn(lower,upper) else today).toString()
                browse(YearMonth.from(today))
                modeName = if(monthOnly) DatePanelMode.MONTHS.name else DatePanelMode.DAYS.name
            }, modifier = Modifier.testTag("cajuz-picker-today")) {
                Text(stringResource(R.string.carluz_picker_today))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("cajuz-date-picker-cancel")) {
                Text(stringResource(R.string.carluz_google_event_cancel))
            }
            Button(enabled = enabled && valid, modifier = Modifier.testTag("cajuz-date-picker-confirm"),
                onClick = { onDate(selected); onDismiss() }) { Text(stringResource(R.string.carluz_google_event_save)) }
        }
    }
}

@Composable
private fun CajuzPickerCell(label: String, selected: Boolean, enabled: Boolean, modifier: Modifier = Modifier,
    description: String = label, outlined: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(if (selected) 16.dp else 24.dp)
    val ink = when {
        !enabled -> scheme.onSurface.copy(alpha = .38f)
        selected -> scheme.onPrimary
        else -> scheme.onSurface
    }
    Box(modifier.height(48.dp).clip(shape)
        .background(if(selected && enabled) scheme.primary else scheme.surfaceContainerHigh)
        .then(if(outlined && !selected) Modifier.border(1.dp, scheme.primary, shape) else Modifier)
        .selectable(selected = selected, enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = ink, maxLines = 1)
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
