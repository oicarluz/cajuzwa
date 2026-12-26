package com.wa.beastclient.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.OffsetDateTime

@Composable
internal fun TravelAgendaPane(
    account: String, owner: GoogleOwner, access: VerifiedGoogleAccess?, online: Boolean,
    selected: DriveTripItem?, stops: DriveStopOrder?, onDismiss: () -> Unit,
    renew: () -> Unit, isCurrent: suspend (GoogleOwner) -> Boolean,
    detailJournal: EncryptedDriveJournal, detailSync: DriveSync,
    journal: EncryptedDriveJournal, sync: DriveSync,
    saveSchedule: suspend (String, String?, List<DriveAgendaItem>) -> Unit,
    returnStops: DriveStopOrder? = null,
) {
    val guard by rememberUpdatedState(isCurrent)
    val renewNow by rememberUpdatedState(renew)
    var records by remember(journal) { mutableStateOf<List<DriveRecord>?>(null) }
    var revision by remember(journal) { mutableIntStateOf(0) }
    var error by remember(journal) { mutableStateOf(false) }
    var loading by remember(journal) { mutableStateOf(false) }
    suspend fun checkAccount() { check(guard(owner)) }
    suspend fun read() = withContext(Dispatchers.IO) {
        checkAccount()
        journal.records().also { checkAccount() }
    }
    fun remote() = access?.takeIf { online }?.let {
        check(it.owner.subject == owner.subject)
        GoogleDriveTransport(it.token, travelAgenda = true)
    }
    LaunchedEffect(journal, access, online, revision) {
        val transport = remote()
        do {
            loading = true
            try {
                records = read()
                if (transport != null) {
                    withContext(Dispatchers.IO) { sync.sync(transport, ::checkAccount) }
                    records = read()
                }
                error = false
            } catch (e: CancellationException) { throw e }
            catch (e: DriveHttpException) {
                error = true
                if (e.status == 401) { renewNow(); return@LaunchedEffect }
            } catch (_: Exception) { error = true }
            finally { loading = false }
            if (transport != null) delay(30_000)
        } while (transport != null)
    }
    if (selected?.editableVersion != null) key(selected.key) {
        val agenda = remember(records, selected.key) {
            records?.let { runCatching { projectDriveAgenda(it, selected.key) }.getOrNull() }
        }
        TripAgendaDialog(
            trip = selected.trip, agenda = agenda, stops = stops, returnStops = returnStops, loading = loading, syncError = error,
            onRefresh = { revision++ }, onDismiss = onDismiss,
            onResolve = { heads, chosen ->
                withContext(Dispatchers.IO) {
                    sync.resolveTravelConflict(remote(), "tripAgenda", selected.key, heads, chosen, ::checkAccount)
                }
                records = read()
                revision++
            },
            onSave = { parent, items ->
                try {
                    withContext(Dispatchers.IO) {
                        checkAccount()
                        val removedHotel = agenda?.versions?.singleOrNull()?.items.orEmpty()
                            .singleOrNull { old -> old.type == "stay" && items.none { it.id == old.id } }
                        val heads = if (removedHotel != null) {
                            access?.takeIf { online && it.owner.subject == owner.subject }?.let {
                                detailSync.sync(GoogleDriveTransport(it.token, travelDetails = true), ::checkAccount)
                            }
                            tripDetailsHeads(detailJournal.records(), selected.key).also {
                                if (it.size > 1) throw DriveTripStaleException()
                            }.map(DriveOp::opId)
                        } else emptyList()
                        val oldItems = agenda?.versions?.singleOrNull()?.items.orEmpty()
                        // Removal must stay possible even if another journal is in conflict.
                        if (items.size < oldItems.size && items.all { it in oldItems })
                            sync.editAgenda(remote(), selected.key, parent, items, ::checkAccount)
                        else saveSchedule(selected.key, parent, items)
                        if (removedHotel != null) detailSync.removeTripDetailsReference(selected.key, heads,
                            hotelId = removedHotel.id, checkAccount = ::checkAccount)
                    }
                } finally {
                    records = read()
                    revision++
                }
            },
        )
    }
}

private data class AgendaEditor(val parent: String?, val item: DriveAgendaItem)

@Composable
private fun TripAgendaDialog(
    trip: DriveTrip, agenda: DriveAgendaVersions?, stops: DriveStopOrder?, returnStops: DriveStopOrder?, loading: Boolean,
    syncError: Boolean, onRefresh: () -> Unit, onDismiss: () -> Unit,
    onSave: suspend (String?, List<DriveAgendaItem>) -> Unit,
    onResolve: suspend (List<String>, String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val latest = agenda?.versions?.singleOrNull()
    val stopNames = linkedMapOf("origin" to trip.origin).apply {
        stops?.versions?.singleOrNull()?.stops?.forEach { put(it.id, it.place) }
        put("destination", trip.destination)
        returnStops?.takeIf { it.editable }?.versions?.singleOrNull()?.stops?.forEach { put(it.id, it.place) }
    }
    val routeKnown = stops?.editable == true && returnStops?.editable != false
    var editor by remember { mutableStateOf<AgendaEditor?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var scheduleConflict by remember { mutableStateOf<TravelScheduleConflict?>(null) }
    var confirmRemoval by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(Instant.now()) }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    val eligible = agenda?.editable == true && (!loading || latest != null)
    val stale = editor?.let { !eligible || it.parent != latest?.opId } == true
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = Instant.now() } }
    fun open(item: DriveAgendaItem) { editor = AgendaEditor(latest?.opId, item); error = false; scheduleConflict = null }
    fun blank(stop: String): DriveAgendaItem {
        val offset = OffsetDateTime.now().offset.id.takeUnless { it == "Z" } ?: "+00:00"
        return DriveAgendaItem(DriveAgendaItem.newId(), stop, "activity", "", "", "", "", offset, "", offset, false)
    }
    fun persist(parent: String?, items: List<DriveAgendaItem>) {
        if (saving) return
        saving = true
        error = false
        scheduleConflict = null
        scope.launch {
            try { onSave(parent, items); editor = null }
            catch (e: CancellationException) { throw e }
            catch (e: TravelScheduleConflictException) { scheduleConflict = e.conflict }
            catch (_: Exception) { error = true; onRefresh() }
            finally { saving = false }
        }
    }
    val form = editor
    val draft = form?.item?.let {
        it.copy(
            title = trimDriveTripField(it.title), address = trimDriveTripField(it.address),
            link = trimDriveTripField(it.link), startLocal = trimDriveTripField(it.startLocal),
            endLocal = trimDriveTripField(it.endLocal),
            startOffset = if (it.startLocal.isBlank()) "" else trimDriveTripField(it.startOffset),
            endOffset = if (it.endLocal.isBlank()) "" else trimDriveTripField(it.endOffset),
        )
    }
    val original = form?.let { f -> latest?.items?.find { it.id == f.item.id } }
    @Composable fun Item(item: DriveAgendaItem) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (agenda?.editable == true) IconButton(onClick = { open(item) }, enabled = eligible) {
                    Icon(Icons.Rounded.Edit, stringResource(R.string.carluz_trip_agenda_edit))
                }
            }
            Text(stringResource(agendaTypeLabel(item.type)),
                style = MaterialTheme.typography.labelSmall)
            if (item.startLocal.isNotEmpty()) Text(
                travelLocalDateTimeLabel(item.startLocal) + " UTC" + item.startOffset +
                    (if (item.endLocal.isEmpty()) "" else " → " + travelLocalDateTimeLabel(item.endLocal) + " UTC" + item.endOffset),
            )
            if (travelMapAddressText(item.address).isNotEmpty()) Text(travelMapAddressText(item.address))
            if (item.link.isNotEmpty() && validAgendaLink(item.link)) TextButton(onClick = {
                runCatching { uri.openUri(item.link) }
            }) { Text(stringResource(R.string.carluz_trip_agenda_link_open)) }
        }
    }
    AlertDialog(
        modifier = Modifier.testTag("carluz-travel-agenda"),
        onDismissRequest = { if (!saving) { if (form != null) editor = null else onDismiss() } },
        title = { Text(stringResource(R.string.carluz_trip_agenda_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(trip.title, style = MaterialTheme.typography.titleMedium)
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (agenda?.incomplete == true) Text(stringResource(R.string.carluz_travel_stops_incomplete))
                if (form != null) {
                    AgendaForm(form.item, !saving && !stale) { editor = form.copy(item = it) }
                    if (stale) Text(stringResource(R.string.carluz_travel_edit_stale), color = MaterialTheme.colorScheme.error)
                    if (original != null) IconButton(
                        onClick = { confirmRemoval = true },
                        enabled = !saving && !stale,
                    ) { Icon(Icons.Rounded.Delete, stringResource(R.string.carluz_trip_agenda_delete)) }
                } else if (agenda?.versions.orEmpty().size > 1) {
                    Text(stringResource(R.string.carluz_trip_agenda_conflict), color = MaterialTheme.colorScheme.error)
                    for ((index, version) in agenda?.versions.orEmpty().withIndex()) {
                        Text(stringResource(R.string.carluz_travel_stops_version, index + 1),
                            style = MaterialTheme.typography.titleSmall)
                        if (version.pending) Text(stringResource(R.string.carluz_travel_pending))
                        for (item in version.items) {
                            Text(stopNames[item.stopId] ?: stringResource(R.string.carluz_trip_agenda_missing_stop))
                            Item(item)
                        }
                        TravelConflictChoice(agenda?.versions.orEmpty().map { it.opId }, version.opId,
                            allowed = agenda?.incomplete == false && !saving, onResolve = onResolve)
                    }
                } else {
                    val days = tripAgendaDays(latest?.items.orEmpty(), now)
                    val highlight = days.underway ?: days.next
                    if (highlight != null) Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(stringResource(if (days.underway != null) R.string.carluz_trip_agenda_underway else R.string.carluz_trip_agenda_next),
                                style = MaterialTheme.typography.labelMedium)
                            Text(highlight.title, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    if (latest?.pending == true) Text(stringResource(R.string.carluz_travel_pending))
                    if (!routeKnown) Text(stringResource(R.string.carluz_trip_agenda_route_pending))
                    for ((id, place) in stopNames) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(place, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = { open(blank(id)) },
                                enabled = eligible && (routeKnown || id == "origin" || id == "destination")) {
                                Icon(Icons.Rounded.Add, stringResource(R.string.carluz_trip_agenda_add))
                            }
                        }
                        for (item in days.current.filter { it.stopId == id }) Item(item)
                    }
                    val removed = days.current.filter { it.stopId !in stopNames }
                    if (removed.isNotEmpty()) {
                        Text(stringResource(R.string.carluz_trip_agenda_missing_stop), style = MaterialTheme.typography.titleMedium)
                        for (item in removed) Item(item)
                    }
                    if (days.pastByDay.isNotEmpty()) Text(stringResource(R.string.carluz_trip_agenda_past),
                        style = MaterialTheme.typography.titleMedium)
                    for ((day, items) in days.pastByDay) {
                        val date = day.ifEmpty { stringResource(R.string.carluz_trip_agenda_no_date) }
                        TextButton(onClick = { expanded[day] = expanded[day] != true }) {
                            Text(stringResource(R.string.carluz_trip_agenda_day, if (expanded[day] == true) "▾" else "▸", date, items.size))
                        }
                        if (expanded[day] == true) for (item in items) {
                            Text(stopNames[item.stopId] ?: stringResource(R.string.carluz_trip_agenda_missing_stop))
                            Item(item)
                        }
                    }
                }
                if (syncError || agenda == null && !loading) TextButton(onClick = onRefresh) {
                    Text(stringResource(R.string.carluz_travel_retry))
                }
                scheduleConflict?.let { TravelScheduleWarning(it) }
                if (draft != null && !validTravelScheduleFields(draft, original))
                    Text(stringResource(R.string.carluz_schedule_fields), color = MaterialTheme.colorScheme.error)
                if (error) Text(stringResource(R.string.carluz_travel_save_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            if (form != null) TextButton(enabled = draft?.let { validDriveAgendaItem(it) && validTravelScheduleFields(it, original) } == true && !saving && !stale, onClick = {
                val item = draft ?: return@TextButton
                val copy = latest?.items.orEmpty().toMutableList()
                val index = copy.indexOfFirst { it.id == item.id }
                if (index < 0) copy.add(item) else copy[index] = item
                persist(form.parent, copy)
            }) { Text(stringResource(R.string.carluz_travel_save)) }
            else TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            if (form != null) TextButton(onClick = { editor = null }, enabled = !saving) { Text(stringResource(android.R.string.cancel)) }
        },
    )
    if (confirmRemoval && form != null && original != null) AlertDialog(
        onDismissRequest = { confirmRemoval = false },
        title = { Text(stringResource(R.string.carluz_trip_agenda_delete_confirm)) },
        text = { Text(original.title) },
        confirmButton = {
            TextButton(enabled = !saving && !stale, onClick = {
                confirmRemoval = false
                persist(form.parent, latest?.items.orEmpty().filterNot { it.id == original.id })
            }) { Text(stringResource(R.string.carluz_trip_agenda_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { confirmRemoval = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
}

private fun agendaTypeLabel(type: String): Int = when (type) {
    "stay" -> R.string.carluz_trip_agenda_stay
    "flight" -> R.string.carluz_trip_agenda_flight
    "flightCheckIn" -> R.string.carluz_trip_agenda_flight_checkin
    else -> R.string.carluz_trip_agenda_activity
}

@Composable
private fun AgendaForm(item: DriveAgendaItem, enabled: Boolean, onChange: (DriveAgendaItem) -> Unit) {
    val startCaption = when (item.type) {
        "stay" -> R.string.carluz_trip_agenda_check_in
        "flight" -> R.string.carluz_trip_agenda_boarding
        "flightCheckIn" -> R.string.carluz_trip_agenda_check_in
        else -> R.string.carluz_trip_agenda_start
    }
    val endCaption = when (item.type) {
        "stay" -> R.string.carluz_trip_agenda_check_out
        "flight" -> R.string.carluz_trip_agenda_departure
        else -> R.string.carluz_trip_agenda_end
    }
    val localOffset = OffsetDateTime.now().offset.id.let { if (it == "Z") "+00:00" else it }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("activity", "stay", "flight", "flightCheckIn").forEach { type ->
            FilterChip(item.type == type, { onChange(item.copy(type = type)) },
                { Text(stringResource(agendaTypeLabel(type))) }, enabled = enabled)
        }
    }
    @Composable fun Field(value: String, caption: Int, max: Int, edit: (String) -> DriveAgendaItem) {
        OutlinedTextField(value, { if (it.length <= max) onChange(edit(it)) }, Modifier.fillMaxWidth(),
            enabled = enabled, singleLine = true, label = { Text(stringResource(caption)) })
    }
    Field(item.title, R.string.carluz_trip_agenda_name, 160) { item.copy(title = it,address=if(it==item.title)item.address else travelMapAddressText(item.address)) }
    Field(travelMapAddressText(item.address), R.string.carluz_trip_agenda_address, 300) { item.copy(address = travelMapEditedAddress(item,item.title,item.stopId,it)) }
    Field(item.link, R.string.carluz_trip_agenda_link, 2048) { item.copy(link = it) }
    Field(item.startLocal, startCaption, 16) {
        item.copy(startLocal = it.replace(' ', 'T'), startOffset = item.startOffset.ifEmpty { localOffset })
    }
    if (item.startLocal.isNotEmpty()) Field(item.startOffset, R.string.carluz_trip_agenda_offset, 6) { item.copy(startOffset = it) }
    Field(item.endLocal, endCaption, 16) {
        item.copy(endLocal = it.replace(' ', 'T'), endOffset = item.endOffset.ifEmpty { item.startOffset.ifEmpty { localOffset } })
    }
    if (item.endLocal.isNotEmpty()) Field(item.endOffset, R.string.carluz_trip_agenda_offset, 6) { item.copy(endOffset = it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(item.done, { onChange(item.copy(done = it)) }, enabled = enabled)
        Text(stringResource(R.string.carluz_trip_agenda_done))
    }
}
