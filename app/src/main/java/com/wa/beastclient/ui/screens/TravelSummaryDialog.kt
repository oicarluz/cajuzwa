package com.wa.beastclient.ui.screens

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.widget.Toast
import androidx.annotation.StringRes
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
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun TravelSummaryDialog(
    account: String, subject: String, entry: DriveTripItem, online: Boolean,
    stops: EncryptedDriveJournal, timing: EncryptedDriveJournal,
    checkAccount: suspend () -> Unit, onDismiss: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val agenda = remember(context, account, subject) {
        EncryptedDriveJournal(context, account, subject, DriveNamespace.TRAVEL_AGENDA)
    }
    val guard by rememberUpdatedState(checkAccount)
    val revision = entry.editableVersion?.key
    val clipboardScope = listOf(account, subject, entry.key, revision)
    val liveClipboardScope by rememberUpdatedState(clipboardScope)
    var summary by remember(account, subject, entry.key, revision) { mutableStateOf<TravelSummary?>(null) }
    var copying by remember(account, subject, entry.key, revision) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val labels = TravelCopyLabels(
        stringResource(R.string.carluz_travel_summary_route),
        stringResource(R.string.carluz_travel_summary_scheduled),
        stringResource(R.string.carluz_travel_timing_depart),
        stringResource(R.string.carluz_travel_timing_arrive),
        stringResource(R.string.carluz_travel_summary_appointments),
        stringResource(R.string.carluz_travel_pending),
        stringResource(R.string.carluz_travel_summary_unavailable),
        stringResource(R.string.carluz_travel_summary_conflict),
        stringResource(R.string.carluz_travel_summary_incomplete),
        stringResource(R.string.carluz_travel_summary_no_scheduled),
        stringResource(R.string.carluz_travel_summary_no_appointment),
    )
    LaunchedEffect(account, subject, entry.key, entry.editableVersion?.key) {
        while (true) {
            try {
                summary = withContext(Dispatchers.IO) {
                    guard()
                    // Reuse the local journals; neither opening nor refreshing this view writes anything.
                    val savedStops = if (stops.hasSyncedSnapshot())
                        runCatching { projectDriveStops(stops.records(), entry.key) }.getOrNull()
                    else null
                    val savedTiming = if (timing.hasSyncedSnapshot())
                        runCatching { projectDriveTiming(timing.records(), entry.key) }.getOrNull()
                    else null
                    // Agenda has no synced-empty watermark, so only a stored op confirms coverage.
                    val savedAgenda = runCatching {
                        val records = agenda.records().filter { it.op.entityId == entry.key }
                        if (records.isEmpty()) null else projectDriveAgenda(records, entry.key)
                    }.getOrNull()
                    guard()
                    projectTravelSummary(entry.trip, savedStops, savedTiming, savedAgenda,
                        Instant.now(), entry.versions.any { it.pending }, projectDriveStops(stops.records(), returnStopsId(entry.key)))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                summary = null
            }
            delay(15_000)
        }
    }

    AlertDialog(
        modifier = Modifier.testTag("travel-summary-dialog"),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.carluz_travel_summary)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(entry.trip.title, style = MaterialTheme.typography.titleMedium)
                val data = summary
                if (data == null) {
                    Text(stringResource(R.string.carluz_travel_summary_unavailable))
                } else {
                    Text(stringResource(if (online) R.string.carluz_travel_summary_local else R.string.carluz_travel_summary_offline),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (data.pending) Text(stringResource(R.string.carluz_travel_pending),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    Text(data.waypoints?.joinToString(" → ") ?: stringResource(R.string.carluz_travel_route,
                        entry.trip.origin, entry.trip.destination), style = MaterialTheme.typography.bodyLarge)
                    SummaryStatus(data.routeStatus)
                    HorizontalDivider()
                    val leg = data.leg
                    Text(stringResource(if (leg?.underway == true) R.string.carluz_travel_summary_current_leg
                        else R.string.carluz_travel_summary_next_leg), style = MaterialTheme.typography.titleSmall)
                    if (data.routeStatus == TravelSummaryStatus.Ready && data.timingStatus == TravelSummaryStatus.Ready) {
                        if (leg == null) Text(stringResource(R.string.carluz_travel_summary_no_leg))
                        else {
                            Text(stringResource(R.string.carluz_travel_route, leg.route.from, leg.route.to))
                            Text(stringResource(R.string.carluz_travel_timing_display,
                                stringResource(R.string.carluz_travel_timing_depart), travelLocalDateTimeLabel(leg.timing.departLocal),
                                leg.timing.departOffset))
                            Text(stringResource(R.string.carluz_travel_timing_display,
                                stringResource(R.string.carluz_travel_timing_arrive), travelLocalDateTimeLabel(leg.timing.arriveLocal),
                                leg.timing.arriveOffset))
                        }
                    } else SummaryStatus(if (data.routeStatus != TravelSummaryStatus.Ready) data.routeStatus else data.timingStatus)
                    HorizontalDivider()
                    Text(stringResource(R.string.carluz_travel_summary_appointments), style = MaterialTheme.typography.titleSmall)
                    if (data.agendaStatus != TravelSummaryStatus.Ready) SummaryStatus(data.agendaStatus)
                    else if (data.appointments.isEmpty()) Text(stringResource(R.string.carluz_travel_summary_no_appointment))
                    else data.appointments.forEach { item ->
                        val kind = when (item.type) {
                            "flightCheckIn" -> R.string.carluz_trip_agenda_flight_checkin
                            "flight" -> R.string.carluz_trip_agenda_flight
                            "stay" -> R.string.carluz_trip_agenda_stay
                            else -> null
                        }
                        Text(if (kind == null) item.title else stringResource(kind) + " · " + item.title,
                            style = MaterialTheme.typography.bodyMedium)
                        Text(travelLocalDateTimeLabel(item.startLocal) + " UTC" + item.startOffset,
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = summary != null && revision != null && !copying,
                onClick = {
                    val data = summary
                    if (data != null) {
                        val validate = guard
                        copying = true
                        scope.launch {
                            try {
                                validate()
                                if (liveClipboardScope != clipboardScope) return@launch
                                val clipboard = requireNotNull(context.getSystemService(ClipboardManager::class.java))
                                val clip = ClipData.newPlainText(context.getString(R.string.carluz_travel_summary),
                                    formatTravelSummaryCopy(entry.trip.title, data, labels))
                                // Use the platform extra key for compatibility on older Android versions.
                                clip.description.extras = PersistableBundle().apply {
                                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                }
                                clipboard.setPrimaryClip(clip)
                                if (android.os.Build.VERSION.SDK_INT < 33) {
                                    Toast.makeText(context, R.string.carluz_travel_summary_copied, Toast.LENGTH_SHORT).show()
                                }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                Toast.makeText(context, R.string.carluz_travel_summary_copy_failed, Toast.LENGTH_SHORT).show()
                            } finally {
                                copying = false
                            }
                        }
                    }
                },
            ) { Text(stringResource(R.string.carluz_travel_summary_copy)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) }
        },
    )
}

@Composable
private fun SummaryStatus(status: TravelSummaryStatus) {
    @StringRes val message = when (status) {
        TravelSummaryStatus.Ready -> return
        TravelSummaryStatus.Missing -> R.string.carluz_travel_summary_unavailable
        TravelSummaryStatus.Conflict -> R.string.carluz_travel_summary_conflict
        TravelSummaryStatus.Incomplete -> R.string.carluz_travel_summary_incomplete
    }
    Text(stringResource(message), style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
