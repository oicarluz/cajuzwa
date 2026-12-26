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
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.Sync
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
import com.wa.beastclient.domain.agenda.CalendarImportIssue
import com.wa.beastclient.domain.agenda.CalendarImportReason
import com.wa.beastclient.domain.agenda.CajuzCalendarEvent
import com.wa.beastclient.domain.agenda.CajuzCalendarFeed
import com.wa.beastclient.domain.agenda.CajuzCalendarOutcome
import com.wa.beastclient.domain.agenda.CajuzCalendarSource
import com.wa.beastclient.domain.agenda.DeviceCajuzCalendarSource
import com.wa.beastclient.domain.agenda.IcalProblem
import com.wa.beastclient.domain.agenda.icalProblem
import com.wa.beastclient.domain.agenda.inboxCalendarEvents
import com.wa.beastclient.domain.agenda.nextCalendarEventToday
import com.wa.beastclient.domain.agenda.readCajuzCalendars
import com.wa.beastclient.domain.agenda.restoreCajuzCalendarOutcomes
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private enum class AgendaSection { CALENDAR, TASKS }
private class AgendaSectionSlide(val direction: Float)
private data class AgendaRefresh(val nonce: Int = 0, val onlyCalendar: String? = null)

/** A manual refresh is successful only when every relevant source has actually responded. */
internal enum class AgendaSyncResult { NO_SOURCE, SUCCESS, FAILURE }
internal data class AgendaSyncAttempt(
    val nonce: Int,
    val ical: AgendaSyncResult? = null,
    val google: AgendaSyncResult? = null,
) {
    val finished get() = ical != null && google != null
    val confirmed get() = finished && ical != AgendaSyncResult.FAILURE &&
        google != AgendaSyncResult.FAILURE &&
        (ical == AgendaSyncResult.SUCCESS || google == AgendaSyncResult.SUCCESS)
}

internal fun agendaIcalSyncResult(
    outcomes: List<CajuzCalendarOutcome>, onlyCalendar: String?,
): AgendaSyncResult = when {
    outcomes.isEmpty() -> if (onlyCalendar == null) AgendaSyncResult.NO_SOURCE else AgendaSyncResult.FAILURE
    onlyCalendar != null && outcomes.none { it.subscription.id == onlyCalendar } -> AgendaSyncResult.FAILURE
    outcomes.any { it.failure != null || it.feed?.incomplete != false } -> AgendaSyncResult.FAILURE
    else -> AgendaSyncResult.SUCCESS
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
    sourceOverride: CajuzCalendarSource? = null,
    reducedMotion: Boolean = false,
    today: LocalDate? = null,
    onOpenProfile: () -> Unit = {},
    onOpenTaskProfile: () -> Unit = onOpenProfile,
    onOpenGoogleProfile: () -> Unit = onOpenProfile,
    nowOverride: LocalDateTime? = null,
) {
    val context = LocalContext.current.applicationContext
    if (sourceOverride == null && accountScope.isBlank()) return
    // Remove outgoing account state and cancel its coroutines before composing the new account.
    key(accountScope, accountGeneration) {
        val source = remember(context, sourceOverride) {
            sourceOverride ?: DeviceCajuzCalendarSource(context, accountScope)
        }
        CajuzAgendaContent(bottomPadding, isActive, source, today, accountScope, accountGeneration,
            onOpenProfile, onOpenTaskProfile, onOpenGoogleProfile, nowOverride, reducedMotion)
    }
}

@Composable
private fun CajuzAgendaContent(
    bottomPadding: Dp, isActive: Boolean, source: CajuzCalendarSource, fixedDay: LocalDate?,
    accountScope: String, accountGeneration: Long, onOpenProfile: () -> Unit, onOpenTaskProfile: () -> Unit, onOpenGoogleProfile: () -> Unit, nowOverride: LocalDateTime?,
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
    var configured by remember(source) { mutableStateOf(false) }
    var outcomes by remember(source, zone) { mutableStateOf<List<CajuzCalendarOutcome>>(emptyList()) }
    var refreshing by remember(source) { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(AgendaRefresh()) }
    var handledRefresh by remember { mutableStateOf(0) }
    var manualAttempt by remember(source) { mutableStateOf<AgendaSyncAttempt?>(null) }
    var syncNotice by remember(source) { mutableStateOf(0) }
    var googleLoading by remember { mutableStateOf(false) }
    fun beginManualRefresh(onlyCalendar: String? = null) {
        if (manualAttempt != null || refreshing || googleLoading) return
        val next = refresh.nonce + 1
        manualAttempt = AgendaSyncAttempt(next,
            google = if (accountScope.isBlank()) AgendaSyncResult.NO_SOURCE else null)
        refresh = AgendaRefresh(next, onlyCalendar)
    }
    fun reportIcal(nonce: Int, result: AgendaSyncResult) {
        manualAttempt?.takeIf { it.nonce == nonce }?.let { manualAttempt = it.copy(ical = result) }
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
    var showImportDetails by remember { mutableStateOf(false) }
    var showSyncStatus by remember(source) { mutableStateOf(false) }
    var retrying by remember { mutableStateOf<String?>(null) }
    var problem by remember(source) { mutableStateOf<IcalProblem?>(null) }
    var detail by remember { mutableStateOf<CajuzCalendarEvent?>(null) }

    LaunchedEffect(isActive, source, refresh, zone, section >= AgendaSection.TASKS) {
        if (!isActive || section >= AgendaSection.TASKS) {
            detail = null
            if (!isActive) outcomes = emptyList()
            return@LaunchedEffect
        }
        val request = refresh
        val selectedRetry = if (request.nonce != handledRefresh) request.onlyCalendar else null
        handledRefresh = request.nonce
        retrying = selectedRetry
        refreshing = true
        problem = null
        try {
            val calendars = source.configuredCalendars()
            configured = calendars.isNotEmpty()
            val restored = restoreCajuzCalendarOutcomes(source, calendars, zone, outcomes)
            outcomes = restored
            detail?.let { event ->
                if (!event.calendarId.startsWith("google:") &&
                    restored.none { it.subscription.id == event.calendarId }) detail = null
            }
            outcomes = readCajuzCalendars(source, calendars, zone, restored, retryOnly = selectedRetry)
            reportIcal(request.nonce, agendaIcalSyncResult(outcomes, selectedRetry))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            problem = icalProblem(error)
            reportIcal(request.nonce, AgendaSyncResult.FAILURE)
        } finally {
            refreshing = false
            retrying = null
        }
    }

    var googleEvents by remember { mutableStateOf<List<CajuzCalendarEvent>>(emptyList()) }
    var googleWritable by remember(accountScope, accountGeneration) { mutableStateOf(false) }
    var creatingEvent by remember(accountScope, accountGeneration) { mutableStateOf(false) }
    val defaultCalendar = stringResource(R.string.cajuz_ical_legacy_name)
    val calendarChoices = remember(outcomes, googleEvents, defaultCalendar) {
        buildMap {
            outcomes.forEach { put(it.subscription.id, it.subscription.name.ifBlank { defaultCalendar }) }
            googleEvents.forEach { put(it.calendarId, it.calendarName) }
        }
    }
    var chosenCalendar by remember(source) { mutableStateOf<String?>(null) }
    val calendarFilter = chosenCalendar?.takeIf { calendarChoices.size > 1 && it in calendarChoices }
    var calendarMenuOpen by remember(source) { mutableStateOf(false) }
    LaunchedEffect(isActive, chosenCalendar, calendarChoices, refreshing) {
        if (!isActive) calendarMenuOpen = false
        if (isActive && !refreshing && chosenCalendar?.let { it !in calendarChoices } == true) chosenCalendar = null
    }
    val entries = remember(outcomes, googleEvents, calendarFilter) {
        (outcomes.flatMap { it.feed?.events.orEmpty() } + googleEvents)
            .filter { calendarFilter == null || it.calendarId == calendarFilter }
            .sortedWith(compareBy({ it.start }, { it.title }, { it.id }))
    }
    val nextToday = remember(entries, now) { nextCalendarEventToday(entries, now) }
    val sourceTints = remember(outcomes, googleEvents, colors.isDark) {
        val palette = if (colors.isDark) darkCalendarTints else calendarTints
        calendarTintSlots(outcomes.map { it.subscription.id } + googleEvents.map { it.calendarId }.distinct())
            .mapValues { Color(palette[it.value]) }
    }
    val visible = remember(entries, section, selectedDay, now) {
        when (section) {
            AgendaSection.CALENDAR -> entries.filter { it.occursOn(selectedDay) }
            AgendaSection.TASKS -> emptyList()
        }
    }
    val dayFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val timeFormat = remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
    val stampFormat = remember(locale, zone) { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale).withZone(zone) }
    @Composable fun eventDate(event: CajuzCalendarEvent): String {
        val day = dayFormat.format(event.start)
        return stringResource(R.string.cajuz_agenda_date_time, day,
            if (event.allDay) stringResource(R.string.cajuz_ical_all_day) else timeFormat.format(event.start))
    }

    if (isActive) detail?.takeUnless { it.calendarId.startsWith("google:") }?.let { event ->
        CajuzCalendarEventDialog(event, sourceTints[event.calendarId] ?: colors.accentGreen) { detail = null }
    }
    val hasPartialImport = outcomes.any { it.feed?.incomplete == true }
    if (isActive && showImportDetails && hasPartialImport && section < AgendaSection.TASKS) {
        val groups = buildList {
            outcomes.forEach { outcome ->
                val feed = outcome.feed
                if (feed?.incomplete == true) add(outcome.subscription.name.ifBlank { defaultCalendar } to feed.issues)
            }
        }
        CalendarImportDetails(groups, dayFormat) { showImportDetails = false }
    }
    if (isActive && showSyncStatus && section < AgendaSection.TASKS && outcomes.isNotEmpty()) {
        CalendarInboxSyncStatus(outcomes, now, stampFormat, refreshing) { showSyncStatus = false }
    }
    LaunchedEffect(isActive, section) {
        if (!isActive || section >= AgendaSection.TASKS) {
            showImportDetails = false
            showSyncStatus = false
        }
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
                    manualAttempt?.takeIf { it.nonce == nonce }?.let { manualAttempt = it.copy(google = result) }
                },
                onLoading = { googleLoading = it }) { googleEvents = it }
        }
        Box(
            Modifier.fillMaxWidth().weight(1f).clipToBounds()
                .swipeHomeSections(isActive && section == AgendaSection.CALENDAR && detail == null && !showImportDetails && !showSyncStatus) { step ->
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
                refreshing = refreshing || googleLoading || manualAttempt != null,
                canRefresh = isActive && !refreshing && !googleLoading && manualAttempt == null && detail == null &&
                    (configured || googleWritable || googleEvents.isNotEmpty()),
                onRefresh = { beginManualRefresh() },
                modifier = Modifier.fillMaxSize().then(bodyMotion),
            ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("cajuz-agenda-body"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding + 84.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "agenda-link-status") {
                    if (!configured && googleEvents.isEmpty() && !refreshing) TextButton(onClick = onOpenProfile,
                        modifier = Modifier.testTag("cajuz-ical-open-profile")) {
                        Text(stringResource(R.string.cajuz_ical_open_profile))
                    }
                    val status = when {
                        refreshing -> null
                        problem != null && outcomes.any { it.feed != null } -> R.string.cajuz_ical_stale
                        problem != null -> problem?.asIcalMessage()
                        !configured && googleEvents.isEmpty() -> R.string.cajuz_ical_empty_source
                        else -> null
                    }
                    if (status != null) Text(stringResource(status), color = colors.textSecondary)
                    if (outcomes.isNotEmpty() || calendarChoices.size > 1) Row(
                        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            if (outcomes.isNotEmpty()) IconButton(
                                 onClick = { showSyncStatus = true },
                                 modifier = Modifier.testTag("agenda-inbox-sync-status"),
                             ) {
                                 Box {
                                     Icon(Icons.Rounded.Sync,stringResource(R.string.cajuz_ical_inbox_sync_status),modifier=Modifier.size(20.dp))
                                     if(refreshing||outcomes.any{it.failure!=null||it.feed?.incomplete==true})
                                         CajuzSyncDot(if(refreshing)CajuzSyncTone.WORKING else CajuzSyncTone.PENDING,Modifier.align(Alignment.TopEnd))
                                 }
                             }
                        }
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
                    if (hasPartialImport) Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.cajuz_ical_partial), Modifier.weight(1f), color = colors.textSecondary)
                        TextButton(onClick = { showImportDetails = true },
                            modifier = Modifier.testTag("agenda-import-details")) {
                            Text(stringResource(R.string.cajuz_import_details))
                        }
                    }
                }
                items(outcomes.filter { it.failure != null }, key = { "cajuz-ical-failure-${it.subscription.id}" }) { outcome ->
                    val id = outcome.subscription.id
                    val name = outcome.subscription.name.ifBlank { defaultCalendar }
                    val failure = requireNotNull(outcome.failure)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            CalendarDot(sourceTints[id] ?: colors.accentGreen)
                            Text(name, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            TextButton(enabled = !refreshing && !googleLoading && manualAttempt == null, modifier = Modifier.testTag("cajuz-ical-retry-$id"),
                                onClick = { beginManualRefresh(id) }) {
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
                if (!refreshing && visible.isEmpty() &&
                    (outcomes.any { it.feed != null } || googleEvents.isNotEmpty()) &&
                    outcomes.none { it.failure != null }) item {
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
private fun CalendarInboxSyncStatus(
    outcomes: List<CajuzCalendarOutcome>,
    now: LocalDateTime,
    stampFormat: DateTimeFormatter,
    refreshing: Boolean,
    onClose: () -> Unit,
) {
    val colors = LocalWaColors.current
    val defaultCalendar = stringResource(R.string.cajuz_ical_legacy_name)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.cajuz_ical_inbox_sync_status)) },
        text = {
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 400.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(outcomes, key = { it.subscription.id }) { outcome ->
                    val events = outcome.feed?.events.orEmpty()
                    val todayEvents = events.filter { it.occursOn(now.toLocalDate()) }
                    val inboxCount = inboxCalendarEvents(todayEvents, now).size
                    val availability = when {
                        outcome.feed == null -> null
                        todayEvents.isEmpty() && outcome.feed.incomplete -> R.string.cajuz_ical_inbox_no_imported_today
                        todayEvents.isEmpty() -> R.string.cajuz_ical_inbox_none_today
                        inboxCount == 0 -> R.string.cajuz_ical_inbox_ended
                        else -> R.string.cajuz_ical_inbox_count
                    }
                    Column(
                        Modifier.fillMaxWidth().testTag("agenda-inbox-sync-${outcome.subscription.id}"),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(outcome.subscription.name.ifBlank { defaultCalendar },
                            color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                        outcome.failure?.let { Text(stringResource(it.asIcalMessage()), color = colors.textSecondary) }
                        if (outcome.feed == null && refreshing && outcome.failure == null)
                            Text(stringResource(R.string.cajuz_ical_loading), color = colors.textSecondary)
                        if (outcome.feed?.incomplete == true)
                            Text(stringResource(R.string.cajuz_ical_partial), color = colors.textSecondary)
                        if (availability != null) {
                            val line = if (availability == R.string.cajuz_ical_inbox_count)
                                stringResource(availability, inboxCount) else stringResource(availability)
                            Text(line, color = colors.textSecondary)
                        }
                        Text(outcome.lastSuccessfulSync?.let { last ->
                            stringResource(R.string.cajuz_ical_last_sync, stampFormat.format(last))
                        } ?: stringResource(R.string.cajuz_ical_never_sync), color = colors.textSecondary,
                            fontSize = WuppTextSize.BodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.common_close)) } },
    )
}

@Composable
private fun CalendarImportDetails(
    groups: List<Pair<String, List<CalendarImportIssue>>>, dateFormat: DateTimeFormatter, onClose: () -> Unit,
) {
    val colors = LocalWaColors.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.cajuz_import_details)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                groups.forEach { (source, issues) ->
                    item { Text(source, fontWeight = FontWeight.SemiBold, color = colors.textPrimary) }
                    if (issues.isEmpty()) item {
                        Text(stringResource(R.string.cajuz_import_unknown), color = colors.textSecondary)
                    }
                    items(issues) { issue ->
                        val reason = stringResource(when (issue.reason) {
                            CalendarImportReason.RECURRENCE -> R.string.cajuz_import_recurring
                            CalendarImportReason.INVALID -> R.string.cajuz_import_invalid
                            CalendarImportReason.DUPLICATE -> R.string.cajuz_import_duplicate
                            CalendarImportReason.LIMIT -> R.string.cajuz_import_limit
                        })
                        Column {
                            if (issue.reason != CalendarImportReason.LIMIT) {
                                Text(issue.title.ifBlank { stringResource(R.string.cajuz_ical_untitled) },
                                    fontWeight = FontWeight.Medium, color = colors.textPrimary)
                            }
                            val details = listOfNotNull(issue.source.takeIf(String::isNotBlank),
                                issue.date?.let(dateFormat::format), reason)
                            Text(details.joinToString(" · "), color = colors.textSecondary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.common_close)) } },
    )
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
