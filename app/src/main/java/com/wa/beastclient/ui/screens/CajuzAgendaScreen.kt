package com.wa.beastclient.ui.screens

import com.wa.beastclient.ui.components.CajuzFab
import com.wa.beastclient.ui.components.cajuzFabInset

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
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
import com.wa.beastclient.domain.agenda.nextCalendarEventToday
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.delay

private enum class AgendaSection { CALENDAR, TASKS }
private class AgendaSectionSlide(val direction: Float)
private data class AgendaRefresh(val nonce: Int = 0)

/** A manual refresh is successful only when every relevant source has actually responded. */
internal enum class AgendaSyncResult { NO_SOURCE, SUCCESS, FAILURE }
internal data class AgendaSyncAttempt(val nonce: Int, val google: AgendaSyncResult? = null) {
    val finished get() = google != null
    val confirmed get() = google == AgendaSyncResult.SUCCESS
}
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
    reducedMotion: Boolean = false,
    today: LocalDate? = null,
    onOpenProfile: () -> Unit = {},
    onOpenTaskProfile: () -> Unit = onOpenProfile,
    onOpenGoogleProfile: () -> Unit = onOpenProfile,
    nowOverride: LocalDateTime? = null,
) {
    if (accountScope.isBlank()) return
    key(accountScope, accountGeneration) {
        CajuzAgendaContent(bottomPadding, isActive, today, accountScope, accountGeneration,
            onOpenTaskProfile, onOpenGoogleProfile, nowOverride, reducedMotion)
    }
}

@Composable
private fun CajuzAgendaContent(
    bottomPadding: Dp, isActive: Boolean, fixedDay: LocalDate?,
    accountScope: String, accountGeneration: Long, onOpenTaskProfile: () -> Unit, onOpenGoogleProfile: () -> Unit, nowOverride: LocalDateTime?,
    reducedMotion: Boolean,
) {
    val colors = LocalWaColors.current
    val zone = ZoneId.systemDefault()
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    var section by remember { mutableStateOf(AgendaSection.CALENDAR) }
    val visibleClock = isActive && section < AgendaSection.TASKS
    val now by produceState(nowOverride ?: LocalDateTime.now(zone), visibleClock, zone, nowOverride) {
        if (nowOverride != null) value = nowOverride
        else if (visibleClock) {
            while (true) {
                value = LocalDateTime.now(zone)
                val nextDay = value.toLocalDate().plusDays(1).atStartOfDay()
                delay(Duration.between(value, nextDay).toMillis().coerceIn(1L, 30_000L))
            }
        }
    }
    val today = fixedDay ?: now.toLocalDate()
    // A null selection follows the live day; a date chosen by hand remains fixed.
    var browsingDay by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedDay = browsingDay?.let(LocalDate::parse) ?: today
    val month = YearMonth.from(selectedDay)
    var refresh by remember { mutableStateOf(AgendaRefresh()) }
    var manualAttempt by remember { mutableStateOf<AgendaSyncAttempt?>(null) }
    var syncNotice by remember { mutableStateOf(0) }
    var googleLoading by remember { mutableStateOf(false) }
    var googleLoaded by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<CajuzCalendarEvent?>(null) }
    fun beginManualRefresh() {
        if (manualAttempt != null || googleLoading) return
        val next = refresh.nonce + 1
        manualAttempt = AgendaSyncAttempt(next)
        refresh = AgendaRefresh(next)
    }
    LaunchedEffect(manualAttempt, isActive, section) {
        if (!isActive || section != AgendaSection.CALENDAR) {
            manualAttempt = null
            syncNotice = 0
        } else {
            manualAttempt?.takeIf { it.finished }?.let {
                if (it.confirmed) syncNotice++
                manualAttempt = null
            }
        }
    }
    LaunchedEffect(isActive, section) {
        if (!isActive || section != AgendaSection.CALENDAR) detail = null
    }
    var googleEvents by remember { mutableStateOf<List<CajuzCalendarEvent>>(emptyList()) }
    var googleWritable by remember(accountScope, accountGeneration) { mutableStateOf(false) }
    var creatingEvent by remember(accountScope, accountGeneration) { mutableStateOf(false) }
    val defaultCalendar = stringResource(R.string.cajuz_ical_legacy_name)
    val calendarChoices = remember(googleEvents) { googleEvents.associate { it.calendarId to it.calendarName } }
    var chosenCalendar by remember { mutableStateOf<String?>(null) }
    val calendarFilter = chosenCalendar?.takeIf { calendarChoices.size > 1 && it in calendarChoices }
    var calendarMenuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(isActive, chosenCalendar, calendarChoices, googleLoading) {
        if (!isActive) calendarMenuOpen = false
        if (isActive && !googleLoading && chosenCalendar?.let { it !in calendarChoices } == true) chosenCalendar = null
    }
    val entries = remember(googleEvents, calendarFilter) {
        googleEvents.filter { calendarFilter == null || it.calendarId == calendarFilter }
            .sortedWith(compareBy({ it.start }, { it.title }, { it.id }))
    }
    val nextToday = remember(entries, now) { nextCalendarEventToday(entries, now) }
    val sourceTints = remember(googleEvents, colors.isDark) {
        val palette = if (colors.isDark) darkCalendarTints else calendarTints
        calendarTintSlots(googleEvents.map { it.calendarId }.distinct()).mapValues { Color(palette[it.value]) }
    }
    val visible = remember(entries, section, selectedDay, now) {
        when (section) {
            AgendaSection.CALENDAR -> entries.filter { it.occursOn(selectedDay) }
            AgendaSection.TASKS -> emptyList()
        }
    }
    val dayFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val timeFormat = remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
    @Composable fun eventDate(event: CajuzCalendarEvent): String {
        val day = dayFormat.format(event.start)
        return stringResource(R.string.cajuz_agenda_date_time, day,
            if (event.allDay) stringResource(R.string.cajuz_ical_all_day) else timeFormat.format(event.start))
    }

    val leftToRight = LocalLayoutDirection.current == LayoutDirection.Ltr
    var sectionSlide by remember { mutableStateOf<AgendaSectionSlide?>(null) }
    val selectSection: (AgendaSection) -> Unit = { target ->
        val step = homeNavigationStep(section.ordinal, target.ordinal)
        if (step != null) {
            sectionSlide = if (reducedMotion) null else
                AgendaSectionSlide(conversationSlideSign(step, leftToRight))
            section = target
        }
    }
    LaunchedEffect(isActive, reducedMotion) {
        if (!isActive || reducedMotion) sectionSlide = null
    }
    val bodyMotion = homeSectionSlideModifier(
        sectionSlide, AgendaSectionSlide::direction, ready = true, enabled = isActive && !reducedMotion,
    ) { finished -> if (sectionSlide === finished) sectionSlide = null }
    val strip = rememberLazyListState()
    LaunchedEffect(section, reducedMotion) {
        val layout = strip.layoutInfo
        val selected = layout.visibleItemsInfo.firstOrNull { it.index == section.ordinal }
        if (selected == null || selected.offset < layout.viewportStartOffset ||
            selected.offset + selected.size > layout.viewportEndOffset) {
            if (reducedMotion) strip.scrollToItem(section.ordinal) else strip.animateScrollToItem(section.ordinal)
        }
    }
    Column(Modifier.fillMaxSize()) {
        LazyRow(
            state = strip,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("cajuz-agenda-section-strip").selectableGroup(),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(AgendaSection.entries, key = { it.name }) { tab ->
                val label = when (tab) {
                    AgendaSection.CALENDAR -> R.string.cajuz_ical_calendar
                    AgendaSection.TASKS -> R.string.cajuz_kanban
                }
                AgendaChip(stringResource(label), section == tab, reducedMotion) { selectSection(tab) }
            }
        }
        if (accountScope.isNotBlank()) {
            GoogleCalendarControl(accountScope, today, selectedDay, zone, refresh.nonce,
                show = isActive && section < AgendaSection.TASKS,
                edit = detail?.takeIf { it.calendarId.startsWith("google:") }, closeEdit = { detail = null },
                creating = creatingEvent, setCreating = { creatingEvent = it }, onReady = { googleWritable = it },
                onOpenGoogleSettings = onOpenGoogleProfile,
                onRefreshResult = { nonce, result ->
                    googleLoaded = result == AgendaSyncResult.SUCCESS
                    manualAttempt?.takeIf { it.nonce == nonce }?.let { manualAttempt = it.copy(google = result) }
                },
                onLoading = { googleLoading = it }) { googleEvents = it }
        }
        Box(
            Modifier.fillMaxWidth().weight(1f).clipToBounds()
                .swipeHomeSections(isActive && section == AgendaSection.CALENDAR && detail == null) { step ->
                    AgendaSection.entries.getOrNull(section.ordinal + step)?.let(selectSection)
                }
        ) {
            if (section == AgendaSection.TASKS) {
                Box(Modifier.fillMaxSize().then(bodyMotion)) {
                    CajuzPersonalKanbanPane(accountScope = accountScope, accountGeneration = accountGeneration,
                        isActive = isActive, bottomPadding = bottomPadding, onOpenProfile = onOpenTaskProfile, onOpenGoogleProfile = onOpenGoogleProfile)
                }
                return@Box
            }
            CajuzPullRefreshBox(
                refreshing = googleLoading || manualAttempt != null,
                canRefresh = isActive && !googleLoading && manualAttempt == null && detail == null && googleWritable,
                onRefresh = { beginManualRefresh() },
                modifier = Modifier.fillMaxSize().then(bodyMotion),
            ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("cajuz-agenda-body"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding + 84.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (calendarChoices.size > 1) item(key = "agenda-calendar-filter") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (calendarChoices.size > 1) Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                            val allLabel = stringResource(R.string.cajuz_calendar_filter_all)
                            TextButton(onClick = { calendarMenuOpen = true },
                                modifier = Modifier.testTag("agenda-calendar-filter")) {
                                Text(calendarFilter?.let(calendarChoices::get) ?: allLabel, fontSize = WuppTextSize.BodySmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            DropdownMenu(expanded = calendarMenuOpen, onDismissRequest = { calendarMenuOpen = false }) {
                                DropdownMenuItem(text = { Text(allLabel) }, modifier = Modifier.testTag("agenda-calendar-all"),
                                    onClick = { chosenCalendar = null; calendarMenuOpen = false })
                                calendarChoices.forEach { (id, name) ->
                                    DropdownMenuItem(
                                        text = { Text(name, fontWeight = if (calendarFilter == id) FontWeight.Bold else FontWeight.Normal) },
                                        leadingIcon = { CalendarDot(sourceTints[id] ?: colors.accentGreen) },
                                        modifier = Modifier.testTag("agenda-calendar-choice-$id"),
                                        onClick = { chosenCalendar = id; calendarMenuOpen = false },
                                    )
                                }
                            }
                        }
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
                        browsingDay = if (YearMonth.from(today) == it) null else it.atDay(1).toString()
                    }, onDay = { day -> browsingDay = day.takeUnless { it == today }?.toString() })
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(dayFormat.format(selectedDay), Modifier.weight(1f).padding(top = 8.dp),
                            color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                        if (selectedDay != today) TextButton(
                            onClick = { browsingDay = null },
                            modifier = Modifier.testTag("cajuz-agenda-back-today"),
                        ) { Text(stringResource(R.string.cajuz_agenda_today)) }
                    }
                }
                if (!googleLoading && googleLoaded && visible.isEmpty()) item {
                    Text(stringResource(R.string.cajuz_agenda_empty), color = colors.textSecondary)
                }
                items(visible, key = { it.id }) { event ->
                    Card(modifier = Modifier.fillMaxWidth(), onClick = { detail = event }) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(event.title.ifBlank { stringResource(R.string.cajuz_ical_untitled) }, fontWeight = FontWeight.SemiBold)
                            Text(eventDate(event), color = colors.textSecondary)
                            if (sourceTints.size > 1) Row(verticalAlignment = Alignment.CenterVertically,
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
            if (isActive) CajuzSyncNotice(syncNotice, Modifier.align(Alignment.TopCenter).padding(top = 4.dp))
            if (isActive && accountScope.isNotBlank()) {
                CajuzFab(
                    onClick = { if (googleWritable) creatingEvent = true else onOpenGoogleProfile() },
                    modifier = Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottomPadding)
                        .testTag("cajuz-agenda-add-event")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.carluz_google_event_new))
                }
            }
        }
    }
}

@Composable
internal fun CajuzCalendarEventDialog(event: CajuzCalendarEvent, sourceTint: Color, onClose: () -> Unit) {
    val colors = LocalWaColors.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val dayFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val timeFormat = remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
    val defaultCalendar = stringResource(R.string.cajuz_ical_legacy_name)
    val dateLabel = stringResource(R.string.cajuz_agenda_date_time, dayFormat.format(event.start),
        if (event.allDay) stringResource(R.string.cajuz_ical_all_day) else timeFormat.format(event.start))
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = colors.elevatedBar,
        title = { Text(event.title.ifBlank { stringResource(R.string.cajuz_ical_untitled) }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(dateLabel, color = colors.textPrimary)
                if (event.calendarId.isNotBlank()) Row(
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CalendarDot(sourceTint)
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
                if (event.location.isNotBlank()) Text(event.location, color = colors.textPrimary,
                    modifier = Modifier.testTag("cajuz-agenda-detail-location"))
                if (event.description.isNotBlank()) Text(event.description, color = colors.textPrimary)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.common_close)) } }
    )
}

internal fun inboxCalendarTint(event: CajuzCalendarEvent, dark: Boolean): Color {
    val palette = if (dark) darkCalendarTints else calendarTints
    return Color(palette[Math.floorMod(event.calendarId.hashCode(), palette.size)])
}

@Composable
internal fun AgendaChip(label: String, selected: Boolean, reducedMotion: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalWaColors.current
    val accent = colors.accentGreen
    Box(compactTabHighlight(selected, accent, colors.textSecondary.copy(alpha = 0.28f), reducedMotion)
        .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 7.dp)) {
        Text(label, color = if (selected) colors.pillActiveText else if (enabled) colors.textPrimary else colors.textSecondary.copy(alpha = .55f),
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
            entries.asSequence().filter { it.occursOn(month.atDay(d)) }.map { it.calendarId }.distinct().take(9).toList()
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
                            Modifier.padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (markers.size > 6) 1.dp else 2.dp),
                        ) { markers.forEach {
                            CalendarDot(sourceTints[it] ?: colors.accentGreen, size = if (markers.size > 6) 3.dp else 4.dp)
                        } }
                    }
                }
            }
        }
    }
}
