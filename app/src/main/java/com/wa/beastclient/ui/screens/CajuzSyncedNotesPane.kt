package com.wa.beastclient.ui.screens

import android.text.TextUtils
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat
import com.wa.beastclient.R
import com.wa.beastclient.domain.cfs.*
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class SchoolNoteDraft(
    val id: String,
    val revision: Long?,
    val title: String,
    val text: String,
    val editable: Boolean,
    val originalHtml: String = "",
)

private val plainTags = Regex("</?p\\s*>|<br\\s*/?>", RegexOption.IGNORE_CASE)
private fun schoolBodyAsText(body: String): String =
    HtmlCompat.fromHtml(body, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()

@Composable
internal fun CajuzSyncedNotesPane(account: String, connection: CfsConnection, bottomPadding: Dp) {
    key(connection) {
        val client = remember(connection) { CfsNotesClient(connection) }
        val scope = rememberCoroutineScope()
        var local by remember { mutableStateOf(false) }
        val app = LocalContext.current.applicationContext
        val localStore = remember(app) { CajuzNotesStore(app) }
        var showDrafts by remember(account) { mutableStateOf(false) }
        LaunchedEffect(account, local, refresh) {
            if (!local) {
                val saved = withContext(Dispatchers.IO) { localStore.load(account) }
                // Even if reading fails, keep a way to enter the drafts screen and retry.
                showDrafts = saved.getOrNull()?.isNotEmpty() ?: true
            }
        }
        var notes by remember { mutableStateOf(emptyList<CfsNoteSummary>()) }
        var page by remember { mutableIntStateOf(0) }
        var more by remember { mutableStateOf(false) }
        var requestedPage by remember { mutableIntStateOf(1) }
        var refresh by remember { mutableIntStateOf(0) }
        var loading by remember { mutableStateOf(true) }
        var pending by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf(false) }
        var writeFailure by remember { mutableStateOf<CfsError?>(null) }
        var draft by remember { mutableStateOf<SchoolNoteDraft?>(null) }

        LaunchedEffect(requestedPage, refresh, local) {
            if (local) return@LaunchedEffect
            loading = true
            failure = false
            when (val response = client.listNotes(requestedPage)) {
                is CfsResult.Ok -> {
                    val result = response.value
                    notes = if (requestedPage == 1) result.items
                        else (notes + result.items).distinctBy { it.id }
                    page = requestedPage
                    more = result.more
                }
                is CfsResult.Error -> failure = true
            }
            loading = false
        }

        LaunchedEffect(loading, pending, local, failure, draft, page, refresh) {
            if (!loading && !pending && !local && !failure && draft == null && page == 1) {
                delay(90_000L)
                refresh++
            }
        }

        if (local) {
            Column(Modifier.fillMaxSize()) {
                TextButton(onClick = { local = false }) {
                    Text(stringResource(R.string.cajuz_school_notes_return))
                }
                Box(Modifier.weight(1f)) { CajuzLocalNotesPane(account, 0L, bottomPadding) }
            }
        } else {

        val start = {
            writeFailure = null
            draft = SchoolNoteDraft(UUID.randomUUID().toString(), null, "", "", true)
        }
        CajuzPullRefreshBox(
            refreshing = loading,
            canRefresh = !loading && !pending && draft == null,
            onRefresh = { requestedPage = 1; refresh++ },
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(Modifier.fillMaxSize()) {
                if (pending) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failure) Text(stringResource(R.string.cajuz_school_notes_failed),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.error)
                LazyVerticalGrid(columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding + 80.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!loading && !failure && notes.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(stringResource(R.string.cajuz_school_notes_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(notes, key = { it.id }) { note ->
                        OutlinedCard(enabled = !pending, modifier = Modifier.fillMaxWidth(), onClick = {
                            pending = true
                            failure = false
                            writeFailure = null
                            scope.launch {
                                when (val result = client.getNote(note.id)) {
                                    is CfsResult.Ok -> {
                                        val value = result.value
                                        val safeBody = schoolBodyAsText(value.body)
                                        val residue = plainTags.replace(value.body, "")
                                        draft = SchoolNoteDraft(note.id, value.summary.revision, value.summary.title,
                                            safeBody, !value.summary.archived && '<' !in residue && safeBody.length <= 16000, value.body)
                                    }
                                    is CfsResult.Error -> failure = true
                                }
                                pending = false
                            }
                        }) {
                            Text(note.title.ifBlank { stringResource(R.string.cajuz_school_notes_untitled) },
                                Modifier.padding(14.dp).heightIn(min = 42.dp),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (showDrafts) item(span = { GridItemSpan(maxLineSpan) }) {
                        TextButton(enabled = !pending, onClick = { local = true }) {
                            Text(stringResource(R.string.cajuz_school_notes_drafts))
                        }
                    }
                    if (more && page < 200) item(span = { GridItemSpan(maxLineSpan) }) {
                        TextButton(enabled = !loading && !pending, onClick = {
                            requestedPage = page + 1
                            refresh++
                        }) { Text(stringResource(R.string.cajuz_school_notes_more)) }
                    }
                }
            }
            if (!pending) FloatingActionButton(onClick = start,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = bottomPadding + 12.dp)) {
                Icon(Icons.Rounded.Add, stringResource(R.string.cajuz_notes_new))
            }
        }

        draft?.let { original ->
            key(original.id) {
                var title by remember { mutableStateOf(original.title) }
                var body by remember { mutableStateOf(original.text) }
                AlertDialog(
                    onDismissRequest = { if (!pending) draft = null },
                    title = { Text(stringResource(R.string.cajuz_notes_title)) },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (original.editable) {
                                OutlinedTextField(title, { title = it.take(190) }, enabled = !pending,
                                    label = { Text(stringResource(R.string.cajuz_notes_title)) }, singleLine = true)
                                OutlinedTextField(body, { body = it.take(16000) }, enabled = !pending,
                                    label = { Text(stringResource(R.string.cajuz_notes_body)) }, minLines = 3, maxLines = 8)
                            } else {
                                Text(original.title, style = MaterialTheme.typography.titleSmall)
                                Text(original.text.take(16000))
                                Text(stringResource(R.string.cajuz_school_notes_rich), style = MaterialTheme.typography.bodySmall)
                            }
                            writeFailure?.let { error ->
                                Text(stringResource(if (error == CfsError.CONFLICT) R.string.cajuz_school_notes_conflict
                                    else R.string.cajuz_school_notes_write_failed), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    },
                    confirmButton = {
                        if (original.editable) TextButton(
                            enabled = !pending && writeFailure != CfsError.CONFLICT &&
                                (title.isNotBlank() || body.isNotBlank()) &&
                                (title != original.title || body != original.text),
                            onClick = {
                                pending = true
                                writeFailure = null
                                val html = if (original.revision != null && body == original.text) original.originalHtml else "<p>" + TextUtils.htmlEncode(body).replace("\r\n", "\n").replace("\n", "<br>") + "</p>"
                                scope.launch {
                                    when (val result = if (original.revision == null)
                                        client.createNote(original.id, title.trim(), html)
                                    else client.saveNote(original.id, original.revision, title.trim(), html)) {
                                        is CfsResult.Ok -> {
                                            val summary = result.value.summary
                                            notes = listOf(summary) + notes.filterNot { it.id == summary.id }
                                            draft = null
                                            requestedPage = 1
                                            refresh++
                                        }
                                        is CfsResult.Error -> writeFailure = result.reason
                                    }
                                    pending = false
                                }
                            },
                        ) { Text(stringResource(R.string.common_save)) }
                    },
                    dismissButton = { TextButton(enabled = !pending, onClick = { draft = null }) {
                        Text(stringResource(R.string.common_close))
                    } },
                )
            }
        }
        }
    }
}
