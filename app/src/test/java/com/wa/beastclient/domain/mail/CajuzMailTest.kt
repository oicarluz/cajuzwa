package com.wa.beastclient.domain.mail

import com.wa.beastclient.domain.cfs.CfsConnection
import com.wa.beastclient.domain.cfs.CfsHttpResponse
import com.wa.beastclient.domain.cfs.CfsResult
import com.wa.beastclient.domain.cfs.CfsTransport
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class CajuzMailTest {
    private val binding = "a".repeat(64)

    @Test fun searchFindsAccentedNamesAndSubjectsInTheDisplayedMailbox() {
        val groups = mailConversations(listOf(
            MailHeader("21", "Reunião escolar", "João <joao@example.org>", "", true, 20),
            MailHeader("22", "Cronograma do mês", "João <joao@example.org>", "", true, 10),
            MailHeader("23", "Cronograma de obra", "Ana <ana@example.org>", "", true, 30),
        ))
        assertEquals(listOf("joao@example.org"), filterMailConversations(groups, "ESColar joao").map { it.address })
        assertEquals(listOf("joao@example.org"), filterMailConversations(groups, "  joao@example.org    mes ").map { it.address })
        assertTrue(filterMailConversations(groups, "escolar mês").isEmpty())
        assertEquals(groups, filterMailConversations(groups, "   "))
    }

    @Test fun folderDiscoveryUsesServerFlagsNotTranslatedNames() {
        assertEquals(MailFolder.SENT, mailFolderFromAttributes(arrayOf("\\HasNoChildren", "\\sEnT")))
        assertEquals(MailFolder.SPAM, mailFolderFromAttributes(arrayOf("\\Junk")))
        assertEquals(MailFolder.TRASH, mailFolderFromAttributes(arrayOf("\\Trash")))
        assertNull(mailFolderFromAttributes(arrayOf("\\Archive", "Enviados")))
    }

    @Test fun folderReadsBindAccountKindPathAndUidValidity() {
        val original = imapFolderBinding("host:one", MailFolder.SPAM, "Junk", 4)
        assertEquals(original, imapFolderBinding("host:one", MailFolder.SPAM, "Junk", 4))
        assertEquals(5, setOf(original, imapFolderBinding("host:two", MailFolder.SPAM, "Junk", 4),
            imapFolderBinding("host:one", MailFolder.TRASH, "Junk", 4),
            imapFolderBinding("host:one", MailFolder.SPAM, "Trash", 4),
            imapFolderBinding("host:one", MailFolder.SPAM, "Junk", 5)).size)
    }

    @Test fun sentOnlyHistoryIsVisibleInSentButNotInInbox() {
        val outgoing = MailHeader("23", "Enviado", "Contato <peer@example.org>", "", true, 10, outgoing = true)
        assertTrue(mailConversations(listOf(outgoing)).isEmpty())
        val folder = mailConversations(listOf(outgoing), showSentOnly = true).single()
        assertEquals("peer@example.org", folder.address)
        assertEquals(0, folder.unreadCount)
        assertEquals(outgoing, folder.latest)
    }

    @Test fun sentMailAppearsInSameTimelineButDoesNotAddUnreadOrCreateInboxCards() {
        val received = MailHeader("5", "Chegou", "Pessoa <peer@example.org>", "", false, 10)
        val sent = MailHeader("s_0123456789abcdef01234567_1_5", "Enviei", "Outro nome <peer@example.org>",
            "", false, 20, outgoing = true)
        val other = MailHeader("s_0123456789abcdef01234567_1_6", "Outro", "other@example.org",
            "", true, 30, outgoing = true)
        val group = mailConversations(listOf(received, sent, other)).single()
        assertEquals("Pessoa", group.name)
        assertEquals(listOf(sent, received), group.messages)
        assertEquals(received, group.latestIncoming)
        assertEquals(1, group.unreadCount)
        assertEquals(5L, parseSentMailId(sent.id))
        assertNull(parseSentMailId(received.id))
    }

    @Test fun sentMailWithMultipleRecipientsIsNotGroupedAsPrivateConversation() {
        val message = javax.mail.internet.MimeMessage(javax.mail.Session.getInstance(java.util.Properties()))
        val to = javax.mail.Message.RecipientType.TO
        message.setRecipients(to, "one@example.org")
        assertEquals("one@example.org", sentMailPeer(message)?.address)
        message.setRecipients(to, "one@example.org,two@example.org")
        assertNull(sentMailPeer(message))
        message.setRecipients(to, "one@example.org")
        message.setRecipients(javax.mail.Message.RecipientType.CC, "two@example.org")
        assertNull(sentMailPeer(message))
    }

    @Test fun groupsByAddressNotSubjectOrDisplayNameAndKeepsNewestFirst() {
        fun header(id: String, from: String, time: Long, seen: Boolean = false) =
            MailHeader(id, "Assunto diferente " + id, from, "", seen, time)
        val groups = mailConversations(listOf(
            header("a", "Equipe <one@example.org>", 1000),
            header("b", "Equipe <two@example.org>", 2000),
            header("c", "Secretaria <one@EXAMPLE.ORG>", 3000, seen = true),
            header("d", "Sem endereço", 500),
            header("e", "Sem endereço", 400),
        ))
        assertEquals(4, groups.size)
        assertEquals("Secretaria", groups[0].name)
        assertEquals(listOf("c", "a"), groups[0].messages.map { it.id })
        assertEquals(1, groups[0].unreadCount)
        assertEquals("two@example.org", groups[1].address)
        assertNotEquals(groups[2].key, groups[3].key)
    }

    @Test fun dateUsesThePhonesDayWithoutRawServerTimestamp() {
        val zone = ZoneId.of("America/Maceio")
        val today = LocalDate.of(2026, 12, 15)
        fun time(instant: String) = mailShortDate(Instant.parse(instant).toEpochMilli(), zone, today, "Ontem")
        assertEquals("20:13", time("2026-12-15T23:13:50Z"))
        assertEquals("Ontem", time("2026-12-15T01:00:00Z"))
        assertEquals("01/12", time("2026-12-01T12:00:00Z"))
        assertEquals("", mailShortDate(null, zone, today, "Ontem"))
    }

    @Test fun gmailShortcutUsesTlsHostAndDoesNotAcceptUrlAsHost() {
        val gmail = mailAccount("one@gmail.com", "", "aaaa bbbb cccc dddd")!!
        assertEquals("imap.gmail.com", gmail.host)
        assertEquals("aaaabbbbccccdddd", gmail.secret)
        assertNull(mailAccount("one@example.org", "https://imap.example.org", "password"))
        assertNull(mailAccount("one@example.org", "imap.example.org:143", "password"))
        assertNotEquals(gmail.id, mailAccount("two@gmail.com", "", "aaaabbbbccccdddd")!!.id)
    }

    @Test fun cfsReadsAuthenticatedInboxAndRetainsMailboxBindingForDetail() = runBlocking {
        val routes = mutableListOf<String?>()
        val transport = CfsTransport { url, auth, body ->
            val route = url.queryParameter("rest_route")
            routes += route
            assertEquals("work.example.invalid", url.host)
            assertTrue(auth.startsWith("Basic "))
            assertNull(body)
            val json = if (route == "/cfs/v1/email") {
                """{"account":"$binding","address":"test@example.org","items":[{"id":"1:4","subject":"Example","from":"Sender","seen":false,"ts":1700000000}]}"""
            } else {
                assertEquals(binding, url.queryParameter("account"))
                assertEquals("1:4", url.queryParameter("id"))
                """{"body":"Example body"}"""
            }
            CfsResult.Ok(CfsHttpResponse(200, json))
        }
        val client = SchoolMailSource(CfsConnection("https://work.example.invalid", "test", "password"), transport)
        val list = client.inbox(false)
        assertEquals("Example", list.items.single().subject)
        assertEquals(1700000000000L, list.items.single().timestampMillis)
        assertEquals("Example body", client.read(list.binding, list.items.single().id))
        assertEquals(listOf("/cfs/v1/email", "/cfs/v1/email/message"), routes)
    }

    @Test fun refreshUsesCurrentBindingAndNoOtherWrite() = runBlocking {
        var calls = 0
        val transport = CfsTransport { url, _, body ->
            calls++
            if (url.queryParameter("rest_route") == "/cfs/v1/email/sync") {
                assertEquals("""{"account":"$binding"}""", body)
                CfsResult.Ok(CfsHttpResponse(200, """{"synced":0}"""))
            } else {
                assertNull(body)
                CfsResult.Ok(CfsHttpResponse(200, """{"account":"$binding","address":"test@example.org","items":[],"imap_available":true}"""))
            }
        }
        SchoolMailSource(CfsConnection("https://work.example.invalid", "test", "password"), transport).inbox(true)
        assertEquals(3, calls)
    }
}
