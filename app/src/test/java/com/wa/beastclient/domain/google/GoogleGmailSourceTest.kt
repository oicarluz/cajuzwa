package com.wa.beastclient.domain.google

import com.wa.beastclient.domain.mail.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoogleGmailSourceTest {
    private val owner = GoogleOwner("owner-a", "test@example.invalid")

    @Test fun threadsAreNotGroupedBySenderAndIncrementalSyncOnlyFetchesChangedHeaders() = runBlocking {
        var phase = 0
        val reads = java.util.Collections.synchronizedList(mutableListOf<String>())
        val source = GoogleGmailSource(owner, { VerifiedGoogleAccess(owner, "fake") }, testRequest = { path, query ->
            when (path.first()) {
                "profile" -> JSONObject("""{"historyId":"100"}""")
                "history" -> {
                    assertEquals(if (phase == 2) "101" else "100", query["startHistoryId"])
                    if (phase == 1) JSONObject("""{"historyId":"101","history":[{"messagesAdded":[{"message":{"id":"m3","threadId":"t1"}}]}]}""")
                    else JSONObject("""{"historyId":"102"}""")
                }
                "threads" -> if (path.size == 1) JSONObject("""{"threads":[{"id":"t1"},{"id":"t2"}]}""")
                    else {
                        val thread = path.last()
                        reads.add(thread)
                        val mid = if (thread == "t1") "m1" else "m2"
                        val extra = if (phase == 1 && thread == "t1")
                            """,{"id":"m3","threadId":"t1","internalDate":"30","labelIds":["INBOX","UNREAD"],"payload":{"headers":[{"name":"From","value":"Other <other@example.invalid>"}]}}""" else ""
                        JSONObject("""{"id":"$thread","messages":[{"id":"$mid","threadId":"$thread","internalDate":"10","labelIds":["INBOX"],"payload":{"headers":[{"name":"From","value":"Same <same@example.invalid>"}]}}$extra]}""")
                    }
                else -> error("Unexpected path")
            }
        })
        val initial = source.inbox(false)
        assertEquals(2, mailConversations(initial.items).size)
        assertEquals(setOf("t1", "t2"), reads.toSet())
        reads.clear()
        phase = 1
        val updated = source.inbox(true)
        assertEquals(listOf("t1"), reads.toList())
        assertEquals(listOf("m3","m1"), mailConversations(updated.items).first().messages.map { it.id })
        reads.clear()
        phase = 2
        assertSame(updated, source.inbox(true))
        assertTrue(reads.isEmpty())
    }

    @Test fun expiredHistoryReloadsAndOwnerMismatchCannotFetch() = runBlocking {
        var profiles = 0
        val source = GoogleGmailSource(owner, { VerifiedGoogleAccess(owner, "fake") }, testRequest = { path, _ ->
            when (path.first()) {
                "profile" -> { profiles++; JSONObject("""{"historyId":"100"}""") }
                "threads" -> JSONObject("""{"threads":[]}""")
                "history" -> throw MailException(MailProblem.STALE)
                else -> error("Unexpected path")
            }
        })
        source.inbox(false)
        source.inbox(true)
        assertEquals(2, profiles)
        val mismatch = GoogleGmailSource(owner, { VerifiedGoogleAccess(GoogleOwner("owner-b", "other@example.invalid"), "fake") },
            testRequest = { _, _ -> error("Wrong account must not reach Gmail") })
        assertEquals(MailProblem.AUTH, (runCatching { mismatch.inbox(false) }.exceptionOrNull() as MailException).problem)
    }

    @Test fun archiveTargetsOnlyCurrentThreadAndWritesInboxLabel() = runBlocking {
        var written = 0
        val source = GoogleGmailSource(owner, { VerifiedGoogleAccess(owner, "fake") },
            testRequest = { path, _ -> when (path.first()) {
                "profile" -> JSONObject("""{"historyId":"100"}""")
                "threads" -> if (path.size == 1) JSONObject("""{"threads":[{"id":"t1"}]}""")
                    else JSONObject("""{"id":"t1","messages":[{"id":"m1","threadId":"t1","labelIds":["INBOX"]}]}""")
                "history" -> JSONObject("""{"historyId":"101"}""")
                else -> error("Unexpected path")
            } },
            testWrite = { path, body ->
                written++
                assertEquals(listOf("threads", "t1", "modify"), path)
                assertEquals("INBOX", body.getJSONArray("removeLabelIds").getString(0))
                JSONObject("""{"id":"t1"}""")
            })
        val before = source.inbox(false)
        assertTrue(runCatching { source.setArchived("other", "t1", true) }.isFailure)
        assertTrue(runCatching { source.setArchived(before.binding, "t2", true) }.isFailure)
        source.setArchived(before.binding, "t1", true)
        assertEquals(1, written)
        assertTrue(source.inbox(true).items.isEmpty())
    }

    @Test fun trashMovesOnlyTheSelectedThreadWithoutPermanentDelete() = runBlocking {
        val source = GoogleGmailSource(owner, { VerifiedGoogleAccess(owner, "fake") }, testRequest = { path, _ ->
            when (path.first()) {
                "profile" -> JSONObject("""{"historyId":"100"}""")
                "threads" -> if (path.size == 1) JSONObject("""{"threads":[{"id":"t1"}]}""")
                    else JSONObject("""{"id":"t1","messages":[{"id":"m1","threadId":"t1","labelIds":["INBOX"]}]}""")
                else -> error("Unexpected path")
            }
        }, testWrite = { path, _ ->
            assertEquals(listOf("threads", "t1", "trash"), path)
            JSONObject("""{"id":"t1"}""")
        })
        val inbox = source.inbox(false)
        assertTrue(runCatching { source.trash("foreign", "t1") }.isFailure)
        assertTrue(runCatching { source.trash(inbox.binding, "t2") }.isFailure)
        source.trash(inbox.binding, "t1")
        assertTrue(source.cachedInbox()?.items?.isEmpty() == true)
    }

    @Test fun readLaterUsesStableUserLabelAndDoesNotMoveInbox() = runBlocking {
        var created = false
        val source = GoogleGmailSource(owner, { VerifiedGoogleAccess(owner, "fake") },
            testRequest = { path, _ ->
                when (path.first()) {
                    "profile" -> JSONObject("""{"historyId":"100"}""")
                    "threads" -> if (path.size == 1) JSONObject("""{"threads":[{"id":"t1"}]}""")
                        else JSONObject("""{"id":"t1","messages":[{"id":"m1","threadId":"t1","labelIds":["INBOX"]}]}""")
                    "labels" -> JSONObject(if (created) """{"labels":[{"id":"Label_1","name":"Cajuz/Ver mais tarde","type":"user"}]}""" else """{"labels":[]}""")
                    else -> error("Unexpected path")
                }
            },
            testWrite = { path, body ->
                if (path == listOf("labels")) {
                    assertEquals(GoogleGmailSource.LATER_LABEL, body.getString("name"))
                    created = true
                    JSONObject("""{"id":"Label_1"}""")
                } else {
                    assertEquals(listOf("threads", "t1", "modify"), path)
                    assertEquals("Label_1", body.getJSONArray("addLabelIds").getString(0))
                    assertFalse(body.has("removeLabelIds"))
                    JSONObject("""{"id":"t1"}""")
                }
            })
        val initial = source.inbox(false)
        source.setLater(initial.binding, "t1", true)
        assertTrue(created)
        assertEquals("t1", source.cachedInbox()?.items?.single()?.threadId)
    }

    @Test fun composeSupportsCcMultipleRecipientsAndRealMimeAttachment() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        val raw = newGoogleDraftRaw(owner.email, "first@example.invalid;second@example.invalid",
            "Assunto", "Mensagem", "copy@example.invalid", listOf(GoogleMailAttachment("teste.bin", "application/octet-stream", bytes)))
        val message = javax.mail.internet.MimeMessage(javax.mail.Session.getInstance(java.util.Properties()),
            java.io.ByteArrayInputStream(Base64.getUrlDecoder().decode(raw)))
        assertEquals(2, message.getRecipients(javax.mail.Message.RecipientType.TO).size)
        assertEquals("copy@example.invalid", message.getRecipients(javax.mail.Message.RecipientType.CC).single().toString())
        val parts = message.content as javax.mail.Multipart
        assertEquals(2, parts.count)
        assertEquals("teste.bin", parts.getBodyPart(1).fileName)
        assertArrayEquals(bytes, parts.getBodyPart(1).inputStream.use { it.readBytes() })
        assertNull(draftRecipients("x@example.invalid\r\nBcc: y@example.invalid"))
        assertNotNull(newGoogleDraftRaw(owner.email, "", "Ainda escrevendo", "Rascunho"))
    }

    @Test fun peopleSearchParsesOnlyValidEmails() {
        val result = parseMailContacts(JSONObject("""{"results":[{"person":{"names":[{"displayName":"Ana"}],"emailAddresses":[{"value":"ana@example.invalid"},{"value":"invalid"}]}}]}"""))
        assertEquals(listOf(GoogleMailContact("Ana", "ana@example.invalid")), result)
    }

    @Test fun draftSendIsExplicitAndNotRetried() = runBlocking {
        var calls = 0
        val source = GoogleGmailSource(owner, { VerifiedGoogleAccess(owner, "fake") }, testWrite = { path, body ->
            calls++
            assertEquals(listOf("drafts", "send"), path)
            assertEquals("draft1", body.getString("id"))
            JSONObject("""{"id":"sent1"}""")
        })
        assertEquals("sent1", source.sendDraft("draft1"))
        assertEquals(1, calls)
    }

    @Test fun newDraftUsesMimeAndDoesNotSend() = runBlocking {
        var count = 0
        val source = GoogleGmailSource(owner, { VerifiedGoogleAccess(owner, "fake") },
            testWrite = { path, body ->
                count++
                assertEquals(listOf("drafts"), path)
                val raw = body.getJSONObject("message").getString("raw")
                val decoded = Base64.getUrlDecoder().decode(raw)
                val mime = javax.mail.internet.MimeMessage(javax.mail.Session.getInstance(java.util.Properties()),
                    java.io.ByteArrayInputStream(decoded))
                assertEquals("Assunto", mime.subject)
                assertEquals("dest@example.invalid", mime.allRecipients.single().toString())
                assertEquals("Olá", (mime.content as String).trim())
                JSONObject("""{"id":"draft1"}""")
            })
        assertEquals("draft1", source.createDraft("dest@example.invalid", "Assunto", "Olá"))
        assertTrue(runCatching { source.createDraft("dest@example.invalid\r\nBcc: x@example.invalid", "a", "b") }.isFailure)
        assertEquals(1, count)
    }

    @Test fun htmlUsesExistingSanitizerAndDoesNotFetchRemoteImages() = runBlocking {
        val html = Base64.getUrlEncoder().withoutPadding().encodeToString("<p><b>Exemplo</b></p><img src='https://example.invalid/pixel'><script>bad()</script>".encodeToByteArray())
        val source = GoogleGmailSource(owner, { VerifiedGoogleAccess(owner, "fake") }, testRequest = { path, _ ->
            assertEquals(listOf("messages", "m1"), path)
            JSONObject("""{"id":"m1","payload":{"mimeType":"text/html","body":{"data":"$html"}}}""")
        })
        val formatted = decodeFormattedMail(source.read("google:owner-a:INBOX", "m1"))
        assertTrue(formatted.plain.contains("Exemplo"))
        assertNotNull(formatted.html)
        assertFalse(mobileMailDocument(formatted.html!!).contains("example.invalid"))
        assertTrue(mobileMailDocument(formatted.html!!, true).contains("example.invalid"))
        assertFalse(formatted.html!!.contains("bad()"))
    }
}
