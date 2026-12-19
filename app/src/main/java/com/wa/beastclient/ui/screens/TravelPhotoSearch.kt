package com.wa.beastclient.ui.screens

import android.text.Html
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.TRAVEL_MEDIA_MAX
import com.wa.beastclient.domain.google.cleanTravelMediaName
import com.wa.beastclient.domain.google.travelMediaMime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Public image search only. Never passes WhatsApp identifiers, Drive tokens or itinerary details. */
internal data class TravelWebPhoto(val pageId: Long, val title: String, val thumbnail: String, val license: String, val artist: String) {
    fun attachmentName(now: Long = System.currentTimeMillis()) =
        cleanTravelMediaName("Commons $now:$pageId | $license | $artist")
}

internal data class TravelPhotoCredit(val timestamp: Long, val pageId: Long, val license: String, val artist: String) {
    val source get() = "https://commons.wikimedia.org/?curid=$pageId"
    val licenseUrl get() = when (license) {
        "CC BY 4.0" -> "https://creativecommons.org/licenses/by/4.0/"
        "CC BY-SA 4.0" -> "https://creativecommons.org/licenses/by-sa/4.0/"
        "CC BY 3.0" -> "https://creativecommons.org/licenses/by/3.0/"
        "CC BY-SA 3.0" -> "https://creativecommons.org/licenses/by-sa/3.0/"
        "CC0" -> "https://creativecommons.org/publicdomain/zero/1.0/"
        else -> null
    }
}
internal fun travelPhotoCredit(name: String): TravelPhotoCredit? {
    val match = Regex("^Commons ([0-9]{1,19}):([0-9]{1,19}) [|] (CC BY [34][.]0|CC BY-SA [34][.]0|CC0|Public domain) [|] (.+)$").matchEntire(name)
        ?: return null
    return TravelPhotoCredit(match.groupValues[1].toLongOrNull() ?: return null,
        match.groupValues[2].toLongOrNull()?.takeIf { it > 0 } ?: return null,
        match.groupValues[3], match.groupValues[4])
}

internal object TravelPhotoSearch {
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
    private const val agent = "CarluzWA/1.0 (https://github.com/oicarluz/cajuzwa; travel image search)"
    private val thumbnailSlots = Semaphore(3)
    private val supported = setOf("image/jpeg", "image/png", "image/webp")
    private val acceptedLicenses = setOf("CC BY 4.0", "CC BY-SA 4.0", "CC BY 3.0", "CC BY-SA 3.0", "CC0", "Public domain")

    private suspend fun read(url: String, host: String, limit: Int): ByteArray {
        val parsed = url.toHttpUrlOrNull() ?: error("Invalid URL")
        require(parsed.isHttps && parsed.host == host && parsed.port == 443 &&
            parsed.username.isEmpty() && parsed.password.isEmpty())
        currentCoroutineContext().ensureActive()
        return http.newCall(Request.Builder().url(parsed).header("User-Agent", agent).build()).execute().use { response ->
            check(response.isSuccessful)
            val source = response.body.source()
            check(!source.request(limit.toLong() + 1))
            currentCoroutineContext().ensureActive()
            source.readByteArray()
        }
    }

    private fun plain(raw: String): String = Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString()
        .replace(Regex("\\s+"), " ").trim()

    internal fun parse(root: JSONObject): List<TravelWebPhoto> {
        check(!root.has("error"))
        val pages = root.optJSONObject("query")?.optJSONArray("pages") ?: return emptyList()
        return (0 until pages.length()).mapNotNull { i ->
            val page = pages.optJSONObject(i) ?: return@mapNotNull null
            val id = page.optLong("pageid", -1)
            if (id <= 0 || page.optInt("ns") != 6) return@mapNotNull null
            val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@mapNotNull null
            if (info.optString("mime") !in supported || info.optString("mediatype") != "BITMAP")
                return@mapNotNull null
            val url = info.optString("thumburl").ifBlank { info.optString("url") }
            val parsed = url.toHttpUrlOrNull() ?: return@mapNotNull null
            if (!parsed.isHttps || parsed.host != "upload.wikimedia.org" || parsed.port != 443 ||
                parsed.username.isNotEmpty() || parsed.password.isNotEmpty() ||
                !parsed.encodedPath.startsWith("/wikipedia/commons/")) return@mapNotNull null
            val meta = info.optJSONObject("extmetadata") ?: return@mapNotNull null
            fun value(key: String) = plain(meta.optJSONObject(key)?.optString("value").orEmpty())
            val license = value("LicenseShortName").let { if (it == "CC0 1.0") "CC0" else it }
            if (license !in acceptedLicenses || value("Restrictions").isNotBlank()) return@mapNotNull null
            val artist = value("Artist").ifBlank {
                if (license == "Public domain" || license == "CC0") "Wikimedia Commons" else return@mapNotNull null
            }
            // Do not truncate required credits to fit the existing interoperable Drive filename.
            val candidate = TravelWebPhoto(id, page.optString("title").removePrefix("File:"),
                url, license, artist)
            val credit = travelPhotoCredit(candidate.attachmentName()) ?: return@mapNotNull null
            if (credit.artist != artist) return@mapNotNull null
            // Only accept the exact standardized license (not a jurisdiction-specific variant).
            if (license.startsWith("CC BY") && value("LicenseUrl").replaceFirst("http:", "https:").trimEnd('/') !=
                credit.licenseUrl?.trimEnd('/')) return@mapNotNull null
            page.optInt("index", i + 1) to candidate
        }.sortedBy { it.first }.map { it.second }.distinctBy { it.pageId }.take(16)
    }

    suspend fun search(query: String): List<TravelWebPhoto> = withContext(Dispatchers.IO) {
        val term = query.trim().take(200)
        require(term.isNotBlank())
        val url = "https://commons.wikimedia.org/w/api.php".toHttpUrl().newBuilder().apply {
            mapOf("action" to "query", "format" to "json", "formatversion" to "2",
                "generator" to "search", "gsrnamespace" to "6", "gsrlimit" to "24",
                "gsrsearch" to "$term filetype:bitmap", "prop" to "imageinfo",
                "iiprop" to "url|mime|mediatype|extmetadata", "iiurlwidth" to "640",
                "iiextmetadatafilter" to "LicenseShortName|LicenseUrl|Artist|Restrictions").forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        parse(JSONObject(read(url.toString(), "commons.wikimedia.org", 1_500_000).decodeToString()))
    }

    suspend fun photo(candidate: TravelWebPhoto): PickedTravelPhoto = withContext(Dispatchers.IO) {
        thumbnailSlots.withPermit {
            val bytes = read(candidate.thumbnail, "upload.wikimedia.org", TRAVEL_MEDIA_MAX)
            check(travelMediaMime(bytes) in supported)
            val preview = checkNotNull(decodeTravelMediaImage(bytes))
            PickedTravelPhoto(candidate.attachmentName(), bytes, preview)
        }
    }
}

@Composable
internal fun TravelPhotoAttribution(name: String?, modifier: Modifier = Modifier, compact: Boolean = false) {
    val credit = name?.let(::travelPhotoCredit) ?: return
    val uri = LocalUriHandler.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${credit.artist} · ${credit.license}", Modifier.weight(1f).clickable {
            runCatching { uri.openUri(credit.source) }
        }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!compact) credit.licenseUrl?.let { url ->
            Text(stringResource(R.string.carluz_photo_license), Modifier.clickable { runCatching { uri.openUri(url) } }.padding(4.dp),
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun TravelPhotoSearchDialog(initialQuery: String, onDismiss: () -> Unit, onPick: (PickedTravelPhoto) -> Unit) {
    var query by remember { mutableStateOf(initialQuery.trim().take(200)) }
    var results by remember { mutableStateOf<List<TravelWebPhoto>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun search() {
        if (query.isBlank() || loading) return
        loading = true; failed = false; searched = false; results = emptyList()
        val term = query
        scope.launch {
            try { results = TravelPhotoSearch.search(term); searched = true }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { loading = false }
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.ArrowBack, stringResource(android.R.string.cancel)) }
                    Text(stringResource(R.string.carluz_photo_search), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                }
                OutlinedTextField(query, { query = it.take(200) }, Modifier.fillMaxWidth(), singleLine = true, enabled = !loading,
                    label = { Text(stringResource(R.string.carluz_photo_query)) },
                    trailingIcon = {
                        IconButton(onClick = ::search, enabled = !loading && query.isNotBlank()) {
                            Icon(Icons.Rounded.Search, stringResource(R.string.carluz_photo_search))
                        }
                    }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { search() }))
                Text(stringResource(R.string.carluz_photo_source), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Text(stringResource(R.string.carluz_photo_search_error), color = MaterialTheme.colorScheme.error)
                if (searched && results.isEmpty()) Text(stringResource(R.string.carluz_photo_empty))
                LazyVerticalGrid(columns = GridCells.Adaptive(150.dp), modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)) {
                    items(results, key = { it.pageId }) { candidate ->
                        val photo by produceState<PickedTravelPhoto?>(null, candidate) {
                            value = try { TravelPhotoSearch.photo(candidate) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { null }
                        }
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
                            onClick = { photo?.let { onPick(it.copy(name = candidate.attachmentName())) } }, enabled = photo != null) {
                            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.fillMaxWidth().aspectRatio(1.35f).clip(RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                    val bitmap = photo?.preview
                                    if (bitmap != null) Image(bitmap, candidate.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    else Icon(Icons.Rounded.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(candidate.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                                TravelPhotoAttribution(candidate.attachmentName(), compact = true)
                            }
                        }
                    }
                }
            }
        }
    }
}
