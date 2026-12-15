package com.wa.beastclient.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.mail.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import java.time.ZoneId

private const val CFS_MAILBOX = "cfs"

@Composable
internal fun CajuzMailScreen(
    accountScope: String,
    generation: Long,
    enabled: Boolean,
    bottomPadding: Dp,
    onConnectCfs: () -> Unit,
) {
    if (!enabled || accountScope.isBlank()) return
    key(accountScope, generation) {
        MailboxContent(accountScope, generation, bottomPadding, onConnectCfs)
    }
}

@Composable
private fun MailboxContent(accountScope: String, generation: Long, bottomPadding: Dp, onConnectCfs: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val vault = remember(context, accountScope) { MailAccountVault(context, accountScope) }
    val school = rememberCfsConnection(accountScope, generation)
    var accounts by remember { mutableStateOf<List<ImapAccount>>(emptyList()) }
    var vaultReady by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(CFS_MAILBOX) }
    var addAccount by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var storageError by remember { mutableStateOf(false) }
    var addIssue by remember { mutableStateOf<MailProblem?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(vault) {
        try { accounts = withContext(Dispatchers.IO) { vault.load() }; vaultReady = true }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { storageError = true }
    }
    val manual = accounts.firstOrNull { it.id == selected }
    val source = remember(selected, school, manual) {
        if (selected == CFS_MAILBOX) school?.let { SchoolMailSource(it) } else manual?.let { ImapMailSource(it) }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected == CFS_MAILBOX, { selected = CFS_MAILBOX }, { Text(stringResource(R.string.cajuz_mail_cfs)) }, shape = CircleShape)
                accounts.forEach { item ->
                    FilterChip(selected == item.id, { selected = item.id }, { Text(item.address, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.widthIn(max = 236.dp), shape = CircleShape)
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.cajuz_mail_accounts))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.cajuz_mail_add)) },
                        enabled = vaultReady && !busy && accounts.size < 16,
                        onClick = { menuOpen = false; addIssue = null; addAccount = true })
                    if (manual != null) DropdownMenuItem(text = { Text(stringResource(R.string.cajuz_mail_remove)) },
                        enabled = !busy,
                        onClick = { menuOpen = false; removing = true })
                }
            }
        }
        if (storageError) {
            Text(stringResource(R.string.cajuz_mail_storage_error), color = MaterialTheme.colorScheme.error)
        }
        if (source == null && selected == CFS_MAILBOX) {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.cajuz_mail_link_cfs))
                TextButton(onClick = onConnectCfs) { Text(stringResource(R.string.cajuz_cfs_connection_title)) }
            }
        } else if (source != null) key(source) { InboxPane(source, bottomPadding) }
    }
    if (addAccount) {
        var address by remember { mutableStateOf("") }
        var server by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        val candidate = mailAccount(address, server, password)
        AlertDialog(
            onDismissRequest = { if (!busy) addAccount = false },
            title = { Text(stringResource(R.string.cajuz_mail_add)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.cajuz_mail_imap_help))
                    OutlinedTextField(address, { address = it.take(254); addIssue = null }, enabled = !busy,
                        label = { Text(stringResource(R.string.cajuz_mail_address)) }, singleLine = true)
                    OutlinedTextField(server, { server = it.take(253); addIssue = null }, enabled = !busy,
                        label = { Text(stringResource(R.string.cajuz_mail_server)) }, singleLine = true)
                    OutlinedTextField(password, { password = it.take(256); addIssue = null }, enabled = !busy,
                        label = { Text(stringResource(if (address.trim().substringAfterLast('@').lowercase() in
                            setOf("gmail.com", "googlemail.com")) R.string.cajuz_mail_gmail_password
                            else R.string.cajuz_mail_app_password)) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation())
                    addIssue?.let { Text(stringResource(mailProblemRes(it)), color = MaterialTheme.colorScheme.error) }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = candidate != null && !busy, onClick = {
                    val account = candidate ?: return@TextButton
                    if (busy) return@TextButton
                    busy = true
                    scope.launch {
                        try {
                            ImapMailSource(account).inbox(refresh = false)
                            val list = accounts.filterNot { it.id == account.id } + account
                            withContext(Dispatchers.IO) { vault.save(list) }
                            accounts = list; selected = account.id; addAccount = false
                        } catch (e: CancellationException) { throw e }
                        catch (e: MailException) { addIssue = e.problem }
                        catch (_: Exception) { addIssue = MailProblem.CONFIG }
                        finally { busy = false }
                    }
                }) { Text(stringResource(R.string.cajuz_cfs_connect)) }
            },
            dismissButton = {
                TextButton(onClick = { addAccount = false }, enabled = !busy) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }
    if (removing && manual != null) AlertDialog(
        onDismissRequest = { if (!busy) removing = false },
        title = { Text(stringResource(R.string.cajuz_mail_remove)) },
        text = { Text(manual.address) },
        confirmButton = { TextButton(enabled = !busy, onClick = {
            if (busy) return@TextButton
            busy = true
            scope.launch {
                try {
                    val list = accounts.filterNot { it.id == manual.id }
                    withContext(Dispatchers.IO) { vault.save(list) }
                    accounts = list; selected = CFS_MAILBOX; removing = false
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { storageError = true; removing = false }
                finally { busy = false }
            }
        }) { Text(stringResource(R.string.cajuz_mail_remove)) } },
        dismissButton = { TextButton(enabled = !busy, onClick = { removing = false }) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
private fun InboxPane(source: MailSource, bottomPadding: Dp) {
    var inbox by remember { mutableStateOf<MailInbox?>(null) }
    var issue by remember { mutableStateOf<MailProblem?>(null) }
    var load by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(true) }
    var openedSender by remember { mutableStateOf<String?>(null) }
    val inboxScroll = rememberLazyListState()
    LaunchedEffect(load) {
        refreshing = true; issue = null
        try {
            val fresh = source.inbox(load > 0)
            if (inbox?.binding != fresh.binding) openedSender = null
            inbox = fresh
        }
        catch (e: CancellationException) { throw e }
        catch (e: MailException) { issue = e.problem }
        catch (_: Exception) { issue = MailProblem.NETWORK }
        finally { refreshing = false }
    }
    val snapshot = inbox
    val groups = remember(snapshot) { mailConversations(snapshot?.items.orEmpty()) }
    val thread = groups.firstOrNull { it.key == openedSender }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val yesterday = stringResource(R.string.chat_yesterday)
    val unknown = stringResource(R.string.cajuz_mail_unknown_sender)
    BackHandler(enabled = thread != null) { openedSender = null }
    if (thread != null && snapshot != null) {
        key(snapshot.binding, thread.key) {
            MailHistory(thread, snapshot.binding, source, bottomPadding, onBack = { openedSender = null })
        }
        return
    }
    CajuzPullRefreshBox(refreshing, !refreshing, { load++ }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("cajuz-mail-inbox"), state = inboxScroll,
            contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + 12.dp)) {
            issue?.let { p -> item {
                Text(stringResource(mailProblemRes(p)), modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
            } }
            if (snapshot?.items.isNullOrEmpty() && !refreshing && issue == null) item {
                Text(stringResource(R.string.cajuz_mail_empty), modifier = Modifier.padding(12.dp))
            }
            items(groups, key = { it.key }) { group ->
                val name = group.name.ifBlank { unknown }
                val initials = name.split(Regex("\\s+")).take(2).joinToString("") {
                    // Preserve supplementary Unicode characters at the start of a name.
                    it.take(it.offsetByCodePoints(0, minOf(it.codePointCount(0, it.length), 1)))
                }.uppercase()
                MailListRow(initials, name,
                    group.latest.subject.ifBlank { stringResource(R.string.cajuz_mail_no_subject) },
                    mailShortDate(group.latest.timestampMillis, zone, today, yesterday), group.unreadCount,
                    address = group.address?.takeIf { it != name },
                    onClick = { openedSender = group.key })
            }
        }
    }
}

@Composable
internal fun MailHistory(
    thread: MailConversation,
    binding: String,
    source: MailSource,
    bottomPadding: Dp,
    onBack: () -> Unit,
) {
    val chronology = remember(thread.messages) { thread.messages.asReversed() }
    // Start on the newest item, using ordinary chronological layout so long messages
    // open at their beginning, not at the bottom of their body.
    val scroll = rememberLazyListState(initialFirstVisibleItemIndex = chronology.lastIndex.coerceAtLeast(0))
    val cache = remember(binding, thread.key) { mutableStateMapOf<String, String>() }
    val readers = remember(binding, thread.key) { Semaphore(2) }
    val gmail = (source as? ImapMailSource)?.takeIf { it.canReply }
    var replyTo by remember(binding, thread.key) { mutableStateOf<MailHeader?>(null) }
    var sent by remember(binding, thread.key) { mutableStateOf(false) }
    val uncertain = remember(binding, thread.key) { mutableStateMapOf<String, Boolean>() }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val yesterday = stringResource(R.string.chat_yesterday)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.cajuz_mail_back)) }
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(thread.name.ifBlank { stringResource(R.string.cajuz_mail_unknown_sender) },
                    style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                thread.address?.let { address ->
                    Text(address, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (sent) Text(stringResource(R.string.cajuz_mail_sent), Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        LazyColumn(
            Modifier.weight(1f).testTag("cajuz-mail-history"),
            state = scroll,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
            contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = bottomPadding + 12.dp),
        ) {
            items(chronology, key = { it.id }) { message ->
                var issue by remember { mutableStateOf<MailProblem?>(null) }
                var attempt by remember { mutableIntStateOf(0) }
                LaunchedEffect(binding, message.id, attempt) {
                    if (cache.containsKey(message.id)) return@LaunchedEffect
                    issue = null
                    try { cache[message.id] = readers.withPermit { source.read(binding, message.id) } }
                    catch (e: CancellationException) { throw e }
                    catch (e: MailException) { issue = e.problem }
                    catch (_: Exception) { issue = MailProblem.NETWORK }
                }
                val body = cache[message.id]
                Surface(
                    Modifier.fillMaxWidth().heightIn(min = 118.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(message.subject.ifBlank { stringResource(R.string.cajuz_mail_no_subject) },
                            style = MaterialTheme.typography.titleSmall)
                        val time = mailShortDate(message.timestampMillis, zone, today, yesterday)
                        if (time.isNotBlank()) Text(time, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        when {
                            body != null -> Text(body.ifBlank { stringResource(R.string.cajuz_mail_no_text) },
                                style = MaterialTheme.typography.bodyMedium)
                            issue != null -> {
                                Text(stringResource(mailProblemRes(issue!!)), color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.cajuz_mail_retry)) }
                            }
                            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                        if (gmail != null) {
                            if (uncertain[message.id] == true) Text(stringResource(R.string.cajuz_mail_send_uncertain),
                                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            else TextButton(onClick = { sent = false; replyTo = message }) {
                                Text(stringResource(R.string.cajuz_mail_reply))
                            }
                        }
                    }
                }
            }
        }
    }
    val original = replyTo
    if (original != null && gmail != null) key(binding, original.id) {
        GmailReplyDialog(gmail, binding, original, onDismiss = { replyTo = null },
            onAccepted = { sent = true; replyTo = null },
            onUncertain = { uncertain[original.id] = true; replyTo = null })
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
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).heightIn(min = 48.dp)
        .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (initials != null) {
            Box(Modifier.size(48.dp).background(colors.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Text(initials, color = colors.onSecondaryContainer, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface, fontWeight = if (unreadCount > 0) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            address?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (time.isNotEmpty() || unreadCount > 0) Column(
            Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (time.isNotEmpty()) Text(time, style = MaterialTheme.typography.labelSmall,
                color = if (unreadCount > 0) colors.primary else colors.onSurfaceVariant)
            if (unreadCount > 0) Badge(containerColor = colors.primary, contentColor = colors.onPrimary) {
                Text(unreadCount.toString())
            }
        }
    }
}

private fun mailProblemRes(problem: MailProblem): Int = when (problem) {
    MailProblem.AUTH -> R.string.cajuz_mail_auth_error
    MailProblem.ACCESS -> R.string.cajuz_mail_access_error
    MailProblem.CONFIG -> R.string.cajuz_mail_config_error
    MailProblem.NETWORK -> R.string.cajuz_mail_network_error
    MailProblem.TOO_LARGE -> R.string.cajuz_mail_large_error
    MailProblem.STALE -> R.string.cajuz_mail_stale_error
}
