package com.wa.beastclient.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.HomeFilterChip
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.filterHomeThreads
import com.wa.beastclient.ui.searchContactsWithoutChat
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.delay

internal data class CajuzSearchResults(
    val chats: List<ChatEntity> = emptyList(),
    val contacts: List<ContactEntity> = emptyList(),
    val messages: List<MessageEntity> = emptyList()
) {
    val hasRows: Boolean get() = chats.isNotEmpty() || contacts.isNotEmpty() || messages.isNotEmpty()
}

internal fun searchIdentity(jid: String) = jid.trim().substringBefore('@').substringBefore(':')

internal fun cajuzSearchProtectedIdentities(lockedIds: Iterable<String>, lidToPn: Map<String, String>): Set<String> {
    val locked = lockedIds.mapTo(hashSetOf(), ::searchIdentity).apply { remove("") }
    if (locked.isEmpty() || lidToPn.isEmpty()) return locked
    val neighbors = HashMap<String, MutableList<String>>()
    lidToPn.forEach { (lid, pn) ->
        val l = searchIdentity(lid)
        val p = searchIdentity(pn)
        if (l.isNotEmpty() && p.isNotEmpty() && l != p) {
            neighbors.getOrPut(l, ::mutableListOf).add(p)
            neighbors.getOrPut(p, ::mutableListOf).add(l)
        }
    }
    val pending = ArrayDeque(locked)
    while (pending.isNotEmpty()) {
        val key = pending.removeFirst()
        for (next in neighbors[key].orEmpty()) if (locked.add(next)) pending.addLast(next)
    }
    return locked
}

internal fun isCajuzSearchProtected(jid: String, lockedIds: Iterable<String>, lidToPn: Map<String, String>): Boolean =
    searchIdentity(jid) in cajuzSearchProtectedIdentities(lockedIds, lidToPn)

internal fun CajuzSearchResults.withoutProtected(locked: Set<String>): CajuzSearchResults =
    CajuzSearchResults(
        chats = chats.filterNot { it.isLocked || searchIdentity(it.jid) in locked },
        contacts = contacts.filterNot { searchIdentity(it.jid) in locked },
        messages = messages.filterNot { searchIdentity(it.chatJid) in locked }
    )

internal fun buildCajuzSearchResults(
    query: String,
    chats: List<ChatEntity>,
    contacts: List<ContactEntity>,
    hits: List<MessageEntity>,
    lidToPn: Map<String, String>
): CajuzSearchResults {
    if (query.isBlank()) return CajuzSearchResults()
    val locked = cajuzSearchProtectedIdentities(chats.filter { it.isLocked }.map { it.jid }, lidToPn)
    val publicChats = chats.filterNot { searchIdentity(it.jid) in locked }
    val publicJids = publicChats.mapTo(hashSetOf()) { it.jid }
    return CajuzSearchResults(
        chats = filterHomeThreads(publicChats, HomeFilterChip.ALL, query, hideLocked = true).take(40),
        contacts = searchContactsWithoutChat(contacts.filterNot { searchIdentity(it.jid) in locked },
            publicJids, query),
        // The DAO already joins current lock state; enforce alias exclusion again here.
        messages = hits.asSequence().filter { it.chatJid in publicJids && searchIdentity(it.chatJid) !in locked }.take(12).toList()
    )
}

@Composable
internal fun rememberCajuzSearchResults(
    viewModel: MainViewModel,
    accountGeneration: Long,
    query: String,
    active: Boolean
): CajuzSearchResults? {
    var results by remember(accountGeneration, query, active) { mutableStateOf<CajuzSearchResults?>(null) }
    LaunchedEffect(accountGeneration, query, active) {
        if (active && query.isNotBlank()) {
            delay(120)
            viewModel.observeCajuzSearch(query).collect {
                if (viewModel.accountGeneration.value == accountGeneration) results = it
            }
        }
    }
    return results
}

internal fun LazyListScope.cajuzSearchRows(visible: CajuzSearchResults, onOpen: (String) -> Unit) {
    if (visible.chats.isNotEmpty()) {
        item(key = "status_search_chats") { SearchGroupHeading(stringResource(R.string.nav_chats)) }
        items(visible.chats, key = { "status_search_chat_${it.jid}" }) {
            SearchResultRow(it.name.ifBlank { searchIdentity(it.jid) }, it.lastMessagePreview) { onOpen(it.jid) }
        }
    }
    if (visible.contacts.isNotEmpty()) {
        item(key = "status_search_contacts") { SearchGroupHeading(stringResource(R.string.home_search_contacts_header)) }
        items(visible.contacts, key = { "status_search_contact_${it.jid}" }) {
            SearchResultRow(it.name, "") { onOpen(it.jid) }
        }
    }
    if (visible.messages.isNotEmpty()) {
        val namesByJid = visible.chats.associate { it.jid to it.name }
        item(key = "status_search_messages") {
            SearchGroupHeading(stringResource(R.string.home_message_matches, visible.messages.size))
        }
        items(visible.messages, key = { "status_search_message_${it.id}" }) {
            SearchResultRow(namesByJid[it.chatJid].orEmpty().ifBlank { searchIdentity(it.chatJid) },
                it.body.ifBlank { it.audioTranscript.orEmpty() }) { onOpen(it.chatJid) }
        }
    }
}

@Composable
private fun SearchGroupHeading(text: String) {
    Text(text, color = LocalWaColors.current.accentGreen, fontWeight = FontWeight.SemiBold,
        fontSize = WuppTextSize.Label, modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp))
}

@Composable
private fun SearchResultRow(title: String, subtitle: String, onClick: () -> Unit) {
    val colors = LocalWaColors.current
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, color = colors.textPrimary, fontWeight = FontWeight.SemiBold,
            fontSize = WuppTextSize.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) Text(subtitle, color = colors.textSecondary,
            fontSize = WuppTextSize.BodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
