package com.wa.beastclient.domain.google

import android.util.Base64
import com.wa.beastclient.domain.mail.MailException
import com.wa.beastclient.domain.mail.MailFolder
import com.wa.beastclient.domain.mail.MailHeader
import com.wa.beastclient.domain.mail.MailInbox
import com.wa.beastclient.domain.mail.MailProblem
import com.wa.beastclient.domain.mail.MailSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal class GoogleGmailSource(
    private val owner: GoogleOwner,
    private val access: suspend () -> VerifiedGoogleAccess,
    private val folder: MailFolder = MailFolder.INBOX,
) : MailSource {
    private val binding = "google:${owner.subject}:${folder.name}"
    fun sourceFor(target: MailFolder) = GoogleGmailSource(owner, access, target)

    override suspend fun inbox(refresh: Boolean): MailInbox = coroutineScope {
        val verified = access()
        val list = call(verified, emptyList(), mapOf("labelIds" to folder.name, "maxResults" to "40"))
            .optJSONArray("messages")
        val items = Semaphore(4)
        val headers = (0 until (list?.length() ?: 0)).mapNotNull { list?.optJSONObject(it)?.optString("id") }
            .filter(::validId).distinct().map { id ->
                async { items.withPermit { readHeader(verified, id) } }
            }.awaitAll().filterNotNull().sortedByDescending { it.timestampMillis }
        MailInbox(binding, owner.email, headers)
    }

    override suspend fun read(binding: String, id: String): String {
        if (binding != this.binding || !validId(id)) throw MailException(MailProblem.STALE)
        val payload = call(access(), listOf(id), mapOf("format" to "full"))
        val body = plainPart(payload.optJSONObject("payload"))
        return (body ?: payload.optString("snippet")).take(60_000)
    }

    private suspend fun readHeader(access: VerifiedGoogleAccess, id: String): MailHeader? {
        val item = try { call(access, listOf(id), mapOf("format" to "metadata")) }
        catch (e: MailException) { if (e.problem == MailProblem.STALE) return null else throw e }
        val values = item.optJSONObject("payload")?.optJSONArray("headers")
        val labels = item.optJSONArray("labelIds")
        fun header(name: String): String = (0 until (values?.length() ?: 0)).asSequence()
            .mapNotNull { values?.optJSONObject(it) }.firstOrNull { it.optString("name").equals(name, true) }
            ?.optString("value").orEmpty()
        val outgoing = (0 until (labels?.length() ?: 0)).any { labels?.optString(it) == "SENT" }
        return MailHeader(id, header("Subject").take(1000), header(if (outgoing) "To" else "From").take(1000),
            header("Date").take(100), (0 until (labels?.length() ?: 0)).none { labels?.optString(it) == "UNREAD" },
            item.optString("internalDate").toLongOrNull(), outgoing = outgoing)
    }

    private fun plainPart(part: JSONObject?, level: Int = 0): String? {
        if (part == null || level >= 20 || part.optString("filename").isNotEmpty()) return null
        if (part.optString("mimeType") == "text/plain") {
            val body = part.optJSONObject("body")?.optString("data")?.takeIf { it.isNotBlank() && it.length < 1_000_000 }
            return body?.let { runCatching { Base64.decode(it, Base64.URL_SAFE).decodeToString() }.getOrNull() }
        }
        val parts = part.optJSONArray("parts")
        return (0 until (parts?.length() ?: 0)).firstNotNullOfOrNull { plainPart(parts?.optJSONObject(it), level + 1) }
    }

    private suspend fun call(access: VerifiedGoogleAccess, path: List<String>, query: Map<String, String>): JSONObject =
        withContext(Dispatchers.IO) {
            if (access.owner.subject != owner.subject) throw MailException(MailProblem.AUTH)
            val url = "https://gmail.googleapis.com/gmail/v1/users/me/messages".toHttpUrl().newBuilder().apply {
                path.forEach { addPathSegment(it) }; query.forEach { (k, v) -> addQueryParameter(k, v) }
            }.build()
            val request = Request.Builder().url(url).header("Authorization", "Bearer ${access.token}").build()
            val response = try { http.newCall(request).execute() } catch (_: java.io.IOException) { throw MailException(MailProblem.NETWORK) }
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

    private companion object {
        val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
        fun validId(id: String): Boolean = id.matches(Regex("[A-Za-z0-9_-]{1,128}"))
    }
}
