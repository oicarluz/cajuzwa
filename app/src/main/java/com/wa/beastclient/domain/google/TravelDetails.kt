package com.wa.beastclient.domain.google

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

private val detailDate = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
private val detailId = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
internal const val TRIP_HOTEL_PRICE_CAP = 100_000_000_000L

private fun requireDetail(accepted: Boolean) { if (!accepted) throw DriveIntegrityException() }
private fun detailString(value: Any?, max: Int): String = (value as? String)
    ?.takeIf { it.length <= max && it == trimDriveTripField(it) } ?: throw DriveIntegrityException()
private fun detailUuid(value: Any?) = detailString(value, 36).also { requireDetail(detailId.matches(it)) }
private fun date(value: Any?): String = detailString(value, 10).also {
    if (it.isNotEmpty()) requireDetail(detailDate.matches(it) && !it.startsWith("0000") &&
        runCatching { LocalDate.parse(it).toString() == it }.getOrDefault(false))
}

internal fun parseTripDetailField(key: String, value: Any?): Any = when (key) {
    "startDate", "endDate" -> date(value)
    "transports", "hotels" -> {
        val values = value as? JSONArray ?: throw DriveIntegrityException()
        requireDetail(values.length() <= 100)
        val ids = hashSetOf<Pair<String, String>>()
        (0 until values.length()).map { index ->
            val item = values.optJSONObject(index) ?: throw DriveIntegrityException()
            if (key == "transports") {
                requireDetail(item.keys().asSequence().toSet() == setOf("from", "to", "company", "details"))
                val from = if (item.opt("from") == "origin") "origin" else detailUuid(item.opt("from"))
                val to = if (item.opt("to") == "destination") "destination" else detailUuid(item.opt("to"))
                requireDetail(from != to && ids.add(from to to))
                mapOf("from" to from, "to" to to, "company" to detailString(item.opt("company"), 160),
                    "details" to detailString(item.opt("details"), 600))
            } else {
                requireDetail(item.keys().asSequence().toSet() == setOf("itemId", "amountMinor", "currency"))
                val id = detailUuid(item.opt("itemId"))
                val minor = item.opt("amountMinor") as? Number ?: throw DriveIntegrityException()
                val cents = minor.toLong()
                requireDetail(minor.toDouble().isFinite() && minor.toDouble() == cents.toDouble() &&
                    cents in 0..TRIP_HOTEL_PRICE_CAP && item.opt("currency") == "BRL" && ids.add(id to ""))
                mapOf("itemId" to id, "amountMinor" to cents, "currency" to "BRL")
            }
        }
    }
    else -> throw DriveIntegrityException()
}

internal fun requireTripDetails(data: Map<String, Any>) {
    val begin = data["startDate"] as? String ?: throw DriveIntegrityException()
    val end = data["endDate"] as? String ?: throw DriveIntegrityException()
    requireDetail(begin.isEmpty() == end.isEmpty() && (begin.isEmpty() || begin <= end))
}

internal fun tripDetailsOperation(tripId: String, parents: List<String>, data: Map<String, Any>) =
    DriveOp.create("tripDetails", tripId, parents, data = data)

internal fun tripDetailsHeads(records: List<DriveRecord>, tripId: String): List<DriveOp> {
    if (records.any { !DriveNamespace.TRAVEL_DETAILS.accepts(it.op.kind) }) throw DriveIntegrityException()
    val selected = records.filter { it.op.entityId == tripId }.map(DriveRecord::op)
    val heads = driveHeads(selected).flatten()
    if (selected.isNotEmpty() && heads.isEmpty()) throw DriveIntegrityException()
    return heads
}
