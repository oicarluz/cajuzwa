package com.wa.beastclient.domain.google

import com.wa.beastclient.domain.mail.MailException
import com.wa.beastclient.domain.mail.MailFolder
import com.wa.beastclient.domain.mail.MailHeader
import com.wa.beastclient.domain.mail.MailInbox
import com.wa.beastclient.domain.mail.MailProblem
import com.wa.beastclient.domain.mail.MailSource
import com.wa.beastclient.domain.mail.encodeFormattedMail
import com.wa.beastclient.domain.mail.OfflineMailCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

internal class GoogleGmailSource(
    private val owner: GoogleOwner,
    private val access: suspend () -> VerifiedGoogleAccess,
    private val folder: MailFolder = MailFolder.INBOX,
    private val testRequest: (suspend (List<String>, Map<String, String>) -> JSONObject)? = null,
    private val testWrite: (suspend (List<String>, JSONObject) -> JSONObject)? = null,
    private val diskFor: ((MailFolder) -> OfflineMailCache)? = null,
) : MailSource {
    private val binding = "google:${owner.subject}:${folder.name}"
    private val mutex = Mutex()
    // The cursor and headers are scoped to this owner and folder; never store tokens in the cache.
    private var cursor: String? = null
    private var threads = emptyMap<String, List<MailHeader>>()
    private var snapshot: MailInbox? = null

    private val disk = diskFor?.invoke(folder)
    private var restored = false
    private var laterLabelId: String? = null
    val googleOwner: GoogleOwner get() = owner
    fun sourceFor(target: MailFolder) = GoogleGmailSource(owner, access, target, testRequest, testWrite, diskFor)

    private suspend fun restore() {
        if (restored) return
        restored = true
        val record = withContext(Dispatchers.IO) { disk?.gmailSnapshot() } ?: return
        if (!validCursor(record.first) || record.second.binding != binding || record.second.address != owner.email ||
            record.second.items.any { !validId(it.id) || it.threadId?.let(::validId) != true }) return
        cursor = record.first
        snapshot = record.second
        threads = record.second.items.groupBy { requireNotNull(it.threadId) }
    }

    suspend fun cachedInbox(): MailInbox? = mutex.withLock { restore(); snapshot }

    private suspend fun persist() {
        val value = snapshot ?: return
        val mark = cursor ?: return
        withContext(Dispatchers.IO) { runCatching { disk?.saveGmailSnapshot(mark, value) } }
    }

    override suspend fun inbox(refresh: Boolean): MailInbox = mutex.withLock {
        restore()
        val verified = access()
        if (verified.owner.subject != owner.subject) throw MailException(MailProblem.AUTH)
        if (folder == MailFolder.LATER) {
            val currentLabel = findLaterLabel(verified)
            if (currentLabel != laterLabelId) {
                laterLabelId = currentLabel
                return@withLock fullSync(verified)
            }
        }
        val previous = cursor
        if (previous == null || snapshot == null) return@withLock fullSync(verified)
        val delta = try { history(verified, previous) }
        catch (e: MailException) { if (e.problem == MailProblem.STALE) null else throw e }
        if (delta == null) return@withLock fullSync(verified)
        if (delta.changed.isEmpty()) {
            if (cursor != delta.cursor) {
                cursor = delta.cursor
                persist()
            }
            return@withLock requireNotNull(snapshot)
        }
        // A light list request updates membership/order. Only changed or newly visible
        // threads need metadata, including the replacement when a thread is archived.
        val next = loadThreads(verified, listedThreads(verified), delta.changed, threads)
        commit(next, delta.cursor)
    }

    private suspend fun fullSync(verified: VerifiedGoogleAccess): MailInbox {
        // Sample the history watermark before loading headers so changes during
        // the initial list are eligible for the following incremental refresh.
        val watermark = call(verified, listOf("profile"), emptyMap()).optString("historyId")
        if (!validCursor(watermark)) throw MailException(MailProblem.NETWORK)
        val next = loadThreads(verified, listedThreads(verified), emptySet(), emptyMap())
        return commit(next, watermark)
    }

    private suspend fun commit(next: Map<String, List<MailHeader>>, nextCursor: String): MailInbox {
        val items = next.values.flatten().distinctBy { it.id }.sortedByDescending { it.timestampMillis }
        val result = MailInbox(binding, owner.email, items)
        threads = next
        cursor = nextCursor
        snapshot = result
        persist()
        return result
    }

    private suspend fun listedThreads(verified: VerifiedGoogleAccess): List<String> {
        val filter = when (folder) {
            MailFolder.ARCHIVED -> mapOf("q" to "-in:inbox -in:trash -in:spam -in:drafts")
            MailFolder.LATER -> {
                val label = laterLabelId ?: return emptyList()
                mapOf("labelIds" to label)
            }
            else -> mapOf("labelIds" to folder.name)
        }
        val list = call(verified, listOf("threads"), filter + mapOf(
            "maxResults" to "40", "includeSpamTrash" to (folder == MailFolder.SPAM || folder == MailFolder.TRASH).toString(),
            "fields" to "threads(id),nextPageToken")).optJSONArray("threads")
        return (0 until (list?.length() ?: 0)).mapNotNull { list?.optJSONObject(it)?.optString("id") }
            .filter(::validId).distinct()
    }

    private suspend fun loadThreads(verified: VerifiedGoogleAccess, ids: List<String>, changed: Set<String>,
        old: Map<String, List<MailHeader>>): Map<String, List<MailHeader>> = coroutineScope {
        val items = Semaphore(4)
        ids.map { id ->
            async { id to if (id in old && id !in changed) old.getValue(id)
                else items.withPermit { readThread(verified, id) } }
        }.awaitAll().toMap()
    }

    private data class Delta(val cursor: String, val changed: Set<String>)

    private suspend fun history(verified: VerifiedGoogleAccess, start: String): Delta? {
        val changed = linkedSetOf<String>()
        val seen = mutableSetOf<String>()
        var page: String? = null
        repeat(20) {
            val query = mapOf("startHistoryId" to start, "maxResults" to "100") +
                (page?.let { mapOf("pageToken" to it) } ?: emptyMap())
            val response = call(verified, listOf("history"), query)
            val records = response.optJSONArray("history")
            for (i in 0 until (records?.length() ?: 0)) {
                val row = records?.optJSONObject(i) ?: return null
                var observed = false
                for (kind in listOf("messages", "messagesAdded", "messagesDeleted", "labelsAdded", "labelsRemoved")) {
                    val entries = row.optJSONArray(kind) ?: continue
                    for (j in 0 until entries.length()) {
                        val entry = entries.optJSONObject(j) ?: return null
                        val message = if (kind == "messages") entry else entry.optJSONObject("message") ?: return null
                        val thread = message.optString("threadId")
                        if (!validId(thread)) return null
                        changed += thread
                        observed = true
                    }
                }
                if (!observed || changed.size > 500) return null
            }
            page = response.optString("nextPageToken").takeIf(String::isNotBlank)
            if (page == null) {
                val end = response.optString("historyId")
                if (!validCursor(end)) return null
                return Delta(end, changed)
            }
            if (!seen.add(requireNotNull(page))) return null
        }
        return null
    }

    override suspend fun read(binding: String, id: String): String {
        if (binding != this.binding || !validId(id)) throw MailException(MailProblem.STALE)
        if (folder != MailFolder.DRAFT) withContext(Dispatchers.IO) { disk?.body(binding, id) }?.let { return it }
        val payload = call(access(), listOf("messages", id), mapOf("format" to "full"))
        if (payload.optString("id") != id) throw MailException(MailProblem.STALE)
        val part = payload.optJSONObject("payload")
        val html = bodyPart(part, "text/html")
        if (!html.isNullOrBlank()) {
            val formatted = encodeFormattedMail(html)
            if (formatted.isNotBlank()) {
                if (folder != MailFolder.DRAFT) withContext(Dispatchers.IO) { runCatching { disk?.saveBody(binding, id, formatted) } }
                return formatted
            }
        }
        val plain = bodyPart(part, "text/plain")
        val text = (plain?.takeIf(String::isNotBlank) ?: payload.optString("snippet")).take(60_000)
        if (folder != MailFolder.DRAFT) withContext(Dispatchers.IO) { runCatching { disk?.saveBody(binding, id, text) } }
        return text
    }

    private suspend fun readThread(access: VerifiedGoogleAccess, id: String): List<MailHeader> {
        val item = try { call(access, listOf("threads", id), mapOf("format" to "metadata",
            "fields" to "id,messages(id,threadId,internalDate,labelIds,snippet,payload(headers(name,value)) )".replace(" ", ""))) }
        catch (e: MailException) { if (e.problem == MailProblem.STALE) return emptyList() else throw e }
        if (item.optString("id") != id) throw MailException(MailProblem.STALE)
        val messages = item.optJSONArray("messages") ?: return emptyList()
        val rows = (0 until messages.length()).mapNotNull { messages.optJSONObject(it) }
        fun labels(row: JSONObject): Set<String> = row.optJSONArray("labelIds").let { array ->
            (0 until (array?.length() ?: 0)).mapNotNull { array?.optString(it) }.toSet()
        }
        if (folder == MailFolder.ARCHIVED) {
            if (rows.any { "INBOX" in labels(it) }) return emptyList()
            if (rows.none { labels(it).none { label -> label in setOf("SPAM", "TRASH", "DRAFT") } }) return emptyList()
        } else if (folder == MailFolder.LATER) {
            if (laterLabelId == null || rows.none { laterLabelId in labels(it) &&
                    labels(it).none { label -> label in setOf("SPAM", "TRASH", "DRAFT") } }) return emptyList()
        } else if (rows.none { folder.name in labels(it) }) return emptyList()
        return rows.mapNotNull { row ->
            val rowLabels = labels(row)
            if (folder == MailFolder.SPAM || folder == MailFolder.TRASH || folder == MailFolder.DRAFT) {
                if (folder.name !in rowLabels) return@mapNotNull null
            } else if (rowLabels.any { it in setOf("SPAM", "TRASH", "DRAFT") }) return@mapNotNull null
            val mid = row.optString("id")
            if (!validId(mid) || row.optString("threadId") != id) throw MailException(MailProblem.STALE)
            val values = row.optJSONObject("payload")?.optJSONArray("headers")
            fun header(name: String): String = (0 until (values?.length() ?: 0)).asSequence()
                .mapNotNull { values?.optJSONObject(it) }.firstOrNull { it.optString("name").equals(name, true) }
                ?.optString("value").orEmpty()
            val outgoing = "SENT" in rowLabels || "DRAFT" in rowLabels
            MailHeader(mid, header("Subject").take(1000), header(if (outgoing) "To" else "From").take(1000),
                header("Date").take(100), "UNREAD" !in rowLabels, row.optString("internalDate").toLongOrNull(),
                outgoing = outgoing, threadId = id, snippet = row.optString("snippet").take(300))
        }
    }

    private fun bodyPart(part: JSONObject?, mime: String, level: Int = 0, budget: IntArray = intArrayOf(128)): String? {
        if (part == null || level >= 20 || budget[0]-- <= 0 || part.optString("filename").isNotEmpty()) return null
        val headers = part.optJSONArray("headers")
        val attached = (0 until (headers?.length() ?: 0)).any {
            val value = headers?.optJSONObject(it)
            value?.optString("name").equals("Content-Disposition", true) &&
                value?.optString("value")?.substringBefore(';')?.trim().equals("attachment", true)
        }
        if (attached) return null
        if (part.optString("mimeType") == mime) {
            val body = part.optJSONObject("body")?.optString("data")?.takeIf { it.isNotBlank() && it.length < 1_000_000 }
            return body?.let { runCatching { Base64.getUrlDecoder().decode(it).decodeToString() }.getOrNull() }
        }
        // A forwarded message or attachment is not the primary body.
        if (!part.optString("mimeType").startsWith("multipart/")) return null
        val parts = part.optJSONArray("parts")
        return (0 until (parts?.length() ?: 0)).firstNotNullOfOrNull {
            bodyPart(parts?.optJSONObject(it), mime, level + 1, budget)?.takeIf(String::isNotBlank)
        }
    }

    val canArchive get() = folder == MailFolder.INBOX
    val canRestore get() = folder == MailFolder.ARCHIVED
    val isDraftFolder get() = folder == MailFolder.DRAFT

    /** Archive/restore changes labels only. Never delete, send, or retry a mutation automatically. */
    suspend fun setArchived(expectedBinding: String, threadId: String, archived: Boolean) = mutex.withLock {
        if (expectedBinding != binding || !validId(threadId) ||
            (if (archived) !canArchive else !canRestore) || threads[threadId].isNullOrEmpty())
            throw MailException(MailProblem.STALE)
        val verified = access()
        val body = JSONObject().put(if (archived) "removeLabelIds" else "addLabelIds", JSONArray(listOf("INBOX")))
        val result = call(verified, listOf("threads", threadId, "modify"), emptyMap(), body)
        if (result.optString("id") != threadId) throw MailException(MailProblem.STALE)
        // Gmail is authoritative; do not advance historyId for a local mutation.
        commit(threads - threadId, requireNotNull(cursor))
        Unit
    }

    val canMarkLater get() = folder != MailFolder.TRASH && folder != MailFolder.SPAM && folder != MailFolder.DRAFT
    val isLaterFolder get() = folder == MailFolder.LATER

    private suspend fun findLaterLabel(verified: VerifiedGoogleAccess): String? {
        val labels = call(verified, listOf("labels"), emptyMap()).optJSONArray("labels")
        return (0 until (labels?.length() ?: 0)).mapNotNull { labels?.optJSONObject(it) }
            .firstOrNull { it.optString("name") == LATER_LABEL && it.optString("type") == "user" }
            ?.optString("id")?.takeIf(::validId)
    }

    suspend fun setLater(expectedBinding: String, threadId: String, enabled: Boolean) = mutex.withLock {
        if (!canMarkLater || expectedBinding != binding || !validId(threadId) || threads[threadId].isNullOrEmpty())
            throw MailException(MailProblem.STALE)
        val verified = access()
        var label = findLaterLabel(verified)
        if (label == null && enabled) {
            label = try {
                call(verified, listOf("labels"), emptyMap(), JSONObject().put("name", LATER_LABEL)
                    .put("labelListVisibility", "labelShow").put("messageListVisibility", "show"))
                    .optString("id").takeIf(::validId)
            } catch (e: MailException) {
                // Concurrent client may have created the unique label. Reconcile, never blindly retry.
                findLaterLabel(verified) ?: throw e
            }
        }
        if (label != null) {
            val body = JSONObject().put(if (enabled) "addLabelIds" else "removeLabelIds", JSONArray(listOf(label)))
            val result = call(verified, listOf("threads", threadId, "modify"), emptyMap(), body)
            if (result.optString("id") != threadId) throw MailException(MailProblem.STALE)
        } else if (enabled) throw MailException(MailProblem.NETWORK)
        if (!enabled && folder == MailFolder.LATER) commit(threads - threadId, requireNotNull(cursor))
        Unit
    }

    val canTrash get() = folder != MailFolder.TRASH && folder != MailFolder.DRAFT
    suspend fun trash(expectedBinding: String, threadId: String) = mutex.withLock {
        if (!canTrash || expectedBinding != binding || !validId(threadId) || threads[threadId].isNullOrEmpty())
            throw MailException(MailProblem.STALE)
        val result = call(access(), listOf("threads", threadId, "trash"), emptyMap(), JSONObject())
        if (result.optString("id") != threadId) throw MailException(MailProblem.STALE)
        commit(threads - threadId, requireNotNull(cursor))
        Unit
    }

    /** Gmail assigns the durable draft ID; creating a draft never sends it. */
    suspend fun createDraft(to: String, subject: String, text: String,
        cc: String = "", attachments: List<GoogleMailAttachment> = emptyList()): String {
        val verified = access()
        if (verified.owner.subject != owner.subject) throw MailException(MailProblem.AUTH)
        val raw = withContext(Dispatchers.IO) { newGoogleDraftRaw(owner.email, to, subject, text, cc, attachments) }
        val body = JSONObject().put("message", JSONObject().put("raw", raw))
        val response = call(verified, listOf("drafts"), emptyMap(), body)
        return response.optString("id").takeIf(::validId) ?: throw MailException(MailProblem.NETWORK)
    }

    suspend fun sendDraft(draftId: String): String {
        require(validId(draftId))
        val result = call(access(), listOf("drafts", "send"), emptyMap(), JSONObject().put("id", draftId))
        return result.optString("id").takeIf(::validId) ?: throw MailException(MailProblem.NETWORK)
    }

    private suspend fun call(access: VerifiedGoogleAccess, path: List<String>, query: Map<String, String>, body: JSONObject? = null): JSONObject {
        if (access.owner.subject != owner.subject) throw MailException(MailProblem.AUTH)
        if (body != null) testWrite?.let { return it(path, body) }
        else testRequest?.let { return it(path, query) }
        return withContext(Dispatchers.IO) {
            val url = "https://gmail.googleapis.com/gmail/v1/users/me".toHttpUrl().newBuilder().apply {
                path.forEach { addPathSegment(it) }; query.forEach { (k, v) -> addQueryParameter(k, v) }
            }.build()
            val request = Request.Builder().url(url).header("Authorization", "Bearer ${access.token}").apply {
                if (body != null) post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            }.build()
            val response = try { (if (body == null) http else mutationHttp).newCall(request).execute() } catch (_: java.io.IOException) { throw MailException(MailProblem.NETWORK) }
            response.use {
                if (!it.isSuccessful) throw MailException(when (it.code) {
                    401 -> MailProblem.AUTH
                    403 -> MailProblem.ACCESS
                    404 -> MailProblem.STALE
                    else -> MailProblem.NETWORK
                })
                val payload = it.peekBody(2_097_153).bytes()
                if (payload.size > 2_097_152) throw MailException(MailProblem.TOO_LARGE)
                try { JSONObject(payload.decodeToString()) } catch (_: org.json.JSONException) { throw MailException(MailProblem.NETWORK) }
            }
        }
    }

    companion object {
        const val LATER_LABEL = "Cajuz/Ver mais tarde"
        private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
        private val mutationHttp = http.newBuilder().retryOnConnectionFailure(false).build()
        private fun validId(id: String): Boolean = id.matches(Regex("[A-Za-z0-9_-]{1,128}"))
        private fun validCursor(id: String): Boolean = id.matches(Regex("[0-9]{1,40}"))
    }
}
