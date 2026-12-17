package com.wa.beastclient.domain.cfs

import java.io.IOException
import java.time.LocalDate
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
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okhttp3.Response

internal class CfsConnection(
    val baseUrl: String,
    val username: String,
    val applicationPassword: String,
) {
    override fun toString(): String = "CfsConnection(redacted)"
}

internal data class CfsTask(
    val id: Long,
    val title: String,
    val status: String,
    val dueDate: String?,
    val responsibleId: Long?,
) {
    override fun toString(): String = "CfsTask(redacted)"
}

internal data class CfsBoardColumn(val id: String, val name: String)

internal data class CfsBoard(val columns: List<CfsBoardColumn>, val order: List<Long>, val revision: String) {
    override fun toString(): String = "CfsBoard(redacted)"
}

internal data class CfsPerson(val id: Long, val name: String) {
    override fun toString(): String = "CfsPerson(redacted)"
}

/** Reuse clientKey for the same confirmed draft, including after a timeout. Never reuse it for a new task. */
internal data class CfsTaskDraft(
    val clientKey: String,
    val title: String,
    val description: String,
    val dueDate: String? = null,
    val responsibleId: Long? = null,
) {
    override fun toString(): String = "CfsTaskDraft(redacted)"
}

internal enum class CfsError {
    INVALID_CONNECTION, INVALID_DRAFT, UNAUTHORIZED, FORBIDDEN, NOT_FOUND, CONFLICT,
    REDIRECT, REJECTED, SERVER, NETWORK, INVALID_RESPONSE, TOO_LARGE,
    SCHOOL_DESTINATION, HTML_RESPONSE,
}

internal sealed interface CfsResult<out T> {
    data class Ok<T>(val value: T) : CfsResult<T>
    data class Error(val reason: CfsError, val statusCode: Int? = null) : CfsResult<Nothing>
}

internal fun validCfsBaseUrl(input: String): HttpUrl? {
    val trimmed = input.trim()
    if (!trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.length > 2048 ||
        trimmed.any { it.isWhitespace() || it.isISOControl() || it == '\\' } ||
        '@' in trimmed.substring(8).takeWhile { it !in "/?#" }
    ) return null
    return trimmed.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() &&
            it.query == null && it.fragment == null
    }
}

// Keep the same prevention rule for saved connections and the connection test.
private fun isCfsSchoolDestination(url: HttpUrl): Boolean {
    val host = url.host.trimEnd('.')
    return host == "cajuz.gt.tc" || host == "evo.cajuz.tech" ||
        host == "schools.cajuz.tech" || host.endsWith(".schools.cajuz.tech")
}

internal fun normalizedCfsConnection(connection: CfsConnection): CfsConnection? {
    val url = validCfsBaseUrl(connection.baseUrl) ?: return null
    if (isCfsSchoolDestination(url)) return null
    val username = connection.username.trim()
    val password = connection.applicationPassword.filterNot { it.isWhitespace() && !it.isISOControl() }
    if (username.length !in 1..256 || username.any { it == ':' || it.isISOControl() } ||
        password.length !in 1..256 || password.any { it.isWhitespace() || it.isISOControl() }
    ) return null
    return CfsConnection(url.toString(), username, password)
}

internal data class CfsHttpResponse(val status: Int, val body: String, val isHtml: Boolean = false) {
    override fun toString(): String = "CfsHttpResponse(status=$status, body=redacted)"
}

/** Only receives requests built by this client. Implementations must not retry, redirect, or log. */
internal fun interface CfsTransport {
    suspend fun request(url: HttpUrl, authorization: String, jsonBody: String?): CfsResult<CfsHttpResponse>
}

internal class CfsTasksClient(
    connection: CfsConnection,
    private val transport: CfsTransport = CfsOkHttpTransport,
) {
    private val blockedSchoolDestination = validCfsBaseUrl(connection.baseUrl)
        ?.let(::isCfsSchoolDestination) == true
    private val connection = normalizedCfsConnection(connection)

    // Show the destination of a reviewed submission without revealing its install path or credentials.
    val destinationHost: String? = this.connection?.baseUrl?.let(::validCfsBaseUrl)?.let { url ->
        val host = if (':' in url.host) "[${url.host}]" else url.host
        if (url.port == 443) host else "$host:${url.port}"
    }

    suspend fun testConnection(): CfsResult<Unit> {
        if (blockedSchoolDestination) return CfsResult.Error(CfsError.SCHOOL_DESTINATION)
        return read("records", "page,pages", diagnoseHtml = true).mapCfs { response ->
            require((response["page"] as? JsonPrimitive)?.intOrNull == 1)
            require(((response["pages"] as? JsonPrimitive)?.intOrNull ?: -1) >= 0)
        }
    }

    /** Up to five recent pages. This server does not expose a task-only query. */
    suspend fun listTasks(): CfsResult<List<CfsTask>> = withTimeoutOrNull(35_000L) {
        val collected = linkedMapOf<Long, CfsTask>()
        for (page in 1..MAX_PAGES) {
            val pageResult = pagedTasks(page)
            if (pageResult is CfsResult.Error) return@withTimeoutOrNull pageResult
            val (pages, tasks) = (pageResult as CfsResult.Ok).value
            tasks.forEach { collected.putIfAbsent(it.id, it) }
            if (page >= pages) break
        }
        CfsResult.Ok(collected.values.toList())
    } ?: CfsResult.Error(CfsError.NETWORK)

    /**
     * WordPress filters nested fields by array keys, not by applying fields to
     * every row. Select numeric row indices in bounded batches so no private
     * descriptions, checklists, or attachments need to be downloaded.
     */
    private suspend fun pagedTasks(requestedPage: Int): CfsResult<Pair<Int, List<CfsTask>>> {
        var total: Int? = null
        var pageCount = 0
        val tasks = mutableListOf<CfsTask>()
        for (first in 0 until RECORDS_PER_PAGE step RECORDS_FIELD_BATCH) {
            val end = minOf(first + RECORDS_FIELD_BATCH, RECORDS_PER_PAGE)
            val fields = (listOf("page", "pages", "total") + (first until end).flatMap { index ->
                TASK_LIST_FIELDS.map { field -> "items.$index.$field" }
            }).joinToString(",")
            val batch = request("records", fields, null, requestedPage, queryRoute = true).mapCfs { response ->
                val page = (response["page"] as? JsonPrimitive)?.intOrNull ?: error("page")
                val pages = (response["pages"] as? JsonPrimitive)?.intOrNull ?: error("pages")
                val count = (response["total"] as? JsonPrimitive)?.intOrNull ?: error("total")
                require(page == requestedPage && count >= 0 && pages >= 0 &&
                    pages.toLong() == (count.toLong() + RECORDS_PER_PAGE - 1) / RECORDS_PER_PAGE)
                if (total != null) require(total == count && pageCount == pages)
                total = count
                pageCount = pages
                val pageSize = (count.toLong() - (requestedPage - 1L) * RECORDS_PER_PAGE)
                    .coerceIn(0L, RECORDS_PER_PAGE.toLong()).toInt()
                val expected = (minOf(first, pageSize) until minOf(end, pageSize)).toList()
                val rows = when (val raw = response["items"]) {
                    is JsonArray -> raw.mapIndexed { index, row -> index to row }
                    is JsonObject -> raw.entries.map { (index, row) -> (index.toIntOrNull() ?: error("index")) to row }
                    else -> error("items")
                }
                require(rows.map { it.first }.sorted() == expected)
                rows.sortedBy { it.first }.mapNotNull { (_, value) ->
                    val item = value as? JsonObject ?: error("item")
                    if (item.text("kind") == "task" && (item["archived"] as? JsonPrimitive)?.booleanOrNull == false)
                        parseTask(item)
                    else null
                } to (end >= pageSize)
            }
            if (batch is CfsResult.Error) return batch
            val (read, done) = (batch as CfsResult.Ok).value
            tasks.addAll(read)
            if (done) break
        }
        return CfsResult.Ok(pageCount to tasks)
    }

    suspend fun listPeople(): CfsResult<List<CfsPerson>> =
        read("mentionables", "items.type,items.id,items.label").mapCfs { response ->
            val items = response["items"] as? JsonArray ?: error("items")
            require(items.size <= MAX_MENTIONABLES)
            items.mapNotNull { element ->
                val item = element as? JsonObject ?: error("item")
                if (item.text("type") != "user") return@mapNotNull null
                val id = item.id("id") ?: return@mapNotNull null
                val name = item.text("label")?.trim()?.takeIf { it.isNotEmpty() }?.take(180) ?: return@mapNotNull null
                CfsPerson(id, name)
            }.distinctBy { it.id }.take(MAX_PEOPLE)
        }

    /** Call only from the explicit confirmation action. This method does not retry. */
    suspend fun createConfirmedTask(task: CfsTaskDraft): CfsResult<CfsTask> {
        val title = task.title.trim()
        val deadline = task.dueDate?.trim()?.takeIf { it.isNotEmpty() }
        if (!KEY_PATTERN.matches(task.clientKey) || title.length !in 1..180 || title.any { it.isISOControl() } ||
            task.description.length > MAX_INPUT_LENGTH ||
            task.description.any { it.isISOControl() && it !in "\t\n\r" } ||
            (deadline != null && !validDeadline(deadline)) || (task.responsibleId != null && task.responsibleId <= 0L)
        ) return CfsResult.Error(CfsError.INVALID_DRAFT)
        val payload = buildJsonObject {
            put("client_key", task.clientKey)
            put("title", title)
            put("kind", "task")
            put("status", "planned")
            put("description", escapedDescription(task.description))
            if (deadline != null) put("deadline", deadline)
            if (task.responsibleId != null) put("responsible", task.responsibleId)
        }.toString()
        // Restrict the response payload too; this does not alter the POST request body.
        return request("records", "item.id,item.title,item.kind,item.status,item.deadline,item.responsible", payload).mapCfs {
            val saved = it["item"] as? JsonObject ?: error("item")
            require(saved.text("kind") == "task")
            parseTask(saved)
        }
    }

    suspend fun readBoard(): CfsResult<CfsBoard> =
        request("board", "columns,order,revision", null, queryRoute = true).mapCfs { data ->
            val columns = data["columns"] as? JsonArray ?: error("columns")
            require(columns.size in 1..40)
            val parsed = columns.map { row ->
                val item = row as? JsonObject ?: error("column")
                val id = item.text("id")?.takeIf { COLUMN_ID.matches(it) } ?: error("column id")
                val name = item.text("name")?.trim()?.takeIf { it.length in 1..70 } ?: error("column name")
                CfsBoardColumn(id, name)
            }
            require(parsed.distinctBy { it.id }.size == parsed.size)
            val order = (data["order"] as? JsonArray)?.mapNotNull {
                (it as? JsonPrimitive)?.longOrNull?.takeIf { n -> n > 0 }
            } ?: error("order")
            val revision = data.text("revision")?.takeIf(REVISION::matches) ?: error("revision")
            CfsBoard(parsed, order, revision)
        }

    /** One explicit write. Refuse if the task has changed since the user saw it. */
    suspend fun moveTask(task: CfsTask, board: CfsBoard, column: CfsBoardColumn): CfsResult<CfsTask> {
        if (task.id <= 0L || column !in board.columns || column.id == task.status ||
            !COLUMN_ID.matches(column.id) || !REVISION.matches(board.revision)) {
            return CfsResult.Error(CfsError.INVALID_DRAFT)
        }
        val loaded = request("records/${task.id}", "item.id,item.kind,item.status,item.revision,item.archived",
            null, queryRoute = true)
        if (loaded is CfsResult.Error) return loaded
        val item = (loaded as CfsResult.Ok).value["item"] as? JsonObject
            ?: return CfsResult.Error(CfsError.INVALID_RESPONSE)
        if (item.id("id") != task.id || item.text("kind") != "task" || item.text("status") != task.status ||
            (item["archived"] as? JsonPrimitive)?.booleanOrNull != false) return CfsResult.Error(CfsError.CONFLICT)
        val revision = item.text("revision")?.takeIf(REVISION::matches)
            ?: return CfsResult.Error(CfsError.INVALID_RESPONSE)
        val payload = buildJsonObject {
            put("action", "move")
            put("id", task.id)
            put("column", column.id)
            put("revision", revision)
            put("board_revision", board.revision)
        }.toString()
        return request("board", "item.id,item.kind,item.title,item.status,item.deadline,item.responsible", payload,
            queryRoute = true).mapCfs { response ->
            val saved = response["item"] as? JsonObject ?: error("item")
            require(saved.id("id") == task.id && saved.text("kind") == "task" && saved.text("status") == column.id)
            parseTask(saved)
        }
    }

    private suspend fun read(endpoint: String, fields: String, page: Int = 1, diagnoseHtml: Boolean = false): CfsResult<JsonObject> =
        request(endpoint, fields, null, page, diagnoseHtml = diagnoseHtml)

    private suspend fun request(endpoint: String, fields: String, body: String?, page: Int = 1, queryRoute: Boolean = false, diagnoseHtml: Boolean = false): CfsResult<JsonObject> {
        val cfg = connection ?: return CfsResult.Error(CfsError.INVALID_CONNECTION)
        val base = validCfsBaseUrl(cfg.baseUrl) ?: return CfsResult.Error(CfsError.INVALID_CONNECTION)
        val url = base.newBuilder().apply {
            if (queryRoute) {
                encodedPath(base.encodedPath.trimEnd('/') + "/")
                addQueryParameter("rest_route", "/cfs/v1/agenda/$endpoint")
            } else addPathSegments("wp-json/cfs/v1/agenda/$endpoint")
        }
            .addQueryParameter("_fields", fields)
            .apply { if (endpoint == "records" && body == null) addQueryParameter("page", page.toString()) }
            .build()
        val authorization = Credentials.basic(cfg.username, cfg.applicationPassword, Charsets.UTF_8)
        return when (val result = transport.request(url, authorization, body)) {
            is CfsResult.Error -> result
            is CfsResult.Ok -> {
                val response = result.value
                val status = response.status
                if (diagnoseHtml && response.isHtml && (status in 200..299 || status in setOf(401, 403, 429, 503))) {
                    return CfsResult.Error(CfsError.HTML_RESPONSE, status)
                }
                if (status !in 200..299) return CfsResult.Error(httpError(status), status)
                if (response.body.length > MAX_RESPONSE_BYTES) return CfsResult.Error(CfsError.TOO_LARGE, status)
                try {
                    CfsResult.Ok(Json.parseToJsonElement(response.body) as? JsonObject ?: error("Response"))
                } catch (_: IllegalArgumentException) {
                    CfsResult.Error(CfsError.INVALID_RESPONSE, status)
                } catch (_: IllegalStateException) {
                    CfsResult.Error(CfsError.INVALID_RESPONSE, status)
                }
            }
        }
    }

    private fun parseTask(item: JsonObject): CfsTask {
        val id = item.id("id") ?: error("task id")
        val title = item.text("title")?.trim()?.take(180)?.takeIf { it.isNotEmpty() } ?: error("task title")
        val status = item.text("status")?.takeIf { it.length in 1..40 } ?: error("task status")
        val dueDate = item.text("deadline")?.takeIf(::validDeadline)
        return CfsTask(id, title, status, dueDate, item.id("responsible"))
    }
}

private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.id(key: String): Long? = (get(key) as? JsonPrimitive)?.longOrNull?.takeIf { it > 0L }
private fun validDeadline(value: String): Boolean =
    ISO_DATE.matches(value) && runCatching { LocalDate.parse(value); true }.getOrDefault(false)

private fun escapedDescription(text: String): String = buildString {
    text.replace("\r\n", "\n").replace('\r', '\n').forEach { char ->
        append(when (char) {
            '&' -> "&amp;"
            '<' -> "&lt;"
            '>' -> "&gt;"
            '"' -> "&quot;"
            '\'' -> "&#39;"
            '\n' -> "<br>\n"
            else -> char.toString()
        })
    }
}

private inline fun <T, U> CfsResult<T>.mapCfs(transform: (T) -> U): CfsResult<U> = when (this) {
    is CfsResult.Error -> this
    is CfsResult.Ok -> try {
        CfsResult.Ok(transform(value))
    } catch (_: IllegalArgumentException) {
        CfsResult.Error(CfsError.INVALID_RESPONSE)
    } catch (_: IllegalStateException) {
        CfsResult.Error(CfsError.INVALID_RESPONSE)
    }
}

private fun httpError(status: Int): CfsError = when (status) {
    401 -> CfsError.UNAUTHORIZED
    403 -> CfsError.FORBIDDEN
    404 -> CfsError.NOT_FOUND
    409 -> CfsError.CONFLICT
    in 300..399 -> CfsError.REDIRECT
    in 500..599 -> CfsError.SERVER
    else -> CfsError.REJECTED
}

private const val MAX_RESPONSE_BYTES = 384 * 1024
private const val MAX_INPUT_LENGTH = 8_000
private const val MAX_RECORDS = 100
private const val RECORDS_PER_PAGE = 100
private const val RECORDS_FIELD_BATCH = 25
private val TASK_LIST_FIELDS = listOf("id", "title", "kind", "status", "deadline", "responsible", "archived")
private const val MAX_PAGES = 5
private const val MAX_PEOPLE = 250
private const val MAX_MENTIONABLES = 1_000
private val KEY_PATTERN = Regex("[A-Za-z0-9_-]{12,90}")
private val COLUMN_ID = Regex("[a-z0-9_]{1,40}")
private val REVISION = Regex("[a-f0-9]{64}")
private val ISO_DATE = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")

internal object CfsOkHttpTransport : CfsTransport {
    // Dedicated client: does not use a messaging connection, cache, cookies or interceptor.
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(18, TimeUnit.SECONDS)
        // Avoid HTTP/2 origin coalescing: this client sends a site-specific credential.
        .protocols(listOf(Protocol.HTTP_1_1))
        .build()
    private val json = "application/json; charset=utf-8".toMediaType()

    override suspend fun request(url: HttpUrl, authorization: String, jsonBody: String?): CfsResult<CfsHttpResponse> =
        suspendCancellableCoroutine { waiter ->
            val request = Request.Builder().url(url)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-store")
                .header("Authorization", authorization)
                .apply {
                    if (jsonBody != null) {
                        val body = jsonBody.toRequestBody(json)
                        // OkHttp must not replay a confirmed write on HTTP follow-up responses.
                        post(object : RequestBody() {
                            override fun contentType() = body.contentType()
                            override fun contentLength() = body.contentLength()
                            override fun isOneShot() = true
                            override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
                        })
                    }
                }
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
                            val status = it.code
                            val b = it.body
                            val html = b.contentType()?.let { type ->
                                (type.type == "text" && type.subtype == "html") ||
                                    (type.type == "application" && type.subtype == "xhtml+xml")
                            } == true
                            if (!it.isSuccessful) CfsResult.Ok(CfsHttpResponse(status, "", html))
                            else if (b.contentLength() > MAX_RESPONSE_BYTES) CfsResult.Error(CfsError.TOO_LARGE, status)
                            else {
                                val source = b.source()
                                if (source.request(MAX_RESPONSE_BYTES.toLong() + 1L)) CfsResult.Error(CfsError.TOO_LARGE, status)
                                else CfsResult.Ok(CfsHttpResponse(status, source.readByteArray().decodeToString(throwOnInvalidSequence = true), html))
                            }
                        }
                    } catch (_: java.nio.charset.CharacterCodingException) {
                        CfsResult.Error(CfsError.INVALID_RESPONSE)
                    } catch (_: Exception) {
                        CfsResult.Error(CfsError.NETWORK)
                    }
                    waiter.resume(result)
                }
            })
        }
}
