package com.wa.beastclient.ui.screens
import com.wa.beastclient.data.db.MessageEntity
import org.junit.Assert.*
import org.junit.Test

class CajuzPersonalNotePolicyTest {
    private val text = MessageEntity(id = "example", chatJid = "1@s.whatsapp.net",
        senderJid = "1@s.whatsapp.net", timestamp = 0, body = "Organizar documentos")
    @Test fun protectedContentCannotBecomeNote() {
        assertTrue(canSavePersonalNoteFromMessage(text, false))
        listOf(text.copy(isViewOnce = true), text.copy(isEphemeral = true),
            text.copy(isDeletedBySender = true), text.copy(msgType = "IMAGE"), text.copy(body = " ")).forEach {
            assertFalse(canSavePersonalNoteFromMessage(it, false))
        }
        assertFalse(canSavePersonalNoteFromMessage(text, true))
    }
    @Test fun onlyPersonalNoteIsOfferedWhenAllowed() {
        fun actions(offer: Boolean) = resolveFloatingContextActions(text, false, false, false, allowNote = offer)
            .let { it.first + it.second }
        assertFalse(SelectionBarAction.SAVE_NOTE in actions(false))
        assertEquals(1, actions(true).count { it == SelectionBarAction.SAVE_NOTE })
    }

    @Test fun favoriteActionOnlyForStablePublicMessages() {
        fun actions(message: MessageEntity, allowed: Boolean, channel: Boolean = false) =
            resolveFloatingContextActions(message, channel, false, false, allowLocalStar = allowed)
                .let { it.first + it.second }
        assertFalse(SelectionBarAction.STAR_LOCAL_MESSAGE in actions(text, false))
        assertTrue(SelectionBarAction.STAR_LOCAL_MESSAGE in actions(text, true))
        for (privateOrUnstable in listOf(text.copy(isViewOnce = true), text.copy(isEphemeral = true),
            text.copy(isDeletedBySender = true), text.copy(id = "LOCAL_123"),
            text.copy(deliveryStatus = "PENDING"), text.copy(msgType = "UNDECRYPTABLE"))) {
            assertFalse(SelectionBarAction.STAR_LOCAL_MESSAGE in actions(privateOrUnstable, true))
        }
        assertFalse(SelectionBarAction.STAR_LOCAL_MESSAGE in actions(text, true, channel = true))
    }

    @Test fun localStarReferencesNeverResolveProtectedAliasesOrUnknownChats() {
        val publicChat = com.wa.beastclient.data.db.ChatEntity(text.chatJid, "Test")
        val locked = com.wa.beastclient.data.db.ChatEntity("private@s.whatsapp.net", "Locked", isLocked = true)
        val alias = com.wa.beastclient.data.db.ChatEntity("alias@lid", "Alias")
        val other = text.copy(id = "unknown", chatJid = "unknown@s.whatsapp.net")
        val lockedMessage = text.copy(id = "locked", chatJid = locked.jid)
        val aliasedMessage = text.copy(id = "alias", chatJid = alias.jid)
        val ephemeral = text.copy(id = "ephemeral", isEphemeral = true)
        assertEquals(listOf(text), visibleLocalStarredMessages(
            listOf(text, other, lockedMessage, aliasedMessage, ephemeral),
            listOf(publicChat, locked, alias), emptySet(), mapOf(alias.jid to locked.jid)))
        assertTrue(visibleLocalStarredMessages(listOf(text), listOf(publicChat.copy(isLocked = true)),
            emptySet(), emptyMap()).isEmpty())
    }

    @Test fun referenceStoreTogglesByStableIdentifierAndNeverDropsExistingAtCapacity() {
        val store = com.wa.beastclient.domain.lists.LocalStarredMessages
        assertEquals(setOf("a"), store.toggled(emptySet(), "a"))
        assertEquals(emptySet<String>(), store.toggled(setOf("a"), "a"))
        val full = (1..store.MAX_IDS).map { it.toString() }.toSet()
        assertEquals(null, store.toggled(full, "overflow"))
        assertEquals(full - "1", store.toggled(full, "1"))
    }

    @Test fun localStarsBindToPairedIdentityNotOnlyTheAccountSlot() {
        val store = com.wa.beastclient.domain.lists.LocalStarredMessages
        assertNull(store.ownerKey(""))
        assertNull(store.ownerKey("unpaired"))
        val owner = store.ownerKey("1000@s.whatsapp.net")
        assertNotNull(owner)
        assertEquals(owner, store.ownerKey("1000:9@s.whatsapp.net"))
        assertNotEquals(owner, store.ownerKey("2000@s.whatsapp.net"))
        assertNotEquals(owner, store.ownerKey("1000@lid"))
        assertFalse(owner.orEmpty().contains("1000@"))
    }
}
