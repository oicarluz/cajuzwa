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
    const val ROLE = "carluzSocialRole"
    const val REVISION_LIMIT = 65_536
    val idPattern = Regex("^[A-Za-z0-9_-]{1,256}$")
    fun isId(value: String) = idPattern.matches(value)
    fun isCircleId(value: String) = runCatching {
        val uuid = UUID.fromString(value)
        uuid.version() == 4 && uuid.toString() == value
    }.getOrDefault(false)
    fun validName(value: String) = value.isNotBlank() && value.length <= 120 &&
        value.none { it.isISOControl() || it == '/' || it == '\\' }
    fun marker(circle: String, kind: String): JSONObject {
        require(isCircleId(circle) && kind in setOf("circle","asset","revision"))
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
        return active.size == 1 && active.single().let { it.optString("type") == "user" &&
            it.optString("role") == "owner" && isId(it.optString("id")) }
    }
    fun parseCircle(file: JSONObject, permissions: List<JSONObject>): SocialCircle? {
        val id = file.optString("id")
        val name = file.optString("name")
        val circle = file.optJSONObject("appProperties")?.optString(CIRCLE).orEmpty()
        if (!isId(id) || !validName(name) || file.optBoolean("trashed",true) ||
            file.optString("mimeType") != FOLDER || !ownsMarker(file,circle,"circle") ||
            !privatePermissions(permissions) || !file.optBoolean("ownedByMe")) return null
        // No write actions from cached ACL. A fresh capabilities check is required.
        val caps = file.optJSONObject("capabilities")
        return SocialCircle(id,circle,name,caps?.optBoolean("canAddChildren") == true,true,
            file.optJSONObject("appProperties")?.optString(ROLE)=="posts")
    }
    fun parseAsset(file: JSONObject, circle: SocialCircle, permissions: List<JSONObject>, audience: Set<String>, kind:String="asset"): SocialAsset? {
        require(kind in setOf("asset","revision"))
        val id = file.optString("id")
        val name = file.optString("name")
        val mime = file.optString("mimeType")
        val parents = file.optJSONArray("parents")
        if (!isId(id) || !validName(name) || file.optBoolean("trashed",true) ||
            !validMime(mime) ||
            parents?.length() != 1 || parents?.optString(0) != circle.fileId ||
            !ownsMarker(file,circle.circleId,kind) || !privatePermissions(permissions) || !file.optBoolean("ownedByMe") ||
            !audience.containsAll(permissions.filterNot { it.optBoolean("deleted") }.map { it.optString("id") })) return null
        return SocialAsset(id,name,mime,file.optString("size").toLongOrNull()?.takeIf { it >= 0 })
    }
}

internal data class SocialCircle(val fileId: String, val circleId: String, val name: String,
                                 val canAdd: Boolean, val owned: Boolean, val postRoot:Boolean=false)
internal data class SocialAsset(val fileId: String, val name: String, val mimeType: String, val size: Long?)
internal class SocialDriveException(val status: Int) : IllegalStateException("Social Drive unavailable ($status)")

/** Token is ephemeral. Callers must separately obtain drive.file and verify the bound account. */
internal class SocialDriveTransport(
    private val access: VerifiedGoogleAccess,
    private val guard: suspend (GoogleOwner) -> Boolean,
) {
    private val files = listOf("drive","v3","files")
    private val metaFields = "id,name,mimeType,trashed,parents,size,sha256Checksum,appProperties,ownedByMe,capabilities(canAddChildren)"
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
    suspend fun createCircle(fileId: String, circleId: String, name: String, postRoot:Boolean=false): SocialCircle {
        require(SocialDriveContract.isId(fileId) && SocialDriveContract.isCircleId(circleId) && SocialDriveContract.validName(name))
        val body = JSONObject().put("id",fileId).put("name",name).put("mimeType",SocialDriveContract.FOLDER).put("writersCanShare",false)
            .put("appProperties",SocialDriveContract.marker(circleId,"circle").apply{if(postRoot)put(SocialDriveContract.ROLE,"posts")})
        request(files,mapOf("fields" to "id"),body,allowConflict=true)
        return openCircle(fileId).also { check(it.circleId == circleId && it.name == name && it.owned && it.postRoot==postRoot) }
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
    private suspend fun checkedAsset(circle: SocialCircle, fileId:String, kind:String="asset"): Pair<SocialAsset,JSONObject> {
        val live = openCircle(circle.fileId)
        check(live.circleId == circle.circleId && live.postRoot==circle.postRoot)
        val acl = permissions(live.fileId)
        check(SocialDriveContract.privatePermissions(acl))
        val audience = acl.filterNot { it.optBoolean("deleted") }.map { it.optString("id") }.toSet()
        val data = metadata(fileId)
        check(data.optString("id") == fileId)
        val asset = requireNotNull(SocialDriveContract.parseAsset(data,live,permissions(fileId),audience,kind))
        val latest = permissions(live.fileId)
        check(SocialDriveContract.privatePermissions(latest) &&
            latest.filterNot { it.optBoolean("deleted") }.map { it.optString("id") }.toSet() == audience)
        return asset to data
    }

    suspend fun verifyAsset(circle: SocialCircle, fileId:String): SocialAsset = checkedAsset(circle,fileId).first

    /** Caller retains the reservation + same bytes on failure. Never create a fresh ID as a retry. */
    suspend fun uploadAsset(circle: SocialCircle, fileId: String, name: String, mime: String, bytes: ByteArray): SocialAsset = uploadFile(circle,fileId,name,mime,bytes,"asset")

    private suspend fun uploadFile(circle: SocialCircle, fileId: String, name: String, mime: String, bytes: ByteArray, kind:String): SocialAsset {
        require(SocialDriveContract.isId(fileId) && SocialDriveContract.validName(name) &&
            SocialDriveContract.validMime(mime) && bytes.size in 1..SocialDriveContract.MAX_UPLOAD)
        val live = openCircle(circle.fileId)
        check(live.circleId == circle.circleId && live.postRoot==circle.postRoot && live.canAdd && live.owned)
        require(kind=="asset" || kind=="revision" && live.postRoot && mime=="application/json" && bytes.size<=SocialDriveContract.REVISION_LIMIT)
        val metadata = JSONObject().put("id",fileId).put("name",name).put("mimeType",mime)
            .put("parents",JSONArray(listOf(live.fileId)))
            .put("appProperties",SocialDriveContract.marker(live.circleId,kind))
        val body = MultipartBody.Builder().setType("multipart/related".toMediaType())
            .addPart(metadata.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addPart(bytes.toRequestBody(mime.toMediaType())).build()
        request(listOf("upload")+files, mapOf("uploadType" to "multipart","fields" to "id"),
            allowConflict=true, uploadBody=body)
        val (asset,remote) = checkedAsset(live,fileId,kind)
        check(asset.name == name && asset.mimeType == mime && asset.size == bytes.size.toLong() &&
            remote.optString("sha256Checksum") == SocialDriveContract.checksum(bytes))
        return asset
    }

    /** Only the dedicated invisible post roots are scanned, never legacy files or other Drive folders. */
    suspend fun postRoots():List<SocialCircle> {
        val q = "trashed = false and mimeType = '${SocialDriveContract.FOLDER}' and appProperties has { key='${SocialDriveContract.SCHEMA}' and value='1' } and appProperties has { key='${SocialDriveContract.KIND}' and value='circle' } and appProperties has { key='${SocialDriveContract.ROLE}' and value='posts' }"
        return pages(files,mapOf("spaces" to "drive","q" to q,"pageSize" to "100",
            "fields" to "nextPageToken,files(id)"),"files").map { row ->
            openCircle(row.getString("id")).also{check(it.postRoot)}
        }.sortedBy{it.fileId}
    }
    suspend fun createPostRoot(fileId:String,circleId:String)=createCircle(fileId,circleId,"Carluz Social",true)

    private suspend fun binary(fileId:String, limit:Int):ByteArray {
        require(SocialDriveContract.isId(fileId) && limit in 1..SocialDriveContract.MAX_UPLOAD)
        check(guard(access.owner))
        val bytes=withContext(Dispatchers.IO){
            val url="https://www.googleapis.com/".toHttpUrl().newBuilder().apply{
                (files+fileId).forEach{addPathSegment(it)}
                addQueryParameter("alt","media")
            }.build()
            http.newCall(Request.Builder().url(url).header("Authorization","Bearer ${access.token}").build()).execute().use{res->
                if(!res.isSuccessful)throw SocialDriveException(res.code)
                val source=res.body.source()
                check(!source.request(limit.toLong()+1)){"Social media too large"}
                source.readByteArray()
            }
        }
        check(guard(access.owner));return bytes
    }
    /** The binary is only returned after ACL, parent, size and checksum checks before and after. */
    private suspend fun verifiedBinary(root:SocialCircle,id:String,kind:String,limit:Int,
                                       expectedSha:String?=null,expectedSize:Long?=null):Pair<SocialAsset,ByteArray> {
        require(root.postRoot)
        val (asset,meta)=checkedAsset(root,id,kind)
        val size=requireNotNull(asset.size)
        val sha=meta.optString("sha256Checksum")
        check(size in 1..limit.toLong() && SocialPostWire.sha.matches(sha))
        if(expectedSha!=null)check(sha==expectedSha)
        if(expectedSize!=null)check(size==expectedSize)
        val bytes=binary(id,limit)
        check(bytes.size.toLong()==size && SocialDriveContract.checksum(bytes)==sha)
        val (fresh,freshMeta)=checkedAsset(root,id,kind)
        check(fresh==asset && freshMeta.optString("sha256Checksum")==sha)
        return asset to bytes
    }
    suspend fun loadRevisions(roots:List<SocialCircle>):List<SocialRevision> {
        val ops=mutableListOf<SocialRevision>()
        for(root in roots){
            val live=openCircle(root.fileId);check(live.postRoot && live.circleId==root.circleId)
            val q="'${root.fileId}' in parents and trashed = false and appProperties has { key='${SocialDriveContract.SCHEMA}' and value='1' } and appProperties has { key='${SocialDriveContract.CIRCLE}' and value='${root.circleId}' } and appProperties has { key='${SocialDriveContract.KIND}' and value='revision' }"
            val rows=pages(files,mapOf("spaces" to "drive","q" to q,"pageSize" to "100","fields" to "nextPageToken,files(id)"),"files")
            for(row in rows){
                val (asset,bytes)=verifiedBinary(root,row.getString("id"),"revision",SocialDriveContract.REVISION_LIMIT)
                val op=SocialPostWire.read(JSONObject(bytes.decodeToString(throwOnInvalidSequence=true)))
                check(asset.name=="rev-${op.id}.json" && asset.mimeType=="application/json")
                ops+=op
                check(ops.size<=10000)
            }
        }
        SocialPostWire.heads(ops)
        return ops
    }
    suspend fun uploadRevision(root:SocialCircle,fileId:String,revision:SocialRevision) {
        require(root.postRoot)
        SocialPostWire.validate(revision)
        for(a in revision.post?.attachments.orEmpty())verifyAttachment(a)
        revision.profile?.avatar?.let{verifyAttachment(it)}
        val bytes=SocialPostWire.json(revision).toString().encodeToByteArray()
        require(bytes.size<=SocialDriveContract.REVISION_LIMIT)
        uploadFile(root,fileId,"rev-${revision.id}.json","application/json",bytes,"revision")
    }
    suspend fun uploadAttachment(root:SocialCircle,fileId:String,name:String,mime:String,bytes:ByteArray):SocialPostAttachment {
        require(root.postRoot)
        val uploaded=uploadAsset(root,fileId,name,mime,bytes)
        return SocialPostAttachment(uploaded.fileId,root.fileId,root.circleId,uploaded.name,uploaded.mimeType,
            requireNotNull(uploaded.size),SocialDriveContract.checksum(bytes))
    }
    suspend fun verifyAttachment(a:SocialPostAttachment):SocialAsset {
        require(SocialPostWire.attachment(a))
        val root=openCircle(a.rootId);check(root.postRoot && root.circleId==a.circleId)
        val (asset,data)=checkedAsset(root,a.fileId)
        check(asset.name==a.name && asset.mimeType==a.mime && asset.size==a.size && data.optString("sha256Checksum")==a.sha256)
        return asset
    }
    suspend fun downloadAttachment(a:SocialPostAttachment):ByteArray {
        require(SocialPostWire.attachment(a))
        val root=openCircle(a.rootId);check(root.postRoot && root.circleId==a.circleId)
        val (asset,data)=verifiedBinary(root,a.fileId,"asset",SocialDriveContract.MAX_UPLOAD,a.sha256,a.size)
        check(asset.name==a.name && asset.mimeType==a.mime)
        return data
    }

    private companion object {
        const val MAX_RESPONSE = 1_048_576L
        val http = OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
            .writeTimeout(20,TimeUnit.SECONDS).callTimeout(35,TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
    }
}
