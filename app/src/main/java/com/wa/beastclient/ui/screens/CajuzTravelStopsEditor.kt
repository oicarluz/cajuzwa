package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class StopDraft(val parent: String?, val stops: List<DriveStop>)

@Composable
internal fun CajuzTravelStopsEditor(
    trip: DriveTrip, order: DriveStopOrder?, loading: Boolean, syncError: Boolean,
    onRefresh: () -> Unit, onDismiss: () -> Unit,
    onSave: suspend (String?, List<DriveStop>) -> Unit,
    onResolve: suspend (List<String>, String) -> Unit,
    returning: Boolean = false,
) {
    var draft by remember { mutableStateOf<StopDraft?>(null) }
    var place by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val latest = order?.versions?.singleOrNull()
    // Load once; a remote change never replaces an in-progress draft.
    LaunchedEffect(order, loading) {
        if (draft == null && order?.editable == true && (!loading || latest != null)) {
            draft = StopDraft(latest?.opId, latest?.stops.orEmpty())
        }
    }
    val current = draft
    val stale = current != null && (order?.editable != true || current.parent != latest?.opId)
    val editable = current != null && !stale && !saving
    val pending = order?.versions?.any { it.pending } == true
    val conflict = (order?.versions?.size ?: 0) > 1
    fun move(index: Int, delta: Int) {
        val data = draft ?: return
        val target = index + delta
        if (!editable || target !in data.stops.indices) return
        draft = data.copy(stops = data.stops.toMutableList().apply { add(target, removeAt(index)) })
    }
    AlertDialog(
        modifier = Modifier.testTag("carluz-travel-stops-editor"),
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(if (returning) R.string.carluz_return_stops else R.string.carluz_travel_stops)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(trip.title, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.carluz_travel_origin) + ": " + trip.origin)
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (order?.incomplete == true) {
                    Text(stringResource(R.string.carluz_travel_stops_incomplete))
                }
                if (conflict) {
                    Text(stringResource(R.string.carluz_travel_stops_conflict), color = MaterialTheme.colorScheme.error)
                    order?.versions?.forEachIndexed { index, version ->
                        Text(stringResource(R.string.carluz_travel_stops_version, index + 1),
                            style = MaterialTheme.typography.titleSmall)
                        if (version.stops.isEmpty()) Text(stringResource(R.string.carluz_travel_stops_empty))
                        version.stops.forEach { stop -> Text(stop.place) }
                        TravelConflictChoice(order?.versions.orEmpty().map { it.opId }, version.opId,
                            allowed = order?.incomplete == false && !saving, onResolve = onResolve)
                    }
                } else {
                    val visible = current?.stops ?: latest?.stops.orEmpty()
                    if (order != null && visible.isEmpty() && !loading) Text(stringResource(R.string.carluz_travel_stops_empty))
                    visible.forEachIndexed { i, stop ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}. ${stop.place}", Modifier.weight(1f))
                            if (current != null) {
                                IconButton(onClick = { move(i, -1) }, enabled = editable && i > 0) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.carluz_travel_stop_up))
                                }
                                IconButton(onClick = { move(i, 1) }, enabled = editable && i < visible.lastIndex) {
                                    Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.carluz_travel_stop_down))
                                }
                                IconButton(onClick = {
                                    draft = current.copy(stops = current.stops.filterNot { it.id == stop.id })
                                }, enabled = editable) {
                                    Icon(Icons.Rounded.Delete, stringResource(R.string.carluz_travel_stop_remove))
                                }
                            }
                        }
                    }
                }
                Text(stringResource(R.string.carluz_travel_destination) + ": " + trip.destination)
                if (current != null && !stale) Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(place, { if (it.length <= DRIVE_TRIP_FIELD_LIMIT) place = it },
                        Modifier.weight(1f), label = { Text(stringResource(R.string.carluz_travel_stop_place)) },
                        singleLine = true, enabled = editable)
                    IconButton(onClick = {
                        DriveStop.draft(place)?.let { stop ->
                            draft = current.copy(stops = current.stops + stop)
                            place = ""
                        }
                    }, enabled = editable && validDriveTripField(trimDriveTripField(place))) {
                        Icon(Icons.Rounded.Add, stringResource(R.string.carluz_travel_stop_add))
                    }
                }
                if (pending) Text(stringResource(R.string.carluz_travel_pending), style = MaterialTheme.typography.labelSmall)
                if (stale && !conflict) Text(stringResource(R.string.carluz_travel_stops_stale), color = MaterialTheme.colorScheme.error)
                saveError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                if (syncError || order == null && !loading) {
                    TextButton(onClick = onRefresh) { Text(stringResource(R.string.carluz_travel_retry)) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = editable && current?.stops != latest?.stops.orEmpty(), onClick = {
                if (!editable || current == null) return@TextButton
                saving = true
                saveError = null
                scope.launch {
                    try { onSave(current.parent, current.stops); onDismiss() }
                    catch (e: CancellationException) { throw e }
                    catch (_: DriveTripStaleException) {
                        saveError = R.string.carluz_travel_stops_stale
                        onRefresh()
                    } catch (_: ReturnStopsInUseException) {
                        saveError = R.string.carluz_return_stops_in_use
                    } catch (_: TravelScheduleConflictException) {
                        saveError = R.string.carluz_return_stops_schedule
                    } catch (_: DriveStopSizeException) {
                        saveError = R.string.carluz_travel_stops_size
                    } catch (_: Exception) {
                        saveError = R.string.carluz_travel_stops_error
                    } finally { saving = false }
                }
            }) { Text(stringResource(R.string.carluz_travel_stops_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(android.R.string.cancel)) } },
    )
}
