package com.wa.beastclient.domain.google

import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal class GoogleApiError(val status: Int) : IOException("Google API returned HTTP $status")

internal class GoogleCalendarApi {
    private val root = "https://www.googleapis.com/calendar/v3/".toHttpUrl()

    suspend fun calendars(access: VerifiedGoogleAccess): List<JSONObject> =
        listPages(access, listOf("users", "me", "calendarList"), mapOf("minAccessRole" to "reader", "maxResults" to "250"))

    suspend fun occurrences(access: VerifiedGoogleAccess, calendar: String, from: Instant, until: Instant): List<JSONObject> {
        require(until > from)
        return listPages(access, listOf("calendars", calendar, "events"), mapOf(
            "timeMin" to from.toString(), "timeMax" to until.toString(), "singleEvents" to "true",
            "showDeleted" to "false", "orderBy" to "startTime", "maxResults" to "250"
        ))
    }

    /** Query all authorized calendar sources within a bounded occurrence window. */
    suspend fun searchOccurrences(access: VerifiedGoogleAccess, calendar: String, from: Instant, until: Instant, query: String): List<JSONObject> {
        require(until > from && query.length in 2..180)
        return listPages(access, listOf("calendars", calendar, "events"), mapOf(
            "timeMin" to from.toString(), "timeMax" to until.toString(), "singleEvents" to "true",
            "showDeleted" to "false", "orderBy" to "startTime", "maxResults" to "100", "q" to query
        ))
    }

    suspend fun event(access: VerifiedGoogleAccess, calendar: String, id: String): JSONObject =
        call(access, listOf("calendars", calendar, "events", id))

    suspend fun create(access: VerifiedGoogleAccess, calendar: String, id: String, fields: JSONObject): JSONObject {
        require(id.matches(Regex("[a-v0-9]{5,1024}")))
        val copy = JSONObject(fields.toString()).put("id", id)
        return call(access, listOf("calendars", calendar, "events"), "POST", copy)
    }

    suspend fun update(access: VerifiedGoogleAccess, calendar: String, event: String, etag: String, fields: JSONObject): JSONObject {
        require(etag.isNotBlank())
        return call(access, listOf("calendars", calendar, "events", event), "PATCH", fields, etag)
    }

    suspend fun delete(access: VerifiedGoogleAccess, calendar: String, event: String, etag: String) {
        require(etag.isNotBlank())
        call(access, listOf("calendars", calendar, "events", event), "DELETE", etag = etag)
    }

    private suspend fun listPages(access: VerifiedGoogleAccess, path: List<String>, query: Map<String, String>): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        val seen = mutableSetOf<String>()
        var page: String? = null
        repeat(40) {
            val body = call(access, path, query = query + (page?.let { mapOf("pageToken" to it) } ?: emptyMap()))
            body.optJSONArray("items")?.let { items ->
                repeat(items.length()) { index -> items.optJSONObject(index)?.let(result::add) }
            }
            page = body.optString("nextPageToken").takeIf(String::isNotBlank)
            if (page == null) return result
            if (!seen.add(requireNotNull(page))) throw IOException("Google returned a repeating page")
        }
        throw IOException("Google Calendar pagination limit")
    }

    private suspend fun call(access: VerifiedGoogleAccess, path: List<String>, verb: String = "GET",
                             body: JSONObject? = null, etag: String? = null, query: Map<String, String> = emptyMap()): JSONObject =
        withContext(Dispatchers.IO) {
            val url = root.newBuilder().apply {
                path.forEach { addPathSegment(it) }
                query.forEach { (key, value) -> addQueryParameter(key, value) }
                if (verb != "GET") addQueryParameter("sendUpdates", "none")
            }.build()
            val request = Request.Builder().url(url).header("Authorization", "Bearer ${access.token}").apply {
                if (etag != null) header("If-Match", etag)
                method(verb, body?.toString()?.toRequestBody(json))
            }.build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw GoogleApiError(response.code)
                if (response.code == 204) return@use JSONObject()
                val payload = response.peekBody(8_388_609).bytes()
                if (payload.size > 8_388_608) throw IOException("Google response too large")
                JSONObject(payload.decodeToString())
            }
        }

    private companion object {
        val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
        val json = "application/json; charset=utf-8".toMediaType()
    }
}
