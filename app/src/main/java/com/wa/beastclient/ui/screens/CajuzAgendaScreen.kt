package com.wa.beastclient.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.LocalWaColors
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal enum class CajuzAgendaRange { TODAY, UPCOMING }

internal data class CajuzDemoAppointment(
    val id: String,
    val day: LocalDate,
    val time: LocalTime,
    @StringRes val title: Int,
    @StringRes val details: Int,
    val mine: Boolean
)

/** Local fixture only. This source does not receive messaging or school account data. */
internal fun cajuzAgendaDemo(today: LocalDate): List<CajuzDemoAppointment> = listOf(
    CajuzDemoAppointment("demo-team", today, LocalTime.of(9, 0), R.string.cajuz_agenda_demo_team, R.string.cajuz_agenda_demo_team_details, true),
    CajuzDemoAppointment("demo-calendar", today, LocalTime.of(15, 30), R.string.cajuz_agenda_demo_calendar, R.string.cajuz_agenda_demo_calendar_details, false),
    CajuzDemoAppointment("demo-planning", today.plusDays(1), LocalTime.of(10, 0), R.string.cajuz_agenda_demo_planning, R.string.cajuz_agenda_demo_planning_details, true),
    CajuzDemoAppointment("demo-review", today.plusDays(4), LocalTime.of(14, 0), R.string.cajuz_agenda_demo_review, R.string.cajuz_agenda_demo_review_details, false)
)

internal fun filterDemoAppointments(
    appointments: List<CajuzDemoAppointment>,
    today: LocalDate,
    range: CajuzAgendaRange,
    onlyMine: Boolean
): List<CajuzDemoAppointment> = appointments.filter { appointment ->
    (!onlyMine || appointment.mine) && when (range) {
        CajuzAgendaRange.TODAY -> appointment.day == today
        CajuzAgendaRange.UPCOMING -> appointment.day > today
    }
}.sortedWith(compareBy(CajuzDemoAppointment::day, CajuzDemoAppointment::time, CajuzDemoAppointment::id))

@Composable
internal fun CajuzAgendaScreen(bottomPadding: Dp, isActive: Boolean) {
    val colors = LocalWaColors.current
    val today = LocalDate.now()
    val fixtures = remember(today) { cajuzAgendaDemo(today) }
    var range by rememberSaveable { mutableStateOf(CajuzAgendaRange.TODAY) }
    var onlyMine by rememberSaveable { mutableStateOf(false) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    val filtered = remember(fixtures, today, range, onlyMine) {
        filterDemoAppointments(fixtures, today, range, onlyMine)
    }
    val dayFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val timeFormat = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT) }
    val detail = filtered.firstOrNull { it.id == detailId }
    if (isActive && detail != null) {
        AlertDialog(
            onDismissRequest = { detailId = null },
            containerColor = colors.elevatedBar,
            title = { Text(stringResource(detail.title), color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.cajuz_agenda_demo_caption), color = colors.textSecondary)
                    Text(stringResource(R.string.cajuz_agenda_date_time, dayFormat.format(detail.day), timeFormat.format(detail.time)), color = colors.textPrimary)
                    Text(stringResource(detail.details), color = colors.textPrimary)
                }
            },
            confirmButton = {
                TextButton(onClick = { detailId = null }) { Text(stringResource(R.string.common_close)) }
            }
        )
    }
    Column(Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.cajuz_agenda_demo_caption),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            color = colors.textSecondary
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = range == CajuzAgendaRange.TODAY,
                onClick = { range = CajuzAgendaRange.TODAY },
                label = { Text(stringResource(R.string.cajuz_agenda_today)) }
            )
            FilterChip(
                selected = range == CajuzAgendaRange.UPCOMING,
                onClick = { range = CajuzAgendaRange.UPCOMING },
                label = { Text(stringResource(R.string.cajuz_agenda_upcoming)) }
            )
            FilterChip(
                selected = onlyMine,
                onClick = { onlyMine = !onlyMine },
                label = { Text(stringResource(R.string.cajuz_agenda_mine)) }
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).testTag("cajuz-agenda-body").swipeHomeSections(isActive && detail == null) { step ->
                if (step > 0) range = CajuzAgendaRange.UPCOMING else range = CajuzAgendaRange.TODAY
            },
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filtered.isEmpty()) item {
                Text(stringResource(R.string.cajuz_agenda_empty), color = colors.textSecondary)
            }
            items(filtered, key = { it.id }) { appointment ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { detailId = appointment.id },
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(appointment.title), fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(R.string.cajuz_agenda_date_time, dayFormat.format(appointment.day), timeFormat.format(appointment.time)),
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }
    }
}
