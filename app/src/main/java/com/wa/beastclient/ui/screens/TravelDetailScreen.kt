package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import com.wa.beastclient.ui.components.CajuzFab
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.Alignment
import kotlinx.coroutines.delay
import java.time.Instant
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

private data class TravelRemoval(
    val row: TravelTimelineRow, val agendaParent: String?, val timingParent: String?,
    val detailHeads: List<String>, val transport: Pair<String, String>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TravelDetailScreen(
    trip: DriveTripItem, agendaJournal: EncryptedDriveJournal, agendaSync: DriveSync,
    onSaveAgendaSchedule: suspend (String?, List<DriveAgendaItem>) -> Unit, stopRecords: List<DriveRecord>,
    timingRecords: List<DriveRecord>?, coverId: String?, mediaRepo: TravelMediaRepository, mediaRevision: Int,
    active: Boolean, journal: EncryptedDriveJournal, sync: DriveSync,
    access: VerifiedGoogleAccess?, guard: suspend () -> Unit,
    onClose: () -> Unit, onEdit: () -> Unit, onStops: () -> Unit, onTiming: () -> Unit,
    onAgenda: () -> Unit, onMedia: () -> Unit, onSummary: () -> Unit,
    onCover: (() -> Unit)? = null, onFlight: () -> Unit = onTiming,
    onReturn: () -> Unit = onTiming, onDelete: (() -> Unit)? = null,
    onRemoveFlight: suspend (DriveRouteLeg, String?, Pair<String, String>) -> Unit,
) {
    val data = trip.editableVersion?.trip ?: return
    val route = remember(data, stopRecords) { runCatching { travelRouteLegs(data, projectDriveStops(stopRecords, trip.key)).orEmpty() }.getOrDefault(emptyList()) }
    val returnOrder = remember(stopRecords, trip.key) { runCatching { projectDriveStops(stopRecords, returnStopsId(trip.key)) }.getOrNull() }
    val returnRoute = remember(data, returnOrder) { returnOrder?.let { travelReturnLegs(data, it) }.orEmpty() }
    val timingOrder = remember(timingRecords, trip.key) {
        timingRecords?.let { runCatching { projectDriveTiming(it, trip.key) }.getOrNull() }
    }
    val timings = timingOrder?.takeIf { it.editable }?.versions?.singleOrNull()?.legs.orEmpty()
    var agendaOrder by remember(trip.key) { mutableStateOf<DriveAgendaVersions?>(null) }
    var activityPhotos by remember(trip.key) { mutableStateOf<Map<String, TravelMediaRecord>>(emptyMap()) }
    var agendaWarning by remember(trip.key) { mutableStateOf(false) }
    var agendaRevision by remember(trip.key) { mutableIntStateOf(0) }
    var now by remember(trip.key) { mutableStateOf(Instant.now()) }
    var more by remember(trip.key) { mutableStateOf(false) }
    var mapMode by remember(trip.key) { mutableStateOf(false) }
    var editingDetails by remember(trip.key) { mutableStateOf(false) }
    var activityOpen by remember(trip.key) { mutableStateOf(false) }
    var activity by remember(trip.key) { mutableStateOf<DriveAgendaItem?>(null) }
    var activityError by remember(trip.key) { mutableStateOf(false) }
    var activityConflict by remember(trip.key) { mutableStateOf<TravelScheduleConflict?>(null) }
    var removal by remember(trip.key) { mutableStateOf<TravelRemoval?>(null) }
    var removalError by remember(trip.key) { mutableStateOf(false) }
    val clock = rememberCoroutineScope()
    val latestGuard by rememberUpdatedState(guard)
    var heads by remember(trip.key) { mutableStateOf<List<DriveOp>?>(null) }
    var stays by remember(trip.key) { mutableStateOf<List<DriveAgendaItem>>(emptyList()) }
    var busy by remember(trip.key) { mutableStateOf(false) }
    var warning by remember(trip.key) { mutableIntStateOf(0) }
    var revision by remember(trip.key) { mutableIntStateOf(0) }
    fun remote() = access?.let { GoogleDriveTransport(it.token, travelDetails = true) }
    LaunchedEffect(trip.key, journal, access, revision, active) {
        if (!active) return@LaunchedEffect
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
    LaunchedEffect(trip.key, access, active, agendaRevision, mediaRevision, activityOpen, removal) {
        if (!active || activityOpen || removal != null) return@LaunchedEffect
        while (true) {
            try {
                agendaOrder = withContext(Dispatchers.IO) {
                    latestGuard()
                    // Keep agenda reads and writes on the same secured Drive contract.
                    access?.let { agendaSync.sync(GoogleDriveTransport(it.token, travelAgenda = true), latestGuard) }
                    projectDriveAgenda(agendaJournal.records(), trip.key).also { latestGuard() }
                }
                agendaWarning = false
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                agendaWarning = true
                agendaOrder = withContext(Dispatchers.IO) {
                    try { latestGuard(); projectDriveAgenda(agendaJournal.records(), trip.key) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                }
            }
            activityPhotos = withContext(Dispatchers.IO) {
                try {
                    access?.let {
                        try { mediaRepo.sync(trip.key, TravelMediaRemote(it)) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { /* cached images still work offline */ }
                    }
                    selectedActivityPhotos(mediaRepo.list(trip.key))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { emptyMap() }
            }
            stays = agendaOrder?.takeIf { it.editable }?.versions?.singleOrNull()?.items.orEmpty().filter { it.type == "stay" }
            now = Instant.now()
            delay(30_000)
        }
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
    val items = agendaOrder?.takeIf { it.editable }?.versions?.singleOrNull()?.items.orEmpty()
    val scheduleRoute = route + returnRoute
    val itineraryConflict = travelScheduleConflicts(items, timings, scheduleRoute).firstOrNull()
    val hasReturn = returnOrder?.let { plannedReturn(data, it, timings.map { timing -> timing.key }.toSet() + transport.keys) } == true
    val visibleRoute = route + if (hasReturn) returnRoute else emptyList()
    val rows = travelTimelineRows(data, visibleRoute, timings, items, transport.toMap(), prices.toMap(),
        activityPhotos.mapValues { it.value.info.attachmentId }, now, activityPhotos.mapValues { it.value.info.name })
    val cover = rememberTravelPhotoDisplay(mediaRepo, trip.key, coverId, mediaRevision, access)
    val selectedPhoto = rememberTravelPhotoDisplay(mediaRepo, trip.key, activity?.id?.let { activityPhotos[it]?.info?.attachmentId },
        mediaRevision + agendaRevision, access)
    val cities = listOf("origin" to data.origin) + route.map { it.key.to to it.to }.filter { it.first != "destination" } +
        ("destination" to data.destination) + returnRoute.filter { it.key.to != directReturnKey.to }.map { it.key.to to it.to }
    val canAgenda = agendaOrder?.editable == true && active && !busy
    fun requestRemoval(row: TravelTimelineRow) {
        removalError = false
        removal = TravelRemoval(row, agendaOrder?.versions?.singleOrNull()?.opId,
            timingOrder?.versions?.singleOrNull()?.opId, heads.orEmpty().map(DriveOp::opId),
            row.leg?.let { transport[it.key] } ?: ("" to ""))
    }
    Dialog(onDismissRequest = { if (!busy) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClose, enabled = !busy) { Icon(Icons.Rounded.ArrowBack, stringResource(android.R.string.cancel)) }
                        Text(stringResource(R.string.carluz_travel_open_itinerary), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        Box {
                            IconButton(onClick = { more = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.carluz_travel_edit)) }
                            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.carluz_travel_edit)) }, onClick = { more = false; onEdit() })
                                DropdownMenuItem(text = { Text(stringResource(R.string.carluz_travel_plan_return)) }, onClick = { more = false; onReturn() })
                                if (onDelete != null) DropdownMenuItem(text = { Text(stringResource(R.string.carluz_travel_delete), color = MaterialTheme.colorScheme.error) },
                                    onClick = { more = false; onDelete() })
                                DropdownMenuItem(text = { Text(stringResource(R.string.carluz_travel_summary_route)) }, onClick = { more = false; editingDetails = true })
                                DropdownMenuItem(text = { Text(stringResource(R.string.carluz_travel_stops)) }, onClick = { more = false; onStops() })
                                DropdownMenuItem(text = { Text(stringResource(R.string.carluz_travel_timing)) }, onClick = { more = false; onTiming() })
                                DropdownMenuItem(text = { Text(stringResource(R.string.carluz_trip_agenda_title)) }, onClick = { more = false; onAgenda() })
                                DropdownMenuItem(text = { Text(stringResource(R.string.carluz_travel_media)) }, onClick = { more = false; onMedia() })
                                DropdownMenuItem(text = { Text(stringResource(R.string.carluz_travel_summary_copy)) }, onClick = { more = false; onSummary() })
                            }
                        }
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                        FilterChip(!mapMode,{mapMode=false},{Text(stringResource(R.string.carluz_map_list))},
                            leadingIcon={Icon(Icons.Rounded.List,null,Modifier.size(18.dp))})
                        FilterChip(mapMode,{mapMode=true},{Text(stringResource(R.string.carluz_map_title))},
                            leadingIcon={Icon(Icons.Rounded.Map,null,Modifier.size(18.dp))},modifier=Modifier.testTag("travel-map-tab"))
                    }
                    if(mapMode){
                        if(agendaOrder==null||agendaOrder?.editable!=true){
                            Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
                                Text(stringResource(if(agendaOrder==null)R.string.carluz_map_loading else R.string.carluz_trip_agenda_conflict))
                            }
                        }else{
                            Text(data.title,style=MaterialTheme.typography.titleLarge,maxLines=1)
                            TravelDailyMap(items,cities.toMap(),start,end,busy,canAgenda,
                                onEdit={item->if(canAgenda){activity=item;activityError=false;activityConflict=null;activityOpen=true}},
                                onPin={item,point->
                                    val snapshot=agendaOrder?.takeIf{it.editable}
                                    val address=travelMapAddressWithPoint(item.address,point)
                                    if(snapshot==null||address==null||!active||busy||snapshot.versions.singleOrNull()?.items?.contains(item)!=true)false
                                    else{
                                        busy=true
                                        try{
                                            withContext(Dispatchers.IO){
                                                latestGuard()
                                                val version=snapshot.versions.single()
                                                onSaveAgendaSchedule(version.opId,version.items.map{if(it.id==item.id)it.copy(address=address)else it})
                                                latestGuard()
                                                projectDriveAgenda(agendaJournal.records(),trip.key)
                                            }.also{agendaOrder=it}
                                            agendaRevision++
                                            agendaOrder?.versions?.singleOrNull()?.items?.any{it.id==item.id&&it.address==address}==true
                                        }catch(e:CancellationException){throw e}catch(_:Exception){agendaRevision++;false}
                                        finally{busy=false}
                                    }
                                },onList={mapMode=false},modifier=Modifier.weight(1f).padding(bottom=8.dp))
                        }
                    }else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).testTag("travel-detail"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        TravelHero(data.title, (listOf(data.origin) + route.map { it.to }.ifEmpty { listOf(data.destination) } + if (hasReturn) returnRoute.map { it.to } else emptyList()).joinToString(" → "), travelPeriodLabel(start, end), cover?.bitmap, onCover = onCover)
                        TravelPhotoAttribution(cover?.name)
                        OutlinedButton(onClick = onReturn, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Flight, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.carluz_travel_plan_return))
                        }
                        if (returnOrder != null && !returnOrder.editable) TextButton(onClick = onReturn) {
                            Text(stringResource(R.string.carluz_travel_stops_conflict), color = MaterialTheme.colorScheme.error)
                        }
                        if (heads == null || agendaOrder == null) CajuzSyncInline(CajuzSyncTone.WORKING)
                        if (heads.orEmpty().size > 1 || agendaOrder?.editable == false) TextButton(onClick = onAgenda) {
                            Text(stringResource(R.string.carluz_trip_agenda_conflict), color = MaterialTheme.colorScheme.error)
                        }
                        if (warning != 0 || agendaWarning) TextButton(onClick = { revision++; agendaRevision++ }) {
                            Text(stringResource(R.string.carluz_travel_retry), color = MaterialTheme.colorScheme.error)
                        }
                        itineraryConflict?.let { TravelScheduleWarning(it) }
                        TravelTimeline(rows, start, end, now,
                            photo = { attachment -> rememberTravelPhotoDisplay(mediaRepo, trip.key, attachment, mediaRevision + agendaRevision, access)?.bitmap },
                            onRow = { row ->
                                if (row.agenda == null) onTiming()
                                else if (canAgenda) { activity = row.agenda; activityError = false; activityConflict = null; activityOpen = true }
                                else onAgenda()
                            },
                            canRemove = { row ->
                                active && !busy && when {
                                    row.agenda?.type == "stay" -> canAgenda && canEdit
                                    row.agenda != null -> canAgenda
                                    row.leg != null -> canEdit && timingOrder?.editable == true
                                    else -> false
                                }
                            }, onRemove = ::requestRemoval)
                        Spacer(Modifier.height(96.dp))
                    }
                }
                if(!mapMode)CajuzFab(onClick = {
                    if (canAgenda) { activity = null; activityError = false; activityConflict = null; activityOpen = true } else onAgenda()
                }, modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
                    Icon(Icons.Rounded.Add, stringResource(R.string.carluz_trip_agenda_add))
                }
            }
        }
    }
    removal?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!busy) removal = null },
            title = { Text(stringResource(R.string.carluz_trip_agenda_delete_confirm)) },
            text = {
                Column {
                    Text(target.row.title)
                    if (removalError) Text(stringResource(R.string.carluz_travel_save_error), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = active && !busy && !removalError, onClick = {
                    busy = true
                    clock.launch {
                        try {
                            val item = target.row.agenda
                            val edge = target.row.leg
                            if (item != null) {
                                val expected = agendaOrder?.versions?.singleOrNull() ?: throw DriveTripStaleException()
                                if (expected.opId != target.agendaParent || !expected.items.contains(item))
                                    throw DriveTripStaleException()
                                withContext(Dispatchers.IO) {
                                    latestGuard()
                                    if (item.type == "stay") {
                                        remote()?.let { sync.sync(it, latestGuard) }
                                        val current = tripDetailsHeads(journal.records(), trip.key)
                                        if (current.size > 1 || current.map(DriveOp::opId).sorted() != target.detailHeads.sorted())
                                            throw DriveTripStaleException()
                                    }
                                    agendaSync.editAgenda(access?.let { GoogleDriveTransport(it.token, travelAgenda = true) },
                                        trip.key, target.agendaParent, expected.items.filterNot { it.id == item.id }, latestGuard)
                                    if (item.type == "stay") sync.removeTripDetailsReference(trip.key, target.detailHeads,
                                        hotelId = item.id, checkAccount = latestGuard)
                                }
                            } else if (edge != null) {
                                onRemoveFlight(edge, target.timingParent, target.transport)
                            }
                            removal = null
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { removalError = true }
                        finally { busy = false; agendaRevision++; revision++ }
                    }
                }) { Text(stringResource(R.string.carluz_trip_agenda_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { removal = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    if (editingDetails) ModalBottomSheet(onDismissRequest = { if (!busy) { editingDetails = false; revision++ } }) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.carluz_travel_summary_route), style = MaterialTheme.typography.titleLarge)
            if (warning != 0) Text(stringResource(warning), color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TravelDateButton(start, R.string.carluz_travel_period_start, canEdit, { start = it }, Modifier.weight(1f))
                TravelDateButton(end, R.string.carluz_travel_period_end, canEdit, { end = it }, Modifier.weight(1f))
            }
            visibleRoute.forEach { leg ->
                val pair = transport[leg.key] ?: ("" to "")
                var expanded by remember(leg.key) { mutableStateOf(false) }
                Surface(onClick = { expanded = !expanded }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${leg.from} → ${leg.to}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Icon(Icons.Rounded.KeyboardArrowDown, null)
                    }
                }
                if (expanded) {
                    OutlinedTextField(pair.first, { transport[leg.key] = it.take(160) to pair.second }, Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.carluz_travel_company)) }, enabled = canEdit)
                    OutlinedTextField(pair.second, { transport[leg.key] = pair.first to it.take(600) }, Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.carluz_travel_leg_info)) }, enabled = canEdit)
                }
            }
            stays.forEach { item ->
                Text(item.title, style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(prices[item.id].orEmpty(), { prices[item.id] = it.take(18) }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.carluz_travel_hotel_price)) }, enabled = canEdit)
            }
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
                                editingDetails = false
                                revision++
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { warning = R.string.carluz_travel_save_error; revision++ }
                            finally { busy = false }
                        }
                    }) { Text(stringResource(R.string.carluz_travel_save)) }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (activityOpen) TravelActivitySheet(activity, cities,
        start.ifBlank { java.time.LocalDate.now().toString() }, activity?.id?.let { prices[it] }.orEmpty(),
        busy, activityError, initialPhoto = selectedPhoto, scheduleConflict = activityConflict,
        conflictFor = { draft ->
            try {
                validateTravelAgendaChange(items, items.filterNot { it.id == draft.id } + draft, timings, scheduleRoute)
                null
            } catch (e: TravelScheduleConflictException) { e.conflict }
            catch (_: TravelScheduleFieldsException) { null }
        }, onDismiss = { activityOpen = false; activity = null; agendaRevision++ },
        onFlight = { activityOpen = false; activity = null; agendaRevision++; onFlight() },
        onSave = { item, price, photo ->
            val expected = agendaOrder
            if (expected == null || !expected.editable || !active || busy) activityError = true
            else {
                busy = true
                activityError = false
                activityConflict = null
                val oldDetails = heads.orEmpty()
                val existingHotel = (oldDetails.singleOrNull()?.data?.get("hotels") as? List<*>)?.filterIsInstance<Map<*, *>>()?.any { it["itemId"] == item.id } == true
                val hotelOp = if (item.type != "stay" || (!existingHotel && price.isBlank())) null else runCatching {
                    require(heads != null && oldDetails.size <= 1)
                    val fields = oldDetails.singleOrNull()?.data.orEmpty()
                    val other = (fields["hotels"] as? List<*>)?.filterIsInstance<Map<*, *>>()
                        .orEmpty().filter { it["itemId"] != item.id }
                    val hotels = if (price.isBlank()) other else other + mapOf("itemId" to item.id,
                        "amountMinor" to requireNotNull(travelPriceMinor(price)), "currency" to "BRL")
                    tripDetailsOperation(trip.key, oldDetails.map(DriveOp::opId), mapOf(
                        "startDate" to (fields["startDate"] ?: ""), "endDate" to (fields["endDate"] ?: ""),
                        "transports" to (fields["transports"] ?: emptyList<Any>()), "hotels" to hotels))
                }.getOrElse { activityError = true; busy = false; null }
                if (busy) clock.launch {
                    try {
                        agendaOrder = withContext(Dispatchers.IO) {
                            latestGuard()
                            val current = expected.versions.singleOrNull()
                            val updated = current?.items.orEmpty().filterNot { it.id == item.id } + item
                            onSaveAgendaSchedule(current?.opId, updated)
                            projectDriveAgenda(agendaJournal.records(), trip.key)
                        }
                        if (hotelOp != null) {
                            heads = withContext(Dispatchers.IO) {
                                latestGuard()
                                remote()?.let { sync.sync(it, latestGuard) }
                                check(tripDetailsHeads(journal.records(), trip.key).map(DriveOp::opId).toSet() == oldDetails.map(DriveOp::opId).toSet())
                                latestGuard(); sync.enqueue(hotelOp)
                                tripDetailsHeads(journal.records(), trip.key)
                            }
                        }
                        photo?.let {
                            withContext(Dispatchers.IO) { latestGuard(); cachePickedTravelPhoto(mediaRepo, trip.key, "activity", item.id, it) }
                            activityPhotos = withContext(Dispatchers.IO) { selectedActivityPhotos(mediaRepo.list(trip.key)) }
                        }
                        activityOpen = false; activity = null; agendaRevision++; revision++
                    } catch (e: CancellationException) { throw e }
                    catch (e: TravelScheduleConflictException) { activityConflict = e.conflict }
                    catch (_: Exception) { activityError = true }
                    finally { busy = false }
                }
            }
        })
}
