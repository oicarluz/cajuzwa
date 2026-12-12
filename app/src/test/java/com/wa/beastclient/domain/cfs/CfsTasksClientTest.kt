package com.wa.beastclient.domain.cfs

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Credentials
import okhttp3.HttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CfsTasksClientTest {
    private val connection = CfsConnection("https://wp.example.invalid/school/", "fixture-role", "demo password")
    private val basic = Credentials.basic("fixture-role", "demopassword", Charsets.UTF_8)

    @Test fun validatesHttpsBaseAndRejectsInlineCredentialsAndTokens() {
        assertEquals("https://wp.example.invalid/school/", validCfsBaseUrl(connection.baseUrl).toString())
        for (bad in listOf("http://wp.example.invalid", "https://user:pass@wp.example.invalid/",
            "https://@wp.example.invalid/", "https://wp.example.invalid/?token=secret",
            "https://wp.example.invalid/#hidden", "https://wp.example.invalid\\foo",
            "https://wp.examp le.invalid/")
        ) assertNull(bad, validCfsBaseUrl(bad))
        assertNull(normalizedCfsConnection(CfsConnection(connection.baseUrl, "role:wrong", "demo")))
        assertEquals("demopassword", normalizedCfsConnection(connection)?.applicationPassword)
        assertFalse(connection.toString().contains("demo"))
        assertFalse(connection.toString().contains("fixture-role"))
        assertFalse(connection.toString().contains("example.invalid"))
    }

    @Test fun confirmationDestinationDoesNotShowCredentialsOrInstallationPath() {
        assertEquals("wp.example.invalid", CfsTasksClient(connection).destinationHost)
        val alternate = CfsConnection("https://wp.example.invalid:8443/tenant-private/", "fixture-role", "demo")
        assertEquals("wp.example.invalid:8443", CfsTasksClient(alternate).destinationHost)
        val untrusted = CfsConnection("https://account:secret@wp.example.invalid/", "fixture-role", "demo")
        assertNull(CfsTasksClient(untrusted).destinationHost)
    }

    @Test fun connectionTestUsesPermissionAndOpensNoPrivateRecords() = runBlocking {
        val origin = FakeWordPress(basic)
        val client = CfsTasksClient(connection, origin)
        assertEquals(CfsResult.Ok(Unit), client.testConnection())
        assertEquals(listOf("GET /school/wp-json/cfs/v1/agenda/records"), origin.calls)
        assertEquals(listOf("page,pages"), origin.fields)
        assertEquals(emptyMap<String, Int>(), origin.tasks)

        val denied = CfsTasksClient(CfsConnection(connection.baseUrl, "fixture-role", "another"), origin)
        assertEquals(CfsResult.Error(CfsError.UNAUTHORIZED, 401), denied.testConnection())
        origin.canView = false
        assertEquals(CfsResult.Error(CfsError.FORBIDDEN, 403), client.testConnection())
    }

    @Test fun loadOnlyRecentTasksAndUserNamesWithLimitedServerFields() = runBlocking {
        val origin = FakeWordPress(basic)
        val client = CfsTasksClient(connection, origin)
        assertEquals(CfsResult.Ok(listOf(CfsTask(1, "Demo task", "planned", "2026-12-14", 7))), client.listTasks())
        assertEquals(CfsResult.Ok(listOf(CfsPerson(7, "Example user"))), client.listPeople())
        assertEquals(listOf("GET /school/wp-json/cfs/v1/agenda/records", "GET /school/wp-json/cfs/v1/agenda/mentionables"), origin.calls)
        assertTrue(origin.fields.first().contains("items.kind"))
        assertFalse(origin.fields.any { "description" in it || "attachments" in it || "todos" in it })
        assertEquals(emptyMap<String, Int>(), origin.tasks)
    }

    @Test fun checksOlderPagesWithoutReadingMoreThanFive() = runBlocking {
        val pages = mutableListOf<Int>()
        val client = CfsTasksClient(connection, CfsTransport { url, auth, body ->
            assertEquals(basic, auth)
            assertNull(body)
            val page = requireNotNull(url.queryParameter("page")).toInt()
            pages += page
            val items = if (page == 2) """[{"id":9,"title":"Older task","kind":"task","status":"planned","archived":false}]""" else "[]"
            CfsResult.Ok(CfsHttpResponse(200, """{"page":$page,"pages":20,"items":$items}"""))
        })
        assertEquals(CfsResult.Ok(listOf(CfsTask(9, "Older task", "planned", null, null))), client.listTasks())
        assertEquals((1..5).toList(), pages)
    }

    @Test fun confirmsOnlyOneWritePerCallEscapesHtmlAndReusesClientKeyOnRetry() = runBlocking {
        val origin = FakeWordPress(basic)
        val client = CfsTasksClient(connection, origin)
        val draft = CfsTaskDraft("unique-fixture-1", "Summarize", "<script>alert(1)</script>\nQuoted & \"safe\"", "2026-12-14", 7)
        origin.timeoutAfterWrite = true
        assertEquals(CfsResult.Error(CfsError.NETWORK), client.createConfirmedTask(draft))
        assertEquals(1, origin.calls.size)
        val first = Json.parseToJsonElement(requireNotNull(origin.lastBody)).jsonObject
        assertEquals("task", first.getValue("kind").jsonPrimitive.content)
        assertEquals("planned", first.getValue("status").jsonPrimitive.content)
        assertEquals("unique-fixture-1", first.getValue("client_key").jsonPrimitive.content)
        assertEquals("2026-12-14", first.getValue("deadline").jsonPrimitive.content)
        assertEquals("7", first.getValue("responsible").jsonPrimitive.content)
        assertEquals("&lt;script&gt;alert(1)&lt;/script&gt;<br>\nQuoted &amp; &quot;safe&quot;", first.getValue("description").jsonPrimitive.content)
        assertFalse("script" in draft.toString())
        assertEquals(CfsResult.Ok(CfsTask(1, "Summarize", "planned", "2026-12-14", 7)), client.createConfirmedTask(draft))
        assertEquals(2, origin.calls.size)
        assertEquals(mapOf("unique-fixture-1" to 1), origin.tasks)
    }

    @Test fun invalidDetailsNeverCauseTrafficAndResponsesAreTyped() = runBlocking {
        val origin = FakeWordPress(basic)
        val client = CfsTasksClient(connection, origin)
        for (draft in listOf(
            CfsTaskDraft("bad", "Title", ""),
            CfsTaskDraft("unique-fixture-2", "", ""),
            CfsTaskDraft("unique-fixture-2", "Title", "", "2026-02-31"),
            CfsTaskDraft("unique-fixture-2", "Title", "", responsibleId = -3),
        )) assertEquals(CfsResult.Error(CfsError.INVALID_DRAFT), client.createConfirmedTask(draft))
        assertTrue(origin.calls.isEmpty())

        origin.statusOverride = 302
        assertEquals(CfsResult.Error(CfsError.REDIRECT, 302), client.testConnection())
        assertEquals(1, origin.calls.size)
        origin.statusOverride = 409
        assertEquals(CfsResult.Error(CfsError.CONFLICT, 409),
            client.createConfirmedTask(CfsTaskDraft("unique-fixture-2", "Title", ""))
        )
        assertEquals(2, origin.calls.size)
        origin.statusOverride = null

        val oversize = CfsTasksClient(connection, CfsTransport { _, _, _ -> CfsResult.Ok(CfsHttpResponse(200, " ".repeat(400_000))) })
        assertEquals(CfsResult.Error(CfsError.TOO_LARGE, 200), oversize.listTasks())
        val malformed = CfsTasksClient(connection, CfsTransport { _, _, _ -> CfsResult.Ok(CfsHttpResponse(200, "<html>Not REST</html>")) })
        assertEquals(CfsResult.Error(CfsError.INVALID_RESPONSE, 200), malformed.listTasks())
    }

    /** Deterministic local server double: no sockets, WordPress instances, or personal data. */
    private class FakeWordPress(private val expectedAuth: String) : CfsTransport {
        val calls = mutableListOf<String>()
        val fields = mutableListOf<String>()
        val tasks = linkedMapOf<String, Int>()
        var lastBody: String? = null
        var timeoutAfterWrite = false
        var canView = true
        var statusOverride: Int? = null

        override suspend fun request(url: HttpUrl, authorization: String, jsonBody: String?): CfsResult<CfsHttpResponse> {
            calls += "${if (jsonBody == null) "GET" else "POST"} ${url.encodedPath}"
            fields += url.queryParameter("_fields").orEmpty()
            fun response(status: Int, body: String = "{}") = CfsResult.Ok(CfsHttpResponse(status, body))
            if (authorization != expectedAuth) return response(401)
            if (!canView) return response(403)
            statusOverride?.let { return response(it) }
            return when {
                jsonBody != null -> {
                    lastBody = jsonBody
                    val key = Json.parseToJsonElement(jsonBody).jsonObject.getValue("client_key").jsonPrimitive.content
                    val id = tasks.getOrPut(key) { tasks.size + 1 }
                    if (timeoutAfterWrite) {
                        timeoutAfterWrite = false
                        CfsResult.Error(CfsError.NETWORK)
                    } else response(200, """{"item":{"id":$id,"kind":"task","title":"Summarize","status":"planned","deadline":"2026-12-14","responsible":7}}""")
                }
                url.encodedPath.endsWith("/mentionables") -> response(200, """{"items":[{"type":"user","id":7,"label":"Example user"},{"type":"team","id":1,"label":"Do not list teams"}]}""")
                fields.last() == "page,pages" -> response(200, """{"page":1,"pages":1}""")
                else -> response(200, """{"page":1,"pages":1,"items":[
                    {"id":1,"kind":"task","title":"Demo task","status":"planned","deadline":"2026-12-14","responsible":7,"archived":false},
                    {"id":2,"kind":"event","title":"Excluded","status":"planned","archived":false},
                    {"id":3,"kind":"task","title":"Archived","status":"done","archived":true}
                ]}""".trimIndent())
            }
        }
    }
}
