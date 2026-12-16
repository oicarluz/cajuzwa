package com.wa.beastclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.wa.beastclient.R
import com.wa.beastclient.domain.agenda.CajuzCalendarEvent
import com.wa.beastclient.domain.agenda.CajuzCalendarOutcome
import com.wa.beastclient.domain.agenda.DeviceCajuzCalendarSource
import com.wa.beastclient.domain.agenda.inboxCalendarEvents
import com.wa.beastclient.domain.agenda.readCajuzCalendars
import com.wa.beastclient.domain.agenda.restoreCajuzCalendarOutcomes
import com.wa.beastclient.domain.cfs.CfsCalendarClient
import com.wa.beastclient.domain.cfs.CfsResult
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
internal fun rememberInboxCalendarEvents(
    account: String, generation: Long, active: Boolean, refresh: Int,
): List<CajuzCalendarEvent> {
    val context = LocalContext.current.applicationContext
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val foreground = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val zone = ZoneId.systemDefault()
    val source = remember(context, account, generation) { DeviceCajuzCalendarSource(context, account) }
    val connection = rememberCfsConnection(account, generation, refresh)
    val client = remember(connection) { connection?.let { CfsCalendarClient(it) } }
    var feeds by remember(source, zone) { mutableStateOf<List<CajuzCalendarOutcome>>(emptyList()) }
    var site by remember(source, client, zone) { mutableStateOf<List<CajuzCalendarEvent>>(emptyList()) }
    var linked by remember(source, client, zone) { mutableStateOf<List<CajuzCalendarEvent>>(emptyList()) }
    val schoolsName = stringResource(R.string.cajuz_agenda_schools_source)

    // The normal Conversas tab controls downloads; swiping labels does not refetch.
    LaunchedEffect(active, source, zone, refresh) {
        if (active) {
            feeds = try {
                val calendars = source.configuredCalendars()
                val cached = restoreCajuzCalendarOutcomes(source, calendars, zone, feeds)
                feeds = cached
                readCajuzCalendars(source, calendars, zone, cached)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    LaunchedEffect(active, source, client, zone, schoolsName, refresh) {
        if (active && client != null) {
            site = (client.listEvents(zone, schoolsName) as? CfsResult.Ok)?.value?.events.orEmpty()
        }
    }
    LaunchedEffect(active, source, client, zone, refresh) {
        if (active && client != null) {
            linked = (client.listLinkedFeeds(zone) as? CfsResult.Ok)?.value?.events.orEmpty()
        }
    }

    val entries = remember(feeds, site, linked) { feeds.flatMap { it.feed?.events.orEmpty() } + site + linked }
    val entriesSet = remember(entries) { entries.toHashSet() }
    val visible by produceState(emptyList<CajuzCalendarEvent>(), entries, source, zone, active, foreground) {
        if (!active || !foreground) {
            value = emptyList()
            return@produceState
        }
        if (entries.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        while (true) {
            val now = LocalDateTime.now(zone)
            value = inboxCalendarEvents(entries, now)
            val nextDay = now.toLocalDate().plusDays(1).atStartOfDay()
            val nextChange = value.mapNotNull { it.end }.minOrNull()?.coerceAtMost(nextDay) ?: nextDay
            delay(Duration.between(now, nextChange).toMillis().coerceIn(1L, 60_000L))
        }
    }
    // Compute from current sources when a connection or account changes, not from the previous tick.
    return if (active && foreground) visible.filter { it in entriesSet } else emptyList()
}

@Composable
internal fun CajuzInboxAgendaRow(
    event: CajuzCalendarEvent, compact: Boolean, avatarSize: Int, modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalWaColors.current
    val locale = LocalConfiguration.current.locales[0]
    val timeFormat = remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
    val time = if (event.allDay) stringResource(R.string.cajuz_ical_all_day) else timeFormat.format(event.start)
    val tint = inboxCalendarTint(event, colors.isDark)
    Row(
        Modifier.fillMaxWidth().then(modifier).testTag("inbox-calendar-event")
            .clickable(onClick = onClick).heightIn(min = if (compact) 56.dp else 66.dp)
            .padding(horizontal = 16.dp, vertical = if (compact) 5.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(avatarSize.dp).background(tint.copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.DateRange, contentDescription = null, tint = tint)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(event.title.ifBlank { stringResource(R.string.cajuz_ical_untitled) },
                fontSize = WuppTextSize.BodyLarge, fontWeight = FontWeight.Medium,
                color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(time, event.calendarName).filter(String::isNotBlank).joinToString(" · "),
                fontSize = WuppTextSize.BodySmall, color = colors.textSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
