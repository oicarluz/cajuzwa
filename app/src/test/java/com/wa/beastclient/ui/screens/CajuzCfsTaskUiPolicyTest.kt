package com.wa.beastclient.ui.screens

import com.wa.beastclient.data.db.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CajuzCfsTaskUiPolicyTest {
    private val text = MessageEntity(id = "example", chatJid = "1@s.whatsapp.net",
        senderJid = "1@s.whatsapp.net", timestamp = 0, body = "Separar fotos\nEnviar à coordenação")

    @Test fun draftUsesTheSelectedTextAndACompactEditableTitle() {
        assertEquals("Separar fotos", cfsDraftTitle(text.body))
        assertEquals(65, cfsDraftTitle("a".repeat(100)).length)
        assertEquals("Segunda linha", cfsDraftTitle("\n  Segunda linha"))
    }

    @Test fun protectedOrNonTextContentDoesNotOfferTaskExport() {
        assertTrue(canDraftCfsTaskFromMessage(text, false))
        listOf(text.copy(isViewOnce = true), text.copy(isEphemeral = true),
            text.copy(isDeletedBySender = true), text.copy(msgType = "IMAGE"), text.copy(body = " ")).forEach {
            assertFalse(canDraftCfsTaskFromMessage(it, false))
        }
        assertFalse(canDraftCfsTaskFromMessage(text, true))
    }

    @Test fun menuShowsOneTaskActionOnlyWhenOptedIn() {
        fun actions(offer: Boolean) = resolveFloatingContextActions(text, false, false, false, offer)
            .let { it.first + it.second }
        assertFalse(SelectionBarAction.CREATE_CFS_TASK in actions(false))
        assertEquals(1, actions(true).count { it == SelectionBarAction.CREATE_CFS_TASK })
    }

    @Test fun deadlineIsOptionalButMustBeARealIsoDay() {
        assertTrue(cfsTaskDateValid(""))
        assertTrue(cfsTaskDateValid("2028-02-29"))
        assertFalse(cfsTaskDateValid("2027-02-29"))
        assertFalse(cfsTaskDateValid("29/02/2028"))
        assertFalse(cfsTaskDateValid("0000-01-01"))
    }
}
