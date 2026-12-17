package com.wa.beastclient.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.domain.mail.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
internal fun rememberInboxLaterMail(profile: String, generation: Long, active: Boolean): List<MailConversation> {
    val context = LocalContext.current
    val app = context.applicationContext
    val activity = context.googleActivity()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var items by remember(profile, generation) { mutableStateOf<List<MailConversation>>(emptyList()) }
    val running = active && profile.isNotBlank() && activity != null && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(profile, generation, running) {
        if (!running || activity == null) {
            items = emptyList()
        } else {
            val binding = GoogleOwnerBinding(app, profile)
            try {
                val config = binding.settings()
                if (config == null || GoogleModule.GMAIL !in config.modules) {
                    items = emptyList()
                } else {
                    val owner = config.owner
                    val auth = GoogleAccess(activity)
                    val source = GoogleGmailSource(owner, access = {
                        val current = binding.settings()
                        if (current?.owner?.subject != owner.subject || GoogleModule.GMAIL !in current.modules)
                            throw MailException(MailProblem.AUTH)
                        try { auth.verified(auth.request(GoogleModule.GMAIL, owner), owner) }
                        catch (e: CancellationException) { throw e }
                        catch (_: GoogleIdentityException) { throw MailException(MailProblem.AUTH) }
                        catch (_: java.io.IOException) { throw MailException(MailProblem.NETWORK) }
                        catch (_: Exception) { throw MailException(MailProblem.AUTH) }
                    }, folder = MailFolder.LATER, diskFor = { folder -> OfflineMailCache(app, profile, owner.subject, folder) })
                    items = mailConversations(source.cachedInbox()?.items.orEmpty())
                    while (true) {
                        try { items = mailConversations(source.inbox(true).items) }
                        catch (e: CancellationException) { throw e }
                        catch (e: MailException) {
                            if (e.problem == MailProblem.AUTH || e.problem == MailProblem.ACCESS) items = emptyList()
                        }
                        delay(20_000)
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { items = emptyList() }
        }
    }
    return if (running) items else emptyList()
}

@Composable
internal fun CajuzLaterMailRow(item: MailConversation, motion: Modifier, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().then(motion).clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Rounded.Mail, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.latest.subject, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.cajuz_google_later), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}
