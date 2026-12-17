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
    var creating by remember { mutableStateOf(false) }
    var mutationBusy by remember { mutableStateOf(false) }
    var etags by remember { mutableStateOf(emptyMap<String, String>()) }
    suspend fun session(): VerifiedGoogleAccess {
        val current = binding.load() ?: throw java.io.IOException("Google account not connected")
        return auth.verified(auth.request(GoogleModule.CALENDAR, current), current)
    }
    suspend fun accept(result: AuthorizationResult) {
        val session = auth.verified(result, binding.load())
        binding.bind(session)
        calendars = api.calendars(session).mapNotNull { item ->
            val id = item.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
            id to item.optString("summary").ifBlank { id }
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val data = result.data
        coroutine.launch {
            try {
                if (result.resultCode == Activity.RESULT_OK && data != null) accept(auth.resolve(data))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(calendar, selectedDay, today, zone, refresh, changed) {
        val chosen = calendar ?: return@LaunchedEffect
        error = false
        try {
            val owner = binding.load() ?: return@LaunchedEffect
            val verified = auth.verified(auth.request(GoogleModule.CALENDAR, owner), owner)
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
    if (!show) return
    Row {
    TextButton(enabled = !loading && !mutationBusy, onClick = {
        loading = true
        error = false
        coroutine.launch {
            try {
                val request = auth.request(GoogleModule.CALENDAR, binding.load())
                val pending = request.pendingIntent
                if (pending != null) launcher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                else { accept(request); loading = false }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                loading = false
                error = true
            }
        }
    }) { Text(stringResource(if (calendar == null) R.string.carluz_google_calendar_connect else R.string.carluz_google_calendar_choose)) }
    if (calendar != null) TextButton(onClick = { creating = true }, enabled = !mutationBusy) {
        Text(stringResource(R.string.carluz_google_event_new))
    }
    }
    val currentCalendar = calendar
    if (currentCalendar != null && (creating || edit?.calendarId == "google:${currentCalendar.first}")) {
        val record = if (creating) null else edit
        key(currentCalendar.first, record?.id) {
            GoogleCalendarEditor(record, selectedDay, zone, mutationBusy,
                close = { creating = false; closeEdit() },
                commit = { draftId, fields, delete ->
                    val tag = record?.id?.let(etags::get)
                    if (record != null && tag == null) {
                        error = true
                    } else {
                        mutationBusy = true
                        coroutine.launch {
                            try {
                                val verified = session()
                                if (delete && record != null) api.delete(verified, currentCalendar.first, record.id, requireNotNull(tag))
                                else if (record != null) api.update(verified, currentCalendar.first, record.id, requireNotNull(tag), fields)
                                else api.create(verified, currentCalendar.first, draftId, fields)
                                creating = false; closeEdit(); changed++
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { error = true; creating = false; closeEdit(); changed++ }
                            finally { mutationBusy = false }
                        }
                    }
                }
            )
        }
    }
    if (error) Text(stringResource(R.string.carluz_google_calendar_error))
    calendars?.let { available ->
        AlertDialog(onDismissRequest = { calendars = null },
            title = { Text(stringResource(R.string.carluz_google_calendar_choose)) },
            text = {
                androidx.compose.foundation.lazy.LazyColumn {
                    if (available.isEmpty()) item { Text(stringResource(R.string.carluz_google_calendar_empty)) }
                    available.forEach { option -> item(key = option.first) {
                        TextButton(onClick = { onEvents(emptyList()); calendar = option; calendars = null }) { Text(option.second) }
                    } }
                }
            },
            confirmButton = { TextButton(onClick = {
                calendar = null; calendars = null; onEvents(emptyList())
            }) { Text(stringResource(R.string.carluz_google_calendar_disconnect)) } })
    }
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
        calendar.second, "google:${calendar.first}")
}
