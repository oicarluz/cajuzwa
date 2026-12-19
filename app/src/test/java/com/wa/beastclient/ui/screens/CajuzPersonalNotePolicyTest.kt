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
}
