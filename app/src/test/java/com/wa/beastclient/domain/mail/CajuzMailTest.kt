package com.wa.beastclient.domain.mail

import com.wa.beastclient.domain.cfs.CfsConnection
import com.wa.beastclient.domain.cfs.CfsHttpResponse
import com.wa.beastclient.domain.cfs.CfsResult
import com.wa.beastclient.domain.cfs.CfsTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CajuzMailTest {
    private val binding = "a".repeat(64)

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
            assertEquals("schools.cajuz.tech", url.host)
            assertTrue(auth.startsWith("Basic "))
            assertNull(body)
            val json = if (route == "/cfs/v1/email") {
                """{"account":"$binding","address":"test@example.org","items":[{"id":"1:4","subject":"Example","from":"Sender","seen":false}]}"""
            } else {
                assertEquals(binding, url.queryParameter("account"))
                assertEquals("1:4", url.queryParameter("id"))
                """{"body":"Example body"}"""
            }
            CfsResult.Ok(CfsHttpResponse(200, json))
        }
        val client = SchoolMailSource(CfsConnection("https://schools.cajuz.tech", "test", "password"), transport)
        val list = client.inbox(false)
        assertEquals("Example", list.items.single().subject)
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
        SchoolMailSource(CfsConnection("https://schools.cajuz.tech", "test", "password"), transport).inbox(true)
        assertEquals(3, calls)
    }
}
