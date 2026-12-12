package com.wa.beastclient.domain.agenda

import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject

internal const val MAX_ICAL_CACHE_BYTES = 262144
private const val MAX_ICAL_CACHE_EVENTS = 96

internal class CajuzCalendarSnapshot(val feed: CajuzCalendarFeed, val lastSuccessfulSync: Instant)

private fun calendarAddressDigest(address: String) = MessageDigest.getInstance("SHA-256")
    .digest(address.encodeToByteArray()).joinToString("") { "%02x".format(it) }

internal fun encodeCalendarSnapshot(
    subscription: CajuzCalendarSubscription, zone: ZoneId, snapshot: CajuzCalendarSnapshot,
): ByteArray {
    val keepSince = snapshot.lastSuccessfulSync.atZone(zone).toLocalDateTime().minusDays(31)
    val rows = JSONArray()
    val ids = mutableSetOf<String>()
    var bytesUsed = 0
    for (event in snapshot.feed.events.asSequence()
        .filter { (it.end ?: it.start) >= keepSince && it.id.length <= 512 && ids.add(it.id) }
        .take(MAX_ICAL_CACHE_EVENTS)) {
        val row = JSONObject().put("id", event.id).put("title", event.title.take(250)).put("location", event.location.take(240))
            .put("description", event.description.take(100)).put("start", event.start.toString())
            .put("end", event.end?.toString().orEmpty()).put("allDay", event.allDay)
        bytesUsed += row.toString().encodeToByteArray().size + 1
        if (bytesUsed > MAX_ICAL_CACHE_BYTES - 4096) break
        rows.put(row)
    }
    return JSONObject().put("version", 1).put("zone", zone.id).put("calendar", subscription.id)
        .put("addressDigest", calendarAddressDigest(subscription.address))
        .put("last", snapshot.lastSuccessfulSync.toString()).put("events", rows)
        .put("incomplete", snapshot.feed.incomplete).toString().encodeToByteArray().also { require(it.size + 28L <= MAX_ICAL_CACHE_BYTES) }
}

internal fun decodeCalendarSnapshot(
    plaintext: ByteArray, subscription: CajuzCalendarSubscription, zone: ZoneId,
): CajuzCalendarSnapshot? {
    val data = JSONObject(plaintext.decodeToString(throwOnInvalidSequence = true))
    if (data.getInt("version") != 1 || data.getString("zone") != zone.id ||
        data.getString("calendar") != subscription.id ||
        data.getString("addressDigest") != calendarAddressDigest(subscription.address)) return null
    val rows = data.getJSONArray("events")
    require(rows.length() <= MAX_ICAL_CACHE_EVENTS)
    val events = List(rows.length()) { index ->
        rows.getJSONObject(index).let {
            val start = LocalDateTime.parse(it.getString("start"))
            val end = it.getString("end").takeIf(String::isNotEmpty)?.let(LocalDateTime::parse)
            CajuzCalendarEvent(it.getString("id"), it.getString("title"), it.getString("location"),
                it.getString("description"), start, end, it.getBoolean("allDay"), subscription.name, subscription.id)
        }
    }
    return CajuzCalendarSnapshot(CajuzCalendarFeed(events, data.getBoolean("incomplete")), Instant.parse(data.getString("last")))
}
