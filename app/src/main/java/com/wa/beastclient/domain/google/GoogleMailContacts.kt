package com.wa.beastclient.domain.google

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

internal data class GoogleMailContact(val name: String, val address: String)

internal class GoogleMailContacts(private val owner: GoogleOwner, private val access: suspend () -> VerifiedGoogleAccess) {
    private var warmed = false
    suspend fun search(query: String): List<GoogleMailContact> = withContext(Dispatchers.IO) {
        val term = query.trim().take(120)
        if (term.length < 2) return@withContext emptyList()
        val token = access()
        check(token.owner.subject == owner.subject)
        val paths = listOf("people:searchContacts", "otherContacts:search")
        if (!warmed) {
            for (path in paths) request(token, path, "")
            warmed = true
        }
        paths.flatMap { path -> parseMailContacts(request(token, path, term)) }
            .distinctBy { it.address.lowercase(java.util.Locale.ROOT) }.take(20)
    }
    private fun request(access: VerifiedGoogleAccess, path: String, query: String): JSONObject {
        val url = "https://people.googleapis.com/v1/".toHttpUrl().newBuilder().addPathSegment(path)
            .addQueryParameter("query", query).addQueryParameter("readMask", "names,emailAddresses")
            .addQueryParameter("pageSize", "20").build()
        return http.newCall(Request.Builder().url(url).header("Authorization", "Bearer ${access.token}").build())
            .execute().use {
                if (!it.isSuccessful) throw IOException("Contacts unavailable")
                val bytes = it.peekBody(524_289).bytes()
                if (bytes.size > 524_288) throw IOException("Contacts response too large")
                JSONObject(bytes.decodeToString())
            }
    }
    private companion object {
        val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    }
}

internal fun parseMailContacts(json: JSONObject): List<GoogleMailContact> {
    val rows = json.optJSONArray("results") ?: return emptyList()
    return (0 until rows.length()).flatMap { i ->
        val person = rows.optJSONObject(i)?.optJSONObject("person") ?: return@flatMap emptyList()
        val name = person.optJSONArray("names")?.optJSONObject(0)?.optString("displayName").orEmpty().take(200)
        val emails = person.optJSONArray("emailAddresses")
        (0 until (emails?.length() ?: 0)).mapNotNull { n ->
            val email = emails?.optJSONObject(n)?.optString("value").orEmpty()
            draftRecipient(email)?.address?.let { GoogleMailContact(name.ifBlank { it }, it) }
        }
    }
}
