package com.wa.beastclient.domain.cfs

import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink

internal data class CfsNoteSummary(
    val id: String,
    val title: String,
    val revision: Long,
    val archived: Boolean,
    val modified: String,
) {
    override fun toString() = "CfsNoteSummary(redacted)"
}

internal data class CfsNote(val summary: CfsNoteSummary, val body: String) {
    val id: String get() = summary.id
    val title: String get() = summary.title
    val revision: Long get() = summary.revision
    val archived: Boolean get() = summary.archived
    val modified: String get() = summary.modified
    override fun toString() = "CfsNote(redacted)"
}

internal data class CfsNotesPage(val items: List<CfsNoteSummary>, val more: Boolean, val setup: Boolean) {
    override fun toString() = "CfsNotesPage(redacted)"
}

internal enum class CfsNotesMethod { GET, POST, PUT }

/** Receives only requests built by the client. Never redirect, retry a write, or log. */
internal fun interface CfsNotesTransport {
    suspend fun request(
        url: HttpUrl, authorization: String, method: CfsNotesMethod, body: String?, maxBytes: Int,
    ): CfsResult<CfsHttpResponse>
}

/** Personal notes for the saved WordPress account. The HTML is opaque to this client. */
internal class CfsNotesClient(
    connection: CfsConnection,
    private val transport: CfsNotesTransport = CfsNotesOkHttpTransport,
) {
    private val connection = normalizedCfsConnection(connection)
    val destinationHost: String? get() = connection?.let { validCfsBaseUrl(it.baseUrl)?.host }

    suspend fun listNotes(page: Int = 1, archived: Boolean = false): CfsResult<CfsNotesPage> {
        if (page !in 1..10_000) return invalidDraft()
        return request(
            "/notes", CfsNotesMethod.GET, cap = MAX_LIST_BYTES,
            query = mapOf("page" to page.toString(), "archived" to if (archived) "1" else "0"),
        ).parseNotes { data ->
            val items = data["items"] as? JsonArray ?: error("items")
            val more = data.noteBoolean("more") ?: error("more")
            val setup = data.noteBoolean("setup") ?: error("setup")
            require(items.size <= 50 && (!setup || (items.isEmpty() && !more)))
            val summaries = items.map { parseSummary(it as? JsonObject ?: error("note")) }
            require(summaries.all { it.archived == archived } && summaries.distinctBy { it.id }.size == summaries.size)
            CfsNotesPage(summaries, more, setup)
        }
    }

    suspend fun getNote(id: String): CfsResult<CfsNote> {
        if (!NOTE_UUID.matches(id)) return invalidDraft()
        return request("/notes/$id", CfsNotesMethod.GET).parseNotes { parseNote(it, id) }
    }

    /** Allocate once with the caller UUID. Keep that UUID on an explicit retry after an uncertain result. */
    suspend fun createNote(id: String, title: String, body: String): CfsResult<CfsNote> {
        if (!NOTE_UUID.matches(id) || !validNoteDraft(title, body)) return invalidDraft()
        return withTimeoutOrNull(38_000L) {
            val created = request("/notes", CfsNotesMethod.POST, buildJsonObject { put("id", id) }.toString())
                .parseNotes { parseNote(it, id) }
            val note = when (created) {
                is CfsResult.Error -> return@withTimeoutOrNull created
                is CfsResult.Ok -> created.value
            }
            // A note saved by a previous identical attempt is safe to return. Never overwrite a
            // different existing note on create/retry, even when UUID was persisted locally.
            when {
                !note.archived && note.revision == 1L && note.title.isEmpty() && note.body.isEmpty() ->
                    saveNote(id, 1L, title, body)
                !note.archived && note.revision == 2L && note.title == title && note.body == body -> created
                else -> CfsResult.Error(CfsError.CONFLICT, 409)
            }
        } ?: CfsResult.Error(CfsError.NETWORK)
    }

    suspend fun createTextNote(id: String, title: String, text: String): CfsResult<CfsNote> =
        createNote(id, title.trim(), cfsPlainNoteHtml(text))

    suspend fun saveNote(id: String, revision: Long, title: String, body: String): CfsResult<CfsNote> {
        if (!NOTE_UUID.matches(id) || revision !in 1L until MAX_NOTE_REVISION || !validNoteDraft(title, body)) {
            return invalidDraft()
        }
        val payload = buildJsonObject {
            put("revision", revision)
            put("title", title)
            put("body", body)
        }.toString()
        return request("/notes/$id", CfsNotesMethod.PUT, payload).parseNotes { data ->
            parseNote(data, id).also { require(it.revision == revision + 1L && !it.archived) }
        }
    }

    suspend fun archiveNote(id: String, revision: Long, archived: Boolean): CfsResult<CfsNote> {
        if (!NOTE_UUID.matches(id) || revision !in 1L until MAX_NOTE_REVISION) return invalidDraft()
        val payload = buildJsonObject { put("revision", revision); put("archived", archived) }.toString()
        return request("/notes/$id/archive", CfsNotesMethod.POST, payload).parseNotes { data ->
            parseNote(data, id).also { require(it.revision == revision + 1L && it.archived == archived) }
        }
    }

    private suspend fun request(
        route: String,
        method: CfsNotesMethod,
        jsonBody: String? = null,
        cap: Int = MAX_DETAIL_BYTES,
        query: Map<String, String> = emptyMap(),
    ): CfsResult<JsonObject> {
        val cfg = connection ?: return CfsResult.Error(CfsError.INVALID_CONNECTION)
        val base = validCfsBaseUrl(cfg.baseUrl) ?: return CfsResult.Error(CfsError.INVALID_CONNECTION)
        val url = base.newBuilder().encodedPath(base.encodedPath.trimEnd('/') + "/")
            .addQueryParameter("rest_route", "/cfs/v1$route")
            .apply { query.forEach { (key, value) -> addQueryParameter(key, value) } }
            .build()
        val auth = Credentials.basic(cfg.username, cfg.applicationPassword, Charsets.UTF_8)
        return when (val result = transport.request(url, auth, method, jsonBody, cap)) {
            is CfsResult.Error -> result
            is CfsResult.Ok -> {
                val (status, body) = result.value
                when {
                    status !in 200..299 -> CfsResult.Error(notesHttpError(status), status)
                    body.length > cap || body.toByteArray(Charsets.UTF_8).size > cap ->
                        CfsResult.Error(CfsError.TOO_LARGE, status)
                    else -> result.parseNotes { Json.parseToJsonElement(body) as? JsonObject ?: error("json") }
                }
            }
        }
    }

    private fun parseSummary(data: JsonObject): CfsNoteSummary {
        val id = data.noteString("id")?.takeIf(NOTE_UUID::matches) ?: error("id")
        val title = data.noteString("title")?.takeIf(::validNoteTitle) ?: error("title")
        val revision = (data["revision"] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull
            ?.takeIf { it in 1..MAX_NOTE_REVISION } ?: error("revision")
        val archived = data.noteBoolean("archived") ?: error("archived")
        val modified = data.noteString("modified")?.takeIf { it.length <= 40 } ?: error("modified")
        require(runCatching { Instant.parse(modified) }.isSuccess)
        return CfsNoteSummary(id, title, revision, archived, modified)
    }

    private fun parseNote(data: JsonObject, requestedId: String): CfsNote {
        val summary = parseSummary(data)
        require(summary.id == requestedId)
        val body = data.noteString("body")?.takeIf(::validNoteBody) ?: error("body")
        return CfsNote(summary, body)
    }
}

internal fun cfsPlainNoteHtml(text: String): String =
    "<p>" + android.text.TextUtils.htmlEncode(text.trim().replace("\r\n", "\n").replace('\r', '\n'))
        .replace("\n", "<br>") + "</p>"

private const val MAX_LIST_BYTES = 256 * 1024
// Wire JSON may expand escaped UTF-8 text; keep an independent limit from the 5 MiB HTML body.
private const val MAX_DETAIL_BYTES = 16 * 1024 * 1024
private const val MAX_NOTE_BODY_BYTES = 5 * 1024 * 1024
private const val MAX_NOTE_REVISION = 9_007_199_254_740_990L
private val NOTE_UUID = Regex("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}")
private fun validNoteTitle(s: String) = s.length <= 380 && s.codePointCount(0, s.length) <= 190
private fun validNoteBody(s: String) = s.length <= MAX_NOTE_BODY_BYTES && s.toByteArray(Charsets.UTF_8).size <= MAX_NOTE_BODY_BYTES
private fun validNoteDraft(title: String, body: String) = validNoteTitle(title) && validNoteBody(body)
private fun invalidDraft() = CfsResult.Error(CfsError.INVALID_DRAFT)
private fun JsonObject.noteString(key: String) =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.noteBoolean(key: String) =
    (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

private inline fun <T, U> CfsResult<T>.parseNotes(transform: (T) -> U): CfsResult<U> = when (this) {
    is CfsResult.Error -> this
    is CfsResult.Ok -> try {
        CfsResult.Ok(transform(value))
    } catch (_: IllegalArgumentException) {
        CfsResult.Error(CfsError.INVALID_RESPONSE)
    } catch (_: IllegalStateException) {
        CfsResult.Error(CfsError.INVALID_RESPONSE)
    }
}

private fun notesHttpError(status: Int) = when (status) {
    401 -> CfsError.UNAUTHORIZED
    403 -> CfsError.FORBIDDEN
    404 -> CfsError.NOT_FOUND
    409 -> CfsError.CONFLICT
    413 -> CfsError.TOO_LARGE
    in 300..399 -> CfsError.REDIRECT
    in 500..599 -> CfsError.SERVER
    else -> CfsError.REJECTED
}

private object CfsNotesOkHttpTransport : CfsNotesTransport {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(18, TimeUnit.SECONDS)
        .protocols(listOf(Protocol.HTTP_1_1))
        .build()
    private val json = "application/json; charset=utf-8".toMediaType()

    override suspend fun request(
        url: HttpUrl, authorization: String, method: CfsNotesMethod, body: String?, maxBytes: Int,
    ): CfsResult<CfsHttpResponse> = suspendCancellableCoroutine { waiter ->
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .header("Authorization", authorization)
            .method(method.name, body?.toRequestBody(json)?.let { payload ->
                object : RequestBody() {
                    override fun contentType() = payload.contentType()
                    override fun contentLength() = payload.contentLength()
                    override fun isOneShot() = true
                    override fun writeTo(sink: BufferedSink) = payload.writeTo(sink)
                }
            })
            .build()
        val call = client.newCall(request)
        waiter.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                waiter.resume(CfsResult.Error(CfsError.NETWORK))
            }
            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use {
                        val b = it.body
                        val status = it.code
                        if (!it.isSuccessful) CfsResult.Ok(CfsHttpResponse(status, ""))
                        else if (b.contentLength() > maxBytes) CfsResult.Error(CfsError.TOO_LARGE, status)
                        else {
                            val source = b.source()
                            if (source.request(maxBytes.toLong() + 1L)) CfsResult.Error(CfsError.TOO_LARGE, status)
                            else CfsResult.Ok(CfsHttpResponse(status, source.readByteArray().decodeToString(throwOnInvalidSequence = true)))
                        }
                    }
                } catch (_: CharacterCodingException) {
                    CfsResult.Error(CfsError.INVALID_RESPONSE)
                } catch (_: IOException) {
                    CfsResult.Error(CfsError.NETWORK)
                }
                waiter.resume(result)
            }
        })
    }
}
