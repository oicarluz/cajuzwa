package com.wa.beastclient.domain.google

import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject

internal data class GoogleCalendarSource(val id: String, val name: String, val owned: Boolean, val primary: Boolean) {
    val reference get() = "google:$id"
    val pair get() = id to name
}

internal fun readableGoogleCalendars(items: List<JSONObject>): List<GoogleCalendarSource> =
    items.mapNotNull { item ->
        val id = item.optString("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
        val role = item.optString("accessRole")
        if (item.optBoolean("deleted") || item.optBoolean("hidden") ||
            role !in setOf("reader", "writer", "writerWithoutPrivateAccess", "owner")) return@mapNotNull null
        GoogleCalendarSource(id, item.optString("summaryOverride").ifBlank { item.optString("summary").ifBlank { id } },
            role == "owner", item.optBoolean("primary"))
    }.distinctBy { it.id }

internal fun newEventDestination(sources: List<GoogleCalendarSource>): GoogleCalendarSource? =
    sources.firstOrNull { it.primary && it.owned } ?: sources.filter { it.owned }.singleOrNull()

internal data class GoogleCalendarRead(val source: GoogleCalendarSource, val rows: List<JSONObject>?, val failed: Boolean, val stale: Boolean = false, val denied: Boolean = false)

internal suspend fun loadGoogleCalendarCollection(
    sources: List<GoogleCalendarSource>,
    fetch: suspend (GoogleCalendarSource) -> List<JSONObject>,
): List<GoogleCalendarRead> = coroutineScope {
    val permits = Semaphore(3)
    sources.map { source ->
        async {
            permits.withPermit {
                try { GoogleCalendarRead(source, fetch(source), false) }
                catch (cancel: CancellationException) { throw cancel }
                catch (e: GoogleApiError) { GoogleCalendarRead(source.copy(owned = false), null, true, denied = e.status in setOf(401, 403, 404, 410)) }
                catch (_: Exception) { GoogleCalendarRead(source, null, true) }
            }
        }
    }.awaitAll()
}

internal suspend fun GoogleCalendarApi.collection(access: VerifiedGoogleAccess, from: Instant, until: Instant): List<GoogleCalendarRead> =
    loadGoogleCalendarCollection(readableGoogleCalendars(calendars(access))) { source ->
        occurrences(access, source.id, from, until)
    }

internal fun GoogleCalendarRead.etagKey(eventId: String): Pair<String, String> = source.reference to eventId
