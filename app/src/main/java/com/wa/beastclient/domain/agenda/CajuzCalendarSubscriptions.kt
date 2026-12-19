package com.wa.beastclient.domain.agenda

import java.time.ZoneId
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject

// A bound on fetch concurrency and local storage, not a global limit on iCal events.
internal const val MAX_ICAL_SUBSCRIPTIONS = 8
internal const val MAX_ICAL_NAME = 60

/** The address is never included in toString(), a UI representation, or saved state. */
internal class CajuzCalendarSubscription(
    val id: String,
    val name: String,
    val address: String,
)

internal fun decodeCalendarStore(plain: String): List<CajuzCalendarSubscription> {
    // 0.1.17 and earlier stored the raw URL as the authenticated AES plaintext.
    if (!plain.startsWith('{')) {
        val address = validCajuzCalendarUrl(plain)?.toString() ?: error("Invalid legacy calendar")
        return listOf(CajuzCalendarSubscription("legacy", "", address))
    }
    val payload = JSONObject(plain)
    require(payload.getInt("version") == 2)
    val subscriptions = payload.getJSONArray("calendars")
    require(subscriptions.length() <= MAX_ICAL_SUBSCRIPTIONS)
    val ids = mutableSetOf<String>()
    val addresses = mutableSetOf<String>()
    return List(subscriptions.length()) { i ->
        val row = subscriptions.getJSONObject(i)
        val id = row.getString("id")
        require((id == "legacy" || id.length == 36 && UUID.fromString(id).toString() == id) && ids.add(id))
        val name = row.getString("name")
        require(name.none(Char::isISOControl) && name.length <= MAX_ICAL_NAME && (id == "legacy" || name.isNotBlank()))
        val address = validCajuzCalendarUrl(row.getString("address"))?.toString() ?: error("Calendar URL unavailable")
        require(addresses.add(address))
        CajuzCalendarSubscription(id, name, address)
    }
}

internal fun encodeCalendarStore(calendars: List<CajuzCalendarSubscription>): ByteArray {
    val subscriptions = JSONArray()
    calendars.forEach {
        subscriptions.put(JSONObject().put("id", it.id).put("name", it.name).put("address", it.address))
    }
    return JSONObject().put("version", 2).put("calendars", subscriptions).toString().encodeToByteArray()
}

internal fun upsertCalendar(
    existing: List<CajuzCalendarSubscription>,
    candidate: CajuzCalendarSubscription,
): List<CajuzCalendarSubscription> {
    val i = existing.indexOfFirst { it.id == candidate.id }
    if (i < 0 && existing.size >= MAX_ICAL_SUBSCRIPTIONS) throw IcalReadFailure(IcalProblem.LIMIT)
    if (existing.any { it.id != candidate.id && it.address == candidate.address }) {
        throw IcalReadFailure(IcalProblem.DUPLICATE)
    }
    return if (i < 0) existing + candidate else existing.toMutableList().apply { set(i, candidate) }
}

internal suspend fun updateCalendarSubscription(
    source: CajuzCalendarSource,
    editingId: String?,
    nameInput: String,
    addressInput: String,
    zone: ZoneId,
) {
    val name = nameInput.trim()
    if (name.isEmpty() || name.length > MAX_ICAL_NAME || name.any(Char::isISOControl)) throw IcalReadFailure(IcalProblem.NAME)
    val existing = source.configuredCalendars()
    val previous = editingId?.let { id -> existing.firstOrNull { it.id == id } ?: throw IcalReadFailure(IcalProblem.STORAGE) }
    val address = if (addressInput.isBlank() && previous != null) previous.address
        else validCajuzCalendarUrl(addressInput)?.toString() ?: throw IcalReadFailure(IcalProblem.ADDRESS)
    val calendar = CajuzCalendarSubscription(previous?.id ?: UUID.randomUUID().toString(), name, address)
    upsertCalendar(existing, calendar)
    // Validate any changed link before modifying the encrypted list. Renaming does not fetch again.
    if (previous?.address != address) source.download(address, zone)
    source.saveCalendar(calendar)
}

internal class CajuzCalendarOutcome(
    val subscription: CajuzCalendarSubscription,
    val feed: CajuzCalendarFeed?,
    val failure: IcalProblem? = null,
    val lastSuccessfulSync: Instant? = null,
)

/** Expose already-synced events without first waiting for a network failure. */
internal suspend fun restoreCajuzCalendarOutcomes(
    source: CajuzCalendarSource,
    calendars: List<CajuzCalendarSubscription>,
    zone: ZoneId,
    previous: List<CajuzCalendarOutcome>,
): List<CajuzCalendarOutcome> {
    val old = previous.associateBy { it.subscription.id }
    return calendars.map { calendar ->
        val prior = old[calendar.id]?.takeIf { it.subscription.address == calendar.address && it.feed != null }
        val saved = if (prior == null) try { source.restoreCalendar(calendar, zone) }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { null }
        else null
        val feed = prior?.feed ?: saved?.feed
        CajuzCalendarOutcome(calendar, feed?.copy(events = feed.events.map { event ->
            event.copy(calendarName = calendar.name, calendarId = calendar.id)
        }), prior?.failure, prior?.lastSuccessfulSync ?: saved?.lastSuccessfulSync)
    }
}

internal suspend fun readCajuzCalendars(
    source: CajuzCalendarSource,
    calendars: List<CajuzCalendarSubscription>,
    zone: ZoneId,
    previous: List<CajuzCalendarOutcome> = emptyList(),
    retryOnly: String? = null,
    now: () -> Instant = Instant::now,
): List<CajuzCalendarOutcome> = coroutineScope {
    val slots = Semaphore(3)
    val old = previous.associateBy { it.subscription.id }
    calendars.map { calendar ->
        async {
            val prior = old[calendar.id]?.takeIf { it.subscription.address == calendar.address }
            if (retryOnly != null && retryOnly != calendar.id) {
                return@async prior ?: CajuzCalendarOutcome(calendar, null)
            }
            slots.withPermit {
                val result = try {
                    val imported = source.download(calendar.address, zone)
                    CajuzCalendarSnapshot(imported.copy(events = imported.events.map { event ->
                        event.copy(id = "${calendar.id}:${event.id}", calendarName = calendar.name, calendarId = calendar.id)
                    }), now())
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    val cached = if (prior?.feed == null) try {
                        source.restoreCalendar(calendar, zone)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        null
                    } else null
                    return@withPermit CajuzCalendarOutcome(calendar, prior?.feed ?: cached?.feed,
                        icalProblem(error, IcalProblem.NETWORK), prior?.lastSuccessfulSync ?: cached?.lastSuccessfulSync)
                }
                try {
                    source.cacheCalendar(calendar, zone, result)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // Disk caching can fail independently; this refresh still succeeded.
                }
                CajuzCalendarOutcome(calendar, result.feed, lastSuccessfulSync = result.lastSuccessfulSync)
            }
        }
    }.awaitAll()
}
