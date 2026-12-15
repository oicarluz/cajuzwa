package com.wa.beastclient.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected == CFS_MAILBOX, { selected = CFS_MAILBOX }, { Text(stringResource(R.string.cajuz_mail_cfs)) })
                accounts.forEach { item ->
                    FilterChip(selected == item.id, { selected = item.id }, { Text(item.address, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                }
            }
            if (manual != null) Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.cajuz_mail_accounts)) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.cajuz_mail_remove)) },
                        onClick = { menuOpen = false; removing = true })
                }
            }
            IconButton(onClick = { addIssue = null; addAccount = true }, enabled = vaultReady && !busy && accounts.size < 16) {
                Icon(Icons.Rounded.Add, stringResource(R.string.cajuz_mail_add))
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
                        label = { Text(stringResource(R.string.cajuz_mail_app_password)) }, singleLine = true,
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
    var reading by remember { mutableStateOf<MailHeader?>(null) }
    LaunchedEffect(load) {
        refreshing = true; issue = null
        try { inbox = source.inbox(load > 0) }
        catch (e: CancellationException) { throw e }
        catch (e: MailException) { issue = e.problem }
        catch (_: Exception) { issue = MailProblem.NETWORK }
        finally { refreshing = false }
    }
    val snapshot = inbox
    val header = reading
    BackHandler(enabled = header != null) { reading = null }
    if (snapshot != null && header != null) {
        key(snapshot.binding, header.id) {
            var text by remember { mutableStateOf<String?>(null) }
            var problem by remember { mutableStateOf<MailProblem?>(null) }
            LaunchedEffect(Unit) {
                try { text = source.read(snapshot.binding, header.id) }
                catch (e: CancellationException) { throw e }
                catch (e: MailException) { problem = e.problem }
                catch (_: Exception) { problem = MailProblem.NETWORK }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottomPadding, start = 8.dp, end = 8.dp)) {
                IconButton(onClick = { reading = null }) { Icon(Icons.Rounded.ArrowBack, stringResource(R.string.cajuz_mail_back)) }
                Text(header.subject.ifBlank { stringResource(R.string.cajuz_mail_no_subject) }, style = MaterialTheme.typography.titleLarge)
                Text(header.sender)
                Text(header.date, style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                when {
                    problem != null -> Text(stringResource(mailProblemRes(problem!!)))
                    text == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> Text(text!!.ifBlank { stringResource(R.string.cajuz_mail_no_text) })
                }
            }
        }
        return
    }
    CajuzPullRefreshBox(refreshing, !refreshing, { load++ }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("cajuz-mail-inbox"), contentPadding = PaddingValues(bottom = bottomPadding)) {
            if (snapshot?.address?.isNotBlank() == true) item {
                Text(snapshot.address, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
            issue?.let { p -> item {
                Text(stringResource(mailProblemRes(p)), modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
            } }
            if (snapshot?.items.isNullOrEmpty() && !refreshing && issue == null) item {
                Text(stringResource(R.string.cajuz_mail_empty), modifier = Modifier.padding(12.dp))
            }
            items(snapshot?.items.orEmpty(), key = { it.id }) { item ->
                Column(Modifier.fillMaxWidth().clickable { reading = item }.padding(horizontal = 8.dp, vertical = 10.dp)) {
                    Text(item.sender, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (item.seen) FontWeight.Normal else FontWeight.Bold)
                    Text(item.subject.ifBlank { stringResource(R.string.cajuz_mail_no_subject) }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (item.date.isNotBlank()) Text(item.date, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                HorizontalDivider()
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
