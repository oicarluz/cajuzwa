package com.wa.beastclient.domain.cfs

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Credentials
import okhttp3.HttpUrl
import org.junit.Assert.*
import org.junit.Test

class CfsNotesClientTest {
    private val id = "58c076eb-57c2-4725-af34-b28a14bacd22"
    private val other = "9559980d-1af0-4cb7-a498-380eb423d9f2"
    private val config = CfsConnection("https://example.test/school", "sample", "1234 5678")
    private val html = "<p><strong>Fictícia</strong> &amp; rascunho</p>"

    private data class Hit(val url: HttpUrl, val authorization: String, val method: CfsNotesMethod, val body: String?, val cap: Int)
    private class Fake(vararg results: Pair<Int, String>) : CfsNotesTransport {
        val hits = mutableListOf<Hit>()
        private val queue = ArrayDeque(results.toList())
        override suspend fun request(url: HttpUrl, authorization: String, method: CfsNotesMethod, body: String?, maxBytes: Int): CfsResult<CfsHttpResponse> {
            hits += Hit(url, authorization, method, body, maxBytes)
            val (status, response) = queue.removeFirst()
            return CfsResult.Ok(CfsHttpResponse(status, response))
        }
    }

    private fun fixture(
        noteId: String = id, title: String = "Nota", revision: Long = 3L, archived: Boolean = false,
        body: String? = html,
    ): String = buildJsonObject {
        put("id", noteId); put("title", title); put("revision", revision); put("archived", archived)
        put("modified", "2026-12-12T21:00:00Z"); if (body != null) put("body", body)
    }.toString()

    @Test fun listUsesOwnerCredentialsAndQueriesMetadataWithoutProjection() = runBlocking {
        val f = Fake(200 to """{"items":[${fixture(body=null)}],"more":true,"setup":false}""")
        val p = (CfsNotesClient(config, f).listNotes(2) as CfsResult.Ok).value
        val h = f.hits.single()
        assertEquals(listOf(id), p.items.map { it.id })
        assertTrue(p.more); assertFalse(p.setup)
        assertEquals("/school/", h.url.encodedPath)
        assertEquals("/cfs/v1/notes", h.url.queryParameter("rest_route"))
        assertEquals(setOf("page","archived","rest_route"), h.url.queryParameterNames)
        assertEquals("2", h.url.queryParameter("page"))
        assertEquals("0", h.url.queryParameter("archived"))
        assertEquals(Credentials.basic("sample","12345678", Charsets.UTF_8), h.authorization)
        assertEquals(CfsNotesMethod.GET, h.method)
        assertNull(h.body)
    }

    @Test fun notesCanBeReadWithoutLoadingTheBodyForEveryCard() = runBlocking {
        val f = Fake(200 to """{"items":[],"more":false,"setup":true}""", 200 to fixture())
        val c = CfsNotesClient(config, f)
        assertTrue((c.listNotes() as CfsResult.Ok).value.setup)
        val detail = (c.getNote(id) as CfsResult.Ok).value
        assertEquals(html, detail.body); assertEquals(3L, detail.revision)
        assertEquals("/cfs/v1/notes/$id", f.hits.last().url.queryParameter("rest_route"))
        assertTrue(f.hits.last().cap > f.hits.first().cap)
        assertFalse(detail.toString().contains(html))
    }

    @Test fun createAllocatesTheUuidThenWritesWithRevisionOne() = runBlocking {
        val f = Fake(200 to fixture(title="", revision=1, body=""), 200 to fixture(revision=2))
        val saved = (CfsNotesClient(config, f).createNote(id,"Nota",html) as CfsResult.Ok).value
        assertEquals(2L, saved.revision)
        assertEquals(listOf(CfsNotesMethod.POST,CfsNotesMethod.PUT), f.hits.map { it.method })
        val request = Json.parseToJsonElement(f.hits.last().body!!) as JsonObject
        assertEquals(JsonPrimitive(1), request["revision"])
        assertEquals(JsonPrimitive(html), request["body"])
        val alloc = Json.parseToJsonElement(f.hits.first().body!!) as JsonObject
        assertEquals(setOf("id"), alloc.keys)
        assertEquals(JsonPrimitive(id), alloc["id"])
    }

    @Test fun createRetryDoesNotOverwriteAnExistingDifferentNote() = runBlocking {
        val f = Fake(200 to fixture(revision=2), 200 to fixture(title="Outro",revision=2))
        val c = CfsNotesClient(config, f)
        assertTrue(c.createNote(id,"Nota",html) is CfsResult.Ok)
        assertEquals(CfsResult.Error(CfsError.CONFLICT,409), c.createNote(id,"Nota",html))
        assertEquals(listOf(CfsNotesMethod.POST,CfsNotesMethod.POST), f.hits.map { it.method })
    }

    @Test fun saveAndArchiveUseTheSeenRevisionAndDoNotRetryConflicts() = runBlocking {
        val f = Fake(409 to "", 200 to fixture(revision=4,archived=true))
        val c = CfsNotesClient(config, f)
        assertEquals(CfsResult.Error(CfsError.CONFLICT,409), c.saveNote(id, 3, "Nota", html))
        assertTrue((c.archiveNote(id, 3, true) as CfsResult.Ok).value.archived)
        assertEquals(listOf(CfsNotesMethod.PUT,CfsNotesMethod.POST), f.hits.map { it.method })
        val archive = f.hits.last()
        assertEquals("/cfs/v1/notes/$id/archive",archive.url.queryParameter("rest_route"))
        assertEquals(JsonPrimitive(true),(Json.parseToJsonElement(archive.body!!) as JsonObject)["archived"])
    }

    @Test fun foreignIdsAndMalformedMetadataAreRejected() = runBlocking {
        val f = Fake(200 to fixture(noteId=other), 200 to """{"items":[${fixture(archived=true,body=null)}],"more":false,"setup":false}""")
        val c = CfsNotesClient(config, f)
        assertEquals(CfsResult.Error(CfsError.INVALID_RESPONSE),c.getNote(id))
        assertEquals(CfsResult.Error(CfsError.INVALID_RESPONSE),c.listNotes())
        assertEquals(CfsResult.Error(CfsError.INVALID_DRAFT),c.getNote("../wp-admin"))
        assertEquals(2, f.hits.size)
    }

    @Test fun rejectsUnsecuredOriginAndDistinguishesApiFailures() = runBlocking {
        val f = Fake(302 to "", 413 to "", 403 to "")
        val insecure = CfsNotesClient(CfsConnection("http://example.test","sample","pass"),f)
        assertEquals(CfsResult.Error(CfsError.INVALID_CONNECTION),insecure.listNotes())
        assertTrue(f.hits.isEmpty())
        val c = CfsNotesClient(config, f)
        assertEquals(CfsResult.Error(CfsError.REDIRECT,302),c.getNote(id))
        assertEquals(CfsResult.Error(CfsError.TOO_LARGE,413),c.getNote(id))
        assertEquals(CfsResult.Error(CfsError.FORBIDDEN,403),c.listNotes())
    }
}
