package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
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

@Composable
internal fun TravelDrivePane(
    account: String, owner: GoogleOwner, bottom: Dp, access: VerifiedGoogleAccess?,
    online: Boolean, onGoogle: () -> Unit, renew: () -> Unit, isCurrent: suspend (GoogleOwner) -> Boolean,
) {
    val context = LocalContext.current.applicationContext
    val journal = remember(account, owner.subject) { EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.TRAVEL) }
    val sync = remember(journal) { DriveSync(journal) }
    val scope = rememberCoroutineScope()
    val guard by rememberUpdatedState(isCurrent)
    val renewAccess by rememberUpdatedState(renew)
    var trips by remember(journal) { mutableStateOf<List<DriveTripItem>?>(null) }
    var editing by remember(journal) { mutableStateOf(false) }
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
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(entry.trip.title, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.carluz_travel_route, entry.trip.origin, entry.trip.destination),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (entry.pending || entry.conflict) Text(stringResource(
                            if (entry.conflict) R.string.carluz_travel_conflict else R.string.carluz_travel_pending),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (trips != null) Box(Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottom)) {
            CajuzFab(onClick = { saveFailed = false; editing = true }) {
                Icon(Icons.Rounded.Add, stringResource(R.string.carluz_travel_add))
            }
        }
    }
    if (editing) {
        var title by remember { mutableStateOf("") }
        var origin by remember { mutableStateOf("") }
        var destination by remember { mutableStateOf("") }
        val draft = DriveTrip.draft(title, origin, destination)
        AlertDialog(
            onDismissRequest = { if (!saving) editing = false },
            title = { Text(stringResource(R.string.carluz_travel_add)) },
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
                    if (saveFailed) Text(stringResource(R.string.carluz_travel_save_error),
                        color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = draft != null && !saving, onClick = {
                    val trip = draft ?: return@TextButton
                    if (saving) return@TextButton
                    saving = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { checkAccount(); sync.enqueue(trip.operation()) }
                            editing = false
                            revision++
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { saveFailed = true }
                        finally { saving = false }
                    }
                }) { Text(stringResource(R.string.carluz_travel_save)) }
            },
            dismissButton = { TextButton(onClick = { editing = false }, enabled = !saving) {
                Text(stringResource(android.R.string.cancel))
            } },
        )
    }
}
