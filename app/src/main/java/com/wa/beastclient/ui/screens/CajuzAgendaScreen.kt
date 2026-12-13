package com.wa.beastclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.agenda.CajuzCalendarEvent
import com.wa.beastclient.domain.agenda.CajuzCalendarOutcome
import com.wa.beastclient.domain.agenda.CajuzCalendarSource
import com.wa.beastclient.domain.agenda.DeviceCajuzCalendarSource
import com.wa.beastclient.domain.agenda.IcalProblem
import com.wa.beastclient.domain.agenda.icalProblem
import com.wa.beastclient.domain.agenda.nextCalendarEventToday
import com.wa.beastclient.domain.agenda.readCajuzCalendars
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private enum class AgendaSection { CALENDAR, UPCOMING, TASKS, NOTES }
private data class AgendaRefresh(val nonce: Int = 0, val onlyCalendar: String? = null)
private val calendarTints = listOf(0xFF567BB3, 0xFF388271, 0xFFAC6841, 0xFF8863AA, 0xFFB65B79, 0xFF668041, 0xFFAA862F, 0xFF597F8C)
private val darkCalendarTints = listOf(0xFF8BAEE2, 0xFF74BBA7, 0xFFD39B72, 0xFFBB9BD7, 0xFFDF96B2, 0xFFA5BD77, 0xFFD3B36A, 0xFF8DB4C1)

internal fun calendarTintSlots(ids: List<String>): Map<String, Int> = buildMap {
    ids.distinct().sorted().forEach { id ->
        val available = calendarTints.indices.map { (Math.floorMod(id.hashCode(), calendarTints.size) + it) % calendarTints.size }
            .firstOrNull { it !in values }
        put(id, available ?: Math.floorMod(id.hashCode(), calendarTints.size))
    }
}

@Composable
private fun CalendarDot(color: Color, size: Dp = 7.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

@Composable
internal fun CajuzAgendaScreen(
    bottomPadding: Dp,
    isActive: Boolean,
    accountScope: String = "",
    accountGeneration: Long = 0L,
    sourceOverride: CajuzCalendarSource? = null,
    today: LocalDate = LocalDate.now(),
    onOpenProfile: () -> Unit = {},
    onOpenTaskProfile: () -> Unit = onOpenProfile,
    nowOverride: LocalDateTime? = null,
) {
    val context = LocalContext.current.applicationContext
    if (sourceOverride == null && accountScope.isBlank()) return
    // Remove outgoing account state and cancel its coroutines before composing the new account.
    key(accountScope, accountGeneration) {
        val source = remember(context, sourceOverride) {
            sourceOverride ?: DeviceCajuzCalendarSource(context, accountScope)
        }
        CajuzAgendaContent(bottomPadding, isActive, source, today, accountScope, accountGeneration, onOpenProfile, onOpenTaskProfile, nowOverride)
    }
}

@Composable
private fun CajuzAgendaContent(
    bottomPadding: Dp, isActive: Boolean, source: CajuzCalendarSource, today: LocalDate,
    accountScope: String, accountGeneration: Long, onOpenProfile: () -> Unit, onOpenTaskProfile: () -> Unit, nowOverride: LocalDateTime?,
) {
    val colors = LocalWaColors.current
    val zone = ZoneId.systemDefault()
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    var section by rememberSaveable { mutableStateOf(AgendaSection.CALENDAR) }
    var monthValue by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var dayValue by rememberSaveable { mutableStateOf(today.toString()) }
    val month = YearMonth.parse(monthValue)
    val selectedDay = LocalDate.parse(dayValue)
    var configured by remember(source) { mutableStateOf(false) }
    var outcomes by remember(source) { mutableStateOf<List<CajuzCalendarOutcome>>(emptyList()) }
    var refreshing by remember(source) { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(AgendaRefresh()) }
    var handledRefresh by remember { mutableStateOf(0) }
    var retrying by remember { mutableStateOf<String?>(null) }
    var problem by remember(source) { mutableStateOf<IcalProblem?>(null) }
    var detail by remember { mutableStateOf<CajuzCalendarEvent?>(null) }

    LaunchedEffect(isActive, source, refresh, zone, section >= AgendaSection.TASKS) {
        if (!isActive || section >= AgendaSection.TASKS) {
            detail = null
            if (!isActive) outcomes = emptyList()
            return@LaunchedEffect
        }
        val selectedRetry = if (refresh.nonce != handledRefresh) refresh.onlyCalendar else null
        handledRefresh = refresh.nonce
        retrying = selectedRetry
        refreshing = true
        problem = null
        try {
            val calendars = source.configuredCalendars()
            configured = calendars.isNotEmpty()
            outcomes = readCajuzCalendars(source, calendars, zone, outcomes, retryOnly = selectedRetry)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            problem = icalProblem(error)
        } finally {
            refreshing = false
            retrying = null
        }
    }

    val entries = remember(outcomes) {
        outcomes.flatMap { it.feed?.events.orEmpty() }.sortedWith(compareBy({ it.start }, { it.title }, { it.id }))
    }
    val visibleClock = isActive && section == AgendaSection.CALENDAR
    val now by produceState(nowOverride ?: LocalDateTime.now(zone), visibleClock, zone, nowOverride) {
        if (nowOverride != null) value = nowOverride
        else if (visibleClock) {
            while (true) {
                value = LocalDateTime.now(zone)
                delay(30_000L)
            }
        }
    }
    val nextToday = remember(entries, now) { nextCalendarEventToday(entries, now) }
    val sourceTints = remember(outcomes, colors.isDark) {
        val palette = if (colors.isDark) darkCalendarTints else calendarTints
        calendarTintSlots(outcomes.map { it.subscription.id }).mapValues { Color(palette[it.value]) }
    }
    val visible = remember(entries, section, selectedDay, today) {
        when (section) {
            AgendaSection.CALENDAR -> entries.filter { it.occursOn(selectedDay) }
            AgendaSection.UPCOMING -> entries.filter { it.start.toLocalDate() >= today || it.occursOn(today) }
            AgendaSection.TASKS, AgendaSection.NOTES -> emptyList()
        }
    }
    val dayFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val timeFormat = remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
    val stampFormat = remember(locale, zone) { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale).withZone(zone) }
    val defaultCalendar = stringResource(R.string.cajuz_ical_legacy_name)
    @Composable fun eventDate(event: CajuzCalendarEvent): String {
        val day = dayFormat.format(event.start)
        return stringResource(R.string.cajuz_agenda_date_time, day,
            if (event.allDay) stringResource(R.string.cajuz_ical_all_day) else timeFormat.format(event.start))
    }

    if (isActive) detail?.let { event ->
        AlertDialog(
            onDismissRequest = { detail = null },
            containerColor = colors.elevatedBar,
            title = { Text(event.title.ifBlank { stringResource(R.string.cajuz_ical_untitled) }) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(eventDate(event), color = colors.textPrimary)
                    if (event.calendarId.isNotBlank()) Row(
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CalendarDot(sourceTints[event.calendarId] ?: colors.accentGreen)
                        Text(event.calendarName.ifBlank { defaultCalendar }, color = colors.textSecondary)
                    }
                    event.end?.let { end ->
                        val adjustedEnd = if (event.allDay) end.minusDays(1) else end
                        if (!event.allDay || adjustedEnd.toLocalDate() > event.start.toLocalDate()) {
                            val endLabel = if (event.allDay) dayFormat.format(adjustedEnd) else
                                stringResource(R.string.cajuz_agenda_date_time, dayFormat.format(end), timeFormat.format(end))
                            Text(stringResource(R.string.cajuz_ical_ends, endLabel), color = colors.textPrimary)
                        }
                    }
                    if (event.location.isNotBlank()) Text(event.location, color = colors.textPrimary)
                    if (event.description.isNotBlank()) Text(event.description, color = colors.textPrimary)
                }
            },
            confirmButton = { TextButton(onClick = { detail = null }) { Text(stringResource(R.string.common_close)) } }
        )
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AgendaChip(stringResource(R.string.cajuz_ical_calendar), section == AgendaSection.CALENDAR) {
                section = AgendaSection.CALENDAR
            }
            AgendaChip(stringResource(R.string.cajuz_ical_upcoming), section == AgendaSection.UPCOMING) {
                section = AgendaSection.UPCOMING
            }
            AgendaChip(stringResource(R.string.cajuz_kanban), section == AgendaSection.TASKS) {
                section = AgendaSection.TASKS
            }
            AgendaChip(stringResource(R.string.cajuz_notes), section == AgendaSection.NOTES) {
                section = AgendaSection.NOTES
            }
        }
        if (section == AgendaSection.TASKS) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                CajuzCfsTasksPane(accountScope = accountScope, accountGeneration = accountGeneration,
                    isActive = isActive, bottomPadding = bottomPadding, onOpenProfile = onOpenTaskProfile)
            }
            return@Column
        }
        if (section == AgendaSection.NOTES) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (isActive) CajuzNotesPane(accountScope, accountGeneration, bottomPadding, onOpenTaskProfile)
            }
            return@Column
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).testTag("cajuz-agenda-body")
                .swipeHomeSections(isActive && detail == null) { step ->
                    AgendaSection.entries.getOrNull(section.ordinal + step)?.let { section = it }
                },
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "agenda-link-status") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!configured && !refreshing) TextButton(onClick = onOpenProfile,
                        modifier = Modifier.testTag("cajuz-ical-open-profile")) {
                        Text(stringResource(R.string.cajuz_ical_open_profile))
                    }
                    if (configured) TextButton(enabled = !refreshing, onClick = { refresh = AgendaRefresh(refresh.nonce + 1) }) {
                        Text(stringResource(R.string.cajuz_ical_refresh))
                    }
                }
                val status = when {
                    refreshing -> R.string.cajuz_ical_loading
                    problem != null && outcomes.any { it.feed != null } -> R.string.cajuz_ical_stale
                    problem != null -> problem?.asIcalMessage()
                    !configured -> R.string.cajuz_ical_empty_source
                    outcomes.any { it.feed?.incomplete == true } -> R.string.cajuz_ical_partial
                    else -> null
                }
                if (status != null) Text(stringResource(status), color = colors.textSecondary)
            }
            items(outcomes.filter { it.failure != null }, key = { "cajuz-ical-failure-${it.subscription.id}" }) { outcome ->
                val id = outcome.subscription.id
                val name = outcome.subscription.name.ifBlank { defaultCalendar }
                val failure = requireNotNull(outcome.failure)
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        CalendarDot(sourceTints[id] ?: colors.accentGreen)
                        Text(name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(enabled = !refreshing, modifier = Modifier.testTag("cajuz-ical-retry-$id"),
                            onClick = { refresh = AgendaRefresh(refresh.nonce + 1, id) }) {
                            Text(stringResource(if (retrying == id) R.string.cajuz_ical_loading else R.string.cajuz_ical_retry))
                        }
                    }
                    Text(stringResource(failure.asIcalMessage()), color = colors.textSecondary)
                    Text(outcome.lastSuccessfulSync?.let { last ->
                        stringResource(R.string.cajuz_ical_last_sync, stampFormat.format(last))
                    } ?: stringResource(R.string.cajuz_ical_never_sync), color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall)
                    if (outcome.feed != null) Text(stringResource(R.string.cajuz_ical_cached_events),
                        color = colors.textSecondary, fontSize = WuppTextSize.BodySmall)
                }
            }
            if (section == AgendaSection.CALENDAR && nextToday != null) item(key = "cajuz-ical-next-today") {
                Card(onClick = { detail = nextToday },
                    modifier = Modifier.fillMaxWidth().testTag("cajuz-ical-next-today")) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(stringResource(R.string.cajuz_ical_next_today), color = colors.textSecondary,
                            fontSize = WuppTextSize.Label)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CalendarDot(sourceTints[nextToday.calendarId] ?: colors.accentGreen)
                            Text(nextToday.title.ifBlank { stringResource(R.string.cajuz_ical_untitled) },
                                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = colors.textPrimary, fontWeight = FontWeight.Medium)
                            Text(timeFormat.format(nextToday.start), color = colors.textSecondary, fontSize = WuppTextSize.BodySmall)
                        }
                    }
                }
            }
            if (section == AgendaSection.CALENDAR) item {
                AgendaMonth(month, selectedDay, today, entries, locale, sourceTints, onMonth = {
                    monthValue = it.toString()
                    dayValue = if (YearMonth.from(today) == it) today.toString() else it.atDay(1).toString()
                }, onDay = { dayValue = it.toString() })
                Text(dayFormat.format(selectedDay), Modifier.padding(top = 8.dp),
                    color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
            }
            if (configured && !refreshing && visible.isEmpty() && outcomes.any { it.feed != null } &&
                outcomes.none { it.failure != null }) item {
                Text(stringResource(R.string.cajuz_agenda_empty), color = colors.textSecondary)
            }
            items(visible, key = { it.id }) { event ->
                Card(modifier = Modifier.fillMaxWidth(), onClick = { detail = event }) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(event.title.ifBlank { stringResource(R.string.cajuz_ical_untitled) }, fontWeight = FontWeight.SemiBold)
                        Text(eventDate(event), color = colors.textSecondary)
                        if (outcomes.size > 1) Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CalendarDot(sourceTints[event.calendarId] ?: colors.accentGreen)
                            Text(event.calendarName.ifBlank { defaultCalendar }, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = colors.textSecondary)
                        }
                        if (event.location.isNotBlank()) Text(event.location, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = colors.textSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AgendaChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalWaColors.current
    val accent = colors.accentGreen
    val shape = RoundedCornerShape(if (selected) 12.dp else 20.dp)
    Box(Modifier.clip(shape)
        .background(if (selected) accent.copy(alpha = 0.18f) else Color.Transparent)
        .border(1.dp, if (selected) accent.copy(alpha = 0.55f) else colors.textSecondary.copy(alpha = 0.28f), shape)
        .selectable(selected = selected, role = Role.Tab, onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 7.dp)) {
        Text(label, color = if (selected) accent else colors.textSecondary,
            fontSize = WuppTextSize.BodySmall, maxLines = 1,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@Composable
private fun AgendaMonth(
    month: YearMonth, selected: LocalDate, today: LocalDate,
    entries: List<CajuzCalendarEvent>, locale: Locale, sourceTints: Map<String, Color>,
    onMonth: (YearMonth) -> Unit, onDay: (LocalDate) -> Unit,
) {
    val colors = LocalWaColors.current
    val weekStart = WeekFields.of(locale).firstDayOfWeek
    val first = month.atDay(1)
    val initialOffset = (first.dayOfWeek.value - weekStart.value + 7) % 7
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    val monthFormatter = remember(locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale) }
    val marked = remember(month, entries) {
        (1..month.lengthOfMonth()).associateWith { d ->
            entries.asSequence().filter { it.occursOn(month.atDay(d)) }.map { it.calendarId }.distinct().take(3).toList()
        }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val previousMonth = stringResource(R.string.cajuz_ical_previous_month)
    val nextMonth = stringResource(R.string.cajuz_ical_next_month)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { onMonth(month.minusMonths(1)) }, modifier = Modifier.semantics {
            contentDescription = previousMonth
        }) { Text(if (rtl) "›" else "‹") }
        Text(month.format(monthFormatter), fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
        TextButton(onClick = { onMonth(month.plusMonths(1)) }, modifier = Modifier.semantics {
            contentDescription = nextMonth
        }) { Text(if (rtl) "‹" else "›") }
    }
    Row(Modifier.fillMaxWidth()) {
        repeat(7) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(weekStart.plus(it.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, locale),
                    color = colors.textSecondary, fontSize = WuppTextSize.BodySmall)
            }
        }
    }
    repeat((initialOffset + month.lengthOfMonth() + 6) / 7) { row ->
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { col ->
                val number = row * 7 + col - initialOffset + 1
                val day = number.takeIf { it in 1..month.lengthOfMonth() }?.let(month::atDay)
                var cell = Modifier.weight(1f).heightIn(min = 38.dp).padding(2.dp)
                if (day != null) {
                    val label = dateFormat.format(day)
                    cell = cell.clip(RoundedCornerShape(8.dp))
                        .background(if (day == selected) colors.accentGreen.copy(alpha = 0.2f) else Color.Transparent)
                        .clickable(role = Role.Button) { onDay(day) }
                        .semantics { contentDescription = label }
                }
                Box(cell, contentAlignment = Alignment.Center) {
                    if (day != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(number.toString(), color = if (day == today || day == selected) colors.accentGreen else colors.textPrimary,
                            fontWeight = if (day == today || day == selected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = WuppTextSize.BodySmall)
                        val markers = marked[number].orEmpty()
                        if (markers.isNotEmpty()) Row(
                            Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) { markers.forEach { CalendarDot(sourceTints[it] ?: colors.accentGreen, size = 4.dp) } }
                    }
                }
            }
        }
    }
}
