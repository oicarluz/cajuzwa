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
import com.wa.beastclient.domain.google.GoogleAccess
import com.wa.beastclient.domain.google.GoogleCalendarApi
import com.wa.beastclient.domain.google.GoogleModule
import com.wa.beastclient.domain.google.GoogleOwnerBinding
import com.wa.beastclient.domain.google.*
import java.time.YearMonth
import com.wa.beastclient.domain.agenda.inboxCalendarEvents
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
    val context = LocalContext.current
    val activity = remember(context) { context.googleActivity() }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val foreground = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val zone = ZoneId.systemDefault()
    val binding = remember(context, account, generation) {
        account.takeIf(String::isNotBlank)?.let { GoogleOwnerBinding(context, it) }
    }
    val auth = remember(activity) { activity?.let(::GoogleAccess) }
    val api = remember { GoogleCalendarApi() }
    val online = rememberValidatedDriveConnection(context)
    var entries by remember(binding, zone) { mutableStateOf(emptyList<CajuzCalendarEvent>()) }
    val day by produceState(LocalDateTime.now(zone).toLocalDate(), active, foreground, zone) {
        if (active && foreground) while (true) {
            val now = LocalDateTime.now(zone)
            value = now.toLocalDate()
            delay(Duration.between(now, value.plusDays(1).atStartOfDay()).toMillis().coerceIn(1L, 60_000L))
        }
    }
    // No iCal source or interactive consent in the inbox. Fetch all readable Google calendars
    // on entry, manual refresh, foreground return or midnight. Never expose a different owner.
    LaunchedEffect(active, foreground, binding, auth, zone, day, refresh, online) {
        entries = emptyList()
        if (!active || !foreground || binding == null || auth == null) return@LaunchedEffect
        try {
            val config = binding.settings() ?: return@LaunchedEffect
            if (GoogleModule.CALENDAR !in config.modules) return@LaunchedEffect
            val cache = GoogleAgendaCache(context, account, config.owner.subject)
            val month = YearMonth.from(day)
            suspend fun sameOwner() = binding.settings()?.let {
                it.owner.subject == config.owner.subject && GoogleModule.CALENDAR in it.modules
            } == true
            val reads = cache.serialized { if (!online) cache.month(month, zone) else try {
                val result = auth.request(GoogleModule.CALENDAR, config.owner)
                if (result.hasResolution()) throw GoogleIdentityException("Google Calendar authorization required")
                val access = auth.verified(result, config.owner)
                val fetched = api.readMonth(access, month, zone)
                if (!sameOwner()) throw GoogleIdentityException("Google account changed")
                cache.merge(month, zone, fetched)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (!agendaCacheFallback(e) || !sameOwner()) {
                    if (sameOwner() && (e is GoogleIdentityException || e is GoogleApiError && e.status in setOf(401, 403))) cache.restrict(emptyList())
                    throw e
                }
                cache.month(month, zone)
            } }
            val actual = binding.settings()
            if (actual != null && actual.owner.subject == config.owner.subject && GoogleModule.CALENDAR in actual.modules)
                entries = reads.flatMap { read -> read.rows.orEmpty().mapNotNull { googleOccurrence(it, zone, read.source.pair)?.copy(cached = read.stale) } }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            entries = emptyList()
        }
    }
    val entriesSet = remember(entries) { entries.toHashSet() }
    val visible by produceState(emptyList<CajuzCalendarEvent>(), entries, binding, zone, active, foreground) {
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
            Text(listOf(time, event.calendarName, if (event.cached) stringResource(R.string.carluz_agenda_cached_short) else "").filter(String::isNotBlank).joinToString(" · "),
                fontSize = WuppTextSize.BodySmall, color = colors.textSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
