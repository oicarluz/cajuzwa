package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun TravelDetailScreen(
    trip: DriveTripItem, agendaJournal: EncryptedDriveJournal, stopRecords: List<DriveRecord>,
    journal: EncryptedDriveJournal, sync: DriveSync,
    access: VerifiedGoogleAccess?, guard: suspend () -> Unit,
    onClose: () -> Unit, onEdit: () -> Unit, onStops: () -> Unit, onTiming: () -> Unit,
    onAgenda: () -> Unit, onMedia: () -> Unit, onSummary: () -> Unit,
) {
    val data = trip.editableVersion?.trip ?: return
    val route = remember(data, stopRecords) { travelRouteLegs(data, projectDriveStops(stopRecords, trip.key)).orEmpty() }
    val clock = rememberCoroutineScope()
    val latestGuard by rememberUpdatedState(guard)
    var heads by remember(trip.key) { mutableStateOf<List<DriveOp>?>(null) }
    var stays by remember(trip.key) { mutableStateOf<List<DriveAgendaItem>>(emptyList()) }
    var busy by remember(trip.key) { mutableStateOf(false) }
    var warning by remember(trip.key) { mutableIntStateOf(0) }
    var revision by remember(trip.key) { mutableIntStateOf(0) }
    fun remote() = access?.let { GoogleDriveTransport(it.token, travelDetails = true) }
    LaunchedEffect(trip.key, journal, access, revision) {
        warning = 0
        try {
            stays = withContext(Dispatchers.IO) {
                latestGuard()
                projectDriveAgenda(agendaJournal.records(), trip.key).versions.singleOrNull()?.items
                    .orEmpty().filter { it.type == "stay" }
            }
            heads = withContext(Dispatchers.IO) { latestGuard(); tripDetailsHeads(journal.records(), trip.key) }
            remote()?.let { transport ->
                heads = withContext(Dispatchers.IO) {
                    sync.sync(transport, latestGuard); latestGuard()
                    tripDetailsHeads(journal.records(), trip.key)
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { warning = R.string.carluz_travel_retry }
    }
    val selected = heads?.singleOrNull()
    val init = selected?.data
    var start by remember(trip.key, selected?.opId) { mutableStateOf(init?.get("startDate") as? String ?: "") }
    var end by remember(trip.key, selected?.opId) { mutableStateOf(init?.get("endDate") as? String ?: "") }
    val transport = remember(trip.key, selected?.opId) { mutableStateMapOf<DriveLegKey, Pair<String, String>>() }
    LaunchedEffect(trip.key, selected?.opId) {
        transport.clear()
        (init?.get("transports") as? List<*>)?.filterIsInstance<Map<*, *>>()?.forEach {
            val from = it["from"] as? String ?: return@forEach
            val to = it["to"] as? String ?: return@forEach
            transport[DriveLegKey(from, to)] = (it["company"] as? String).orEmpty() to (it["details"] as? String).orEmpty()
        }
    }
    val prices = remember(trip.key, selected?.opId) { mutableStateMapOf<String, String>() }
    LaunchedEffect(trip.key, selected?.opId) {
        prices.clear()
        (init?.get("hotels") as? List<*>)?.filterIsInstance<Map<*, *>>()?.forEach { item ->
            val id = item["itemId"] as? String ?: return@forEach
            val cents = (item["amountMinor"] as? Number)?.toLong() ?: return@forEach
            prices[id] = java.math.BigDecimal.valueOf(cents, 2).toPlainString().replace('.', ',')
        }
    }
    val canEdit = heads != null && heads.orEmpty().size <= 1 && !busy
    Dialog(onDismissRequest = { if (!busy) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(data.title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = onClose, enabled = !busy) { Text(stringResource(android.R.string.cancel)) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).testTag("travel-detail"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.carluz_travel_route, data.origin, data.destination))
                    TextButton(onClick = onEdit) { Text(stringResource(R.string.carluz_travel_edit)) }
                    if (heads.orEmpty().size > 1) Text(stringResource(R.string.carluz_travel_conflict))
                    if (warning != 0) Text(stringResource(warning), color = MaterialTheme.colorScheme.error)
                    OutlinedTextField(start, { start = it.take(10) }, label = { Text(stringResource(R.string.carluz_travel_period_start)) }, enabled = canEdit)
                    OutlinedTextField(end, { end = it.take(10) }, label = { Text(stringResource(R.string.carluz_travel_period_end)) }, enabled = canEdit)
                    TextButton(onClick = onStops) { Text(stringResource(R.string.carluz_travel_stops)) }
                    TextButton(onClick = onTiming) { Text(stringResource(R.string.carluz_travel_timing)) }
                    route.forEach { leg ->
                        val pair = transport[leg.key] ?: ("" to "")
                        Text(stringResource(R.string.carluz_travel_route, leg.from, leg.to), style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(pair.first, { transport[leg.key] = it.take(160) to pair.second },
                            label = { Text(stringResource(R.string.carluz_travel_company)) }, enabled = canEdit)
                        OutlinedTextField(pair.second, { transport[leg.key] = pair.first to it.take(600) },
                            label = { Text(stringResource(R.string.carluz_travel_leg_info)) }, enabled = canEdit)
                    }
                    stays.forEach { item ->
                        Text(item.title, style = MaterialTheme.typography.titleSmall)
                        val stop = route.firstOrNull { it.key.to == item.stopId }?.to ?: data.origin
                        Text(listOf(stop, item.startLocal, item.endLocal).filter(String::isNotBlank).joinToString(" · "))
                        OutlinedTextField(prices[item.id].orEmpty(), { prices[item.id] = it.take(18) },
                            label = { Text(stringResource(R.string.carluz_travel_hotel_price)) }, enabled = canEdit)
                    }
                    TextButton(onClick = onAgenda) { Text(stringResource(R.string.carluz_trip_agenda_title)) }
                    TextButton(onClick = onMedia) { Text(stringResource(R.string.carluz_travel_media)) }
                    TextButton(onClick = onSummary) { Text(stringResource(R.string.carluz_travel_summary)) }
                    TextButton(enabled = canEdit, onClick = {
                        val snapshot = heads.orEmpty().map(DriveOp::opId).sorted()
                        val hotels = prices.entries.filterNot { it.value.isBlank() }.map { (id, text) ->
                            val cents = runCatching {
                                require(text.trim().matches(Regex("[0-9]{1,10}([,.][0-9]{1,2})?")))
                                text.trim().replace(',', '.').toBigDecimal().movePointRight(2).longValueExact()
                            }.getOrNull()
                            if (cents == null || cents !in 0..TRIP_HOTEL_PRICE_CAP) {
                                warning = R.string.carluz_travel_details_invalid
                                return@TextButton
                            }
                            mapOf("itemId" to id, "amountMinor" to cents, "currency" to "BRL")
                        }
                        val fields = mapOf(
                            "startDate" to start.trim(), "endDate" to end.trim(),
                            "transports" to transport.entries.mapNotNull { (key, pair) ->
                                if (pair.first.isBlank() && pair.second.isBlank()) null
                                else mapOf("from" to key.from, "to" to key.to,
                                    "company" to trimDriveTripField(pair.first), "details" to trimDriveTripField(pair.second))
                            }, "hotels" to hotels,
                        )
                        val operation = runCatching { tripDetailsOperation(trip.key, snapshot, fields) }.getOrNull()
                        if (operation == null) { warning = R.string.carluz_travel_details_invalid; return@TextButton }
                        busy = true
                        clock.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    latestGuard()
                                    val transport = remote()
                                    if (transport != null) sync.sync(transport, latestGuard)
                                    check(tripDetailsHeads(journal.records(), trip.key).map(DriveOp::opId).sorted() == snapshot)
                                    sync.enqueue(operation)
                                    if (transport != null) sync.sync(transport, latestGuard)
                                }
                                revision++
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { warning = R.string.carluz_travel_save_error; revision++ }
                            finally { busy = false }
                        }
                    }) { Text(stringResource(R.string.carluz_travel_save)) }
                }

            }
        }
    }
}
