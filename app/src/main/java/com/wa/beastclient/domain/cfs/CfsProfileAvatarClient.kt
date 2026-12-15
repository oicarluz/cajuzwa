package com.wa.beastclient.domain.cfs

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

internal class CfsProfileAvatarClient(
    connection: CfsConnection,
    private val transport: CfsTransport = CfsOkHttpTransport,
    private val download: suspend (HttpUrl) -> ByteArray? = ::downloadAvatar,
) {
    private val config = normalizedCfsConnection(connection)

    suspend fun load(): ByteArray? {
        val current = config ?: return null
        val base = validCfsBaseUrl(current.baseUrl) ?: return null
        val url = base.newBuilder().encodedPath(base.encodedPath.trimEnd('/') + "/")
            .addQueryParameter("rest_route", "/wp/v2/users/me")
            .addQueryParameter("_fields", "avatar_urls").build()
        val response = transport.request(url,
            Credentials.basic(current.username, current.applicationPassword, Charsets.UTF_8), null)
        val body = (response as? CfsResult.Ok)?.value?.takeIf { it.status == 200 }?.body ?: return null
        val avatarUrl = cfsAvatarUrl(base, body) ?: return null
        // The image itself never receives the WordPress credential.
        return download(avatarUrl)
    }
}

internal fun cfsAvatarUrl(base: HttpUrl, body: String): HttpUrl? {
    val avatars = runCatching {
        (Json.parseToJsonElement(body) as? JsonObject)?.get("avatar_urls") as? JsonObject
    }.getOrNull() ?: return null
    return sequenceOf("96", "48", "24").firstNotNullOfOrNull { size ->
        val raw = (avatars[size] as? JsonPrimitive)?.takeIf { it.isString }?.content
        raw?.takeIf { it.length <= 2048 && it.none { c -> c.isWhitespace() || c.isISOControl() || c == '\\' } }
            ?.toHttpUrlOrNull()?.takeIf {
                it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null &&
                    ((it.host == base.host && it.port == base.port) ||
                        (it.port == 443 && it.host in setOf("secure.gravatar.com", "www.gravatar.com", "gravatar.com")))
            }
    }
}

private const val AVATAR_MAX_BYTES = 256L * 1024
private val avatarHttp by lazy {
    OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(12, TimeUnit.SECONDS).build()
}

private suspend fun downloadAvatar(url: HttpUrl): ByteArray? = suspendCancellableCoroutine { waiter ->
    val call = avatarHttp.newCall(Request.Builder().url(url).header("Accept", "image/*")
        .header("Cache-Control", "no-store").build())
    waiter.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = waiter.resume(null)
        override fun onResponse(call: Call, response: Response) {
            val data = response.use {
                val body = it.body
                if (!it.isSuccessful || body.contentType()?.type != "image" ||
                    body.contentLength() > AVATAR_MAX_BYTES) null
                else runCatching {
                    val source = body.source()
                    if (source.request(AVATAR_MAX_BYTES + 1)) null else source.readByteArray()
                }.getOrNull()
            }
            waiter.resume(data)
        }
    })
}
