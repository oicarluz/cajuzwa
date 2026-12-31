package com.wa.beastclient.domain.google

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

internal class DriveHttpException(val status: Int) : IllegalStateException("Google Drive request failed ($status)")

/** Use only with a bearer obtained after checking the selected Google account. */
internal class GoogleDriveTransport(private val bearer: String, finance: Boolean = false,
                                    travel: Boolean = false, travelStops: Boolean = false,
                                    travelTiming: Boolean = false,
                                    travelAgenda: Boolean = false,
                                    travelCover: Boolean = false, travelDetails: Boolean = false, financeWallets: Boolean = false, financeLedger: Boolean = false, financeCategories: Boolean = false) : DriveRemote {
    init { require(listOf(finance, financeWallets, financeLedger, financeCategories, travel, travelStops, travelTiming, travelAgenda, travelCover, travelDetails).count { it } <= 1) }
    private val namespace = when {
        finance -> DriveNamespace.FINANCE
        financeWallets -> DriveNamespace.FINANCE_WALLETS
        financeLedger -> DriveNamespace.FINANCE_LEDGER
        financeCategories -> DriveNamespace.FINANCE_CATEGORIES
        travel -> DriveNamespace.TRAVEL
        travelStops -> DriveNamespace.TRAVEL_STOPS
        travelTiming -> DriveNamespace.TRAVEL_TIMING
        travelAgenda -> DriveNamespace.TRAVEL_AGENDA
        travelDetails -> DriveNamespace.TRAVEL_DETAILS
        travelCover -> DriveNamespace.TRAVEL_COVER
        else -> DriveNamespace.NOTES
    }
    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        private const val host = "https://www.googleapis.com/"
        private const val maxBytes = 1_048_576L
        private val json = "application/json; charset=UTF-8".toMediaType()
        private val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS).callTimeout(35, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
    }

    private suspend fun request(path: List<String>, parameters: Map<String, String>,
                                body: RequestBody? = null, oversizedPage: Boolean = false): JSONObject? = withContext(Dispatchers.IO) {
        val url = host.toHttpUrl().newBuilder().apply {
            path.forEach { addPathSegment(it) }
            parameters.forEach { (name, value) -> addQueryParameter(name, value) }
        }.build()
        val request = Request.Builder().url(url).header("Authorization", "Bearer $bearer").apply {
            if (body != null) post(body)
        }.build()
        client.newCall(request).execute().use { response ->
            if (body != null && response.code == 409) return@withContext null
            if (!response.isSuccessful) throw DriveHttpException(response.code)
            val source = response.body.source()
            if (source.request(maxBytes + 1)) {
                if (oversizedPage) throw DriveListPageTooLarge()
                throw DriveIntegrityException()
            }
            JSONObject(source.readUtf8())
        }
    }

    private val files = listOf("drive", "v3", "files")

    override suspend fun list(page: String?): DrivePage =
        readDriveListPage(namespace, page) { query ->
            requireNotNull(request(files, query, oversizedPage = true))
        }

    override suspend fun fetch(fileId: String): DriveOp =
        DriveOp.read(requireNotNull(request(files + fileId, mapOf("alt" to "media")))).also(::checkNamespace)

    private fun checkNamespace(op: DriveOp) {
        if (!namespace.accepts(op.kind)) throw DriveIntegrityException()
    }

    override suspend fun reserve(): String =
        requireNotNull(request(files + "generateIds", mapOf("space" to "appDataFolder", "count" to "1", "type" to "files")))
            .getJSONArray("ids").getString(0).takeIf { it.isNotBlank() } ?: throw DriveIntegrityException()

    override suspend fun create(fileId: String, op: DriveOp): Boolean {
        checkNamespace(op)
        val metadata = JSONObject().put("id", fileId).put("name", "op-${op.opId}.json")
            .put("parents", org.json.JSONArray(listOf("appDataFolder"))).put("mimeType", "application/json")
            .put("appProperties", JSONObject().put("carluzSchema", namespace.schema).put("carluzOpId", op.opId))
        val boundary = "carluz_${UUID.randomUUID()}"
        val body = listOf("--$boundary", "Content-Type: $json", "", metadata.toString(),
            "--$boundary", "Content-Type: $json", "", op.json().toString(), "--$boundary--", "")
            .joinToString("\r\n").toRequestBody("multipart/related; boundary=$boundary".toMediaType())
        val result = request(listOf("upload") + files, mapOf("uploadType" to "multipart", "fields" to "id"), body)
            ?: return false
        if (result.optString("id") != fileId) throw DriveIntegrityException()
        return true
    }
}

/** A distinct transport size failure lets listing retry the same cursor with a smaller page. */
internal class DriveListPageTooLarge : IllegalStateException("Drive list page exceeded size bound")

/** Larger metadata-only pages cut round trips without weakening a fresh full scan.
 * Google files.list supports up to 1000; the cursor is kept across size changes.
 * Never treat an incomplete search or a partial page as a confirmed full listing.
 */
internal suspend fun readDriveListPage(namespace: DriveNamespace, page: String?,
                                       request: suspend (Map<String, String>) -> JSONObject): DrivePage {
    fun query(size: Int) = mutableMapOf(
        "spaces" to "appDataFolder", "pageSize" to size.toString(),
        "q" to "appProperties has { key='carluzSchema' and value='${namespace.schema}' } and trashed = false",
        "fields" to "nextPageToken,incompleteSearch,files(id,appProperties)",
    ).apply { page?.let { put("pageToken", it) } }
    val result = try { request(query(500)) } catch (_: DriveListPageTooLarge) { request(query(100)) }
    if (result.has("incompleteSearch") && result.opt("incompleteSearch") != false) throw DriveIntegrityException()
    val entries = result.optJSONArray("files")
    if (result.has("files") && entries == null) throw DriveIntegrityException()
    return DrivePage((0 until (entries?.length() ?: 0)).map {
        val one = checkNotNull(entries).getJSONObject(it)
        DriveRemoteFile(one.getString("id"), one.optJSONObject("appProperties")
            ?.opt("carluzOpId")?.let { claimed -> claimed as? String ?: throw DriveIntegrityException() })
    }, result.optString("nextPageToken").takeIf { it.isNotBlank() })
}
