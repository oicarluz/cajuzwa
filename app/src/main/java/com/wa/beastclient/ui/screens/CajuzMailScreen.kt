package com.wa.beastclient.ui.screens

import com.wa.beastclient.ui.components.CajuzFab
import com.wa.beastclient.ui.components.cajuzFabInset

import com.wa.beastclient.domain.google.GoogleAccess
import com.wa.beastclient.domain.google.GoogleGmailSource
import com.wa.beastclient.domain.google.GoogleModule
import com.wa.beastclient.domain.google.GoogleOwner
import com.wa.beastclient.domain.google.GoogleOwnerBinding

import android.Manifest
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Forward
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.R
import com.wa.beastclient.domain.mail.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun CajuzMailScreen(
    accountScope: String,
    generation: Long,
    enabled: Boolean,
    bottomPadding: Dp,
    onOpenGoogleSettings: () -> Unit = {},
    laterThreadId: String? = null,
    onLaterOpened: () -> Unit = {},
    reducedMotion: Boolean = false,
) {
    if (!enabled || accountScope.isBlank()) return
    key(accountScope, generation) {
        GoogleMailboxContent(accountScope, bottomPadding, onOpenGoogleSettings, laterThreadId, onLaterOpened, reducedMotion)
    }
}

@Composable
private fun GoogleMailboxContent(accountScope: String, bottomPadding: Dp, onOpenGoogleSettings: () -> Unit,
    laterThreadId: String?, onLaterOpened: () -> Unit, reducedMotion: Boolean) {
    val context = LocalContext.current.applicationContext
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var contactsPermission by remember { mutableStateOf(hasMailContactPermission(context)) }
    val activity = LocalContext.current.googleActivity()
    val auth = remember(activity) { activity?.let(::GoogleAccess) }
    val binding = remember(context, accountScope) { GoogleOwnerBinding(context, accountScope) }
    var owner by remember(binding) { mutableStateOf<GoogleOwner?>(null) }
    var ready by remember(binding) { mutableStateOf(false) }
    var failed by remember(binding) { mutableStateOf(false) }

    LaunchedEffect(binding, lifecycle) {
        if (lifecycle.isAtLeast(Lifecycle.State.RESUMED)) {
            contactsPermission = hasMailContactPermission(context)
            try {
                val config = binding.settings()
                owner = config?.takeIf { GoogleModule.GMAIL in it.modules }?.owner
                failed = false
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { owner = null; failed = true }
            finally { ready = true }
        }
    }
    val source = remember(owner, auth, binding) {
        val expected = owner
        if (expected == null || auth == null) null else GoogleGmailSource(expected, access = {
            try {
                val config = binding.settings()
                if (config?.owner?.subject != expected.subject || GoogleModule.GMAIL !in config.modules)
                    throw MailException(MailProblem.AUTH)
                auth.verified(auth.request(GoogleModule.GMAIL, expected), expected)
            } catch (e: CancellationException) { throw e }
            catch (e: MailException) { throw e }
            catch (_: com.wa.beastclient.domain.google.GoogleIdentityException) { throw MailException(MailProblem.AUTH) }
            catch (_: java.io.IOException) { throw MailException(MailProblem.NETWORK) }
            catch (e: com.google.android.gms.common.api.ApiException) {
                throw MailException(if (e.statusCode in setOf(7, 14, 15)) MailProblem.NETWORK else MailProblem.AUTH)
            }
            catch (_: Exception) { throw MailException(MailProblem.AUTH) }
        }, diskFor = { target -> OfflineMailCache(context, accountScope, expected.subject, target) })
    }
    var folder by remember(source) { mutableStateOf(if (laterThreadId != null) MailFolder.LATER else MailFolder.INBOX) }
    LaunchedEffect(laterThreadId, source) {
        if (laterThreadId != null) folder = MailFolder.LATER
    }
    var slide by remember(source) { mutableStateOf<MailFolderSlide?>(null) }
    val leftToRight = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Ltr
    fun chooseFolder(target: MailFolder) {
        val step = homeNavigationStep(mailFolderOrder.indexOf(folder), mailFolderOrder.indexOf(target))
        if (step != null) {
            slide = MailFolderSlide(conversationSlideSign(step, leftToRight))
            folder = target
        }
    }
    val mailbox = remember(source, folder) {
        if (folder == MailFolder.INBOX) source else source?.sourceFor(folder)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        if (!ready) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else if (source == null) {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(if (failed) R.string.carluz_google_gmail_error else R.string.cajuz_personal_mail_empty))
                TextButton(onClick = onOpenGoogleSettings) { Text(stringResource(R.string.cajuz_google_integrations)) }
            }
        } else {
            CajuzMailFolderTabs(folder, reducedMotion, ::chooseFolder)
            if (mailbox != null) key(mailbox) {
                val motion = homeSectionSlideModifier(slide, MailFolderSlide::direction, true, !reducedMotion) {
                    if (slide === it) slide = null
                }
                Box(Modifier.fillMaxSize().clipToBounds().swipeHomeSections(true) { step ->
                    mailFolderOrder.getOrNull(mailFolderOrder.indexOf(folder) + step)?.let(::chooseFolder)
                }) {
                    Box(Modifier.fillMaxSize().then(motion)) {
                        InboxPane(mailbox, bottomPadding, contactsPermission, folder == MailFolder.SENT,
                            profile = accountScope, onOpenGoogleSettings = onOpenGoogleSettings,
                            requestedThread = laterThreadId.takeIf { folder == MailFolder.LATER }, onRequestedOpened = onLaterOpened)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CajuzGmailContactSettings() {
    val context = LocalContext.current.applicationContext
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var granted by remember { mutableStateOf(hasMailContactPermission(context)) }
    LaunchedEffect(lifecycle) {
        if (lifecycle.isAtLeast(Lifecycle.State.RESUMED)) granted = hasMailContactPermission(context)
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    if (!granted) TextButton(onClick = { request.launch(Manifest.permission.READ_CONTACTS) }) {
        Text(stringResource(R.string.cajuz_mail_contact_photos))
    }
}

@Composable
internal fun InboxPane(source: MailSource, bottomPadding: Dp, showContactPhotos: Boolean = false, showSentOnly: Boolean = false,
    profile: String = "", onOpenGoogleSettings: () -> Unit = {}, requestedThread: String? = null,
    onRequestedOpened: () -> Unit = {}) {
    var inbox by remember { mutableStateOf<MailInbox?>(null) }
    var issue by remember { mutableStateOf<MailProblem?>(null) }
    var load by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(true) }
    var openedSender by remember { mutableStateOf<String?>(null) }
    var refreshMailOnReturn by remember { mutableStateOf(false) }
    var composeDraft by remember { mutableStateOf(false) }
    val google = source as? GoogleGmailSource
    val mutationScope = rememberCoroutineScope()
    var mutating by remember { mutableStateOf(false) }
    var mutationError by remember { mutableStateOf(false) }
    var confirmTrash by remember { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    var laterSaved by remember(source) { mutableStateOf(setOf<String>()) }
    LaunchedEffect(openedSender, refreshMailOnReturn) {
        if (openedSender == null && refreshMailOnReturn) {
            refreshMailOnReturn = false
            load++
        }
    }
    val inboxScroll = rememberLazyListState()
    var searching by remember { mutableStateOf(false) }
    var focusSearchOnOpen by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val searchKeyboard = LocalSoftwareKeyboardController.current
    var query by remember { mutableStateOf("") }
    LaunchedEffect(searching) { if (searching) inboxScroll.scrollToItem(0) }
    val offline = source as? CachedImapMailSource
    var onlineSnapshot by remember { mutableStateOf<MailInbox?>(null) }
    LaunchedEffect(onlineSnapshot) {
        onlineSnapshot?.let { offline?.downloadRecent(it) }
    }
    val mailLifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val googleActive = source is GoogleGmailSource && mailLifecycle.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(load, source, googleActive) {
        if (source is GoogleGmailSource && !googleActive) {
            refreshing = false
            return@LaunchedEffect
        }
        suspend fun sync(visible: Boolean) {
            if (visible) refreshing = true
            try {
                if (inbox == null) inbox = google?.cachedInbox() ?: offline?.cachedInbox()
                val fresh = source.inbox(load > 0 || !visible)
                if (inbox?.binding != fresh.binding) { openedSender = null; searching = false; query = "" }
                val previous = inbox
                val atTop = inboxScroll.firstVisibleItemIndex == 0 && inboxScroll.firstVisibleItemScrollOffset < 16
                val newTop = previous != null && fresh.items.firstOrNull()?.id != previous.items.firstOrNull()?.id
                if (newTop && atTop && openedSender == null && !searching) inboxScroll.requestScrollToItem(0)
                if (previous !== fresh) inbox = fresh
                onlineSnapshot = fresh
                issue = null
            }
            catch (e: CancellationException) { throw e }
            catch (e: MailException) {
                if (e.problem == MailProblem.AUTH || e.problem == MailProblem.ACCESS) {
                    inbox = null; openedSender = null; onlineSnapshot = null
                }
                issue = e.problem
            }
            catch (_: Exception) { issue = MailProblem.NETWORK }
            finally { refreshing = false }
        }
        sync(true)
        // Only an active Gmail screen polls; no Google or WhatsApp traffic while paused.
        while (googleActive) {
            delay(if (issue == null) 20_000L else 60_000L)
            sync(false)
        }
    }
    val snapshot = inbox
    val groups = remember(snapshot, showSentOnly) { mailConversations(snapshot?.items.orEmpty(), showSentOnly) }
    LaunchedEffect(requestedThread, snapshot, refreshing) {
        if (requestedThread != null && snapshot != null) {
            val wanted = "gmail-thread:$requestedThread"
            if (groups.any { it.key == wanted }) {
                openedSender = wanted
                onRequestedOpened()
            } else if (!refreshing) onRequestedOpened()
        }
    }
    val thread = groups.firstOrNull { it.key == openedSender }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val yesterday = stringResource(R.string.chat_yesterday)
    val unknown = stringResource(R.string.cajuz_mail_unknown_sender)

    if (thread != null && snapshot != null) {
        key(snapshot.binding, thread.key) {
            Dialog(onDismissRequest = {}, properties = DialogProperties(
                usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnBackPress = false,
            )) {
                Box(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface)
                    .windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
                    MailHistory(thread, snapshot.binding, source, 0.dp, onBack = { openedSender = null },
                        onSent = { refreshMailOnReturn = true }, showContactPhotos = showContactPhotos,
                        threadAction = if (google != null && (google.canArchive || google.canRestore)) {
                            {
                                if (!mutating) {
                                    mutating = true; mutationError = false
                                    val threadId = thread.latest.threadId
                                    mutationScope.launch {
                                        try {
                                            google.setArchived(snapshot.binding, requireNotNull(threadId), google.canArchive)
                                            inbox = google.inbox(true)
                                            openedSender = null
                                        } catch (e: CancellationException) { throw e }
                                        catch (_: Exception) { mutationError = true; load++ }
                                        finally { mutating = false }
                                    }
                                }
                            }
                        } else null, archiveAction = google?.canArchive == true,
                        trashAction = if (google?.canTrash == true) { { confirmTrash = true } } else null,
                        laterAction = if (google?.canMarkLater == true) {
                            {
                                if (!mutating) {
                                    val id = thread.latest.threadId
                                    if (id != null) {
                                        val enabled = !google.isLaterFolder && id !in laterSaved
                                        mutating = true; mutationError = false
                                        mutationScope.launch {
                                            try {
                                                google.setLater(snapshot.binding, id, enabled)
                                                laterSaved = if (enabled) laterSaved + id else laterSaved - id
                                                android.widget.Toast.makeText(context, if (enabled) R.string.cajuz_google_later_saved else R.string.cajuz_google_later_removed,
                                                    android.widget.Toast.LENGTH_SHORT).show()
                                                if (!enabled && google.isLaterFolder) {
                                                    inbox = google.cachedInbox(); openedSender = null
                                                }
                                            } catch (e: CancellationException) { throw e }
                                            catch (_: Exception) { mutationError = true }
                                            finally { mutating = false }
                                        }
                                    }
                                }
                            }
                        } else null,
                        laterSelected = google?.isLaterFolder == true || thread.latest.threadId in laterSaved,
                        taskProfile = profile, onOpenGoogleSettings = onOpenGoogleSettings,
                        mutationBusy = mutating, mutationError = mutationError)
                }
                if (confirmTrash && google != null) AlertDialog(
                    onDismissRequest = { confirmTrash = false },
                    title = { Text(stringResource(R.string.cajuz_google_trash_confirm)) },
                    confirmButton = { TextButton(onClick = {
                        confirmTrash = false
                        if (!mutating) {
                            mutating = true; mutationError = false
                            mutationScope.launch {
                                try {
                                    google.trash(snapshot.binding, requireNotNull(thread.latest.threadId))
                                    inbox = google.inbox(true)
                                    openedSender = null
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { mutationError = true; load++ }
                                finally { mutating = false }
                            }
                        }
                    }) { Text(stringResource(R.string.cajuz_google_trash)) } },
                    dismissButton = { TextButton(onClick = { confirmTrash = false }) { Text(stringResource(R.string.common_cancel)) } }
                )
            }
        }
        return
    }
    if (composeDraft && google != null) GoogleNewDraftDialog(google,
        onClose = { composeDraft = false },
        onSaved = { composeDraft = false; load++ }, profile = profile)
    BackHandler(enabled = searching) { searching = false; query = "" }
    var indexedBodies by remember(source, snapshot, searching) { mutableStateOf<Map<String, String>?>(null) }
    LaunchedEffect(source, snapshot, searching) {
        indexedBodies = if (searching && snapshot != null && offline != null)
            offline.localSearchBodies(snapshot.binding, snapshot.items.map { it.id }) else emptyMap()
    }
    // A previous account / inbox's body index is released together with this keyed mailbox.
    val visible = remember(groups, query, indexedBodies) {
        filterMailConversations(groups, query, indexedBodies.orEmpty())
    }
    Box(Modifier.fillMaxSize()) {
        CajuzPullRefreshBox(refreshing, !refreshing, { load++ }, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize().testTag("cajuz-mail-inbox"), state = inboxScroll,
                contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + if (google != null && groups.isNotEmpty()) 152.dp else 82.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (searching) item(key = "mail-search") {
                    OutlinedTextField(query, { query = it.take(200) },
                        Modifier.fillMaxWidth().focusRequester(searchFocus).testTag("cajuz-mail-search-field"),
                        placeholder = { Text(stringResource(R.string.cajuz_mail_search)) },
                        trailingIcon = { IconButton(onClick = { searching = false; query = "" }) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.common_cancel))
                        } }, shape = CircleShape, singleLine = true)
                    LaunchedEffect(focusSearchOnOpen) {
                        if (focusSearchOnOpen) {
                            searchFocus.requestFocus()
                            searchKeyboard?.show()
                            focusSearchOnOpen = false
                        }
                    }
                }
                issue?.let { p -> item {
                    val offlineCopy = p == MailProblem.NETWORK && snapshot != null && (offline != null || google != null)
                    Text(stringResource(if (offlineCopy) R.string.cajuz_mail_cached_only else mailProblemRes(p)),
                        modifier = Modifier.padding(12.dp), color = if (offlineCopy)
                            MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                } }
                if (snapshot?.items.isNullOrEmpty() && !refreshing && issue == null) item {
                    Text(stringResource(R.string.cajuz_mail_empty), modifier = Modifier.padding(12.dp))
                }
                if (searching && query.isNotBlank() && visible.isEmpty() && indexedBodies != null && !refreshing && snapshot != null) item {
                    Text(stringResource(R.string.cajuz_mail_no_matches), Modifier.padding(12.dp))
                }
                items(visible, key = { it.key }) { group ->
                    val name = group.name.ifBlank { unknown }
                    MailListRow(mailInitials(name), name,
                        group.latest.subject.ifBlank { stringResource(R.string.cajuz_mail_no_subject) },
                        mailShortDate(group.latest.timestampMillis, zone, today, yesterday), group.unreadCount,
                        address = group.address?.takeIf { it != name },
                        contactAddress = group.address, showContactPhotos = showContactPhotos,
                        preview = group.latest.snippet,
                        onClick = { openedSender = group.key })
                }
            }
        }
        if (!searching && google != null) {
            CajuzFab(onClick = { composeDraft = true },
                modifier = Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottomPadding, if (groups.isNotEmpty()) 1 else 0)
                    .testTag("cajuz-mail-new-draft-fab")) {
                Icon(androidx.compose.material.icons.Icons.Rounded.Add, stringResource(R.string.cajuz_google_new_draft))
            }
        }
        if (!searching && groups.isNotEmpty()) {
            CajuzFab(onClick = { searching = true; query = ""; focusSearchOnOpen = true },
                modifier = Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottomPadding)
                    .testTag("cajuz-mail-search-fab")) {
                Icon(Icons.Rounded.Search, stringResource(R.string.cajuz_mail_search))
            }
        }
    }
}

private fun mailInitials(name: String): String = name.trim().split(Regex("\\s+")).take(2).joinToString("") {
    it.take(it.offsetByCodePoints(0, minOf(it.codePointCount(0, it.length), 1)))
}.uppercase()

@Composable
internal fun MailHistory(
    thread: MailConversation,
    binding: String,
    source: MailSource,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onSent: () -> Unit = {},
    showContactPhotos: Boolean = false,
    threadAction: (() -> Unit)? = null,
    trashAction: (() -> Unit)? = null,
    laterAction: (() -> Unit)? = null,
    laterSelected: Boolean = false,
    taskProfile: String = "",
    onOpenGoogleSettings: () -> Unit = {},
    archiveAction: Boolean = true,
    mutationBusy: Boolean = false,
    mutationError: Boolean = false,
) {
    val messages = thread.messages
    val scroll = rememberLazyListState()
    val cache = remember(binding, thread.key) { mutableStateMapOf<String, String>() }
    val persistedMailbox = source as? CachedImapMailSource
    val gmail = (persistedMailbox?.online ?: source as? ImapMailSource)?.takeIf { it.canReply }
    var expandedId by remember(binding, thread.key) { mutableStateOf<String?>(null) }
    var forwarding by remember(binding, thread.key) { mutableStateOf<MailHeader?>(null) }
    var taskTarget by remember(binding, thread.key) { mutableStateOf<MailHeader?>(null) }
    val actionScope = rememberCoroutineScope()
    var loadingForward by remember(binding, thread.key) { mutableStateOf(false) }
    var forwardError by remember(binding, thread.key) { mutableStateOf(false) }
    val googleSource = source as? GoogleGmailSource
    var replyTo by remember(binding, thread.key) { mutableStateOf<MailHeader?>(null) }
    var sending by remember(binding, thread.key) { mutableStateOf(false) }
    val sent = remember(binding, thread.key) { mutableStateListOf<String>() }
    val colors = LocalWaColors.current
    val uncertain = remember(binding, thread.key) { mutableStateMapOf<String, Boolean>() }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val yesterday = stringResource(R.string.chat_yesterday)
    fun closeHistory() {
        if (!sending) when {
            replyTo != null -> replyTo = null
            expandedId != null -> expandedId = null
            else -> onBack()
        }
    }
    BackHandler { closeHistory() }
    LaunchedEffect(expandedId) {
        val index = messages.indexOfFirst { it.id == expandedId }
        if (index >= 0) scroll.scrollToItem(index + sent.size)
    }
    LaunchedEffect(sent.size) {
        if (sent.isNotEmpty()) scroll.scrollToItem(0)
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(colors.appSurface).padding(vertical = 4.dp).testTag("cajuz-mail-chat-header"),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { closeHistory() }, enabled = !sending) {
                Icon(Icons.Rounded.ArrowBack, stringResource(R.string.cajuz_mail_back), tint = colors.textPrimary)
            }
            MailContactAvatar(thread.address, mailInitials(thread.name), showContactPhotos, 38.dp)
            Column(Modifier.weight(1f).padding(start = 10.dp, end = 12.dp)) {
                Text(thread.name.ifBlank { stringResource(R.string.cajuz_mail_unknown_sender) },
                    style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                thread.address?.let { address ->
                    Text(address, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (threadAction != null || trashAction != null || googleSource != null || laterAction != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (threadAction != null) IconButton(enabled = !mutationBusy && !sending, onClick = threadAction) {
                    Icon(if (archiveAction) Icons.Rounded.Archive else Icons.Rounded.Unarchive,
                        stringResource(if (archiveAction) R.string.cajuz_google_archive else R.string.cajuz_google_restore))
                }
                if (trashAction != null) IconButton(enabled = !mutationBusy && !sending, onClick = trashAction) {
                    Icon(Icons.Rounded.Delete, stringResource(R.string.cajuz_google_trash))
                }
                if (googleSource != null && !googleSource.isDraftFolder) {
                    IconButton(enabled = !loadingForward && !sending && !mutationBusy, onClick = {
                        val target = messages.firstOrNull { it.id == expandedId } ?: thread.latest
                        loadingForward = true; forwardError = false
                        actionScope.launch {
                            try {
                                if (!cache.containsKey(target.id)) cache[target.id] = source.read(binding, target.id)
                                forwarding = target
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { forwardError = true }
                            finally { loadingForward = false }
                        }
                    }) { Icon(Icons.Rounded.Forward, stringResource(R.string.cajuz_google_forward_draft)) }
                    if (taskProfile.isNotBlank()) IconButton(enabled = !sending && !mutationBusy, onClick = {
                        taskTarget = messages.firstOrNull { it.id == expandedId } ?: thread.latest
                    }) { Icon(Icons.Rounded.TaskAlt, stringResource(R.string.cajuz_google_task)) }
                }
                if (laterAction != null) IconButton(enabled = !mutationBusy && !sending, onClick = laterAction) {
                    Icon(Icons.Rounded.Schedule, stringResource(if (laterSelected) R.string.cajuz_google_later_done else R.string.cajuz_google_later),
                        tint = if (laterSelected) colors.accentGreen else colors.textPrimary)
                }
            }
            if (mutationBusy || loadingForward) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (mutationError || forwardError) Text(stringResource(R.string.cajuz_google_action_error), color = MaterialTheme.colorScheme.error)
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).testTag("cajuz-mail-history"),
            state = scroll,
            contentPadding = PaddingValues(bottom = bottomPadding + 12.dp),
        ) {
            itemsIndexed(sent.asReversed(), key = { index, _ -> "out:${sent.lastIndex - index}" }) { _, text ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(stringResource(R.string.cajuz_mail_sent), style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary)
                    MailBodyText(text)
                }
                HorizontalDivider(color = colors.textSecondary.copy(alpha = 0.15f))
            }
            items(messages, key = { "in:${it.id}" }) { message ->
                val expanded = expandedId == message.id
                val date = mailShortDate(message.timestampMillis, zone, today, yesterday)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 54.dp)
                        .clickable(enabled = !sending) {
                            expandedId = if (expanded) null else message.id
                            replyTo = null
                        }.testTag("cajuz-mail-message-row").padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(message.subject.ifBlank { stringResource(R.string.cajuz_mail_no_subject) },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (message.seen) FontWeight.Medium else FontWeight.Bold,
                            color = if (expanded) colors.accentGreen else colors.textPrimary,
                            maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                        if (message.threadId != null && message.sender.isNotBlank()) Text(message.sender,
                            style = MaterialTheme.typography.labelSmall, color = colors.textSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (message.outgoing) Text(stringResource(R.string.cajuz_mail_folder_sent),
                            style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    }
                    if (date.isNotEmpty()) Text(date, Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    if (!expanded) Icon(Icons.Rounded.ArrowDropDown, null, tint = colors.textSecondary)
                }
                if (expanded) {
                    var issue by remember { mutableStateOf<MailProblem?>(null) }
                    var attempt by remember { mutableIntStateOf(0) }
                    LaunchedEffect(binding, message.id, attempt) {
                        if (cache.containsKey(message.id)) return@LaunchedEffect
                        issue = null
                        try { cache[message.id] = source.read(binding, message.id) }
                        catch (e: CancellationException) { throw e }
                        catch (e: MailException) { issue = e.problem }
                        catch (_: Exception) { issue = MailProblem.NETWORK }
                    }
                    val wire = cache[message.id]
                    val body = remember(wire) { wire?.let(::decodeFormattedMail) }
                    Column(Modifier.fillMaxWidth().testTag("cajuz-mail-expanded-message")) {
                        when {
                            body?.html != null -> FormattedMailBody(body.html)
                            body != null -> Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                                MailBodyText(body.plain.ifBlank { stringResource(R.string.cajuz_mail_no_text) })
                            }
                            issue != null -> Column(Modifier.padding(horizontal = 16.dp)) {
                                Text(stringResource(mailProblemRes(issue!!)), color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.cajuz_mail_retry)) }
                            }
                            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                        if (!message.outgoing && gmail != null && replyTo == null && uncertain[message.id] != true) {
                            TextButton(onClick = { replyTo = message }, enabled = !sending,
                                modifier = Modifier.align(Alignment.End).padding(end = 8.dp)) {
                                Text(stringResource(R.string.cajuz_mail_reply))
                            }
                        }
                        if (uncertain[message.id] == true) Text(stringResource(R.string.cajuz_mail_send_uncertain),
                            Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider(color = colors.textSecondary.copy(alpha = 0.15f))
            }
        }
        val task = taskTarget
        if (task != null && googleSource != null && taskProfile.isNotBlank()) {
            GoogleMailTaskDialog(taskProfile, googleSource.googleOwner, task, cache[task.id]?.let(::decodeFormattedMail)?.plain,
                onClose = { taskTarget = null }, onOpenGoogleSettings = { taskTarget = null; onBack(); onOpenGoogleSettings() })
        }
        val forward = forwarding
        if (forward != null && source is GoogleGmailSource) {
            val originalBody = cache[forward.id]?.let(::decodeFormattedMail)?.plain.orEmpty()
            GoogleNewDraftDialog(source, onClose = { forwarding = null },
                onSaved = { forwarding = null; onSent() }, profile = taskProfile,
                initialSubject = ("Fwd: " + forward.subject).replace(Regex("[\\r\\n]"), " ").take(300),
                initialBody = ("\n\n---------- " + forward.sender + " ----------\n" + originalBody).take(24_000))
        }
        val original = replyTo
        if (original != null && gmail != null && uncertain[original.id] != true) key(binding, original.id) {
            GmailReplyBar(gmail, binding, original, drafts = persistedMailbox?.replyDrafts, explicitReply = replyTo != null, onDismiss = { replyTo = null },
                onSendingChanged = { sending = it },
                onAccepted = { text -> sent.add(text); replyTo = null; expandedId = null; onSent() },
                onUncertain = { uncertain[original.id] = true; replyTo = null })
        }
    }
}

@Composable
private fun MailListRow(
    initials: String?,
    title: String,
    subtitle: String?,
    time: String,
    unreadCount: Int,
    address: String?,
    contactAddress: String?,
    showContactPhotos: Boolean,
    preview: String? = null,
    onClick: () -> Unit,
) {
    val colors = LocalWaColors.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.appSurface).heightIn(min = 48.dp)
        .clickable(onClick = onClick).testTag("cajuz-mail-conversation-card").padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (initials != null) {
            MailContactAvatar(contactAddress, initials, showContactPhotos, 54.dp)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge,
                color = colors.textPrimary, fontWeight = if (unreadCount > 0) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            address?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            preview?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (time.isNotEmpty() || unreadCount > 0) Column(
            Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (time.isNotEmpty()) Text(time, style = MaterialTheme.typography.labelSmall,
                color = if (unreadCount > 0) colors.accentGreen else colors.textSecondary)
            if (unreadCount > 0) Badge(containerColor = colors.pillActiveBg, contentColor = colors.pillActiveText) {
                Text(unreadCount.toString())
            }
        }
    }
}

internal fun mailFolderRes(folder: MailFolder): Int = when (folder) {
    MailFolder.INBOX -> R.string.cajuz_mail_folder_inbox
    MailFolder.SENT -> R.string.cajuz_mail_folder_sent
    MailFolder.SPAM -> R.string.cajuz_mail_folder_spam
    MailFolder.TRASH -> R.string.cajuz_mail_folder_trash
    MailFolder.DRAFT -> R.string.cajuz_google_drafts
    MailFolder.ARCHIVED -> R.string.cajuz_google_archived
    MailFolder.LATER -> R.string.cajuz_google_later
}

private fun mailProblemRes(problem: MailProblem): Int = when (problem) {
    MailProblem.AUTH -> R.string.cajuz_mail_auth_error
    MailProblem.ACCESS -> R.string.cajuz_mail_access_error
    MailProblem.CONFIG -> R.string.cajuz_mail_config_error
    MailProblem.NETWORK -> R.string.cajuz_mail_network_error
    MailProblem.TOO_LARGE -> R.string.cajuz_mail_large_error
    MailProblem.STALE -> R.string.cajuz_mail_stale_error
    MailProblem.FOLDER -> R.string.cajuz_mail_folder_unavailable
    MailProblem.BODY_NOT_DOWNLOADED -> R.string.cajuz_mail_body_not_downloaded
}

private val mailUrlToken = Regex("""https?://[^\s<>]{1,3000}""", RegexOption.IGNORE_CASE)

@Composable
private fun MailBodyText(body: String) {
    val uriHandler = LocalUriHandler.current
    val linkColor = LocalWaColors.current.accentGreen
    val rendered = remember(body, linkColor, uriHandler) {
        val text = unwrapMailLinks(body)
        buildAnnotatedString {
            var cursor = 0
            mailUrlToken.findAll(text).take(80).forEach { match ->
                val raw = match.value.trimEnd('.', ',', ';', ')', ']', '!', '?')
                val url = mailWebLink(raw) ?: return@forEach
                val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return@forEach
                append(text.substring(cursor, match.range.first))
                val start = length
                append(if (raw.length > 50) "$host/…" else raw)
                addLink(LinkAnnotation.Url(url, TextLinkStyles(style = SpanStyle(
                    color = linkColor, textDecoration = TextDecoration.Underline,
                )), LinkInteractionListener { runCatching { uriHandler.openUri(url) } }), start, length)
                cursor = match.range.first + raw.length
            }
            append(text.substring(cursor))
        }
    }
    Text(rendered, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun FormattedMailBody(html: String) {
    val uriHandler = rememberUpdatedState(LocalUriHandler.current)
    var showImages by remember(html) { mutableStateOf(false) }
    val document = remember(html, showImages) { mobileMailDocument(html, showImages) }
    if (!showImages && html.contains("data-mail-image=")) {
        TextButton(onClick = { showImages = true }) { Text(stringResource(R.string.cajuz_google_show_images)) }
    }
    androidx.compose.runtime.key(document) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(android.graphics.Color.WHITE)
                    isHorizontalScrollBarEnabled = false
                    isVerticalScrollBarEnabled = false
                    overScrollMode = android.view.View.OVER_SCROLL_NEVER
                    settings.javaScriptEnabled = false
                    settings.domStorageEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.textZoom = 100
                    settings.blockNetworkLoads = !showImages
                    settings.loadsImagesAutomatically = showImages
                    android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                    settings.setSupportMultipleWindows(false)
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            // Let the conversation own vertical scrolling after the HTML lays out.
                            view.requestLayout()
                        }
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            if (request.isForMainFrame && request.hasGesture()) {
                                mailWebLink(request.url.toString())?.let { url ->
                                    runCatching { uriHandler.value.openUri(url) }
                                }
                            }
                            return true
                        }
                    }
                    loadDataWithBaseURL(null, document, "text/html", "UTF-8", null)
                }
            },
            modifier = Modifier.fillMaxWidth().wrapContentHeight().heightIn(min = 32.dp)
                .testTag("cajuz-mail-html-content"),
            onRelease = { view -> view.stopLoading(); view.destroy() },
        )
    }
}

@Composable
private fun MailContactAvatar(address: String?, initials: String, allowed: Boolean, size: Dp) {
    val context = LocalContext.current.applicationContext
    val colors = LocalWaColors.current
    var photo by remember(context, address, allowed) { mutableStateOf<Uri?>(null) }
    LaunchedEffect(context, address, allowed) {
        if (allowed && address != null) {
            photo = withContext(Dispatchers.IO) { findMailContactPhoto(context, address) }
        }
    }
    Box(Modifier.size(size).clip(CircleShape).background(colors.pillActiveBg), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Person, contentDescription = null, tint = colors.pillActiveText, modifier = Modifier.size(size * 0.58f))
        photo?.let {
            AsyncImage(model = it, contentDescription = null, modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop)
        }
    }
}
