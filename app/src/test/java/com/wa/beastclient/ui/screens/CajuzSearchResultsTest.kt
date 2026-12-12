package com.wa.beastclient.ui.screens

import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.domain.appearance.CAJUZ_SEARCH_TAB_ID
import org.junit.Assert.assertEquals
import org.junit.Test

class CajuzSearchResultsTest {
    private val public = ChatEntity("100@s.whatsapp.net", "Escola", isArchived = true, lastMessageId = "open", lastMessagePreview = "Escola")
    private val locked = ChatEntity("200@s.whatsapp.net", "Escola privada", isLocked = true, isArchived = true, lastMessageId = "locked", lastMessagePreview = "Escola")
    private val alias = ChatEntity("918:0@lid", "Escola alias", lastMessageId = "alias", lastMessagePreview = "Escola")
    private val lockedGroup = ChatEntity("300@g.us", "Escola em grupo", isGroup = true, isLocked = true)
    private fun hit(id: String, jid: String) = MessageEntity(id, jid, jid, timestamp = 0, body = "Escola")

    @Test
    fun searchReturnsPublicArchivesAndContactOnlyMatchesButNeverTrancadasOrAliases() {
        val contacts = listOf(
            ContactEntity("500@s.whatsapp.net", "Escola sem conversa"),
            ContactEntity("918@lid", "Escola alias"),
            ContactEntity("200:2@s.whatsapp.net", "Escola privada")
        )
        val result = buildCajuzSearchResults("escola", listOf(public, locked, alias, lockedGroup), contacts,
            listOf(hit("open", public.jid), hit("locked", locked.jid), hit("alias", alias.jid),
                hit("group", lockedGroup.jid), hit("unknown", "800@lid")),
            mapOf("918@lid" to locked.jid))
        assertEquals(listOf(public), result.chats)
        assertEquals(listOf(contacts.first()), result.contacts)
        assertEquals(listOf("open"), result.messages.map { it.id })
    }

    @Test
    fun emptyQueryDoesNotExposeRecents() {
        assertEquals(CajuzSearchResults(), buildCajuzSearchResults(" ", listOf(public), emptyList(),
            listOf(hit("open", public.jid)), emptyMap()))
    }

    @Test
    fun searchBackReturnsToActualPreviousTabOrAvailableFallback() {
        assertEquals(2, resolveSearchReturnTab(2, listOf(0, CAJUZ_SEARCH_TAB_ID, 2, 3)))
        assertEquals(3, resolveSearchReturnTab(2, listOf(CAJUZ_SEARCH_TAB_ID, 3)))
        assertEquals(0, resolveSearchReturnTab(CAJUZ_SEARCH_TAB_ID, listOf(CAJUZ_SEARCH_TAB_ID, 0)))
    }
}
