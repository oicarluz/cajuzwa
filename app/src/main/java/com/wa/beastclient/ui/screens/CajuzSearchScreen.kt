package com.wa.beastclient.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.domain.appearance.CAJUZ_SEARCH_TAB_ID
import com.wa.beastclient.ui.HomeFilterChip
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.filterHomeThreads
import com.wa.beastclient.ui.searchContactsWithoutChat
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.delay

internal fun resolveSearchReturnTab(previous: Int, visible: List<Int>): Int =
    previous.takeIf { it != CAJUZ_SEARCH_TAB_ID && it in visible }
        ?: visible.firstOrNull { it != CAJUZ_SEARCH_TAB_ID } ?: 0

internal data class CajuzSearchResults(
    val chats: List<ChatEntity> = emptyList(),
    val contacts: List<ContactEntity> = emptyList(),
    val messages: List<MessageEntity> = emptyList()
)

private fun searchIdentity(jid: String) = jid.substringBefore('@').substringBefore(':')

internal fun buildCajuzSearchResults(
    query: String,
    chats: List<ChatEntity>,
    contacts: List<ContactEntity>,
    hits: List<MessageEntity>,
    lidToPn: Map<String, String>
): CajuzSearchResults {
    if (query.isBlank()) return CajuzSearchResults()
    val locked = chats.asSequence().filter { it.isLocked }.map { searchIdentity(it.jid) }.toHashSet()
    // Match both halves of known phone/LID aliases, including different device suffixes.
    lidToPn.forEach { (lid, pn) ->
        val lidKey = searchIdentity(lid); val pnKey = searchIdentity(pn)
        if (lidKey in locked || pnKey in locked) {
            locked.add(lidKey)
            locked.add(pnKey)
        }
    }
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
internal fun CajuzSearchScreen(
    viewModel: MainViewModel,
    accountGeneration: Long,
    hiddenLockedJids: Set<String>,
    bottomPadding: Dp,
    onOpen: (String) -> Unit
) {
    var query by remember(accountGeneration) { mutableStateOf("") }
    var results by remember(accountGeneration, query) { mutableStateOf<CajuzSearchResults?>(null) }
    LaunchedEffect(accountGeneration, query) {
        if (query.isNotBlank()) {
            delay(120)
            viewModel.observeCajuzSearch(query).collect { if (viewModel.accountGeneration.value == accountGeneration) results = it }
        }
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    fun public(jid: String) = jid !in hiddenLockedJids && searchIdentity(jid) !in hiddenLockedJids
    val colors = LocalWaColors.current
    Column(Modifier.fillMaxSize().imePadding()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(180) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
            placeholder = { Text(stringResource(R.string.cajuz_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (query.isBlank()) null else {
                { IconButton(onClick = { query = "" }) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.ui_home_clear_search))
                } }
            }
        )
        val visible = results
        if (visible != null) {
            val chatRows = visible.chats.filter { !it.isLocked && public(it.jid) }
            val contactRows = visible.contacts.filter { public(it.jid) }
            val messageRows = visible.messages.filter { public(it.chatJid) }
            fun handleOpen(jid: String) {
                if (viewModel.accountGeneration.value == accountGeneration && public(jid)) {
                    keyboard?.hide()
                    onOpen(jid)
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (chatRows.isNotEmpty()) {
                    item(key = "chats") { SearchGroupHeading(stringResource(R.string.nav_chats)) }
                    items(chatRows, key = { "chat_${it.jid}" }) {
                        SearchResultRow(it.name.ifBlank { searchIdentity(it.jid) }, it.lastMessagePreview) { handleOpen(it.jid) }
                    }
                }
                if (contactRows.isNotEmpty()) {
                    item(key = "contacts") { SearchGroupHeading(stringResource(R.string.home_search_contacts_header)) }
                    items(contactRows, key = { "contact_${it.jid}" }) {
                        SearchResultRow(it.name, "") { handleOpen(it.jid) }
                    }
                }
                if (messageRows.isNotEmpty()) {
                    val namesByJid = visible.chats.associate { it.jid to it.name }
                    item(key = "messages") { SearchGroupHeading(stringResource(R.string.home_message_matches, messageRows.size)) }
                    items(messageRows, key = { "message_${it.id}" }) {
                        SearchResultRow(namesByJid[it.chatJid].orEmpty().ifBlank { searchIdentity(it.chatJid) },
                            it.body.ifBlank { it.audioTranscript.orEmpty() }) { handleOpen(it.chatJid) }
                    }
                }
                if (chatRows.isEmpty() && contactRows.isEmpty() && messageRows.isEmpty()) {
                    item(key = "empty") { Text(stringResource(R.string.ui_chat_no_matches_found),
                        modifier = Modifier.padding(16.dp), color = colors.textSecondary) }
                }
            }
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
