package com.wa.beastclient.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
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
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.wa.beastclient.R
import com.wa.beastclient.domain.agenda.CajuzCalendarEvent
import com.wa.beastclient.domain.google.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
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
    onEvents: (List<CajuzCalendarEvent>) -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.googleActivity() } ?: return
    val auth = remember(activity) { GoogleAccess(activity) }
    val api = remember { GoogleCalendarApi() }
    val coroutine = rememberCoroutineScope()
    val binding = remember(context, profile) { GoogleOwnerBinding(context, profile) }
    var calendars by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var calendar by remember { mutableStateOf<Pair<String, String>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var changed by remember { mutableIntStateOf(0) }
    var mutationBusy by remember { mutableStateOf(false) }
    var etags by remember { mutableStateOf(emptyMap<String, String>()) }
    var saveError by remember { mutableStateOf(false) }
    suspend fun session(): VerifiedGoogleAccess {
        val config = binding.settings() ?: throw java.io.IOException("Google account not connected")
        if (GoogleModule.CALENDAR !in config.modules || config.calendar != calendar) throw java.io.IOException("Calendar not configured")
        val current = config.owner
        return auth.verified(auth.request(GoogleModule.CALENDAR, current), current)
    }
    LaunchedEffect(binding, show) {
        if (show) {
            try {
                val config = binding.settings()
                val selected = config?.takeIf { GoogleModule.CALENDAR in it.modules }?.calendar
                if (calendar != selected) { calendar = selected; etags = emptyMap(); onEvents(emptyList()) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true }
        }
    }
    LaunchedEffect(calendar, selectedDay, today, zone, refresh, changed) {
        val chosen = calendar ?: return@LaunchedEffect
        error = false
        try {
            val verified = session()
            val begin = minOf(today, selectedDay.withDayOfMonth(1)).atStartOfDay(zone).toInstant()
            val end = maxOf(today.plusDays(30), selectedDay.withDayOfMonth(1).plusMonths(1)).atStartOfDay(zone).toInstant()
            val rows = api.occurrences(verified, chosen.first, begin, end)
            etags = rows.mapNotNull {
                val id = it.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
                val tag = it.optString("etag").takeIf(String::isNotBlank) ?: return@mapNotNull null
                id to tag
            }.toMap()
            onEvents(rows.mapNotNull { googleOccurrence(it, zone, chosen) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is GoogleApiError || e.status in listOf(401, 403, 404, 410)) onEvents(emptyList())
            error = true
        }
    }
    LaunchedEffect(calendar, show) { onReady(show && calendar != null) }
    if (!show) return
    Row {
    if (calendar == null || error) TextButton(onClick = onOpenGoogleSettings) {
        Text(stringResource(R.string.cajuz_google_integrations))
    }
    }
    val currentCalendar = calendar
    if (currentCalendar != null && (creating || edit?.calendarId == "google:${currentCalendar.first}")) {
        val record = if (creating) null else edit
        key(currentCalendar.first, record?.id) {
            GoogleCalendarEditor(record, selectedDay, zone, mutationBusy, saveError,
                close = { setCreating(false); closeEdit() },
                commit = { draftId, fields, delete ->
                    val tag = record?.id?.let(etags::get)
                    if (record != null && tag == null) {
                        error = true
                    } else {
                        saveError = false
                        mutationBusy = true
                        coroutine.launch {
                            try {
                                val verified = session()
                                if (delete && record != null) api.delete(verified, currentCalendar.first, record.id, requireNotNull(tag))
                                else if (record != null) api.update(verified, currentCalendar.first, record.id, requireNotNull(tag), fields)
                                else api.create(verified, currentCalendar.first, draftId, fields)
                                setCreating(false); closeEdit(); changed++
                            } catch (e: CancellationException) { throw e }
                            catch (e: GoogleApiError) {
                                // Same client-chosen id: 409 on a create retry means
                                // the lost first response already created the draft.
                                if (record == null && !delete && e.status == 409) {
                                    setCreating(false); closeEdit(); changed++
                                } else { saveError = true; changed++ }
                            }
                            // Keep the editor (and its draft id) open on failure so
                            // the user can retry without duplicating or retyping.
                            catch (_: Exception) { saveError = true; changed++ }
                            finally { mutationBusy = false }
                        }
                    }
                }
            )
        }
    }
    if (error) Text(stringResource(R.string.carluz_google_calendar_error))

}

@Composable
private fun GoogleCalendarEditor(
    event: CajuzCalendarEvent?, day: LocalDate, zone: ZoneId, busy: Boolean, saveError: Boolean,
    close: () -> Unit, commit: (String, JSONObject, Boolean) -> Unit,
) {
    val id = remember { java.util.UUID.randomUUID().toString().replace("-", "") }
    var title by remember { mutableStateOf(event?.title.orEmpty()) }
    var location by remember { mutableStateOf(event?.location.orEmpty()) }
    var description by remember { mutableStateOf(event?.description.orEmpty()) }
    var allDay by remember { mutableStateOf(event?.allDay ?: true) }
    // Existing events open with their own times so an occurrence can be moved;
    // all-day ends are exclusive in Google, inclusive in this editor.
    fun initial(value: LocalDateTime?, fallback: LocalDate): String = when {
        value == null -> fallback.toString()
        event?.allDay == true -> value.toLocalDate().toString()
        else -> value.toString().take(16)
    }
    var from by remember { mutableStateOf(initial(event?.start, day)) }
    var until by remember { mutableStateOf(
        initial(event?.end?.let { if (event.allDay) it.minusDays(1) else it }, day)) }
    var deletion by remember { mutableStateOf(false) }
    fun parse(value: String): LocalDateTime? = runCatching {
        if (allDay) LocalDate.parse(value).atStartOfDay()
        else LocalDateTime.parse(value.replace(' ', 'T'))
    }.getOrNull()
    val start = parse(from)
    val end = parse(until)
    val valid = title.isNotBlank() && start != null && end != null &&
        (allDay && end >= start || !allDay && end > start &&
            zone.rules.getValidOffsets(start).size == 1 && zone.rules.getValidOffsets(end).size == 1)
    AlertDialog(onDismissRequest = { if (!busy) close() },
        title = { Text(stringResource(if (deletion) R.string.carluz_google_event_delete_confirm
            else if (event == null) R.string.carluz_google_event_new else R.string.carluz_google_event_edit)) },
        text = {
            if (saveError) Text(stringResource(R.string.carluz_google_calendar_error))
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
                }
                OutlinedTextField(from, { from = it.take(16) }, enabled = !busy,
                    label = { Text(stringResource(R.string.carluz_google_event_start)) })
                OutlinedTextField(until, { until = it.take(16) }, enabled = !busy,
                    label = { Text(stringResource(R.string.carluz_google_event_end)) })
                Text(if (allDay) "AAAA-MM-DD" else "AAAA-MM-DDTHH:MM")
                if (event != null) {
                    if (event.recurringEventId.isNotBlank()) Text("Só este evento da série")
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
            // Always send start/end: on an occurrence this moves only that
            // occurrence (Google turns it into an exception), never the series.
            fun time(value: LocalDateTime, inclusiveEnd: Boolean): JSONObject =
                if (allDay) JSONObject().put("date", value.toLocalDate().plusDays(if (inclusiveEnd) 1 else 0).toString())
                else JSONObject().put("dateTime", value.atZone(zone).toOffsetDateTime().toString()).put("timeZone", zone.id)
            payload.put("start", time(requireNotNull(start), false)).put("end", time(requireNotNull(end), true))
            commit(id, payload, deletion)
        }) { Text(stringResource(if (deletion) R.string.carluz_google_event_delete else R.string.carluz_google_event_save)) } }
    )
}

internal tailrec fun Context.googleActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.googleActivity()
    else -> null
}

private fun googleOccurrence(item: JSONObject, zone: ZoneId, calendar: Pair<String, String>): CajuzCalendarEvent? {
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
        calendar.second, "google:${calendar.first}", item.optString("recurringEventId"))
}
