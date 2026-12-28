package com.wa.beastclient.domain.google

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.MultipartBody
import java.security.MessageDigest
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Separate normal-Drive namespace. Never pass a token from drive.appdata. */
internal object SocialDriveContract {
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val FOLDER = "application/vnd.google-apps.folder"
    const val MAX_UPLOAD = 32 * 1024 * 1024
    const val SHORTCUT = "application/vnd.google-apps.shortcut"
    const val SCHEMA = "carluzSocialSchema"
    const val CIRCLE = "carluzSocialCircle"
    const val KIND = "carluzSocialKind"
    val idPattern = Regex("^[A-Za-z0-9_-]{1,256}$")
    fun isId(value: String) = idPattern.matches(value)
    fun isCircleId(value: String) = runCatching {
        val uuid = UUID.fromString(value)
        uuid.version() == 4 && uuid.toString() == value
    }.getOrDefault(false)
    fun validName(value: String) = value.isNotBlank() && value.length <= 120 &&
        value.none { it.isISOControl() || it == '/' || it == '\\' }
    fun marker(circle: String, kind: String): JSONObject {
        require(isCircleId(circle) && kind in setOf("circle","asset"))
        return JSONObject().put(SCHEMA,"1").put(CIRCLE,circle).put(KIND,kind)
    }
    fun validMime(value: String) = value.length in 3..127 && Regex("^[A-Za-z0-9][A-Za-z0-9_.+-]*/[A-Za-z0-9][A-Za-z0-9_.+-]*$").matches(value) &&
        !value.startsWith("application/vnd.google-apps.")
    fun checksum(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    fun ownsMarker(file: JSONObject, circle: String, kind: String): Boolean {
        val props = file.optJSONObject("appProperties") ?: return false
        return isCircleId(circle) && props.optString(SCHEMA) == "1" &&
            props.optString(CIRCLE) == circle && props.optString(KIND) == kind
    }
    fun privatePermissions(permissions: List<JSONObject>): Boolean {
        // Missing/partial ACL is not proof of privacy. Ignore deleted permissions only.
        val active = permissions.filterNot { it.optBoolean("deleted") }
        return active.isNotEmpty() && active.count { it.optString("role") == "owner" } == 1 &&
            active.all { it.optString("type") == "user" &&
                it.optString("role") in setOf("owner","reader","commenter") &&
                isId(it.optString("id")) }
    }
    fun parseCircle(file: JSONObject, permissions: List<JSONObject>): SocialCircle? {
        val id = file.optString("id")
        val name = file.optString("name")
        val circle = file.optJSONObject("appProperties")?.optString(CIRCLE).orEmpty()
        if (!isId(id) || !validName(name) || file.optBoolean("trashed",true) ||
            file.optString("mimeType") != FOLDER || !ownsMarker(file,circle,"circle") ||
            !privatePermissions(permissions)) return null
        // No write actions from cached ACL. A fresh capabilities check is required.
        val caps = file.optJSONObject("capabilities")
        return SocialCircle(id,circle,name,caps?.optBoolean("canAddChildren") == true,
            caps?.optBoolean("canShare") == true,file.optBoolean("ownedByMe"))
    }
    fun parseAsset(file: JSONObject, circle: SocialCircle, permissions: List<JSONObject>, audience: Set<String>): SocialAsset? {
        val id = file.optString("id")
        val name = file.optString("name")
        val mime = file.optString("mimeType")
        val parents = file.optJSONArray("parents")
        if (!isId(id) || !validName(name) || file.optBoolean("trashed",true) ||
            !validMime(mime) ||
            parents?.length() != 1 || parents?.optString(0) != circle.fileId ||
            !ownsMarker(file,circle.circleId,"asset") || !privatePermissions(permissions) ||
            !audience.containsAll(permissions.filterNot { it.optBoolean("deleted") }.map { it.optString("id") })) return null
        return SocialAsset(id,name,mime,file.optString("size").toLongOrNull()?.takeIf { it >= 0 })
    }
}

internal data class SocialCircle(val fileId: String, val circleId: String, val name: String,
                                 val canAdd: Boolean, val canShare: Boolean, val owned: Boolean)
internal data class SocialAsset(val fileId: String, val name: String, val mimeType: String, val size: Long?)
internal class SocialDriveException(val status: Int) : IllegalStateException("Social Drive unavailable ($status)")

/** Token is ephemeral. Callers must separately obtain drive.file and verify the bound account. */
internal class SocialDriveTransport(
    private val access: VerifiedGoogleAccess,
    private val guard: suspend (GoogleOwner) -> Boolean,
) {
    private val files = listOf("drive","v3","files")
    private val metaFields = "id,name,mimeType,trashed,parents,size,sha256Checksum,appProperties,ownedByMe,capabilities(canAddChildren,canShare)"
    private suspend fun request(path: List<String>, params: Map<String,String> = emptyMap(),
                                body: JSONObject? = null, allowConflict: Boolean = false, uploadBody: RequestBody? = null): JSONObject? {
        check(guard(access.owner))
        val result = withContext(Dispatchers.IO) {
            val url = "https://www.googleapis.com/".toHttpUrl().newBuilder().apply {
                path.forEach { addPathSegment(it) }
                params.forEach { (key,value) -> addQueryParameter(key,value) }
            }.build()
            val req = Request.Builder().url(url).header("Authorization","Bearer ${access.token}").apply {
                if (uploadBody != null) post(uploadBody)
                else if (body != null) post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            }.build()
            http.newCall(req).execute().use { res ->
                if (allowConflict && res.code == 409) return@withContext null
                if (!res.isSuccessful) throw SocialDriveException(res.code)
                val source = res.body.source()
                check(!source.request(MAX_RESPONSE + 1)) { "Social Drive response too large" }
                JSONObject(source.readUtf8())
            }
        }
        check(guard(access.owner))
        return result
    }

    private suspend fun pages(path: List<String>, params: Map<String,String>, key:String): List<JSONObject> {
        val all = mutableListOf<JSONObject>()
        val seen = mutableSetOf<String>()
        var page: String? = null
        do {
            val data = requireNotNull(request(path,params + (page?.let { mapOf("pageToken" to it) } ?: emptyMap())))
            val entries = data.optJSONArray(key) ?: JSONArray()
            for (i in 0 until entries.length()) all += entries.getJSONObject(i)
            // Never silently treat a truncated permission list as complete.
            page = data.optString("nextPageToken").takeIf { it.isNotBlank() }
            check(all.size <= 5000 && (page == null || seen.add(page)) && seen.size < 100)
        } while (page != null)
        return all
    }

    private suspend fun permissions(id: String): List<JSONObject> {
        require(SocialDriveContract.isId(id))
        return pages(files + id + "permissions",mapOf("pageSize" to "100",
            "fields" to "nextPageToken,permissions(id,type,role,deleted)"),"permissions")
    }
    private suspend fun metadata(id: String): JSONObject {
        require(SocialDriveContract.isId(id))
        return requireNotNull(request(files + id,mapOf("fields" to metaFields)))
    }

    suspend fun openCircle(id: String): SocialCircle {
        val data = metadata(id)
        check(data.optString("id") == id)
        return requireNotNull(SocialDriveContract.parseCircle(data,permissions(id))) { "Private Social circle not verified" }
    }
    suspend fun listCircles(): List<SocialCircle> {
        val q = "trashed = false and mimeType = '${SocialDriveContract.FOLDER}' and appProperties has { key='${SocialDriveContract.SCHEMA}' and value='1' } and appProperties has { key='${SocialDriveContract.KIND}' and value='circle' }"
        return pages(files,mapOf("spaces" to "drive","q" to q,"pageSize" to "100",
            "fields" to "nextPageToken,files(id)","orderBy" to "name"),"files").mapNotNull { row ->
            val id = row.optString("id")
            if (!SocialDriveContract.isId(id)) null else try { openCircle(id) }
            catch (e: SocialDriveException) { if (e.status in setOf(403,404)) null else throw e }
            catch (_: IllegalArgumentException) { null }
        }
    }
    suspend fun reserveFileId(): String =
        requireNotNull(request(files + "generateIds",mapOf("space" to "drive","count" to "1","type" to "files")))
            .getJSONArray("ids").getString(0).also { require(SocialDriveContract.isId(it)) }

    /** Only call following explicit user creation; persist this reservation to retry the same ID. */
    suspend fun createCircle(fileId: String, circleId: String, name: String): SocialCircle {
        require(SocialDriveContract.isId(fileId) && SocialDriveContract.isCircleId(circleId) && SocialDriveContract.validName(name))
        val body = JSONObject().put("id",fileId).put("name",name).put("mimeType",SocialDriveContract.FOLDER).put("writersCanShare",false)
            .put("appProperties",SocialDriveContract.marker(circleId,"circle"))
        request(files,mapOf("fields" to "id"),body,allowConflict=true)
        return openCircle(fileId).also { check(it.circleId == circleId && it.name == name && it.owned) }
    }
    suspend fun listAssets(circle: SocialCircle): List<SocialAsset> {
        val live = openCircle(circle.fileId)
        check(live.circleId == circle.circleId)
        val acl = permissions(live.fileId)
        check(SocialDriveContract.privatePermissions(acl))
        val audience = acl.filterNot { it.optBoolean("deleted") }.map { it.optString("id") }.toSet()
        val q = "'${live.fileId}' in parents and trashed = false and appProperties has { key='${SocialDriveContract.SCHEMA}' and value='1' } and appProperties has { key='${SocialDriveContract.CIRCLE}' and value='${live.circleId}' } and appProperties has { key='${SocialDriveContract.KIND}' and value='asset' }"
        return pages(files,mapOf("spaces" to "drive","q" to q,"pageSize" to "100",
            "fields" to "nextPageToken,files($metaFields)","orderBy" to "name"),"files").mapNotNull { data ->
            val id = data.optString("id")
            if (!SocialDriveContract.isId(id)) null else try { SocialDriveContract.parseAsset(data,live,permissions(id),audience) }
            catch (e: SocialDriveException) { if (e.status in setOf(403,404)) null else throw e }
        }.also {
            check(openCircle(circle.fileId).circleId == circle.circleId)
            val latest = permissions(circle.fileId)
            check(SocialDriveContract.privatePermissions(latest) &&
                latest.filterNot { it.optBoolean("deleted") }.map { it.optString("id") }.toSet() == audience)
        }
    }
    private suspend fun checkedAsset(circle: SocialCircle, fileId:String): Pair<SocialAsset,JSONObject> {
        val live = openCircle(circle.fileId)
        check(live.circleId == circle.circleId)
        val acl = permissions(live.fileId)
        check(SocialDriveContract.privatePermissions(acl))
        val audience = acl.filterNot { it.optBoolean("deleted") }.map { it.optString("id") }.toSet()
        val data = metadata(fileId)
        check(data.optString("id") == fileId)
        val asset = requireNotNull(SocialDriveContract.parseAsset(data,live,permissions(fileId),audience))
        val latest = permissions(live.fileId)
        check(SocialDriveContract.privatePermissions(latest) &&
            latest.filterNot { it.optBoolean("deleted") }.map { it.optString("id") }.toSet() == audience)
        return asset to data
    }

    suspend fun verifyAsset(circle: SocialCircle, fileId:String): SocialAsset = checkedAsset(circle,fileId).first

    /** Caller retains the reservation + same bytes on failure. Never create a fresh ID as a retry. */
    suspend fun uploadAsset(circle: SocialCircle, fileId: String, name: String, mime: String, bytes: ByteArray): SocialAsset {
        require(SocialDriveContract.isId(fileId) && SocialDriveContract.validName(name) &&
            SocialDriveContract.validMime(mime) && bytes.size in 1..SocialDriveContract.MAX_UPLOAD)
        val live = openCircle(circle.fileId)
        check(live.circleId == circle.circleId && live.canAdd && live.owned)
        val metadata = JSONObject().put("id",fileId).put("name",name).put("mimeType",mime)
            .put("parents",JSONArray(listOf(live.fileId)))
            .put("appProperties",SocialDriveContract.marker(live.circleId,"asset"))
        val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
            .addPart(metadata.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(bytes.toRequestBody(mime.toMediaType())).build()
        request(listOf("upload")+files, mapOf("uploadType" to "multipart","fields" to "id"),
            allowConflict=true, uploadBody=body)
        val (asset,remote) = checkedAsset(live,fileId)
        check(asset.name == name && asset.mimeType == mime && asset.size == bytes.size.toLong() &&
            remote.optString("sha256Checksum") == SocialDriveContract.checksum(bytes))
        return asset
    }

    private companion object {
        const val MAX_RESPONSE = 1_048_576L
        val http = OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
            .writeTimeout(20,TimeUnit.SECONDS).callTimeout(35,TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
    }
}
