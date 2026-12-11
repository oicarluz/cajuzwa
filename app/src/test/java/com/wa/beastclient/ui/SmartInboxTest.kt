package com.wa.beastclient.ui

import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.domain.lists.ChatListStore
import com.wa.beastclient.domain.lists.InboxVisibility
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmartInboxTest {
    private val read = ChatEntity(jid = "111@s.whatsapp.net", name = "Alice", isGroup = false, lastMessagePreview = "Hi")
    private val unread = read.copy(unreadCount = 1)
    private fun list(mode: InboxVisibility, jid: String = read.jid) = ChatList(mode.name, mode.name, listOf(jid), mode)
    private fun visible(chat: ChatEntity, labels: List<ChatList>, chip: HomeFilterChip = HomeFilterChip.INBOX, query: String = "", aliases: Map<String, String> = emptyMap()) =
        filterHomeThreads(listOf(chat), chip, query, true, lidToPn = aliases, smartLists = labels).isNotEmpty()
    @Test fun visibilityAndReading() {
        assertEquals(true, visible(read, emptyList()))
        assertEquals(true, visible(read, listOf(list(InboxVisibility.ALWAYS))))
        assertEquals(false, visible(read, listOf(list(InboxVisibility.UNREAD))))
        assertEquals(true, visible(unread, listOf(list(InboxVisibility.UNREAD))))
        assertEquals(false, visible(unread, listOf(list(InboxVisibility.NEVER))))
    }
    @Test fun noConversationIsLost() {
        val labels = listOf(list(InboxVisibility.NEVER))
        assertEquals(true, visible(read, labels, HomeFilterChip.ALL))
        assertEquals(true, visible(read, labels, query = "Alice"))
        assertEquals(true, visible(unread, labels, HomeFilterChip.UNREAD))
        assertEquals(false, visible(unread.copy(isLocked = true), emptyList()))
    }
    @Test fun restrictiveLabelsAndAliases() {
        val labels = listOf(list(InboxVisibility.ALWAYS), list(InboxVisibility.NEVER, "777@lid"))
        assertEquals(false, visible(unread, labels, aliases = mapOf("777@lid" to read.jid)))
    }
    @Test fun existingLabelsRemainVisibleAndNewModePersists() {
        val legacy = """[{"id":"old","name":"Old","chats":["111@s.whatsapp.net"]}]"""
        assertEquals(InboxVisibility.ALWAYS, ChatListStore.decode(legacy).single().inboxVisibility)
        val items = listOf(list(InboxVisibility.UNREAD), list(InboxVisibility.NEVER))
        assertEquals(items, ChatListStore.decode(ChatListStore.encode(items)))
    }
}
