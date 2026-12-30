package com.wa.beastclient.domain.google

import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Separate drive.file grant, verified owner; this is never imported into the journal. */
internal suspend fun uploadNotesVisibleBackup(access: VerifiedGoogleAccess, markdown: String, current: suspend () -> Boolean) {
    val bytes = markdown.toByteArray(Charsets.UTF_8)
    require(bytes.isNotEmpty() && bytes.size <= 5 * 1024 * 1024)
    val name = "Carluz-Anotacoes-" + Instant.now().toString().replace(':','-') + ".md"
    suspend fun request(path: List<String>, query: Map<String,String>, body: RequestBody? = null): JSONObject {
        check(current())
        val result = withContext(Dispatchers.IO) {
            val url = "https://www.googleapis.com/".toHttpUrl().newBuilder().apply {
                path.forEach { addPathSegment(it) }
                query.forEach { (key,value) -> addQueryParameter(key,value) }
            }.build()
            val req = Request.Builder().url(url).header("Authorization","Bearer ${access.token}").apply {
                if (body != null) post(body)
            }.build()
            backupHttp.newCall(req).execute().use { response ->
                if (!response.isSuccessful) throw DriveHttpException(response.code)
                val source = response.body.source()
                check(!source.request(1048577))
                JSONObject(source.readUtf8())
            }
        }
        check(current())
        return result
    }
    val files = listOf("drive","v3","files")
    val id = request(files + "generateIds", mapOf("space" to "drive","count" to "1","type" to "files"))
        .getJSONArray("ids").getString(0)
    require(Regex("^[A-Za-z0-9_-]{1,256}$").matches(id))
    val metadata = JSONObject().put("id", id).put("name", name).put("mimeType", "text/markdown")
        .put("appProperties", JSONObject().put("carluzNotesBackup","1"))
    val boundary = "carluz_${UUID.randomUUID()}"
    val upload = listOf("--$boundary","Content-Type: application/json; charset=utf-8","",metadata.toString(),
        "--$boundary","Content-Type: text/markdown; charset=utf-8","",markdown,"--$boundary--","")
        .joinToString("\r\n").toRequestBody("multipart/related; boundary=$boundary".toMediaType())
    try { request(listOf("upload") + files,mapOf("uploadType" to "multipart","fields" to "id"),upload) }
    catch (e: DriveHttpException) { if (e.status != 409) throw e }
    catch (_: IOException) { /* lost response: don't create another file */ }
    val file = request(files + id,mapOf("fields" to "id,name,ownedByMe,shared,size,sha256Checksum,trashed,appProperties"))
    val expected = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    check(file.getString("id") == id && file.getString("name") == name &&
        file.getBoolean("ownedByMe") && !file.getBoolean("shared") && !file.getBoolean("trashed") &&
        file.getString("size") == bytes.size.toString() && file.getString("sha256Checksum") == expected &&
        file.getJSONObject("appProperties").getString("carluzNotesBackup") == "1")
}
private val backupHttp = OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS)
    .readTimeout(20,TimeUnit.SECONDS).writeTimeout(20,TimeUnit.SECONDS).callTimeout(35,TimeUnit.SECONDS)
    .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
