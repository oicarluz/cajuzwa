package com.wa.beastclient.domain.google

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

internal const val TRAVEL_MEDIA_MAX = 4_194_304
private const val wire = "travel-media-1"
private const val envelopeMax = TRAVEL_MEDIA_MAX * 4 / 3 + 8192
private val uid = Regex("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
private val hash = Regex("[a-f0-9]{64}")
private val driveId = Regex("[A-Za-z0-9_-]{1,180}")
private val mimeTypes = setOf("image/jpeg","image/png","image/webp","application/pdf")

internal fun validTravelMediaTarget(kind: String, id: String) = when (kind) {
    "activity" -> uid.matches(id)
    "stop" -> id == "origin" || id == "destination" || uid.matches(id)
    else -> false
}
internal fun cleanTravelMediaName(name: String): String = name.map {
    if (it <= '\u001f' || it == '\u007f' || it == '/' || it == '\\') ' ' else it
}.joinToString("").let(::trimDriveTripField).take(160).let(::trimDriveTripField).ifEmpty { "Anexo" }

internal fun travelMediaMime(bytes: ByteArray): String? {
    if (bytes.size < 12) return null
    fun match(offset: Int, vararg sequence: Int) =
        sequence.indices.all { index -> (bytes[index + offset].toInt() and 255) == sequence[index] }
    return when {
        match(0,255,216,255) -> "image/jpeg"
        match(0,137,80,78,71,13,10,26,10) -> "image/png"
        match(0,82,73,70,70) && match(8,87,69,66,80) -> "image/webp"
        match(0,37,80,68,70,45) -> "application/pdf"
        else -> null
    }
}
private fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
    .joinToString("") { "%02x".format(it.toInt() and 255) }

internal data class TravelMediaInfo(
    val attachmentId: String, val tripId: String, val targetKind: String, val targetId: String,
    val mime: String, val bytes: Int, val sha256: String, val name: String, val fileId: String? = null,
) {
    fun validate() {
        if (!uid.matches(attachmentId) || !uid.matches(tripId) || !validTravelMediaTarget(targetKind,targetId)
            || mime !in mimeTypes || bytes !in 12..TRAVEL_MEDIA_MAX || !hash.matches(sha256)
            || cleanTravelMediaName(name) != name || fileId?.let(driveId::matches) == false) throw DriveIntegrityException()
    }
    fun meta(): JSONObject = JSONObject().put("id",fileId ?: JSONObject.NULL).put("name",name)
        .put("mimeType","application/json").put("parents",JSONArray(listOf("appDataFolder")))
        .put("appProperties",JSONObject().put("carluzSchema",wire).put("attachmentId",attachmentId)
            .put("tripId",tripId).put("targetKind",targetKind).put("targetId",targetId)
            .put("mime",mime).put("bytes",bytes.toString()).put("sha256",sha256))
    fun check(bytesIn: ByteArray): ByteArray {
        if (bytesIn.size != bytes || travelMediaMime(bytesIn) != mime || sha(bytesIn) != sha256) throw DriveIntegrityException()
        return bytesIn
    }
    fun encode(bytesIn: ByteArray): JSONObject = JSONObject().put("schema",1)
        .put("attachmentId",attachmentId).put("sha256",sha256)
        .put("base64",Base64.encodeToString(check(bytesIn),Base64.NO_WRAP))
    fun decode(raw: JSONObject): ByteArray {
        val content=raw.opt("base64") as? String ?: throw DriveIntegrityException()
        if(raw.length()!=4 || raw.opt("schema")!=1 || raw.opt("attachmentId")!=attachmentId ||
            raw.opt("sha256")!=sha256 || content.length!=4*((bytes+2)/3)) throw DriveIntegrityException()
        return check(Base64.decode(content,Base64.NO_WRAP))
    }
    companion object {
        fun parse(raw: JSONObject, trip: String, remote: Boolean): TravelMediaInfo {
            val p=raw.getJSONObject("appProperties")
            val count=p.getString("bytes")
            if (!count.matches(Regex("[1-9][0-9]*")) || p.getString("carluzSchema")!=wire || p.getString("tripId")!=trip ||
                raw.getString("mimeType")!="application/json" || (remote && (raw.optBoolean("trashed") ||
                    raw.optJSONArray("spaces")?.let { a -> (0 until a.length()).any { a.optString(it)=="appDataFolder" } }!=true)))
                throw DriveIntegrityException()
            val id=raw.opt("id") as? String
            if (id==null && remote) throw DriveIntegrityException()
            return TravelMediaInfo(p.getString("attachmentId"),trip,p.getString("targetKind"),p.getString("targetId"),
                p.getString("mime"),count.toInt(),p.getString("sha256"),raw.getString("name"),id).also { it.validate() }
        }
        fun fromLocal(trip: String, kind: String, target: String, name: String, bytes: ByteArray) =
            TravelMediaInfo(UUID.randomUUID().toString(),trip,kind,target,travelMediaMime(bytes) ?: throw DriveIntegrityException(),
                bytes.size,sha(bytes),cleanTravelMediaName(name)).also { it.validate() }
    }
}
internal data class TravelMediaRecord(val info: TravelMediaInfo, val pending: Boolean, val offline: Boolean)

/** Account-specific sandbox; files never enter an exportable path except on explicit preview. */
internal class TravelMediaLocal(context: Context, profile: String, subject: String) {
    private val root=File(context.noBackupFilesDir,"carluz_travel_media_"+sha((profile+"\u0000"+subject).encodeToByteArray()))
    private fun folder(trip: String): File {
        require(uid.matches(trip)); return File(root,trip)
    }
    private fun entry(trip: String,id: String, extension: String): AtomicFile {
        require(uid.matches(id)); return AtomicFile(File(folder(trip),id+extension))
    }
    private fun write(file: AtomicFile, bytes: ByteArray) {
        val output=file.startWrite()
        try { output.write(bytes);file.finishWrite(output) }
        catch(error: Exception){file.failWrite(output);throw error}
    }
    private fun boundedRead(f: AtomicFile,n: Int) = f.openRead().use { stream ->
        if (stream.channel.size() !in 1L..n.toLong()) throw DriveIntegrityException()
        stream.readBytes()
    }
    private fun hasLocalBytes(file: AtomicFile): Boolean = try {
        file.openRead().use { stream -> stream.channel.size() in 1L..TRAVEL_MEDIA_MAX.toLong() }
    } catch (_: FileNotFoundException) {
        false
    }
    fun rows(trip: String): List<TravelMediaRecord> = folder(trip).list().orEmpty().asSequence()
        .map { it.removeSuffix(".bak").removeSuffix(".new") }.filter { it.endsWith(".json") }
        .map { it.removeSuffix(".json") }.filter(uid::matches).distinct().map { id ->
            val o=JSONObject(boundedRead(entry(trip,id,".json"),16384).decodeToString())
            val info=TravelMediaInfo.parse(o.getJSONObject("meta"),trip,false)
            if (id!=info.attachmentId) throw DriveIntegrityException()
            TravelMediaRecord(info,o.getBoolean("pending"),hasLocalBytes(entry(trip,id,".bin")))
        }.toList()
    fun put(info: TravelMediaInfo, pending: Boolean) {
        val metadata=JSONObject().put("meta",info.meta()).put("pending",pending)
        write(entry(info.tripId,info.attachmentId,".json"),metadata.toString().encodeToByteArray())
    }
    fun pin(info: TravelMediaInfo, bytes: ByteArray) = write(entry(info.tripId,info.attachmentId,".bin"),info.check(bytes))
    fun bytes(info: TravelMediaInfo): ByteArray = info.check(boundedRead(entry(info.tripId,info.attachmentId,".bin"),TRAVEL_MEDIA_MAX))
}

internal class TravelMediaRemote(private val verified: VerifiedGoogleAccess) {
    private val files="/drive/v3/files"
    private val fields="id,name,mimeType,spaces,trashed,appProperties"
    private suspend fun call(path: String, query: Map<String,String>, body: String?=null, contentType: String?=null): JSONObject? {
        val url=("https://www.googleapis.com"+path).toHttpUrl().newBuilder().apply {
            query.forEach { (k,v) -> addQueryParameter(k,v) }
        }.build()
        val request=Request.Builder().url(url).header("Authorization","Bearer "+verified.token).apply {
            if(body!=null) post(body.toRequestBody(checkNotNull(contentType).toMediaType()))
        }.build()
        return http.newCall(request).execute().use { r ->
            currentCoroutineContext().ensureActive()
            if (body!=null && r.code==409) return@use null
            if(!r.isSuccessful)throw DriveHttpException(r.code)
            val source=r.body.source()
            if(source.request(envelopeMax.toLong()+1))throw DriveIntegrityException()
            JSONObject(source.readUtf8())
        }
    }
    suspend fun list(trip: String, guard: suspend () -> Unit): List<TravelMediaInfo> {
        require(uid.matches(trip))
        val result=linkedMapOf<String,TravelMediaInfo>()
        val seen=hashSetOf<String>();var page: String?=null
        do {
            guard()
            val q=mutableMapOf("spaces" to "appDataFolder","pageSize" to "100","fields" to "nextPageToken,files($fields)",
               "q" to "trashed = false and appProperties has { key='carluzSchema' and value='$wire' } and appProperties has { key='tripId' and value='$trip' }")
            page?.let { q["pageToken"]=it }
            val data=checkNotNull(call(files,q))
            val rows=if(data.has("files")) data.getJSONArray("files") else JSONArray()
            for(n in 0 until rows.length()){
                val info=TravelMediaInfo.parse(rows.getJSONObject(n),trip,true)
                val old=result.putIfAbsent(info.attachmentId,info)
                if(old!=null && old!=info)throw DriveIntegrityException()
            }
            page=data.optString("nextPageToken").takeIf(String::isNotBlank)
            if(page!=null && !seen.add(page))throw DriveIntegrityException()
        } while(page!=null)
        return result.values.toList()
    }
    suspend fun reserve(): String = call(files+"/generateIds",mapOf("space" to "appDataFolder","count" to "1","type" to "files"))
        ?.optJSONArray("ids")?.optString(0)?.takeIf(driveId::matches) ?: throw DriveIntegrityException()
    suspend fun bytes(info: TravelMediaInfo): ByteArray =
        info.decode(checkNotNull(call(files+"/"+checkNotNull(info.fileId),mapOf("alt" to "media"))))
    suspend fun upload(info: TravelMediaInfo, bytes: ByteArray, guard: suspend () -> Unit) {
        val boundary="carluz_"+UUID.randomUUID()
        val body=listOf("--$boundary","Content-Type: application/json; charset=UTF-8","",info.meta().toString(),
            "--$boundary","Content-Type: application/json; charset=UTF-8","",info.encode(bytes).toString(),"--$boundary--","").joinToString("\r\n")
        guard()
        val result=call("/upload"+files,mapOf("uploadType" to "multipart","fields" to "id"),body,"multipart/related; boundary="+boundary)
        if(result!=null) {
            if(result.optString("id")!=info.fileId)throw DriveIntegrityException()
        } else {
            guard()
            val actual=TravelMediaInfo.parse(checkNotNull(call(files+"/"+info.fileId,mapOf("fields" to fields))),info.tripId,true)
            if(actual!=info)throw DriveIntegrityException()
            guard();this.bytes(info)
        }
    }
    private companion object {
        val http=OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS)
            .callTimeout(45,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
    }
}
internal class TravelMediaRepository(private val local: TravelMediaLocal,private val guard: suspend () -> Unit) {
    // Separate journal instances still share the private-write lock.
    suspend fun list(trip: String): List<TravelMediaRecord> = lock.withLock { guard(); local.rows(trip).also { guard() } }
    suspend fun add(trip: String,kind: String,id: String,name: String,bytes: ByteArray) = lock.withLock {
        guard();val m=TravelMediaInfo.fromLocal(trip,kind,id,name,bytes);guard()
        local.pin(m,bytes); local.put(m,true)
    }
    suspend fun sync(trip: String, remote: TravelMediaRemote, pendingOnly: Boolean = false) = lock.withLock {
        guard()
        val locals=local.rows(trip).associateBy { it.info.attachmentId }.toMutableMap()
        if(pendingOnly && locals.values.none { it.pending }) return@withLock
        for(m in remote.list(trip,guard)){
            val old=locals.remove(m.attachmentId)
            if(old!=null && old.info!=m)throw DriveIntegrityException()
            if(old?.pending==true){guard();remote.bytes(m)}
            guard();local.put(m,false)
        }
        for(old in locals.values.filter { it.pending }){
            guard()
            var m=old.info
            if(m.fileId==null){m=m.copy(fileId=remote.reserve());guard();local.put(m,true)}
            remote.upload(m,local.bytes(m),guard)
            guard();local.put(m,false)
        }
    }
    suspend fun content(row: TravelMediaRecord,remote: TravelMediaRemote?,pin: Boolean): ByteArray = lock.withLock {
        guard()
        val m=row.info
        val current=local.rows(m.tripId).firstOrNull { it.info.attachmentId==m.attachmentId } ?: throw DriveIntegrityException()
        val bytes=if(current.offline)local.bytes(current.info) else checkNotNull(remote).bytes(current.info)
        guard(); if(pin&&!current.offline)local.pin(current.info,bytes)
        bytes
    }
    private companion object { val lock=Mutex() }
}
