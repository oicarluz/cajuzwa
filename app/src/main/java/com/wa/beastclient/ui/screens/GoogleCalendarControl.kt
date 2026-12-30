package com.wa.beastclient.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Modifier
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import com.wa.beastclient.domain.agenda.CajuzCalendarEvent
import com.wa.beastclient.domain.google.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
internal fun GoogleCalendarControl(
    profile: String, today: LocalDate, selectedDay: LocalDate, zone: ZoneId, refresh: Int, show: Boolean,
    edit: CajuzCalendarEvent?, closeEdit: () -> Unit,
    creating: Boolean,
    setCreating: (Boolean) -> Unit,
    onReady: (Boolean) -> Unit,
    onOpenGoogleSettings: () -> Unit = {},
    onRefreshResult: (Int, AgendaSyncResult) -> Unit = { _, _ -> },
    onLoading: (Boolean) -> Unit = {},
    onEvents: (List<CajuzCalendarEvent>) -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.googleActivity() }
    if (activity == null) {
        LaunchedEffect(show, refresh) {
            onLoading(false)
            if (show) onRefreshResult(refresh, AgendaSyncResult.FAILURE)
        }
        return
    }
    val auth = remember(activity) { GoogleAccess(activity) }
    val api = remember { GoogleCalendarApi() }
    val coroutine = rememberCoroutineScope()
    val binding = remember(context, profile) { GoogleOwnerBinding(context, profile) }
    var sources by remember(binding) { mutableStateOf<List<GoogleCalendarSource>>(emptyList()) }
    var owner by remember(binding) { mutableStateOf<GoogleOwner?>(null) }
    var error by remember { mutableStateOf(false) }
    var changed by remember { mutableIntStateOf(0) }
    var mutationBusy by remember { mutableStateOf(false) }
    var etags by remember(binding) { mutableStateOf(emptyMap<Pair<String, String>, String>()) }
    suspend fun session(expected: GoogleOwner): VerifiedGoogleAccess {
        val config = binding.settings() ?: throw java.io.IOException("Google account not connected")
        if (GoogleModule.CALENDAR !in config.modules || config.owner.subject != expected.subject)
            throw java.io.IOException("Google account mismatch")
        val result = auth.request(GoogleModule.CALENDAR, expected)
        if (result.hasResolution()) throw java.io.IOException("Google Calendar authorization required")
        return auth.verified(result, expected)
    }
    val month = YearMonth.from(selectedDay)
    // Fetch the entire visible month with a small buffer for the adjacent-day selector.
    // Day taps within this month only change local selection.
    LaunchedEffect(binding, show, month, zone, refresh, changed) {
        if (!show) {
            onLoading(false)
            return@LaunchedEffect
        }
        val nonce = refresh
        onLoading(true)
        error = false
        try {
            val config = binding.settings()?.takeIf { GoogleModule.CALENDAR in it.modules }
            if (owner?.subject != config?.owner?.subject || config == null) {
                sources = emptyList()
                etags = emptyMap()
                onEvents(emptyList())
            }
            owner = config?.owner
            if (config == null) {
                onRefreshResult(nonce, AgendaSyncResult.NO_SOURCE)
                return@LaunchedEffect
            }
            val verified = session(config.owner)
            val begin = month.atDay(1).minusDays(2).atStartOfDay(zone).toInstant()
            val end = month.plusMonths(1).atDay(1).plusDays(2).atStartOfDay(zone).toInstant()
            val reads = api.collection(verified, begin, end)
            val actual = binding.settings()
            if (actual == null || actual.owner.subject != config.owner.subject || GoogleModule.CALENDAR !in actual.modules)
                throw java.io.IOException("Google account changed")
            // Never reuse stale rows or mutation tokens from calendars which failed or were removed.
            sources = reads.map { it.source }
            etags = reads.flatMap { read ->
                read.rows.orEmpty().mapNotNull {
                    val id = it.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
                    val tag = it.optString("etag").takeIf(String::isNotBlank) ?: return@mapNotNull null
                    read.etagKey(id) to tag
                }
            }.toMap()
            onEvents(reads.flatMap { read ->
                read.rows.orEmpty().mapNotNull { googleOccurrence(it, zone, read.source.pair) }
            }.distinctBy { it.calendarId to it.id })
            error = reads.any { it.failed }
            onRefreshResult(nonce, when {
                error -> AgendaSyncResult.FAILURE
                reads.isEmpty() -> AgendaSyncResult.NO_SOURCE
                else -> AgendaSyncResult.SUCCESS
            })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            sources = emptyList()
            etags = emptyMap()
            onEvents(emptyList())
            error = true
            onRefreshResult(nonce, AgendaSyncResult.FAILURE)
        } finally {
            onLoading(false)
        }
    }
    LaunchedEffect(owner, show) { onReady(show && owner != null) }
    if (!show) return
    Row {
        if (owner == null || error) TextButton(onClick = onOpenGoogleSettings) {
            Text(stringResource(R.string.cajuz_google_integrations))
        }
    }
    val currentCalendar = if (creating) newEventDestination(sources)
        else sources.firstOrNull { it.reference == edit?.calendarId }
    val record = if (creating) null else edit
    val currentOwner = owner
    if (currentCalendar != null && currentOwner != null && (creating || record != null) && currentCalendar.owned) {
        key(currentCalendar.id, record?.id) {
            GoogleCalendarEditor(record, selectedDay, zone, mutationBusy,
                close = { setCreating(false); closeEdit() },
                commit = { draftId, fields, delete ->
                    val tag = record?.let { etags[it.calendarId to it.id] }
                    if (record != null && tag == null) {
                        error = true
                    } else {
                        mutationBusy = true
                        coroutine.launch {
                            try {
                                val verified = session(currentOwner)
                                // Re-check the calendar's current ownership, never route by the event ID alone.
                                val source = readableGoogleCalendars(api.calendars(verified))
                                    .firstOrNull { it.id == currentCalendar.id && it.owned }
                                    ?: throw java.io.IOException("Calendar no longer writable")
                                if (delete && record != null) api.delete(verified, source.id, record.id, requireNotNull(tag))
                                else if (record != null) api.update(verified, source.id, record.id, requireNotNull(tag), fields)
                                else api.create(verified, source.id, draftId, fields)
                                setCreating(false); closeEdit(); changed++
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { error = true; setCreating(false); closeEdit(); changed++ }
                            finally { mutationBusy = false }
                        }
                    }
                }
            )
        }
    } else if (record != null && !creating) {
        CajuzCalendarEventDialog(record, inboxCalendarTint(record, com.wa.beastclient.ui.theme.LocalWaColors.current.isDark), closeEdit)
    } else if (creating) {
        LaunchedEffect(creating) {
            setCreating(false)
            onOpenGoogleSettings()
        }
    }
    if (error) Text(stringResource(R.string.carluz_google_calendar_error))
}

@Composable
private fun GoogleCalendarEditor(
    event: CajuzCalendarEvent?, day: LocalDate, zone: ZoneId, busy: Boolean,
    close: () -> Unit, commit: (String, JSONObject, Boolean) -> Unit,
) {
    val id = remember { java.util.UUID.randomUUID().toString().replace("-", "") }
    var title by remember { mutableStateOf(event?.title.orEmpty()) }
    var location by remember { mutableStateOf(event?.location.orEmpty()) }
    var description by remember { mutableStateOf(event?.description.orEmpty()) }
    var allDay by remember { mutableStateOf(true) }
    var from by remember { mutableStateOf(day.toString()) }
    var until by remember { mutableStateOf(day.toString()) }
    var deletion by remember { mutableStateOf(false) }
    fun parse(value: String): LocalDateTime? = runCatching {
        if (allDay) LocalDate.parse(value).atStartOfDay()
        else LocalDateTime.parse(value.replace(' ', 'T'))
    }.getOrNull()
    val start = parse(from)
    val end = parse(until)
    val valid = title.isNotBlank() && (event != null || start != null && end != null &&
        (allDay && end >= start || !allDay && end > start &&
            zone.rules.getValidOffsets(start).size == 1 && zone.rules.getValidOffsets(end).size == 1))
    AlertDialog(onDismissRequest = { if (!busy) close() },
        title = { Text(stringResource(if (deletion) R.string.carluz_google_event_delete_confirm
            else if (event == null) R.string.carluz_google_event_new else R.string.carluz_google_event_edit)) },
        text = {
            if (deletion) Text(event?.title.orEmpty())
            else Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it.take(300) }, enabled = !busy,
                    label = { Text(stringResource(R.string.carluz_google_event_title)) })
                OutlinedTextField(location, { location = it.take(1000) }, enabled = !busy,
                    label = { Text(stringResource(R.string.carluz_google_event_location)) })
                OutlinedTextField(description, { description = it.take(10000) }, enabled = !busy,
                    label = { Text(stringResource(R.string.carluz_google_event_description)) })
                if (event == null) {
                    Row { Checkbox(allDay, { allDay = it; from = if (it) day.toString() else "${day}T09:00"; until = if (it) day.toString() else "${day}T10:00" }, enabled = !busy)
                        Text(stringResource(R.string.carluz_google_event_all_day)) }
                    OutlinedTextField(from, { from = it.take(16) }, enabled = !busy,
                        label = { Text(stringResource(R.string.carluz_google_event_start)) })
                    OutlinedTextField(until, { until = it.take(16) }, enabled = !busy,
                        label = { Text(stringResource(R.string.carluz_google_event_end)) })
                    Text(if (allDay) "AAAA-MM-DD" else "AAAA-MM-DDTHH:MM")
                } else {
                    Text(stringResource(R.string.carluz_google_event_existing_hint))
                    TextButton(onClick = { deletion = true }, enabled = !busy) {
                        Text(stringResource(R.string.carluz_google_event_delete))
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = { if (deletion) deletion = false else close() }, enabled = !busy) {
            Text(stringResource(R.string.carluz_google_event_cancel))
        } },
        confirmButton = { TextButton(enabled = !busy && (valid || deletion), onClick = {
            val payload = JSONObject().put("summary", title.trim()).put("location", location).put("description", description)
            if (event == null) {
                fun time(value: LocalDateTime, inclusiveEnd: Boolean): JSONObject =
                    if (allDay) JSONObject().put("date", value.toLocalDate().plusDays(if (inclusiveEnd) 1 else 0).toString())
                    else JSONObject().put("dateTime", value.atZone(zone).toOffsetDateTime().toString()).put("timeZone", zone.id)
                payload.put("start", time(requireNotNull(start), false)).put("end", time(requireNotNull(end), true))
            }
            commit(id, payload, deletion)
        }) { Text(stringResource(if (deletion) R.string.carluz_google_event_delete else R.string.carluz_google_event_save)) } }
    )
}

internal tailrec fun Context.googleActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.googleActivity()
    else -> null
}

internal fun googleOccurrence(item: JSONObject, zone: ZoneId, calendar: Pair<String, String>): CajuzCalendarEvent? {
    fun parse(key: String): Pair<LocalDateTime, Boolean>? {
        val value = item.optJSONObject(key) ?: return null
        return runCatching {
            if (value.has("date")) LocalDate.parse(value.getString("date")).atStartOfDay() to true
            else OffsetDateTime.parse(value.getString("dateTime")).atZoneSameInstant(zone).toLocalDateTime() to false
        }.getOrNull()
    }
    val id = item.optString("id").takeIf(String::isNotBlank) ?: return null
    val (start, allDay) = parse("start") ?: return null
    return CajuzCalendarEvent(id, item.optString("summary"), item.optString("location"),
        item.optString("description"), start, parse("end")?.first, allDay,
        calendar.second, "google:${calendar.first}")
}
