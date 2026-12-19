package com.wa.beastclient.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.ui.components.CajuzFab
import com.wa.beastclient.ui.components.cajuzFabInset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CajuzTravelScreen(account: String, generation: Long, bottom: Dp, onGoogle: () -> Unit) {
    Column(Modifier.fillMaxSize().testTag("cajuz-travel")) {
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(true, {}, { Text(stringResource(R.string.carluz_travel_private)) })
            FilterChip(false, {}, { Text(stringResource(R.string.carluz_travel_couple)) }, enabled = false)
        }
        Box(Modifier.weight(1f)) {
            GoogleDriveEntry(account, generation, false, bottom, onGoogle, travel = true) {
                if (account.isBlank()) TextButton(onClick = onGoogle, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(stringResource(R.string.carluz_travel_connect))
                }
            }
        }
    }
}

private data class TravelEditor(val entry: DriveTripItem? = null)

@Composable
internal fun TravelDrivePane(
    account: String, owner: GoogleOwner, bottom: Dp, access: VerifiedGoogleAccess?,
    online: Boolean, onGoogle: () -> Unit, renew: () -> Unit, isCurrent: suspend (GoogleOwner) -> Boolean,
) {
    val context = LocalContext.current.applicationContext
    val journal = remember(account, owner.subject) { EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.TRAVEL) }
    val sync = remember(journal) { DriveSync(journal) }
    val stopJournal = remember(account, owner.subject) {
        EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.TRAVEL_STOPS)
    }
    val stopSync = remember(stopJournal) { DriveSync(stopJournal) }
    val detailJournal = remember(account, owner.subject) {
        EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.TRAVEL_DETAILS)
    }
    val detailSync = remember(detailJournal) { DriveSync(detailJournal) }
    var detailFor by rememberSaveable(account, owner.subject) { mutableStateOf<String?>(null) }
    var setupFor by rememberSaveable(account, owner.subject) { mutableStateOf<String?>(null) }
    var summaryFor by remember(stopJournal) { mutableStateOf<String?>(null) }
    var agendaFor by remember(stopJournal) { mutableStateOf<String?>(null) }
    var mediaFor by rememberSaveable(account, owner.subject) { mutableStateOf<String?>(null) }
    var stopsFor by remember(stopJournal) { mutableStateOf<String?>(null) }
    var stopRecords by remember(stopJournal) { mutableStateOf<List<DriveRecord>?>(null) }
    var stopRevision by remember(stopJournal) { mutableIntStateOf(0) }
    var stopSyncError by remember(stopJournal) { mutableStateOf(false) }
    var stopLoading by remember(stopJournal) { mutableStateOf(false) }

    val timingJournal = remember(account, owner.subject) {
        EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.TRAVEL_TIMING)
    }
    val timingSync = remember(timingJournal) { DriveSync(timingJournal) }
    var timingFor by remember(timingJournal) { mutableStateOf<String?>(null) }
    var timingRecords by remember(timingJournal) { mutableStateOf<List<DriveRecord>?>(null) }
    var timingRevision by remember(timingJournal) { mutableIntStateOf(0) }
    var timingLoading by remember(timingJournal) { mutableStateOf(false) }
    var timingSyncError by remember(timingJournal) { mutableStateOf(false) }
    var cachedStops by remember(stopJournal) { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val guard by rememberUpdatedState(isCurrent)
    val renewAccess by rememberUpdatedState(renew)
    var trips by remember(journal) { mutableStateOf<List<DriveTripItem>?>(null) }
    var editor by remember(journal) { mutableStateOf<TravelEditor?>(null) }
    var staleEdit by remember(journal) { mutableStateOf(false) }
    var saving by remember(journal) { mutableStateOf(false) }
    var saveFailed by remember(journal) { mutableStateOf(false) }
    var syncing by remember(journal) { mutableStateOf(false) }
    var loadFailed by remember(journal) { mutableStateOf(false) }
    var revision by remember(journal) { mutableIntStateOf(0) }

    suspend fun checkAccount() { check(guard(owner)) }
    suspend fun read() = withContext(Dispatchers.IO) {
        checkAccount()
        projectDriveTrips(journal.records()).also { checkAccount() }
    }

    LaunchedEffect(journal, access, online, revision) {
        try { trips = read(); loadFailed = false }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { trips = null; loadFailed = true }
        if (online && access != null && trips != null) {
            while (true) {
                syncing = true
                try {
                    check(access.owner.subject == owner.subject)
                    withContext(Dispatchers.IO) {
                        sync.sync(GoogleDriveTransport(access.token, travel = true), ::checkAccount)
                    }
                    trips = read()
                    loadFailed = false
                } catch (e: CancellationException) { throw e }
                catch (e: DriveHttpException) {
                    loadFailed = true
                    if (e.status == 401) { renewAccess(); return@LaunchedEffect }
                } catch (_: Exception) { loadFailed = true }
                finally { syncing = false }
                delay(30_000)
            }
        }
    }

    fun stopRemote() = access?.takeIf { online }?.let { verified ->
        check(verified.owner.subject == owner.subject)
        GoogleDriveTransport(verified.token, travelStops = true)
    }

    LaunchedEffect(stopJournal, access, online, stopRevision) {
        val remote = stopRemote()
        while (true) {
            stopLoading = true
            try {
                cachedStops = withContext(Dispatchers.IO) { checkAccount(); stopJournal.hasSyncedSnapshot() }
                stopRecords = withContext(Dispatchers.IO) {
                    checkAccount()
                    stopJournal.records().also { checkAccount() }
                }
                if (remote != null) {
                    withContext(Dispatchers.IO) {
                        stopSync.sync(remote, ::checkAccount)
                        checkAccount()
                        stopJournal.markSyncedSnapshot()
                    }
                    cachedStops = true
                    stopRecords = withContext(Dispatchers.IO) {
                        checkAccount()
                        stopJournal.records().also { checkAccount() }
                    }
                }
                stopSyncError = false
            } catch (e: CancellationException) { throw e }
            catch (e: DriveHttpException) {
                stopSyncError = true
                if (e.status == 401) { renewAccess(); return@LaunchedEffect }
            } catch (_: Exception) { stopSyncError = true }
            finally { stopLoading = false }
            if (remote == null) break
            delay(30_000)
        }
    }

    fun timingRemote() = access?.takeIf { online }?.let { verified ->
        check(verified.owner.subject == owner.subject)
        GoogleDriveTransport(verified.token, travelTiming = true)
    }

    LaunchedEffect(timingJournal, access, online, timingRevision) {
        val remote = timingRemote()
        while (true) {
            timingLoading = true
            try {
                if (remote != null) withContext(Dispatchers.IO) {
                    timingSync.sync(remote, ::checkAccount)
                    checkAccount()
                    timingJournal.markSyncedSnapshot()
                }
                timingSyncError = false
            } catch (e: CancellationException) { throw e }
            catch (e: DriveHttpException) {
                timingSyncError = true
                if (e.status == 401) { renewAccess(); return@LaunchedEffect }
            } catch (_: Exception) { timingSyncError = true }
            finally {
                timingLoading = false
            }
            timingRecords = withContext(Dispatchers.IO) {
                try {
                    checkAccount()
                    if (timingJournal.hasSyncedSnapshot()) timingJournal.records().also { checkAccount() } else null
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            }
            if (remote == null) break
            delay(30_000)
        }
    }

    val coverJournal = remember(account, owner.subject) {
        EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.TRAVEL_COVER)
    }
    val coverSync = remember(coverJournal) { DriveSync(coverJournal) }
    val coverMedia = remember(account, owner.subject) {
        TravelMediaRepository(TravelMediaLocal(context, account, owner.subject), ::checkAccount)
    }
    var coverRecords by remember(coverJournal) { mutableStateOf<List<DriveRecord>?>(null) }
    var coverRevision by remember(coverJournal) { mutableIntStateOf(0) }
    val mediaRemote = access?.takeIf { online && it.owner.subject == owner.subject }?.let(::TravelMediaRemote)
    val coverRemote = access?.takeIf { online && it.owner.subject == owner.subject }
        ?.let { GoogleDriveTransport(it.token, travelCover = true) }
    LaunchedEffect(coverJournal, access, online, coverRevision) {
        while (true) {
            try {
                withContext(Dispatchers.IO) { checkAccount(); coverJournal.records().also { checkAccount() } }
                    .let { coverRecords = it }
                if (coverRemote == null) break
                withContext(Dispatchers.IO) {
                    coverSync.sync(coverRemote, ::checkAccount)
                    checkAccount()
                    coverJournal.records()
                }.let { coverRecords = it }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (coverRemote == null) break }
            delay(30_000)
        }
    }

    val mediaTripIds = trips.orEmpty().filter { it.editableVersion != null }.map { it.key }.distinct()
    LaunchedEffect(account, owner.subject, access, online, mediaTripIds) {
        val verified = access?.takeIf { online && it.owner.subject == owner.subject } ?: return@LaunchedEffect
        if (mediaTripIds.isEmpty()) return@LaunchedEffect
        val repository = TravelMediaRepository(TravelMediaLocal(context, account, owner.subject), ::checkAccount)
        val transport = TravelMediaRemote(verified)
        while (true) {
            withContext(Dispatchers.IO) {
                for (tripId in mediaTripIds) {
                    try { repository.sync(tripId, transport, pendingOnly = true) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { /* keep the media queued; its panel shows sync status */ }
                }
            }
            delay(25_000)
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom + 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (syncing) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (loadFailed) item {
                TextButton(onClick = { revision++ }) { Text(stringResource(R.string.carluz_travel_retry)) }
            } else if (online && access == null) item {
                TextButton(onClick = onGoogle) { Text(stringResource(R.string.carluz_travel_connect)) }
            }
            if (trips?.isEmpty() == true && !syncing && !loadFailed) item {
                Text(stringResource(R.string.carluz_travel_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(trips.orEmpty(), key = { it.key }) { entry ->
                Card(
                    onClick = { detailFor = entry.key },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = entry.editableVersion != null,
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        val cover = remember(coverRecords, entry.key) {
                            coverRecords?.let { runCatching { projectTripCover(it, entry.key) }.getOrNull() }
                        }
                        val attachment = cover?.attachmentId
                        if (attachment != null && !entry.conflict) {
                            TravelCoverPreview(coverMedia, entry.key, attachment, coverRevision)
                        }
                        if (entry.conflict) Text(stringResource(R.string.carluz_travel_conflict),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        entry.versions.forEach { version ->
                            val trip = version.trip
                            if (trip == null) {
                                Text(stringResource(R.string.carluz_travel_deleted_version),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Text(trip.title, style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.carluz_travel_route, trip.origin, trip.destination),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (version.pending) Text(stringResource(R.string.carluz_travel_pending),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (entry.conflict && trip != null) key(version.key) {
                                TravelConflictChoice(entry.versions.map { it.key }, version.key) { heads, chosen ->
                                    withContext(Dispatchers.IO) {
                                        val remote = access?.takeIf { online && it.owner.subject == owner.subject }
                                            ?.let { GoogleDriveTransport(it.token, travel = true) }
                                        sync.resolveTravelConflict(remote, "trip", entry.key, heads, chosen, ::checkAccount)
                                    }
                                    trips = read()
                                    revision++
                                }
                            }
                        }
                        if (entry.editableVersion != null) {
                            TextButton(onClick = { summaryFor = entry.key },
                                modifier = Modifier.testTag("travel-summary-open")) {
                                Text(stringResource(R.string.carluz_travel_summary))
                            }
                        }
                        if (entry.editableVersion != null) Row {
                            TextButton(onClick = { stopsFor = entry.key }) { Text(stringResource(R.string.carluz_travel_stops)) }
                            TextButton(onClick = { timingFor = entry.key }) { Text(stringResource(R.string.carluz_travel_timing)) }
                        }
                        if (entry.editableVersion != null) Row {
                            TextButton(onClick = { agendaFor = entry.key }) {
                                Text(stringResource(R.string.carluz_trip_agenda_title))
                            }
                            TextButton(onClick = { mediaFor = entry.key }) {
                                Text(stringResource(R.string.carluz_travel_media))
                            }
                        }
                    }
                }
            }
        }
        if (trips != null) Box(Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottom)) {
            CajuzFab(onClick = { saveFailed = false; staleEdit = false; editor = TravelEditor() }) {
                Icon(Icons.Rounded.Add, stringResource(R.string.carluz_travel_add))
            }
        }
    }
    val setupTrip = trips?.singleOrNull { it.key == setupFor }
    if (setupTrip?.editableVersion != null && listOf(stopsFor, mediaFor, timingFor).all { it == null }) {
        AlertDialog(
            onDismissRequest = { detailFor = setupTrip.key; setupFor = null },
            title = { Text(stringResource(R.string.carluz_travel_setup)) },
            text = { Column {
                TextButton(onClick = { mediaFor = setupTrip.key }) { Text(stringResource(R.string.carluz_travel_media)) }
                TextButton(onClick = { stopsFor = setupTrip.key }) { Text(stringResource(R.string.carluz_travel_stops)) }
                TextButton(onClick = { timingFor = setupTrip.key }) { Text(stringResource(R.string.carluz_travel_timing)) }
            } },
            confirmButton = { TextButton(onClick = { detailFor = setupTrip.key; setupFor = null }) {
                Text(stringResource(R.string.carluz_travel_open_itinerary))
            } },
        )
    }
    val detailTrip = trips?.singleOrNull { it.key == detailFor }
    if (detailTrip != null && detailTrip.editableVersion != null) {
        TravelDetailScreen(
            trip = detailTrip,
            agendaJournal = remember(account, owner.subject) { EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.TRAVEL_AGENDA) },
            stopRecords = stopRecords.orEmpty(),
            journal = detailJournal,
            sync = detailSync,
            access = access?.takeIf { online },
            guard = ::checkAccount,
            onClose = { detailFor = null },
            onEdit = { saveFailed = false; staleEdit = false; editor = TravelEditor(detailTrip) },
            onStops = { stopsFor = detailTrip.key }, onTiming = { timingFor = detailTrip.key },
            onAgenda = { agendaFor = detailTrip.key }, onMedia = { mediaFor = detailTrip.key },
            onSummary = { summaryFor = detailTrip.key },
        )
    }
    val summaryTrip = summaryFor?.let { id -> trips?.find { it.key == id } }
    if (summaryTrip?.editableVersion != null) {
        TravelSummaryDialog(account, owner.subject, summaryTrip, online, stopJournal, timingJournal,
            ::checkAccount, onDismiss = { summaryFor = null })
    }
    val selectedTrip = stopsFor?.let { id -> trips?.find { it.key == id } }
    if (selectedTrip?.editableVersion != null) {
        val order = remember(stopRecords, selectedTrip.key) {
            stopRecords?.let { runCatching { projectDriveStops(it, selectedTrip.key) }.getOrNull() }
        }
        key(selectedTrip.key) {
            CajuzTravelStopsEditor(
                trip = selectedTrip.trip, order = order, loading = stopLoading,
                syncError = stopSyncError, onRefresh = { stopRevision++ }, onDismiss = { stopsFor = null },
                onResolve = { heads, chosen ->
                    withContext(Dispatchers.IO) {
                        stopSync.resolveTravelConflict(stopRemote(), "tripStops", selectedTrip.key, heads, chosen, ::checkAccount)
                    }
                    stopRevision++
                },
                onSave = { expectedParent, stops ->
                    withContext(Dispatchers.IO) {
                        checkAccount()
                        stopSync.editStops(stopRemote(), selectedTrip.key, expectedParent, stops, ::checkAccount)
                    }
                    stopRevision++
                },
            )
        }
    }
    val scheduledTrip = timingFor?.let { id -> trips?.find { it.key == id } }
    if (scheduledTrip?.editableVersion != null) {
        val id = scheduledTrip.key
        val route = remember(cachedStops, stopRecords, scheduledTrip) {
            if (!cachedStops) null else stopRecords?.let {
                runCatching { travelRouteLegs(scheduledTrip.trip, projectDriveStops(it, id)) }.getOrNull()
            }
        }
        val timing = remember(timingRecords, id) {
            timingRecords?.let { runCatching { projectDriveTiming(it, id) }.getOrNull() }
        }
        key(id) {
            CajuzTravelTimingEditor(
                trip = scheduledTrip.trip, route = route, order = timing,
                loading = timingLoading || stopLoading, syncError = timingSyncError || stopSyncError,
                onRefresh = { timingRevision++; stopRevision++ }, onDismiss = { timingFor = null },
                onResolve = { heads, chosen ->
                    withContext(Dispatchers.IO) {
                        timingSync.resolveTravelConflict(timingRemote(), "tripTiming", id, heads, chosen, ::checkAccount)
                    }
                    timingRevision++
                },
                onSave = { expectedParent, edge, data ->
                    withContext(Dispatchers.IO) {
                        checkAccount()
                        val stopsRemote = stopRemote()
                        if (stopsRemote != null) stopSync.sync(stopsRemote, ::checkAccount)
                        timingSync.editTiming(timingRemote(), id, expectedParent, edge.key, data, ::checkAccount) {
                            val freshTrip = projectDriveTrips(journal.records()).find { it.key == id }?.editableVersion?.trip
                                ?: throw DriveTripStaleException()
                            val currentRoute = travelRouteLegs(freshTrip, projectDriveStops(stopJournal.records(), id))
                            if (!stopJournal.hasSyncedSnapshot() || edge !in currentRoute.orEmpty()) throw DriveTripStaleException()
                        }
                    }
                    timingRecords = withContext(Dispatchers.IO) {
                        checkAccount()
                        timingJournal.records().also { checkAccount() }
                    }
                    timingRevision++
                },
            )
        }
    }

    val agendaTrip = agendaFor?.let { id -> trips?.find { it.key == id } }
    val agendaStops = remember(stopRecords, agendaTrip?.key) {
        agendaTrip?.let { trip ->
            stopRecords?.let { rows -> runCatching { projectDriveStops(rows, trip.key) }.getOrNull() }
        }
    }
    TravelAgendaPane(account, owner, access, online, agendaTrip, agendaStops, { agendaFor = null }, renew, isCurrent)
    val mediaTrip = mediaFor?.let { id -> trips?.singleOrNull { it.key == id } }
    if (mediaTrip?.editableVersion != null) key(mediaTrip.key) {
        var activityTargets by remember(account, owner.subject) { mutableStateOf<List<TravelMediaTarget>>(emptyList()) }
        LaunchedEffect(account, owner.subject, mediaTrip.key) {
            try {
                activityTargets = withContext(Dispatchers.IO) {
                    checkAccount()
                    val records = EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.TRAVEL_AGENDA).records()
                    val order = projectDriveAgenda(records, mediaTrip.key)
                    checkAccount()
                    order.versions.singleOrNull()?.takeIf { !order.incomplete }?.items.orEmpty()
                        .map { TravelMediaTarget("activity", it.id, it.title) }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { activityTargets = emptyList() }
        }
        val stops = remember(stopRecords, mediaTrip.key) {
            stopRecords?.let { runCatching { projectDriveStops(it, mediaTrip.key) }.getOrNull() }
        }
        val targets = listOf(TravelMediaTarget("stop", "origin", mediaTrip.trip.origin)) +
            stops?.versions?.singleOrNull()?.takeIf { stops?.incomplete == false }?.stops.orEmpty()
                .map { TravelMediaTarget("stop", it.id, it.place) } +
            listOf(TravelMediaTarget("stop", "destination", mediaTrip.trip.destination)) + activityTargets
        val currentCover = remember(coverRecords, mediaTrip.key) {
            coverRecords?.let { runCatching { projectTripCover(it, mediaTrip.key) }.getOrNull() }
        }
        CajuzTravelMediaDialog(mediaTrip.key, mediaTrip.trip.title, targets, account, owner, access, online,
            ::checkAccount, close = { mediaFor = null }, coverId = currentCover?.attachmentId,
            coverConflict = (currentCover?.versions?.size ?: 0) > 1,
            canEditCover = currentCover != null && !currentCover.incomplete,
            setCover = { newId ->
                val expected = currentCover ?: throw DriveTripStaleException()
                coverRecords = withContext(Dispatchers.IO) {
                    checkAccount()
                    if (newId != null) {
                        val record = coverMedia.list(mediaTrip.key).singleOrNull {
                            it.info.attachmentId == newId && it.info.mime.startsWith("image/")
                        } ?: throw DriveIntegrityException()
                        // Only save an association to an actual photo verified by the existing media repository.
                        coverMedia.content(record, mediaRemote, pin = true)
                    }
                    coverSync.editTripCover(coverRemote, mediaTrip.key, expected.heads, newId, ::checkAccount)
                    checkAccount()
                    coverJournal.records()
                }
                coverRevision++
            })
    }
    editor?.let { form ->
        val opened = form.entry
        val previous = opened?.editableVersion
        val refreshed = trips?.singleOrNull { it.key == opened?.key }?.editableVersion
        val stale = staleEdit || (opened != null && refreshed?.key != previous?.key)
        val localSave = !online || access == null
        var title by remember(form) { mutableStateOf(previous?.trip?.title.orEmpty()) }
        var origin by remember(form) { mutableStateOf(previous?.trip?.origin.orEmpty()) }
        var destination by remember(form) { mutableStateOf(previous?.trip?.destination.orEmpty()) }
        var startDate by remember(form) { mutableStateOf("") }
        var endDate by remember(form) { mutableStateOf("") }
        val newId = remember(form) { java.util.UUID.randomUUID().toString() }
        val draft = DriveTrip.draft(title, origin, destination)
        val dates = if (opened != null || startDate.isBlank() || endDate.isBlank()) null else runCatching {
            tripDetailsOperation(newId, emptyList(), mapOf("startDate" to startDate.trim(), "endDate" to endDate.trim(),
                "transports" to emptyList<Any>(), "hotels" to emptyList<Any>()))
        }.getOrNull()
        AlertDialog(
            onDismissRequest = { if (!saving) editor = null },
            title = { Text(stringResource(if (opened == null) R.string.carluz_travel_add else R.string.carluz_travel_edit)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { if (it.length <= DRIVE_TRIP_FIELD_LIMIT) title = it },
                        Modifier.fillMaxWidth(), singleLine = true, enabled = !saving,
                        label = { Text(stringResource(R.string.carluz_travel_name)) })
                    OutlinedTextField(origin, { if (it.length <= DRIVE_TRIP_FIELD_LIMIT) origin = it },
                        Modifier.fillMaxWidth(), singleLine = true, enabled = !saving,
                        label = { Text(stringResource(R.string.carluz_travel_origin)) })
                    OutlinedTextField(destination, { if (it.length <= DRIVE_TRIP_FIELD_LIMIT) destination = it },
                        Modifier.fillMaxWidth(), singleLine = true, enabled = !saving,
                        label = { Text(stringResource(R.string.carluz_travel_destination)) })
                    if (opened == null) {
                        OutlinedTextField(startDate, { startDate = it.take(10) }, Modifier.fillMaxWidth(),
                            singleLine = true, enabled = !saving, label = { Text(stringResource(R.string.carluz_travel_period_start)) })
                        OutlinedTextField(endDate, { endDate = it.take(10) }, Modifier.fillMaxWidth(),
                            singleLine = true, enabled = !saving, label = { Text(stringResource(R.string.carluz_travel_period_end)) })
                    }
                    val error = when {
                        stale -> R.string.carluz_travel_edit_stale
                        saveFailed -> R.string.carluz_travel_save_error
                        else -> null
                    }
                    if (error != null) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                    else if (localSave) Text(stringResource(R.string.carluz_travel_edit_offline),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(enabled = draft != null && (opened != null || dates != null) && !saving && !stale, onClick = {
                    val trip = draft ?: return@TextButton
                    if (saving || stale) return@TextButton
                    saving = true
                    scope.launch {
                        try {
                            val created = if (opened == null) trip.operation(newId) else null
                            withContext(Dispatchers.IO) {
                                checkAccount()
                                if (created != null) {
                                    if (journal.records().none { it.op.entityId == newId }) sync.enqueue(created)
                                    if (detailJournal.records().none { it.op.entityId == newId }) detailSync.enqueue(checkNotNull(dates))
                                } else {
                                    checkNotNull(opened)
                                    val remote = access?.takeIf { online }?.let { verified ->
                                        check(verified.owner.subject == owner.subject)
                                        GoogleDriveTransport(verified.token, travel = true)
                                    }
                                    sync.editTrip(remote,
                                        opened.key, checkNotNull(previous).key, trip, ::checkAccount)
                                }
                            }
                            if (created != null) {
                                detailFor = null
                                setupFor = created.entityId
                            }
                            editor = null
                            revision++
                        } catch (e: CancellationException) { throw e }
                        catch (_: DriveTripStaleException) { staleEdit = true; revision++ }
                        catch (e: DriveHttpException) {
                            saveFailed = true
                            if (e.status == 401) renewAccess()
                        }
                        catch (_: Exception) { saveFailed = true }
                        finally { saving = false }
                    }
                }) { Text(stringResource(R.string.carluz_travel_save)) }
            },
            dismissButton = { TextButton(onClick = { editor = null }, enabled = !saving) {
                Text(stringResource(android.R.string.cancel))
            } },
        )
    }
}


@Composable
private fun TravelCoverPreview(repo: TravelMediaRepository, tripId: String, attachmentId: String, revision: Int) {
    // Use cached image bytes only. The list does not fetch full photos from Drive.
    var picture by remember(repo, tripId, attachmentId) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(repo, tripId, attachmentId, revision) {
        picture = try {
            withContext(Dispatchers.IO) {
                val record = repo.list(tripId).singleOrNull {
                    it.info.attachmentId == attachmentId && it.offline && it.info.mime.startsWith("image/")
                }
                record?.let { decodeTravelMediaImage(repo.content(it, null, pin = false)) }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
    }
    picture?.let {
        Image(it, stringResource(R.string.carluz_travel_cover_label),
            Modifier.fillMaxWidth().height(128.dp), contentScale = ContentScale.Crop)
    }
}
