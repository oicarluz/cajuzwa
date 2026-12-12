package com.wa.beastclient.domain.drafts

import javax.crypto.KeyGenerator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatDraftManagerTest {
    @Test
    fun normalizeDraftTextClearsWhitespaceOnlyAndPreservesNonBlankDrafts() {
        assertEquals("", normalizeDraftText(""))
        assertEquals("", normalizeDraftText("   \n\t  "))
        assertEquals("Hey there ", normalizeDraftText("Hey there "))
        assertEquals("Line 1\nLine 2", normalizeDraftText("Line 1\nLine 2"))
    }

    @Test
    fun envelopeIsEncryptedRandomizedAndAccountBound() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val text = "Synthetic unsent note with private text."
        val sealed = sealChatDrafts(key, "fixture1", text.encodeToByteArray())
        assertFalse(sealed.decodeToString().contains(text))
        assertArrayEquals(text.encodeToByteArray(), openChatDrafts(key, "fixture1", sealed))
        assertFalse(sealed.contentEquals(sealChatDrafts(key, "fixture1", text.encodeToByteArray())))
        assertTrue(runCatching { openChatDrafts(key, "fixture2", sealed) }.isFailure)
        sealed[sealed.lastIndex] = (sealed.last().toInt() xor 1).toByte()
        assertTrue(runCatching { openChatDrafts(key, "fixture1", sealed) }.isFailure)
    }
}
