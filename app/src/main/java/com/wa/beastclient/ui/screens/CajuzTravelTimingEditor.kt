package com.wa.beastclient.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

private data class TimingForm(val edge: DriveRouteLeg, val parent: String?, val original: DriveLegTiming?, val transport: Pair<String, String>)

@Composable
internal fun CajuzTravelTimingEditor(
    trip: DriveTrip, route: List<DriveRouteLeg>?, order: DriveTimingOrder?, loading: Boolean,
    syncError: Boolean, onRefresh: () -> Unit, onDismiss: () -> Unit,
    onSave: suspend (String?, DriveRouteLeg, DriveLegTiming?) -> Unit,
    onResolve: suspend (List<String>, String) -> Unit,
    flightMode: Boolean = false,
    returning: Boolean = false,
    onEditReturnStops: (() -> Unit)? = null,
    transports: Map<DriveLegKey, Pair<String, String>> = emptyMap(),
    onSaveTransport: suspend (DriveRouteLeg, Pair<String, String>, Pair<String, String>) -> Unit = { _, _, _ -> },
    onRemoveFlight: suspend (String?, DriveRouteLeg, Pair<String, String>) -> Unit = { parent, edge, _ -> onSave(parent, edge, null) },
) {
    val scope = rememberCoroutineScope()
    var form by remember { mutableStateOf<TimingForm?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Int?>(null) }
    var scheduleConflict by remember { mutableStateOf<TravelScheduleConflict?>(null) }
    var confirmRemoval by remember { mutableStateOf(false) }
    val current = order?.versions?.singleOrNull()
    val draft = form
    val editable = route != null && order?.editable == true
    val stale = draft != null && (!editable || current?.opId != draft.parent || draft.edge !in route.orEmpty())
    val enabled = !loading && !saving
    var departDate by remember(draft) { mutableStateOf(draft?.original?.departLocal?.substringBefore('T').orEmpty()) }
    var departTime by remember(draft) { mutableStateOf(draft?.original?.departLocal?.substringAfter('T').orEmpty()) }
    var departOffset by remember(draft) { mutableStateOf(draft?.original?.departOffset ?: "-03:00") }
    var arriveDate by remember(draft) { mutableStateOf(draft?.original?.arriveLocal?.substringBefore('T').orEmpty()) }
    var arriveTime by remember(draft) { mutableStateOf(draft?.original?.arriveLocal?.substringAfter('T').orEmpty()) }
    var arriveOffset by remember(draft) { mutableStateOf(draft?.original?.arriveOffset ?: "-03:00") }
    var company by remember(draft) { mutableStateOf(draft?.transport?.first.orEmpty()) }
    var details by remember(draft) { mutableStateOf(draft?.transport?.second.orEmpty()) }
    val timing = draft?.edge?.key?.let {
        DriveLegTiming(it.from, it.to, "${departDate}T$departTime", departOffset, "${arriveDate}T$arriveTime", arriveOffset)
    }
    val valid = timing?.valid() == true
    fun persist(new: DriveLegTiming?) {
        val snapshot = draft ?: return
        if (!enabled || stale) return
        saving = true
        failure = null
        scheduleConflict = null
        scope.launch {
            try {
                val updated = trimDriveTripField(company) to trimDriveTripField(details)
                if (new == null) onRemoveFlight(snapshot.parent, snapshot.edge, snapshot.transport)
                else {
                    // Validate/store the schedule before transport metadata so a rejected overlap never
                    // leaves a new unscheduled company record behind.
                    onSave(snapshot.parent, snapshot.edge, new)
                    if (updated != snapshot.transport) onSaveTransport(snapshot.edge, snapshot.transport, updated)
                }
                form = null
            } catch (e: CancellationException) { throw e }
            catch (e: TravelScheduleConflictException) { scheduleConflict = e.conflict }
            catch (_: DriveTripStaleException) { failure = R.string.carluz_travel_timing_stale; onRefresh() }
            catch (_: DriveTimingSizeException) { failure = R.string.carluz_travel_stops_size }
            catch (_: Exception) { failure = R.string.carluz_travel_timing_error }
            finally { saving = false }
        }
    }

    AlertDialog(
        modifier = Modifier.testTag("carluz-travel-timing-editor"),
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(if (returning) R.string.carluz_travel_plan_return else if (flightMode) R.string.carluz_trip_agenda_flight else R.string.carluz_travel_timing)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(trip.title, style = MaterialTheme.typography.titleMedium)
                if (draft == null && onEditReturnStops != null) {
                    OutlinedButton(onClick = onEditReturnStops, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.carluz_return_stops))
                    }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (route == null && !loading) Text(stringResource(R.string.carluz_travel_timing_route_pending))
                if (order?.incomplete == true && !loading) Text(stringResource(R.string.carluz_travel_stops_incomplete))
                if ((order?.versions?.size ?: 0) > 1) {
                    Text(stringResource(R.string.carluz_travel_timing_conflict), color = MaterialTheme.colorScheme.error)
                    order?.versions?.forEachIndexed { i, version ->
                        Text(stringResource(R.string.carluz_travel_stops_version, i + 1), style = MaterialTheme.typography.titleSmall)
                        val applicable = route.orEmpty().filter { edge -> version.legs.any { it.key == edge.key } }
                        if (applicable.isEmpty()) Text(stringResource(R.string.carluz_travel_timing_empty))
                        for (edge in applicable) TimingLegBlock(edge, version.legs.first { it.key == edge.key })
                        TravelConflictChoice(order?.versions.orEmpty().map { it.opId }, version.opId,
                            allowed = order?.incomplete == false && !saving, onResolve = onResolve)
                        if (version.pending) Text(stringResource(R.string.carluz_travel_pending))
                    }
                } else if (draft == null) {
                    route.orEmpty().forEach { edge ->
                        val previous = current?.legs?.firstOrNull { it.key == edge.key }
                        TimingLegBlock(edge, previous)
                        if (editable) TextButton(enabled = enabled, onClick = {
                            failure = null
                            scheduleConflict = null
                            form = TimingForm(edge, current?.opId, previous, transports[edge.key] ?: ("" to ""))
                        }) { Text(stringResource(if (previous == null) R.string.carluz_travel_timing_add else R.string.carluz_travel_edit)) }
                    }
                    if (current?.pending == true) Text(stringResource(R.string.carluz_travel_pending))
                } else {
                    TimingLegBlock(draft.edge, null, showEmpty = false)
                    OutlinedTextField(company, { company = it.take(160) }, Modifier.fillMaxWidth(),
                        enabled = enabled && !stale, singleLine = true,
                        label = { Text(stringResource(R.string.carluz_travel_company)) })
                    OutlinedTextField(details, { details = it.take(600) }, Modifier.fillMaxWidth(),
                        enabled = enabled && !stale,
                        label = { Text(stringResource(R.string.carluz_travel_leg_info)) })
                    TimingFields(departDate, departTime, departOffset, enabled && !stale,
                        R.string.carluz_travel_timing_depart, { departDate = it }, { departTime = it }, { departOffset = it })
                    TimingFields(arriveDate, arriveTime, arriveOffset, enabled && !stale,
                        R.string.carluz_travel_timing_arrive, { arriveDate = it }, { arriveTime = it }, { arriveOffset = it })
                    if (!valid) Text(stringResource(R.string.carluz_travel_timing_rules),
                        style = MaterialTheme.typography.labelSmall)
                    if (draft.original != null || draft.transport.first.isNotBlank() || draft.transport.second.isNotBlank())
                        TextButton(enabled = enabled && !stale, onClick = { confirmRemoval = true }) {
                            Text(stringResource(R.string.carluz_trip_agenda_delete), color = MaterialTheme.colorScheme.error)
                        }
                }
                if (stale) Text(stringResource(R.string.carluz_travel_timing_stale), color = MaterialTheme.colorScheme.error)
                scheduleConflict?.let { TravelScheduleWarning(it) }
                failure?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                if (!loading && (syncError || route == null || order == null)) TextButton(onClick = onRefresh) {
                    Text(stringResource(R.string.carluz_travel_retry))
                }
            }
        },
        confirmButton = {
            if (draft != null && (order?.versions?.size ?: 0) <= 1) {
                TextButton(enabled = enabled && !stale && valid, onClick = { persist(timing) }) {
                    Text(stringResource(R.string.carluz_travel_save))
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = {
                if (draft == null) onDismiss() else { form = null; failure = null; scheduleConflict = null }
            }) { Text(stringResource(android.R.string.cancel)) }
        },
    )
    if (confirmRemoval && draft != null) AlertDialog(
        onDismissRequest = { confirmRemoval = false },
        title = { Text(stringResource(R.string.carluz_trip_agenda_delete_confirm)) },
        text = { Text("${draft.edge.from} → ${draft.edge.to}") },
        confirmButton = {
            TextButton(enabled = enabled && !stale, onClick = { confirmRemoval = false; persist(null) }) {
                Text(stringResource(R.string.carluz_trip_agenda_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { confirmRemoval = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun TimingLegBlock(edge: DriveRouteLeg, leg: DriveLegTiming?, showEmpty: Boolean = true) {
    Text(stringResource(R.string.carluz_travel_route, edge.from, edge.to), style = MaterialTheme.typography.titleSmall)
    if (leg != null) {
        Text(stringResource(R.string.carluz_travel_timing_display, stringResource(R.string.carluz_travel_timing_depart),
            leg.departLocal.replace('T', ' '), leg.departOffset))
        Text(stringResource(R.string.carluz_travel_timing_display, stringResource(R.string.carluz_travel_timing_arrive),
            leg.arriveLocal.replace('T', ' '), leg.arriveOffset))
    } else if (showEmpty) Text(stringResource(R.string.carluz_travel_timing_empty))
}

@Composable
private fun TimingFields(
    date: String, time: String, offset: String, enabled: Boolean, title: Int,
    onDate: (String) -> Unit, onTime: (String) -> Unit, onOffset: (String) -> Unit,
) {
    val context = LocalContext.current
    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = enabled, onClick = {
            val selected = runCatching { LocalDate.parse(date) }.getOrElse { LocalDate.now() }
            DatePickerDialog(context, { _, y, m, d ->
                onDate(String.format(Locale.ROOT, "%04d-%02d-%02d", y, m + 1, d))
            }, selected.year, selected.monthValue - 1, selected.dayOfMonth).show()
        }) { Text(date.ifBlank { stringResource(R.string.carluz_travel_timing_date) }) }
        OutlinedButton(enabled = enabled, onClick = {
            val selected = runCatching { LocalTime.parse(time) }.getOrElse { LocalTime.now() }
            TimePickerDialog(context, { _, h, m ->
                onTime(String.format(Locale.ROOT, "%02d:%02d", h, m))
            }, selected.hour, selected.minute, true).show()
        }) { Text(time.ifBlank { stringResource(R.string.carluz_travel_timing_time) }) }
    }
    OutlinedTextField(offset, { if (it.length <= 6) onOffset(it) }, modifier = Modifier.fillMaxWidth(),
        enabled = enabled, singleLine = true, label = { Text(stringResource(R.string.carluz_travel_timing_offset)) },
        placeholder = { Text("-03:00") })
}

