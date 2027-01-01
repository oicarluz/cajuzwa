package com.wa.beastclient.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.wa.beastclient.ui.components.CajuzImmersiveForm
import com.wa.beastclient.ui.components.cajuzFormScrollPadding
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import com.wa.beastclient.domain.agenda.CajuzCalendarEvent
import com.wa.beastclient.domain.google.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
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
    var cached by remember(binding) { mutableStateOf(false) }
    var changed by remember { mutableIntStateOf(0) }
    var mutationBusy by remember { mutableStateOf(false) }
    var etags by remember(binding) { mutableStateOf(emptyMap<Pair<String, String>, String>()) }
    suspend fun session(expected: GoogleOwner): VerifiedGoogleAccess {
        val config = binding.settings() ?: throw java.io.IOException("Google account not connected")
        if (GoogleModule.CALENDAR !in config.modules || config.owner.subject != expected.subject)
            throw java.io.IOException("Google account mismatch")
        val result = auth.request(GoogleModule.CALENDAR, expected)
        if (result.hasResolution()) throw GoogleIdentityException("Google Calendar authorization required")
        return auth.verified(result, expected)
    }
    val month = YearMonth.from(selectedDay)
    val online = rememberValidatedDriveConnection(context)
    // Fetch the entire visible month with a small buffer for the adjacent-day selector.
    // Day taps within this month only change local selection.
    LaunchedEffect(binding, show, month, zone, refresh, changed, online) {
        if (!show) {
            onLoading(false)
            return@LaunchedEffect
        }
        val nonce = refresh
        onLoading(true)
        error = false
        cached = false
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
            val cache = GoogleAgendaCache(context, profile, config.owner.subject)
            suspend fun sameOwner() = binding.settings()?.let {
                it.owner.subject == config.owner.subject && GoogleModule.CALENDAR in it.modules
            } == true
            var readFailed = !online
            val reads = cache.serialized { if (!online) cache.month(month, zone) else try {
                val verified = session(config.owner)
                val fetched = api.readMonth(verified, month, zone)
                if (!sameOwner()) throw GoogleIdentityException("Google account changed")
                cache.merge(month, zone, fetched)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (!agendaCacheFallback(e) || !sameOwner()) {
                    if (sameOwner() && (e is GoogleIdentityException || e is GoogleApiError && e.status in setOf(401, 403))) cache.restrict(emptyList())
                    throw e
                }
                readFailed = true
                cache.month(month, zone)
            } }
            val actual = binding.settings()
            if (actual == null || actual.owner.subject != config.owner.subject || GoogleModule.CALENDAR !in actual.modules)
                throw java.io.IOException("Google account changed")
            // Never reuse stale rows or mutation tokens from calendars which failed or were removed.
            sources = reads.filterNot { it.failed }.map { it.source }
            etags = reads.filterNot { it.failed || it.stale }.flatMap { read ->
                read.rows.orEmpty().mapNotNull {
                    val id = it.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
                    val tag = it.optString("etag").takeIf(String::isNotBlank) ?: return@mapNotNull null
                    read.etagKey(id) to tag
                }
            }.toMap()
            onEvents(reads.flatMap { read ->
                read.rows.orEmpty().mapNotNull { googleOccurrence(it, zone, read.source.pair)?.copy(cached = read.stale) }
            }.distinctBy { it.calendarId to it.id })
            cached = reads.any { it.stale }
            error = readFailed || reads.any { it.failed }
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
        if (owner == null || (error && !cached)) TextButton(onClick = onOpenGoogleSettings) {
            Text(stringResource(R.string.cajuz_google_integrations))
        }
    }
    val freshCalendar = if (creating) newEventDestination(sources)
        else sources.firstOrNull { it.reference == edit?.calendarId }
    val record = if (creating) null else edit
    val currentOwner = owner
    // Keep an already-open draft on a connectivity change. The original revision remains
    // frozen in the editor and saving still verifies the owner, source and ETag online.
    var openedSource by remember(binding, currentOwner?.subject, creating, record?.calendarId, record?.id) {
        mutableStateOf<GoogleCalendarSource?>(null)
    }
    SideEffect { if (openedSource == null && freshCalendar != null && (creating || record != null && !record.cached)) openedSource = freshCalendar }
    val currentCalendar = openedSource ?: freshCalendar
    if (currentCalendar != null && currentOwner != null && (creating || record != null && !record.cached) && currentCalendar.owned) {
        key(currentOwner.subject, currentCalendar.id, record?.id) {
            // Use the revision the user actually opened, not a newer ETag from a background refresh.
            val openedTag = remember { record?.let { etags[it.calendarId to it.id] } }
            var failure by remember { mutableStateOf<AgendaMutationFailure?>(null) }
            GoogleCalendarEditor(record, selectedDay, zone, mutationBusy,
                close = { setCreating(false); closeEdit(); if (failure == AgendaMutationFailure.CONFLICT) changed++ },
                commit = { draftId, fields, delete ->
                    if (record != null && openedTag == null) {
                        failure = AgendaMutationFailure.CONFLICT
                    } else if (!mutationBusy && failure != AgendaMutationFailure.CONFLICT) {
                        mutationBusy = true
                        failure = null
                        coroutine.launch {
                            try {
                                failure = attemptAgendaMutation {
                                    val verified = session(currentOwner)
                                    val source = readableGoogleCalendars(api.calendars(verified))
                                        .firstOrNull { it.id == currentCalendar.id && it.owned }
                                        ?: throw java.io.IOException("Calendar no longer writable")
                                    if (delete && record != null) api.delete(verified, source.id, record.id, requireNotNull(openedTag))
                                    else if (record != null) {
                                        try {
                                            api.update(verified, source.id, record.id, requireNotNull(openedTag), fields)
                                        } catch (e: GoogleApiError) {
                                            if (e.status != 412 || !agendaFieldsMatch(fields, api.event(verified, source.id, record.id))) throw e
                                        }
                                    } else {
                                        try {
                                            api.create(verified, source.id, draftId, fields)
                                        } catch (e: GoogleApiError) {
                                            // Stable draft ID makes a retry safe even after an interrupted response.
                                            if (e.status != 409 || !agendaFieldsMatch(fields, api.event(verified, source.id, draftId))) throw e
                                        }
                                    }
                                    val latest = binding.settings()
                                    if (latest == null || latest.owner.subject != currentOwner.subject || GoogleModule.CALENDAR !in latest.modules)
                                        throw java.io.IOException("Google account changed")
                                }
                                if (failure == null) {
                                    if (record != null) {
                                        val cache = GoogleAgendaCache(context, profile, currentOwner.subject)
                                        cache.serialized { cache.removeEvent(currentCalendar.id, record.id) }
                                    }
                                    setCreating(false); closeEdit(); changed++
                                    cajuzToast(context,context.getString(if(delete)R.string.carluz_toast_event_deleted else R.string.carluz_toast_event_saved))
                                } else if (failure == AgendaMutationFailure.RETRY) {
                                    cajuzToast(context,context.getString(R.string.carluz_google_event_retry))
                                }
                            } finally { mutationBusy = false }
                        }
                    }
                },
                mutationFailure = failure
            )
        }
    } else if (record != null && !creating) {
        CajuzCalendarEventDialog(record, inboxCalendarTint(record, com.wa.beastclient.ui.theme.LocalWaColors.current.isDark), closeEdit)
    } else if (creating) {
        LaunchedEffect(creating) {
            setCreating(false)
            if (owner == null) onOpenGoogleSettings() else cajuzToast(context, context.getString(R.string.carluz_agenda_online_edit))
        }
    }
    if (cached) Text(stringResource(R.string.carluz_agenda_cached), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    else if (error) Text(stringResource(R.string.carluz_google_calendar_error))
}

/** Keep dates as calendar days and times as local clock values; the picker millis are UTC. */
internal data class AgendaEventSchedule(
    val allDay: Boolean, val startDate: LocalDate, val endDate: LocalDate,
    val startTime: LocalTime = LocalTime.of(9, 0), val endTime: LocalTime = LocalTime.of(10, 0),
) {
    fun valid(zone: ZoneId): Boolean {
        if (allDay) return endDate >= startDate
        val start = startDate.atTime(startTime)
        val end = endDate.atTime(endTime)
        return end > start && zone.rules.getValidOffsets(start).size == 1 &&
            zone.rules.getValidOffsets(end).size == 1
    }
    fun payload(zone: ZoneId): Pair<JSONObject, JSONObject> {
        require(valid(zone))
        fun boundary(date: LocalDate, time: LocalTime, isEnd: Boolean): JSONObject =
            if (allDay) JSONObject().put("date", date.plusDays(if (isEnd) 1 else 0).toString())
            else JSONObject().put("dateTime", date.atTime(time).atZone(zone).toOffsetDateTime().toString())
                .put("timeZone", zone.id)
        return boundary(startDate, startTime, false) to boundary(endDate, endTime, true)
    }
}

/** Google all-day ends are exclusive; the editor displays the last included day. */
internal fun agendaInitialSchedule(event: CajuzCalendarEvent?, day: LocalDate): AgendaEventSchedule {
    if (event == null) return AgendaEventSchedule(true, day, day)
    val start = event.start
    val end = event.end ?: if (event.allDay) start.plusDays(1) else start.plusHours(1)
    return if (event.allDay) AgendaEventSchedule(true, start.toLocalDate(),
        end.toLocalDate().minusDays(1).coerceAtLeast(start.toLocalDate()))
    else AgendaEventSchedule(false, start.toLocalDate(), end.toLocalDate(),
        start.toLocalTime(), end.toLocalTime())
}

internal fun agendaScheduleEditableValid(event: CajuzCalendarEvent?, original: AgendaEventSchedule,
    draft: AgendaEventSchedule, zone: ZoneId): Boolean =
    (event != null && original == draft) || draft.valid(zone)

internal fun agendaEventFields(event: CajuzCalendarEvent?, original: AgendaEventSchedule,
    draft: AgendaEventSchedule, zone: ZoneId, title: String, location: String, description: String): JSONObject {
    val fields = JSONObject().put("summary", title.trim()).put("location", location).put("description", description)
    // Do not alter original timezone, precision or missing end during a text-only edit.
    if (event == null || draft != original) {
        val (start, end) = draft.payload(zone)
        fields.put("start", start).put("end", end)
        if (event != null && event.end == null) fields.put("endTimeUnspecified", false)
    }
    return fields
}

internal enum class AgendaMutationFailure { RETRY, CONFLICT }
internal suspend fun attemptAgendaMutation(block: suspend () -> Unit): AgendaMutationFailure? = try {
    block(); null
} catch (e: CancellationException) { throw e }
catch (e: GoogleApiError) {
    if (e.status in setOf(404, 409, 410, 412)) AgendaMutationFailure.CONFLICT else AgendaMutationFailure.RETRY
} catch (_: Exception) { AgendaMutationFailure.RETRY }

/** Verify only submitted fields, treating equivalent RFC3339 offsets as the same instant. */
internal fun agendaFieldsMatch(wanted: JSONObject, actual: JSONObject): Boolean {
    if (actual.optString("status") == "cancelled") return false
    fun sameBoundary(key: String): Boolean {
        val left = wanted.optJSONObject(key) ?: return false
        val right = actual.optJSONObject(key) ?: return false
        return if (left.has("date")) right.has("date") && left.optString("date") == right.optString("date")
        else runCatching {
            OffsetDateTime.parse(left.getString("dateTime")).toInstant() ==
                OffsetDateTime.parse(right.getString("dateTime")).toInstant()
        }.getOrDefault(false)
    }
    return wanted.keys().asSequence().all { key ->
        when (key) {
            "start", "end" -> sameBoundary(key)
            "summary", "location", "description" -> wanted.optString(key) == actual.optString(key)
            "endTimeUnspecified" -> wanted.optBoolean(key) == actual.optBoolean(key)
            else -> false
        }
    }
}

internal fun agendaPickerMillis(day: LocalDate): Long = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
internal fun agendaPickerDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
private val agendaTimeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.forLanguageTag("pt-BR"))
internal fun agendaTimeLabel(time: LocalTime): String = time.format(agendaTimeFormat)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoogleCalendarEditor(
    event: CajuzCalendarEvent?, day: LocalDate, zone: ZoneId, busy: Boolean,
    close: () -> Unit, commit: (String, JSONObject, Boolean) -> Unit,
    mutationFailure: AgendaMutationFailure? = null,
) {
    val id = rememberSaveable { java.util.UUID.randomUUID().toString().replace("-", "") }
    val original = remember { agendaInitialSchedule(event, day) }
    var title by rememberSaveable { mutableStateOf(event?.title.orEmpty()) }
    var location by rememberSaveable { mutableStateOf(event?.location.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(event?.description.orEmpty()) }
    var allDay by rememberSaveable { mutableStateOf(original.allDay) }
    var startDate by rememberSaveable { mutableStateOf(original.startDate.toString()) }
    var endDate by rememberSaveable { mutableStateOf(original.endDate.toString()) }
    var startTime by rememberSaveable { mutableStateOf(original.startTime.toString()) }
    var endTime by rememberSaveable { mutableStateOf(original.endTime.toString()) }
    var deletion by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    val schedule = AgendaEventSchedule(allDay, LocalDate.parse(startDate), LocalDate.parse(endDate),
        LocalTime.parse(startTime), LocalTime.parse(endTime))
    val periodValid = agendaScheduleEditableValid(event, original, schedule, zone)
    val valid = title.isNotBlank() && periodValid
    val colors = MaterialTheme.colorScheme
    val originalTitle = stringResource(if (event == null) R.string.carluz_google_event_new else R.string.carluz_google_event_edit)
    val canEdit = !busy
    val canCommit = canEdit && mutationFailure != AgendaMutationFailure.CONFLICT
    fun save(delete: Boolean = false) {
        if (!canCommit || (!delete && !valid)) return
        val payload = if (delete) JSONObject() else agendaEventFields(event, original, schedule, zone, title, location, description)
        commit(id, payload, delete)
    }

    // Existing dates use the same controls as new events. The instance ID is patched,
    // never the parent recurring event.
    Dialog(onDismissRequest = { if (canEdit) close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().testTag("agenda-event-editor"), color = colors.surface, contentColor = colors.onSurface) {
            CajuzImmersiveForm(colors.surface,header={
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close, enabled = canEdit) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.carluz_google_event_cancel))
                    }
                    Text(originalTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { save() }, enabled = canCommit && valid,
                        modifier = Modifier.testTag("agenda-event-save")) {
                        Icon(Icons.Rounded.Check, stringResource(R.string.carluz_google_event_save),
                            tint = if (canCommit && valid) colors.primary else colors.onSurface.copy(alpha = .38f))
                    }
                }
            },body={
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).cajuzFormScrollPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NotePlainField(title, { title = it.take(300) }, stringResource(R.string.carluz_google_event_title),
                        Modifier.fillMaxWidth().testTag("agenda-event-title"), canEdit, title = true)
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = .5f))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.LocationOn, null, tint = colors.onSurfaceVariant)
                        NotePlainField(location, { location = it.take(1000) }, stringResource(R.string.carluz_google_event_location),
                            Modifier.weight(1f).testTag("agenda-event-location"), canEdit)
                    }
                    if (event?.recurringInstance == true) {
                        Text(stringResource(R.string.carluz_google_event_occurrence_only),
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    if (mutationFailure == AgendaMutationFailure.CONFLICT) {
                        Text(stringResource(R.string.carluz_google_event_conflict), Modifier.testTag("agenda-event-conflict"),
                            color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    }
                        Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainer,
                            modifier = Modifier.fillMaxWidth().testTag("agenda-event-schedule")) {
                            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.DateRange, null, tint = colors.onSurfaceVariant)
                                    val allDayLabel = stringResource(R.string.carluz_google_event_all_day)
                                    Text(allDayLabel, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                    Switch(checked = allDay, onCheckedChange = { allDay = it }, enabled = canEdit,
                                        modifier = Modifier.testTag("agenda-event-all-day").semantics { contentDescription = allDayLabel })
                                }
                                AgendaEventBoundary(R.string.carluz_google_event_start, schedule.startDate, schedule.startTime,
                                    allDay, canEdit, "start", onDate = { picker = "start-date" }, onTime = { picker = "start-time" })
                                AgendaEventBoundary(R.string.carluz_google_event_end, schedule.endDate, schedule.endTime,
                                    allDay, canEdit, "end", onDate = { picker = "end-date" }, onTime = { picker = "end-time" })
                                if (!periodValid) Text(stringResource(R.string.carluz_google_event_invalid_period),
                                    color = colors.error, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Notes, null, tint = colors.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
                        NotePlainField(description, { description = it.take(10000) },
                            stringResource(R.string.carluz_google_event_description),
                            Modifier.weight(1f).heightIn(min = 100.dp).testTag("agenda-event-description"), canEdit)
                    }
                    if (busy) CajuzSyncInline(CajuzSyncTone.WORKING)
                }
            },footer={
                if (event != null) Row(Modifier.fillMaxWidth().padding(horizontal=16.dp)) {
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { deletion = true }, enabled = canCommit) {
                        Icon(Icons.Rounded.Delete, stringResource(R.string.carluz_google_event_delete), tint = colors.error)
                    }
                }
            })
        }
    }
    if (deletion && event != null) AlertDialog(onDismissRequest = { if (canEdit) deletion = false },
        title = { Text(stringResource(R.string.carluz_google_event_delete_confirm)) },
        text = { Text(event.title) },
        dismissButton = { TextButton(onClick = { deletion = false }, enabled = canEdit) {
            Text(stringResource(R.string.carluz_google_event_cancel)) } },
        confirmButton = { TextButton(onClick = { deletion = false; save(delete = true) }, enabled = canCommit) {
            Text(stringResource(R.string.carluz_google_event_delete), color = colors.error) } })

    val selection = picker
    if (selection != null) key(selection) {
        val isStart = selection.startsWith("start")
        val label = stringResource(if (isStart) R.string.carluz_google_event_start else R.string.carluz_google_event_end)
        if (selection.endsWith("date")) {
            CajuzMaterialDateDialog(
                initial = if (isStart) schedule.startDate else schedule.endDate,
                title = label,
                enabled = canEdit,
                pickerModifier = Modifier.testTag("agenda-event-date-picker"),
                minDate = if (isStart) null else schedule.startDate,
                onDismiss = { picker = null },
                onDate = { newDay ->
                    if (isStart) {
                        startDate = newDay.toString()
                        if (newDay > schedule.endDate) endDate = startDate
                    } else endDate = newDay.toString()
                }
            )
        } else {
            val time = if (isStart) schedule.startTime else schedule.endTime
            val state = rememberTimePickerState(initialHour = time.hour, initialMinute = time.minute, is24Hour = true)
            var numeric by rememberSaveable { mutableStateOf(false) }
            AlertDialog(onDismissRequest = { picker = null }, title = { Text(label) },
                text = { Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (numeric) TimeInput(state, modifier = Modifier.testTag("agenda-event-time-picker"))
                    else TimePicker(state, modifier = Modifier.testTag("agenda-event-time-picker"))
                    IconButton(onClick = { numeric = !numeric }) {
                        Icon(if (numeric) Icons.Rounded.AccessTime else Icons.Rounded.Keyboard,
                            stringResource(if (numeric) R.string.carluz_google_event_clock else R.string.carluz_google_event_keyboard))
                    }
                } },
                confirmButton = { TextButton(enabled = canEdit && state.isInputValid, onClick = {
                    val selected = LocalTime.of(state.hour, state.minute).format(agendaTimeFormat)
                    if (isStart) startTime = selected else endTime = selected
                    picker = null
                }) { Text(stringResource(R.string.carluz_google_event_save)) } },
                dismissButton = { TextButton(onClick = { picker = null }) { Text(stringResource(R.string.carluz_google_event_cancel)) } })
        }
    }
}

@Composable
private fun AgendaEventBoundary(
    label: Int, day: LocalDate, time: LocalTime, allDay: Boolean, enabled: Boolean,
    tag: String, onDate: () -> Unit, onTime: () -> Unit,
) {
    val labelText = stringResource(label)
    val dateText = brazilianDateLabel(day.toString())
    val timeText = agendaTimeLabel(time)
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Measure the actual localized strings at the active font scale rather than
    // assuming phone width or clipping an enlarged date or time.
    val labelWidth = with(density) { measurer.measure(labelText, typography.bodyMedium).size.width.toDp() } + 4.dp
    val dateWidth = with(density) { measurer.measure(dateText, typography.labelLarge).size.width.toDp() } + 48.dp
    val timeWidth = with(density) { measurer.measure(timeText, typography.labelLarge).size.width.toDp() } + 46.dp
    val controlsWidth = dateWidth + if (allDay) 0.dp else timeWidth + 6.dp
    val labelContent: @Composable () -> Unit = {
        Text(labelText, modifier = Modifier.testTag("agenda-event-$tag-label"),
            style = typography.bodyMedium, color = colors.onSurfaceVariant)
    }
    val dateControl: @Composable (Modifier) -> Unit = { modifier ->
        AgendaBoundaryButton(dateText, labelText, Icons.Rounded.DateRange, enabled, onDate,
            modifier.testTag("agenda-event-$tag-date"))
    }
    val timeControl: @Composable (Modifier) -> Unit = { modifier ->
        AgendaBoundaryButton(timeText, labelText, Icons.Rounded.AccessTime, enabled, onTime,
            modifier.testTag("agenda-event-$tag-time"))
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        when {
            maxWidth >= labelWidth + controlsWidth + 12.dp -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    labelContent()
                    Spacer(Modifier.weight(1f))
                    dateControl(Modifier.widthIn(min = dateWidth))
                    if (!allDay) timeControl(Modifier.widthIn(min = timeWidth))
                }
            }
            maxWidth >= controlsWidth -> {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    labelContent()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically) {
                        dateControl(Modifier.widthIn(min = dateWidth))
                        if (!allDay) timeControl(Modifier.widthIn(min = timeWidth))
                    }
                }
            }
            else -> {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    labelContent()
                    dateControl(Modifier.fillMaxWidth())
                    if (!allDay) timeControl(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun AgendaBoundaryButton(
    value: String, boundary: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    FilledTonalButton(onClick, enabled = enabled, shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
        modifier = modifier.heightIn(min = 48.dp).semantics { contentDescription = "$boundary, $value" },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(value)
    }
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
        item.optString("description"), start, if (item.optBoolean("endTimeUnspecified")) null else parse("end")?.first, allDay,
        calendar.second, "google:${calendar.first}", recurringInstance = (item.opt("recurringEventId") as? String)?.isNotBlank() == true)
}
