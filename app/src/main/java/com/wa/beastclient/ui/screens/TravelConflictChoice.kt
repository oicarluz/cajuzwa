package com.wa.beastclient.ui.screens

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.DRIVE_TRAVEL_MERGE_LIMIT
import com.wa.beastclient.domain.google.DriveTripStaleException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun TravelConflictChoice(
    heads: List<String>, chosen: String, allowed: Boolean = true,
    onResolve: suspend (List<String>, String) -> Unit,
) {
    if (heads.size !in 2..DRIVE_TRAVEL_MERGE_LIMIT) return
    var confirmedHeads by remember(chosen) { mutableStateOf<List<String>?>(null) }
    var saving by remember(chosen) { mutableStateOf(false) }
    var error by remember(chosen) { mutableStateOf(false) }
    var stale by remember(chosen) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    TextButton(enabled = allowed && !saving, onClick = {
        error = false
        stale = false
        confirmedHeads = heads.sorted()
    }) { Text(stringResource(R.string.carluz_travel_keep_version)) }
    if (error) Text(stringResource(if (stale) R.string.carluz_travel_conflict_changed else R.string.carluz_travel_save_error),
        color = MaterialTheme.colorScheme.error)
    confirmedHeads?.let { snapshot ->
        val changed = snapshot != heads.sorted() || !allowed
        AlertDialog(
            onDismissRequest = { if (!saving) confirmedHeads = null },
            title = { Text(stringResource(R.string.carluz_travel_keep_version)) },
            text = { Text(stringResource(if (changed) R.string.carluz_travel_conflict_changed else R.string.carluz_travel_conflict_explain)) },
            confirmButton = {
                TextButton(enabled = !saving && !changed, onClick = {
                    saving = true
                    scope.launch {
                        try { onResolve(snapshot, chosen) }
                        catch (e: CancellationException) { throw e }
                        catch (_: DriveTripStaleException) { stale = true; error = true }
                        catch (_: Exception) { error = true }
                        finally { saving = false; confirmedHeads = null }
                    }
                }) { Text(stringResource(R.string.carluz_travel_keep_confirm)) }
            },
            dismissButton = { TextButton(enabled = !saving, onClick = { confirmedHeads = null }) {
                Text(stringResource(android.R.string.cancel))
            } },
        )
    }
}
