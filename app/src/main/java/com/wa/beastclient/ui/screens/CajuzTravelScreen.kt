package com.wa.beastclient.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            FilterChip(true, {}, { Text(stringResource(R.string.carluz_travel_private)) }, shape = RoundedCornerShape(24.dp))
            FilterChip(false, {}, { Text(stringResource(R.string.carluz_travel_couple)) }, enabled = false,
                leadingIcon = { Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp)) }, shape = RoundedCornerShape(24.dp))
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
    var summaryFor by remember(stopJournal) { mutableStateOf<String?>(null) }
    var agendaFor by remember(stopJournal) { mutableStateOf<String?>(null) }
    var mediaFor by rememberSaveable(account, owner.subject) { mutableStateOf<String?>(null) }
    var stopsFor by remember(stopJournal) { mutableStateOf<String?>(null) }
    var stopsReturn by remember(stopJournal) { mutableStateOf(false) }
    var stopRecords by remember(stopJournal) { mutableStateOf<List<DriveRecord>?>(null) }
    var stopRevision by remember(stopJournal) { mutableIntStateOf(0) }
    var stopSyncError by remember(stopJournal) { mutableStateOf(false) }
    var stopLoading by remember(stopJournal) { mutableStateOf(false) }

    val timingJournal = remember(account, owner.subject) {
        EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.TRAVEL_TIMING)
    }
    val timingSync = remember(timingJournal) { DriveSync(timingJournal) }
    val agendaJournal = remember(account, owner.subject) {
        EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.TRAVEL_AGENDA)
    }
    val agendaSync = remember(agendaJournal) { DriveSync(agendaJournal) }
    var timingFor by remember(timingJournal) { mutableStateOf<String?>(null) }
    var flightMode by remember(timingJournal) { mutableStateOf(false) }
    var returnOnly by remember(timingJournal) { mutableStateOf(false) }
    var timingRecords by remember(timingJournal) { mutableStateOf<List<DriveRecord>?>(null) }
    var timingRevision by remember(timingJournal) { mutableIntStateOf(0) }
    var timingLoading by remember(timingJournal) { mutableStateOf(false) }
    var timingSyncError by remember(timingJournal) { mutableStateOf(false) }
    var cachedStops by remember(stopJournal) { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val guard by rememberUpdatedState(isCurrent)
    val renewAccess by rememberUpdatedState(renew)
    var detailRecords by remember(detailJournal) { mutableStateOf<List<DriveRecord>>(emptyList()) }
    var trips by remember(journal) { mutableStateOf<List<DriveTripItem>?>(null) }
    var editor by remember(journal) { mutableStateOf<TravelEditor?>(null) }
    var staleEdit by remember(journal) { mutableStateOf(false) }
    var saving by remember(journal) { mutableStateOf(false) }
    var saveFailed by remember(journal) { mutableStateOf(false) }
    var deleteTrip by remember(journal) { mutableStateOf<DriveTripItem?>(null) }
    var deleteFailed by remember(journal) { mutableStateOf(false) }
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

    LaunchedEffect(detailJournal, access, online, revision) {
        while (true) {
            try {
                detailRecords = withContext(Dispatchers.IO) {
                    checkAccount()
                    if (online && access != null) {
                        check(access.owner.subject == owner.subject)
                        detailSync.sync(GoogleDriveTransport(access.token, travelDetails = true), ::checkAccount)
                    }
                    detailJournal.records().also { checkAccount() }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                detailRecords = withContext(Dispatchers.IO) {
                    try { checkAccount(); detailJournal.records() }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { emptyList() }
                }
            }
            if (!online || access == null) break
            delay(30_000)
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

    fun agendaRemote() = access?.takeIf { online }?.let { verified ->
        check(verified.owner.subject == owner.subject)
        GoogleDriveTransport(verified.token, travelAgenda = true)
    }
    fun currentScheduleRoute(id: String): List<DriveRouteLeg> {
        val fresh = projectDriveTrips(journal.records()).find { it.key == id }?.editableVersion?.trip
            ?: throw DriveTripStaleException()
        val records = stopJournal.records()
        return travelRouteWithReturn(fresh, projectDriveStops(records, id), projectDriveStops(records, returnStopsId(id)))
            ?: throw DriveTripStaleException()
    }
    suspend fun saveAgendaSchedule(id: String, parent: String?, items: List<DriveAgendaItem>) {
        checkAccount()
        // Refresh the other journal before entering the agenda writer lock.
        timingRemote()?.let { timingSync.sync(it, ::checkAccount) }
        stopRemote()?.let { stopSync.sync(it, ::checkAccount) }
        agendaSync.editAgendaValidated(agendaRemote(), id, parent, items, ::checkAccount) { before, after ->
            checkAccount()
            val timing = projectDriveTiming(timingJournal.records(), id)
            if (!timing.editable) throw DriveTripStaleException()
            val route = currentScheduleRoute(id)
            val validStops = setOf("origin", "destination") + route.map { it.key.to }.filter { it != directReturnKey.to }
            val prior = before.associateBy { it.id }
            if (after.any { it.stopId != prior[it.id]?.stopId && it.stopId !in validStops }) throw DriveTripStaleException()
            validateTravelAgendaChange(before, after, timing.versions.singleOrNull()?.legs.orEmpty(), route)
        }
    }

    // A flight comprises an optional schedule and transport details in separate Drive journals.
    suspend fun removeFlight(id: String, edge: DriveRouteLeg, expectedParent: String?,
                             expectedTransport: Pair<String, String>) {
        try {
            withContext(Dispatchers.IO) {
                checkAccount()
                stopRemote()?.let { stopSync.sync(it, ::checkAccount) }
                if (edge !in currentScheduleRoute(id)) throw DriveTripStaleException()
                timingRemote()?.let { timingSync.sync(it, ::checkAccount) }
                access?.takeIf { online && it.owner.subject == owner.subject }?.let {
                    detailSync.sync(GoogleDriveTransport(it.token, travelDetails = true), ::checkAccount)
                }
                val timing = projectDriveTiming(timingJournal.records(), id)
                if (!timing.editable || timing.versions.singleOrNull()?.opId != expectedParent)
                    throw DriveTripStaleException()
                val heads = tripDetailsHeads(detailJournal.records(), id)
                if (heads.size > 1) throw DriveTripStaleException()
                val row = (heads.singleOrNull()?.data?.get("transports") as? List<*>)
                    ?.filterIsInstance<Map<*, *>>()?.singleOrNull { it["from"] == edge.key.from && it["to"] == edge.key.to }
                val current = (row?.get("company") as? String).orEmpty() to (row?.get("details") as? String).orEmpty()
                if (current != expectedTransport) throw DriveTripStaleException()
                // Both snapshots were checked before making changes; writes are queued for Drive sync.
                timingSync.editTiming(null, id, expectedParent, edge.key, null, ::checkAccount) {
                    if (edge !in currentScheduleRoute(id)) throw DriveTripStaleException()
                }
                detailSync.removeTripDetailsReference(id, heads.map(DriveOp::opId), leg = edge.key, checkAccount = ::checkAccount)
            }
        } finally {
            timingRevision++
            revision++
            withContext(Dispatchers.IO) {
                checkAccount()
                timingJournal.records() to detailJournal.records()
            }.let { (times, details) -> timingRecords = times; detailRecords = details }
        }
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
                    timingJournal.records().takeIf { it.isNotEmpty() || timingJournal.hasSyncedSnapshot() }.also { checkAccount() }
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
    var coverTarget by rememberSaveable(account, owner.subject) { mutableStateOf<String?>(null) }
    var coverExpectedHeads by rememberSaveable(account, owner.subject) { mutableStateOf<ArrayList<String>?>(null) }
    var coverBusy by remember(coverJournal) { mutableStateOf(false) }
    val coverError = stringResource(R.string.carluz_travel_save_error)
    fun saveSearchedCover(photo: PickedTravelPhoto) {
        val target = coverTarget
        val expected = coverExpectedHeads
        coverTarget = null; coverExpectedHeads = null
        if (target != null && expected != null && !coverBusy) {
            coverBusy = true
            scope.launch {
                try {
                    coverRecords = withContext(Dispatchers.IO) {
                        checkAccount()
                        check(projectDriveTrips(journal.records()).any { it.key == target && it.editableVersion != null })
                        val projection = projectTripCover(coverJournal.records(), target)
                        if (projection.incomplete || projection.versions.size > 1 || projection.heads != expected.sorted()) throw DriveTripStaleException()
                        val attachment = cachePickedTravelPhoto(coverMedia, target, "stop", "destination", photo)
                        coverSync.editTripCover(coverRemote, target, expected, attachment, ::checkAccount)
                        checkAccount()
                        coverJournal.records()
                    }
                    coverRevision++
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    android.widget.Toast.makeText(context, coverError, android.widget.Toast.LENGTH_LONG).show()
                } finally { coverBusy = false }
            }
        }
    }
    fun chooseCover(tripId: String) {
        if (coverBusy || coverTarget != null) return
        val projected = coverRecords?.let { runCatching { projectTripCover(it, tripId) }.getOrNull() }
        if (projected == null || projected.incomplete || projected.versions.size > 1) {
            // The existing media panel exposes conflict resolution and the sync/retry status.
            mediaFor = tripId
            return
        }
        coverTarget = tripId
        coverExpectedHeads = ArrayList(projected.heads)

    }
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
            if (syncing || coverBusy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (loadFailed) item {
                TextButton(onClick = { revision++ }) { Text(stringResource(R.string.carluz_travel_retry)) }
            } else if (online && access == null) item {
                TextButton(onClick = onGoogle) { Text(stringResource(R.string.carluz_travel_connect)) }
            }
            if (trips?.isEmpty() == true && !syncing && !loadFailed) item {
                Text(stringResource(R.string.carluz_travel_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(trips.orEmpty(), key = { it.key }) { entry ->
                if (!entry.conflict && entry.editableVersion != null) {
                    val cover = remember(coverRecords, entry.key) {
                        coverRecords?.let { runCatching { projectTripCover(it, entry.key) }.getOrNull() }
                    }
                    val photo = rememberTravelPhotoDisplay(coverMedia, entry.key, cover?.attachmentId, coverRevision, access?.takeIf { online })
                    val details = remember(detailRecords, entry.key) { runCatching {
                        tripDetailsHeads(detailRecords, entry.key).singleOrNull()?.data
                    }.getOrNull() }
                    val order = remember(stopRecords, entry.key) {
                        stopRecords?.let { runCatching { projectDriveStops(it, entry.key) }.getOrNull() }
                    }
                    val returning = remember(stopRecords, entry.key) {
                        runCatching { projectDriveStops(stopRecords.orEmpty(), returnStopsId(entry.key)) }.getOrNull()
                    }
                    val timingKeys = remember(timingRecords, entry.key) {
                        runCatching { projectDriveTiming(timingRecords.orEmpty(), entry.key).versions.singleOrNull()?.legs.orEmpty().map { it.key }.toSet() }.getOrDefault(emptySet())
                    }
                    val transportKeys = (details?.get("transports") as? List<*>)?.filterIsInstance<Map<*, *>>().orEmpty()
                        .mapNotNull { row -> (row["from"] as? String)?.let { from -> (row["to"] as? String)?.let { DriveLegKey(from, it) } } }.toSet()
                    val hasReturn = returning?.let { plannedReturn(entry.trip, it, timingKeys + transportKeys) } == true
                    val route = listOf(entry.trip.origin) + order?.takeIf { it.editable }?.versions?.singleOrNull()?.stops.orEmpty().map { it.place } + entry.trip.destination +
                        if (hasReturn) travelReturnLegs(entry.trip, requireNotNull(returning)).orEmpty().map { it.to } else emptyList()
                    TravelHero(entry.trip.title, route.joinToString(" → "), travelPeriodLabel(
                        details?.get("startDate") as? String ?: "", details?.get("endDate") as? String ?: ""), photo?.bitmap,
                        Modifier.clickable { detailFor = entry.key }, compact = true, onCover = { chooseCover(entry.key) })
                    TravelPhotoAttribution(photo?.name)
                    if (entry.pending) Text(stringResource(R.string.carluz_travel_pending),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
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
    val detailTrip = trips?.singleOrNull { it.key == detailFor }
    if (detailTrip != null && detailTrip.editableVersion != null) {
        TravelDetailScreen(
            trip = detailTrip,
            agendaJournal = agendaJournal, agendaSync = agendaSync,
            onSaveAgendaSchedule = { parent, items -> saveAgendaSchedule(detailTrip.key, parent, items) },
            stopRecords = stopRecords.orEmpty(),
            timingRecords = timingRecords,
            coverId = coverRecords?.let { runCatching { projectTripCover(it, detailTrip.key).attachmentId }.getOrNull() },
            mediaRepo = coverMedia, mediaRevision = coverRevision,
            active = listOf(stopsFor, timingFor, agendaFor, mediaFor, summaryFor).all { it == null } && editor == null && deleteTrip == null,
            journal = detailJournal,
            sync = detailSync,
            access = access?.takeIf { online },
            guard = ::checkAccount,
            onClose = { detailFor = null },
            onEdit = { saveFailed = false; staleEdit = false; editor = TravelEditor(detailTrip) },
            onStops = { stopsReturn = false; stopsFor = detailTrip.key }, onTiming = { returnOnly = false; flightMode = false; timingFor = detailTrip.key },
            onCover = { chooseCover(detailTrip.key) }, onFlight = { returnOnly = false; flightMode = true; timingFor = detailTrip.key },
            onReturn = { returnOnly = true; flightMode = true; timingFor = detailTrip.key },
            onDelete = { deleteFailed = false; deleteTrip = detailTrip },
            onRemoveFlight = { edge, parent, transport -> removeFlight(detailTrip.key, edge, parent, transport) },
            onAgenda = { agendaFor = detailTrip.key }, onMedia = { mediaFor = detailTrip.key },
            onSummary = { summaryFor = detailTrip.key },
        )
    }
    deleteTrip?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!saving) deleteTrip = null },
            title = { Text(stringResource(R.string.carluz_travel_delete_confirm)) },
            text = {
                Column {
                    Text(target.trip.title)
                    if (deleteFailed) Text(stringResource(R.string.carluz_travel_save_error), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = !saving, onClick = {
                    saving = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                val remote = access?.takeIf { online && it.owner.subject == owner.subject }
                                    ?.let { GoogleDriveTransport(it.token, travel = true) }
                                sync.deleteTrip(remote, target.key, checkNotNull(target.editableVersion).key, ::checkAccount)
                            }
                            trips = read()
                            detailFor = null
                            deleteTrip = null
                            revision++
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { deleteFailed = true; revision++ }
                        finally { saving = false }
                    }
                }) { Text(stringResource(R.string.carluz_travel_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(enabled = !saving, onClick = { deleteTrip = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    val summaryTrip = summaryFor?.let { id -> trips?.find { it.key == id } }
    if (summaryTrip?.editableVersion != null) {
        TravelSummaryDialog(account, owner.subject, summaryTrip, online, stopJournal, timingJournal,
            ::checkAccount, onDismiss = { summaryFor = null })
    }
    val selectedTrip = stopsFor?.let { id -> trips?.find { it.key == id } }
    if (selectedTrip?.editableVersion != null) {
        val returning = stopsReturn
        val orderId = if (returning) returnStopsId(selectedTrip.key) else selectedTrip.key
        val order = remember(stopRecords, orderId) {
            stopRecords?.let { runCatching { projectDriveStops(it, orderId) }.getOrNull() }
        }
        key(orderId) {
            CajuzTravelStopsEditor(
                trip = if (returning) selectedTrip.trip.copy(origin = selectedTrip.trip.destination, destination = selectedTrip.trip.origin) else selectedTrip.trip,
                returning = returning, order = order, loading = stopLoading,
                syncError = stopSyncError, onRefresh = { stopRevision++ }, onDismiss = {
                    stopsFor = null
                    if (returning) { returnOnly = true; flightMode = true; timingFor = selectedTrip.key }
                },
                onResolve = { heads, chosen ->
                    withContext(Dispatchers.IO) {
                        stopSync.resolveTravelConflict(stopRemote(), "tripStops", orderId, heads, chosen, ::checkAccount)
                    }
                    stopRecords = withContext(Dispatchers.IO) { checkAccount(); stopJournal.records() }
                    stopRevision++
                },
                onSave = { expectedParent, stops ->
                    withContext(Dispatchers.IO) {
                        checkAccount()
                        if (returning) {
                            timingRemote()?.let { timingSync.sync(it, ::checkAccount) }
                            agendaRemote()?.let { agendaSync.sync(it, ::checkAccount) }
                            access?.takeIf { online && it.owner.subject == owner.subject }?.let {
                                detailSync.sync(GoogleDriveTransport(it.token, travelDetails = true), ::checkAccount)
                            }
                            stopSync.editStopsValidated(stopRemote(), orderId, expectedParent, stops, ::checkAccount) { previous, next ->
                                val fresh = projectDriveTrips(journal.records()).find { it.key == selectedTrip.key }?.editableVersion?.trip
                                    ?: throw DriveTripStaleException()
                                if (fresh != selectedTrip.trip) throw DriveTripStaleException()
                                val timing = projectDriveTiming(timingJournal.records(), selectedTrip.key)
                                val agenda = projectDriveAgenda(agendaJournal.records(), selectedTrip.key)
                                val details = tripDetailsHeads(detailJournal.records(), selectedTrip.key)
                                if (!timing.editable || !agenda.editable || details.size > 1) throw DriveTripStaleException()
                                val keys = (details.singleOrNull()?.data?.get("transports") as? List<*>)?.filterIsInstance<Map<*, *>>().orEmpty()
                                    .mapNotNull { row -> (row["from"] as? String)?.let { from -> (row["to"] as? String)?.let { DriveLegKey(from, it) } } }.toSet()
                                validateReturnStopChange(fresh, projectDriveStops(stopJournal.records(), selectedTrip.key), previous, next,
                                    timing.versions.singleOrNull()?.legs.orEmpty(), keys, agenda.versions.singleOrNull()?.items.orEmpty())
                            }
                        } else stopSync.editStops(stopRemote(), orderId, expectedParent, stops, ::checkAccount)
                    }
                    stopRecords = withContext(Dispatchers.IO) { checkAccount(); stopJournal.records() }
                    stopRevision++
                },
            )
        }
    }
    val scheduledTrip = timingFor?.let { id -> trips?.find { it.key == id } }
    if (scheduledTrip?.editableVersion != null) {
        val id = scheduledTrip.key
        val route = remember(cachedStops, stopRecords, scheduledTrip, returnOnly) {
            stopRecords?.let { rows ->
                runCatching {
                    val outbound = projectDriveStops(rows, id)
                    val returning = projectDriveStops(rows, returnStopsId(id))
                    if (!cachedStops && outbound.versions.isEmpty()) null
                    else if (returnOnly) travelReturnLegs(scheduledTrip.trip, returning)
                    else travelRouteWithReturn(scheduledTrip.trip, outbound, returning)
                }.getOrNull()
            }
        }
        val timing = remember(timingRecords, id) {
            timingRecords?.let { runCatching { projectDriveTiming(it, id) }.getOrNull() }
        }
        val transportHeads = remember(detailRecords, id) { runCatching { tripDetailsHeads(detailRecords, id) }.getOrNull() }
        val transportMap = remember(transportHeads) {
            (transportHeads?.singleOrNull()?.data?.get("transports") as? List<*>)?.filterIsInstance<Map<*, *>>()
                .orEmpty().mapNotNull { row ->
                    val from = row["from"] as? String ?: return@mapNotNull null
                    val to = row["to"] as? String ?: return@mapNotNull null
                    DriveLegKey(from, to) to ((row["company"] as? String).orEmpty() to (row["details"] as? String).orEmpty())
                }.toMap()
        }
        key(id) {
            CajuzTravelTimingEditor(
                flightMode = flightMode, returning = returnOnly,
                onEditReturnStops = if (returnOnly) ({
                    timingFor = null; stopsReturn = true; stopsFor = id
                }) else null,
                transports = transportMap,
                onRemoveFlight = { parent, edge, transport -> removeFlight(id, edge, parent, transport) },
                onSaveTransport = { edge, expected, updated ->
                    detailRecords = withContext(Dispatchers.IO) {
                        checkAccount()
                        stopRemote()?.let { stopSync.sync(it, ::checkAccount) }
                        if (edge !in currentScheduleRoute(id)) throw DriveTripStaleException()
                        val remote = access?.takeIf { online && it.owner.subject == owner.subject }
                            ?.let { GoogleDriveTransport(it.token, travelDetails = true) }
                        remote?.let { detailSync.sync(it, ::checkAccount) }
                        val heads = tripDetailsHeads(detailJournal.records(), id)
                        if (heads.size > 1) throw DriveTripStaleException()
                        val fields = heads.singleOrNull()?.data.orEmpty()
                        val old = (fields["transports"] as? List<*>)?.filterIsInstance<Map<*, *>>().orEmpty()
                        val row = old.singleOrNull { it["from"] == edge.key.from && it["to"] == edge.key.to }
                        val current = (row?.get("company") as? String).orEmpty() to (row?.get("details") as? String).orEmpty()
                        if (current != expected && current != updated) throw DriveTripStaleException()
                        if (current != updated) {
                            val other = old.filterNot { it["from"] == edge.key.from && it["to"] == edge.key.to }
                            val next = if (updated.first.isBlank() && updated.second.isBlank()) other else other +
                                mapOf("from" to edge.key.from, "to" to edge.key.to, "company" to updated.first, "details" to updated.second)
                            val op = tripDetailsOperation(id, heads.map(DriveOp::opId), mapOf(
                                "startDate" to (fields["startDate"] ?: ""), "endDate" to (fields["endDate"] ?: ""),
                                "transports" to next, "hotels" to (fields["hotels"] ?: emptyList<Any>())))
                            checkAccount()
                            check(tripDetailsHeads(detailJournal.records(), id).map(DriveOp::opId).sorted() == heads.map(DriveOp::opId).sorted())
                            detailSync.enqueue(op)
                        }
                        detailJournal.records().also { checkAccount() }
                    }
                },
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
                        // Sync the agenda before entering the timing writer lock; validate the actual current snapshots.
                        agendaRemote()?.let { agendaSync.sync(it, ::checkAccount) }
                        timingSync.editTiming(timingRemote(), id, expectedParent, edge.key, data, ::checkAccount) {
                            val currentRoute = currentScheduleRoute(id)
                            if (edge !in currentRoute) throw DriveTripStaleException()
                            val agenda = projectDriveAgenda(agendaJournal.records(), id)
                            if (!agenda.editable) throw DriveTripStaleException()
                            val before = projectDriveTiming(timingJournal.records(), id).versions.singleOrNull()?.legs.orEmpty()
                            val after = before.filterNot { it.key == edge.key } + listOfNotNull(data)
                            validateTravelTimingChange(before, after, agenda.versions.singleOrNull()?.items.orEmpty(), currentRoute)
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
    val agendaReturnStops = remember(stopRecords, agendaTrip?.key) {
        agendaTrip?.let { trip -> stopRecords?.let { rows -> runCatching { projectDriveStops(rows, returnStopsId(trip.key)) }.getOrNull() } }
    }
    TravelAgendaPane(account, owner, access, online, agendaTrip, agendaStops, { agendaFor = null }, renew, isCurrent,
        detailJournal, detailSync, agendaJournal, agendaSync, ::saveAgendaSchedule, returnStops = agendaReturnStops)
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
        val returnStops = remember(stopRecords, mediaTrip.key) {
            stopRecords?.let { runCatching { projectDriveStops(it, returnStopsId(mediaTrip.key)) }.getOrNull() }
        }
        val targets = listOf(TravelMediaTarget("stop", "origin", mediaTrip.trip.origin)) +
            stops?.versions?.singleOrNull()?.takeIf { stops?.incomplete == false }?.stops.orEmpty()
                .map { TravelMediaTarget("stop", it.id, it.place) } +
            listOf(TravelMediaTarget("stop", "destination", mediaTrip.trip.destination)) +
            returnStops?.takeIf { it.editable }?.versions?.singleOrNull()?.stops.orEmpty().map { TravelMediaTarget("stop", it.id, it.place) } + activityTargets
        val currentCover = remember(coverRecords, mediaTrip.key) {
            coverRecords?.let { runCatching { projectTripCover(it, mediaTrip.key) }.getOrNull() }
        }
        CajuzTravelMediaDialog(mediaTrip.key, mediaTrip.trip.title, targets, account, owner, access, online,
            ::checkAccount, close = { mediaFor = null; coverRevision++ }, coverId = currentCover?.attachmentId,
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
        val stops = remember(form) { mutableStateListOf<DriveStop>() }
        val returnStops = remember(form) { mutableStateListOf<DriveStop>() }
        val legs = remember(form) { mutableStateMapOf<DriveLegKey, TravelLegDraft>() }
        var expanded by remember(form) { mutableStateOf<DriveLegKey?>(null) }
        var photo by remember(form) { mutableStateOf<PickedTravelPhoto?>(null) }
        var searchingCover by remember(form) { mutableStateOf(false) }
        // On a partial write, keep the same IDs and frozen payload for a safe retry.
        var attempted by remember(form) { mutableStateOf(false) }
        val editing = !saving && !attempted
        val nodes = listOf("origin" to origin) + stops.map { it.id to it.place } + listOf("destination" to destination)
        var includeReturn by remember(form) { mutableStateOf(false) }
        val outboundEdges = nodes.zipWithNext { a, b -> DriveLegKey(a.first, b.first) }
        val returnNodes = listOf(directReturnKey.from to destination) + returnStops.map { it.id to it.place } + (directReturnKey.to to origin)
        val returnEdges = returnNodes.zipWithNext { a, b -> DriveLegKey(a.first, b.first) }
        val edgeKeys = outboundEdges + if (includeReturn) returnEdges else emptyList()
        val normalizedReturnStops = returnStops.map { it.copy(place = trimDriveTripField(it.place)) }
        val normalizedStops = stops.map { it.copy(place = trimDriveTripField(it.place)) }
        val timings = edgeKeys.mapNotNull { edge -> legs[edge]?.takeIf { it.hasTime }?.timing(edge) }
        val transports = edgeKeys.mapNotNull { edge ->
            legs[edge]?.takeIf { it.company.isNotBlank() || it.details.isNotBlank() }?.let {
                mapOf("from" to edge.from, "to" to edge.to, "company" to trimDriveTripField(it.company), "details" to trimDriveTripField(it.details))
            }
        }
        val draft = DriveTrip.draft(if (opened == null) title.ifBlank { destination } else title, origin, destination)
        val draftRoute = nodes.zipWithNext { a, b -> DriveRouteLeg(DriveLegKey(a.first, b.first), a.second, b.second) } +
            if (includeReturn) returnNodes.zipWithNext { a, b -> DriveRouteLeg(DriveLegKey(a.first, b.first), a.second, b.second) } else emptyList()
        val scheduleConflict = if (timings.all { it.valid() })
            travelScheduleConflicts(emptyList(), timings, draftRoute).firstOrNull() else null
        val validRoute = normalizedStops.all { validDriveTripField(it.place) } &&
            (!includeReturn || normalizedReturnStops.all { validDriveTripField(it.place) }) && timings.all { it.valid() } && scheduleConflict == null
        val dates = if (opened != null || startDate.isBlank() || endDate.isBlank() || !validRoute) null else runCatching {
            tripDetailsOperation(newId, emptyList(), mapOf("startDate" to startDate, "endDate" to endDate,
                "transports" to transports, "hotels" to emptyList<Any>()))
        }.getOrNull()
        val canSave = draft != null && (opened != null || dates != null) && !saving && !stale && !searchingCover
        fun persist() {
            val trip = draft ?: return
            if (!canSave) return
            saving = true
            attempted = true
            scope.launch {
                try {
                    val created = if (opened == null) trip.operation(newId) else null
                    withContext(Dispatchers.IO) {
                        checkAccount()
                        if (created != null) {
                            // Save related records before making the trip visible, and preserve stable IDs on retry.
                            if (detailJournal.records().none { it.op.entityId == newId }) detailSync.enqueue(checkNotNull(dates))
                            checkAccount()
                            if (stopJournal.records().none { it.op.entityId == newId })
                                stopSync.enqueue(stopOrderOperation(newId, null, normalizedStops))
                            if (includeReturn && stopJournal.records().none { it.op.entityId == returnStopsId(newId) })
                                stopSync.enqueue(stopOrderOperation(returnStopsId(newId), null, normalizedReturnStops))
                            checkAccount()
                            if (timingJournal.records().none { it.op.entityId == newId })
                                timingSync.enqueue(timingOrderOperation(newId, null, timings))
                            photo?.let {
                                val id = cachePickedTravelPhoto(coverMedia, newId, "stop", "destination", it)
                                checkAccount()
                                val current = projectTripCover(coverJournal.records(), newId)
                                if (current.attachmentId != id)
                                    coverSync.editTripCover(null, newId, current.heads, id, ::checkAccount)
                            }
                            checkAccount()
                            if (journal.records().none { it.op.entityId == newId }) sync.enqueue(created)
                        } else {
                            checkNotNull(opened)
                            val remote = access?.takeIf { online && it.owner.subject == owner.subject }
                                ?.let { GoogleDriveTransport(it.token, travel = true) }
                            sync.editTrip(remote, opened.key, checkNotNull(previous).key, trip, ::checkAccount)
                        }
                    }
                    trips = read()
                    detailRecords = withContext(Dispatchers.IO) { checkAccount(); detailJournal.records() }
                    stopRecords = withContext(Dispatchers.IO) { checkAccount(); stopJournal.records() }
                    timingRecords = withContext(Dispatchers.IO) { checkAccount(); timingJournal.records() }
                    coverRecords = withContext(Dispatchers.IO) { checkAccount(); coverJournal.records() }
                    if (created != null) detailFor = created.entityId
                    editor = null
                    stopRevision++; timingRevision++; coverRevision++; revision++
                } catch (e: CancellationException) { throw e }
                catch (_: DriveTripStaleException) { staleEdit = true; revision++ }
                catch (e: DriveHttpException) { saveFailed = true; if (e.status == 401) renewAccess() }
                catch (_: Exception) { saveFailed = true }
                finally { saving = false }
            }
        }
        Dialog(onDismissRequest = { if (!saving) editor = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { editor = null }, enabled = !saving) { Icon(Icons.Rounded.ArrowBack, stringResource(android.R.string.cancel)) }
                        Text(stringResource(if (opened == null) R.string.carluz_travel_add else R.string.carluz_travel_edit),
                            Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = ::persist, enabled = canSave) { Text(stringResource(R.string.carluz_travel_save)) }
                    }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (opened == null) {
                            // Shrink the cover in the keyboard viewport instead of hiding the current field.
                            val keyboard = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
                            Surface(onClick = { searchingCover = true }, enabled = editing && !searchingCover,
                                shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Box(Modifier.fillMaxWidth().height(if (keyboard) 80.dp else 148.dp), contentAlignment = Alignment.Center) {
                                    photo?.let { Image(it.preview, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
                                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = .9f)) {
                                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Rounded.Image, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                                            Text(stringResource(R.string.carluz_photo_pick))
                                        }
                                    }
                                }
                            }
                            TravelPhotoAttribution(photo?.name)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TravelDateButton(startDate, R.string.carluz_travel_period_start, editing, { startDate = it }, Modifier.weight(1f))
                                TravelDateButton(endDate, R.string.carluz_travel_period_end, editing, { endDate = it }, Modifier.weight(1f))
                            }
                        }
                        OutlinedTextField(title, { title = it.take(DRIVE_TRIP_FIELD_LIMIT) }, Modifier.fillMaxWidth(), singleLine = true,
                            enabled = editing, label = { Text(stringResource(R.string.carluz_travel_name)) }, shape = RoundedCornerShape(16.dp))
                        nodes.forEachIndexed { index, node ->
                            key(node.first) {
                                TravelRouteNode(
                                    when (node.first) { "origin" -> R.string.carluz_travel_origin; "destination" -> R.string.carluz_travel_destination; else -> R.string.carluz_travel_stop_place },
                                    node.second, editing, { value ->
                                        when (node.first) {
                                            "origin" -> origin = value
                                            "destination" -> destination = value
                                            else -> stops.indexOfFirst { it.id == node.first }.takeIf { it >= 0 }?.let { stops[it] = stops[it].copy(place = value) }
                                        }
                                    }, if (node.first == "origin" || node.first == "destination") null else { { stops.removeAll { it.id == node.first } } }
                                )
                                if (opened == null && index < outboundEdges.size) {
                                    val edge = outboundEdges[index]
                                    Column(Modifier.padding(start = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val leg = legs[edge] ?: TravelLegDraft()
                                        AssistChip(onClick = { expanded = if (expanded == edge) null else edge },
                                            label = { Text(leg.company.ifBlank { stringResource(R.string.carluz_travel_company) }) },
                                            leadingIcon = { Icon(Icons.Rounded.Flight, null, Modifier.size(18.dp)) },
                                            trailingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(18.dp)) })
                                        if (expanded == edge) TravelLegFields(leg, editing) { legs[edge] = it }
                                    }
                                }
                            }
                        }
                        if (opened == null) TextButton(enabled = editing && stops.size + returnStops.size < 50, onClick = {
                            stops.add(DriveStop(java.util.UUID.randomUUID().toString(), ""))
                        }) { Icon(Icons.Rounded.Add, null); Text(stringResource(R.string.carluz_travel_stop_add)) }
                        if (opened == null) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(includeReturn, { includeReturn = it }, enabled = editing)
                                Text(stringResource(R.string.carluz_travel_plan_return))
                            }
                            if (includeReturn) {
                                returnNodes.forEachIndexed { index, node ->
                                    key(node.first) {
                                        if (index == 0 || index == returnNodes.lastIndex) {
                                            Text(node.second, style = MaterialTheme.typography.titleMedium)
                                        } else TravelRouteNode(R.string.carluz_travel_stop_place, node.second, editing, { value ->
                                            returnStops.indexOfFirst { it.id == node.first }.takeIf { it >= 0 }?.let {
                                                returnStops[it] = returnStops[it].copy(place = value)
                                            }
                                        }, { returnStops.removeAll { it.id == node.first } })
                                        if (index < returnEdges.size) {
                                            val edge = returnEdges[index]
                                            val leg = legs[edge] ?: TravelLegDraft()
                                            Column(Modifier.padding(start = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                AssistChip(onClick = { expanded = if (expanded == edge) null else edge },
                                                    label = { Text(leg.company.ifBlank { stringResource(R.string.carluz_travel_company) }) },
                                                    leadingIcon = { Icon(Icons.Rounded.Flight, null, Modifier.size(18.dp)) },
                                                    trailingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(18.dp)) })
                                                if (expanded == edge) TravelLegFields(leg, editing) { legs[edge] = it }
                                            }
                                        }
                                    }
                                }
                                TextButton(enabled = editing && stops.size + returnStops.size < 50, onClick = {
                                    returnStops.add(DriveStop(java.util.UUID.randomUUID().toString(), ""))
                                }) { Icon(Icons.Rounded.Add, null); Text(stringResource(R.string.carluz_return_stop_add)) }
                            }
                        }
                        scheduleConflict?.let { TravelScheduleWarning(it) }
                        if (stale || saveFailed) Text(stringResource(if (stale) R.string.carluz_travel_edit_stale else R.string.carluz_travel_save_error), color = MaterialTheme.colorScheme.error)
                        else if (localSave) Text(stringResource(R.string.carluz_travel_edit_offline), style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
        if (searchingCover) TravelPhotoPickerDialog(
            onDismiss = { searchingCover = false },
            onPick = { photo = it; searchingCover = false; saveFailed = false },
        )

    }
    coverTarget?.let { target ->
        key(target) { TravelPhotoPickerDialog(
            onDismiss = { coverTarget = null; coverExpectedHeads = null }, onPick = ::saveSearchedCover) }
    }

}

