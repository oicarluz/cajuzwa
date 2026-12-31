package com.wa.beastclient.domain.mail

import java.io.File
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OfflineMailCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val key = SecretKeySpec(ByteArray(32) { 5 }, "AES")
    private fun cache(alias: String = "owner-a", testKey: SecretKeySpec = key) = OfflineMailCache.forTest(folder.root, alias, testKey)

    // Directly construct the old encrypted file format, independent of the new recovery reader.
    private fun legacyFile(name: String, text: String, scope: String = "owner-a"): File {
        val dir = File(folder.root, scope).apply { mkdirs() }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key)
            updateAAD("$scope:$name".encodeToByteArray())
        }
        return File(dir, name).apply { writeBytes(cipher.iv + cipher.doFinal(text.encodeToByteArray())) }
    }

    private fun snapshot(binding: String = "17") =
        """{"binding":"$binding","address":"test@example.invalid","items":[{"id":"99","subject":"Assunto privado","sender":"Remetente","date":"","seen":false},{"id":"99","subject":"Duplicado","sender":"","date":"","seen":true},{"id":"100","subject":"Enviado","sender":"","date":"","seen":true,"outgoing":true},{"id":"../99","subject":"Inválido","sender":"","date":"","seen":false}]}"""

    @Test fun recoversLegacyDraftWithoutWritingOrOpeningAnotherMailbox() {
        legacyFile("inbox", snapshot())
        legacyFile("draft_17_99", "Meu rascunho protegido")
        legacyFile("draft_17_100", "Enviado")
        legacyFile("draft_18_99", "Outra geração")
        val before = File(folder.root, "owner-a").listFiles()!!.associate { it.name to it.readBytes().toList() }
        val recovered = cache().legacyReplyDrafts().single()
        assertEquals("Assunto privado", recovered.subject)
        assertEquals("test@example.invalid", recovered.address)
        assertEquals("Meu rascunho protegido", recovered.text)
        assertFalse(recovered.toString().contains(recovered.text))
        assertTrue(cache("owner-b").legacyReplyDrafts().isEmpty())
        assertTrue(cache(testKey = SecretKeySpec(ByteArray(32) { 6 }, "AES")).legacyReplyDrafts().isEmpty())
        val after = File(folder.root, "owner-a").listFiles()!!.associate { it.name to it.readBytes().toList() }
        assertEquals(before, after)
    }

    @Test fun staleOrTamperedDraftIsNotRecovered() {
        legacyFile("inbox", snapshot("18"))
        legacyFile("draft_17_99", "Antigo")
        assertTrue(cache().legacyReplyDrafts().isEmpty())
        val draft = legacyFile("draft_18_99", "Novo")
        assertEquals("Novo", cache().legacyReplyDrafts().single().text)
        draft.writeBytes(draft.readBytes().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() })
        assertTrue(cache().legacyReplyDrafts().isEmpty())
    }

    @Test fun emptyOrUnverifiedSnapshotNeverRevealsDraft() {
        legacyFile("draft_17_99", "Privado")
        assertTrue(cache().legacyReplyDrafts().isEmpty())
        legacyFile("inbox", "invalid-json")
        assertTrue(cache().legacyReplyDrafts().isEmpty())
        legacyFile("inbox", snapshot("google:owner-a:INBOX"))
        assertTrue(cache().legacyReplyDrafts().isEmpty())
    }
}
