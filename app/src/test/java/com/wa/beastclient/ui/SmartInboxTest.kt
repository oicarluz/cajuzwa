package com.wa.beastclient.ui

import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.domain.lists.ChatListStore
import com.wa.beastclient.domain.lists.InboxVisibility
import com.wa.beastclient.domain.lists.FollowUpState
import com.wa.beastclient.domain.lists.FollowUpStore
import com.wa.beastclient.domain.lists.ProductivityStore
import com.wa.beastclient.domain.lists.changeFollowUp
import com.wa.beastclient.domain.lists.followUpFor
import com.wa.beastclient.domain.lists.LabelColor
import com.wa.beastclient.domain.lists.moveChatList
import com.wa.beastclient.domain.lists.countLabelChats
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
    @Test fun remoteLabelIgnoresUnreadCounterAndKeepsAttentionUntilReply() {
        val remote = list(InboxVisibility.UNREAD).copy(id = "wa:7")
        val assigned = com.wa.beastclient.domain.lists.InboxAttention(setOf(remote.id), InboxVisibility.UNREAD, false, 1000)
        val pending = assigned.copy(pending = true, eventTimestamp = 2000)
        fun rows(chat: ChatEntity, attention: com.wa.beastclient.domain.lists.InboxAttention) =
            filterHomeThreads(listOf(chat), HomeFilterChip.INBOX, "", true,
                smartLists = listOf(remote), remoteAttention = mapOf(chat.jid to attention))
        assertEquals(emptyList<ChatEntity>(), rows(unread, assigned))
        assertEquals(listOf(read), rows(read, pending))
        assertEquals(emptyList<ChatEntity>(), rows(read, assigned))
        assertEquals(listOf(read), filterHomeThreads(listOf(read), HomeFilterChip.ALL, "", true, smartLists = listOf(remote)))
    }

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
    @Test fun manualFollowUpSurvivesReadingButNeverOverridesHiddenLabel() {
        val open = mapOf(read.jid to FollowUpState.OPEN)
        val labels = listOf(list(InboxVisibility.UNREAD))
        assertEquals(listOf(read), filterHomeThreads(listOf(read), HomeFilterChip.INBOX, "", true, smartLists = labels, followUps = open))
        assertEquals(emptyList<ChatEntity>(), filterHomeThreads(listOf(read), HomeFilterChip.INBOX, "", true, smartLists = listOf(list(InboxVisibility.NEVER)), followUps = open))
        assertEquals(emptyList<ChatEntity>(), filterHomeThreads(listOf(read), HomeFilterChip.INBOX, "", true, smartLists = labels, followUps = mapOf(read.jid to FollowUpState.RESOLVED)))
    }

    @Test fun followUpAliasesAndSerialization() {
        val alias = "777@lid"
        val aliases = mapOf(alias to read.jid)
        val previous = mapOf(alias to FollowUpState.OPEN)
        val next = changeFollowUp(previous, read.jid, FollowUpState.WAITING, aliases)
        assertEquals(mapOf(read.jid to FollowUpState.WAITING), next)
        assertEquals(FollowUpState.WAITING, followUpFor(alias, next, aliases))
        assertEquals(next, FollowUpStore.decode(FollowUpStore.encode(next)))
        assertEquals(emptyMap<String, FollowUpState>(), changeFollowUp(next, alias, FollowUpState.NONE, aliases))
    }

    @Test fun privateNotesReplaceAliasesAndCanBeDeleted() {
        val alias = "777@lid"
        val aliases = mapOf(alias to read.jid)
        val next = ProductivityStore.updateNotes(mapOf(alias to "Old"), read.jid, "New", aliases)
        assertEquals(mapOf(read.jid to "New"), next)
        assertEquals("New", ProductivityStore.noteFor(alias, next, aliases))
        assertEquals(next, ProductivityStore.decodeNotes(ProductivityStore.encodeNotes(next)))
        assertEquals(emptyMap<String, String>(), ProductivityStore.updateNotes(next, alias, "", aliases))
    }

    @Test fun quickReplyValidationAndRoundTrip() {
        val created = requireNotNull(ProductivityStore.upsertReply(emptyList(), null, " Greeting ", "Hello"))
        assertEquals("Greeting", created.single().title)
        assertEquals(created, ProductivityStore.decodeReplies(ProductivityStore.encodeReplies(created)))
        val edited = requireNotNull(ProductivityStore.upsertReply(created, created.single().id, "Updated", "Hi"))
        assertEquals(created.single().id, edited.single().id)
        assertEquals("Hi", edited.single().body)
        assertEquals(null, ProductivityStore.upsertReply(created, null, "", "Hi"))
        assertEquals(null, ProductivityStore.upsertReply(created, "missing", "Valid", "Hi"))
    }

    @Test fun desktopAndDefaultLanguagePolicies() {
        assertEquals(false, com.wa.beastclient.ui.navigation.useDesktopLayout(411f))
        assertEquals(false, com.wa.beastclient.ui.navigation.useDesktopLayout(999f))
        assertEquals(true, com.wa.beastclient.ui.navigation.useDesktopLayout(1000f))
        assertEquals(true, com.wa.beastclient.ui.navigation.useDesktopLayout(1440f))
        assertEquals(false, com.wa.beastclient.ui.navigation.useDesktopLayout(Float.NaN))
        val locale = com.wa.beastclient.ui.theme.LocaleHelper
        assertEquals("pt-BR", locale.resolveLanguage(null))
        assertEquals("pt-BR", locale.resolveLanguage("unknown"))
        assertEquals("en", locale.resolveLanguage("en"))
        assertEquals("system", locale.resolveLanguage("system"))
    }

    @Test fun labelOrderAndColorPersist() {
        val a = list(InboxVisibility.ALWAYS).copy(color = LabelColor.BLUE)
        val b = list(InboxVisibility.NEVER)
        val moved = moveChatList(listOf(a, b), b.id, -1)
        assertEquals(listOf(b, a), moved)
        assertEquals(moved, moveChatList(moved, b.id, -1))
        assertEquals(moved, ChatListStore.decode(ChatListStore.encode(moved)))
    }

    @Test fun labelCountsDeduplicateAliases() {
        val alias = unread.copy(jid = "777@lid")
        assertEquals(1 to 1, countLabelChats(list(InboxVisibility.UNREAD), listOf(read, alias), mapOf(alias.jid to read.jid)))
        assertEquals(0 to 0, countLabelChats(list(InboxVisibility.NEVER), emptyList(), emptyMap()))
    }

    @Test fun existingLabelsRemainVisibleAndNewModePersists() {
        val legacy = """[{"id":"old","name":"Old","chats":["111@s.whatsapp.net"]}]"""
        assertEquals(InboxVisibility.ALWAYS, ChatListStore.decode(legacy).single().inboxVisibility)
        val items = listOf(list(InboxVisibility.UNREAD), list(InboxVisibility.NEVER))
        assertEquals(items, ChatListStore.decode(ChatListStore.encode(items)))
    }
}
