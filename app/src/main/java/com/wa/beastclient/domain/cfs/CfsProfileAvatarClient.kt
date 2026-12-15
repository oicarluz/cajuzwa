package com.wa.beastclient.domain.cfs

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Credentials

internal const val CFS_AVATAR_LIMIT = 128 * 1024

/** Sends only the caller's reviewed profile photo to the connected site, never the WhatsApp session. */
internal class CfsProfileAvatarClient(
    connection: CfsConnection,
    private val transport: CfsTransport = CfsOkHttpTransport,
) {
    private val config = normalizedCfsConnection(connection)

    suspend fun sync(imageBase64: String): CfsResult<Boolean> {
        val current = config ?: return CfsResult.Error(CfsError.INVALID_CONNECTION)
        val base = validCfsBaseUrl(current.baseUrl) ?: return CfsResult.Error(CfsError.INVALID_CONNECTION)
        if (imageBase64.isEmpty() || imageBase64.length > ((CFS_AVATAR_LIMIT + 2) / 3) * 4 ||
            imageBase64.length % 4 != 0 || !IMAGE_BASE64.matches(imageBase64)) {
            return CfsResult.Error(CfsError.INVALID_DRAFT)
        }
        val url = base.newBuilder().encodedPath(base.encodedPath.trimEnd('/') + "/")
            .addQueryParameter("rest_route", "/cfs/v1/profile/avatar").build()
        val result = transport.request(url,
            Credentials.basic(current.username, current.applicationPassword, Charsets.UTF_8),
            buildJsonObject { put("image_base64", imageBase64) }.toString())
        if (result is CfsResult.Error) return result
        val (status, body) = (result as CfsResult.Ok).value
        if (status != 200) return CfsResult.Error(when (status) {
            401 -> CfsError.UNAUTHORIZED
            403 -> CfsError.FORBIDDEN
            404 -> CfsError.NOT_FOUND
            413 -> CfsError.TOO_LARGE
            in 300..399 -> CfsError.REDIRECT
            in 500..599 -> CfsError.SERVER
            else -> CfsError.REJECTED
        }, status)
        val changed = runCatching {
            val json = Json.parseToJsonElement(body) as? JsonObject ?: return@runCatching null
            (json["updated"] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
        }.getOrNull() ?: return CfsResult.Error(CfsError.INVALID_RESPONSE)
        return CfsResult.Ok(changed)
    }

    private companion object {
        val IMAGE_BASE64 = Regex("[A-Za-z0-9+/]+={0,2}")
    }
}
