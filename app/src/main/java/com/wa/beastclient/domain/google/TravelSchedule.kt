package com.wa.beastclient.domain.google

import java.time.Instant

/** Validate the planned intervals across both the agenda and the transport journals. */
internal data class TravelScheduleSlot(
    val id: String, val title: String, val type: String, val stopId: String?,
    val start: Instant, val end: Instant,
)
internal data class TravelScheduleConflict(val first: TravelScheduleSlot, val second: TravelScheduleSlot)
internal class TravelScheduleConflictException(val conflict: TravelScheduleConflict) : IllegalStateException()
internal class TravelScheduleFieldsException : IllegalStateException()

internal fun DriveAgendaItem.scheduledStart(): Instant? =
    agendaInstant(startLocal, startOffset, false).takeIf { startLocal.length > 10 }
internal fun DriveAgendaItem.scheduledEnd(): Instant? =
    agendaInstant(endLocal, endOffset, false).takeIf { endLocal.length > 10 }

private fun DriveAgendaItem.scheduleKey() = listOf(type, stopId, startLocal, startOffset, endLocal, endOffset)

internal fun validTravelScheduleFields(item: DriveAgendaItem, original: DriveAgendaItem? = null): Boolean {
    // Old, partially dated records are still editable without changing their times.
    if (original != null && original.scheduleKey() == item.scheduleKey()) return true
    val start = item.scheduledStart()
    val end = item.scheduledEnd()
    if (item.type == "stay") return start != null && end != null && end.isAfter(start)
    // An activity may be a point on the timeline, or have no time yet. An explicit end must be precise.
    if (item.endLocal.isNotBlank() && (start == null || end == null || end.isBefore(start))) return false
    return true
}

private fun DriveAgendaItem.slot(): TravelScheduleSlot? {
    val start = scheduledStart() ?: return null // dates without hours do not occupy a guessed interval
    val end = scheduledEnd() ?: start
    if (end.isBefore(start)) return null
    return TravelScheduleSlot("agenda:$id", title, type, stopId, start, end)
}
private fun DriveLegTiming.slot(route: Map<DriveLegKey, DriveRouteLeg>): TravelScheduleSlot? {
    val start = departureInstant() ?: return null
    val end = arrivalInstant() ?: return null
    if (!end.isAfter(start)) return null
    val edge = route[key]
    return TravelScheduleSlot("leg:$from:$to", edge?.let { "${it.from} → ${it.to}" } ?: "→",
        "transport", null, start, end)
}

/** Half-open intervals: a departure at the exact end of another item is allowed.
 * A point event conflicts at the start or inside an occupied interval, or at another identical point. */
private fun overlaps(a: TravelScheduleSlot, b: TravelScheduleSlot): Boolean {
    val pointA = a.start == a.end
    val pointB = b.start == b.end
    return when {
        pointA && pointB -> a.start == b.start
        pointA -> !a.start.isBefore(b.start) && a.start.isBefore(b.end)
        pointB -> !b.start.isBefore(a.start) && b.start.isBefore(a.end)
        else -> a.start.isBefore(b.end) && b.start.isBefore(a.end)
    }
}

private fun hotelAllowsActivity(stay: TravelScheduleSlot, activity: TravelScheduleSlot): Boolean =
    stay.type == "stay" && activity.type == "activity" && stay.stopId == activity.stopId &&
        stay.end.isAfter(stay.start) &&
        !activity.start.isBefore(stay.start) && !activity.end.isAfter(stay.end)

internal fun travelScheduleConflicts(
    agenda: List<DriveAgendaItem>, timings: List<DriveLegTiming>, route: List<DriveRouteLeg>,
): List<TravelScheduleConflict> {
    val edges = route.associateBy { it.key }
    val legs = timings.filter { it.key in edges }.mapNotNull { it.slot(edges) }
    val slots = (agenda.mapNotNull { it.slot() } + legs).sortedWith(compareBy({ it.start }, { it.id }))
    val conflicts = linkedMapOf<Set<String>, TravelScheduleConflict>()
    fun add(a: TravelScheduleSlot, b: TravelScheduleSlot) {
        conflicts.putIfAbsent(setOf(a.id, b.id), TravelScheduleConflict(a, b))
    }
    for (i in slots.indices) {
        val a = slots[i]
        for (j in i + 1 until slots.size) {
            val b = slots[j]
            if (b.start.isAfter(a.end)) break
            if (overlaps(a, b) && !hotelAllowsActivity(a, b) && !hotelAllowsActivity(b, a)) add(a, b)
        }
    }
    // Route legs must also happen in route order, even if reversed legs do not overlap.
    val byId = legs.associateBy { it.id }
    val inRouteOrder = route.mapNotNull { byId["leg:${it.key.from}:${it.key.to}"] }
    for (i in inRouteOrder.indices) for (j in i + 1 until inRouteOrder.size) {
        val a = inRouteOrder[i]
        val b = inRouteOrder[j]
        if (a.end.isAfter(b.start)) add(a, b)
    }
    return conflicts.values.toList()
}

internal fun validateTravelAgendaChange(
    before: List<DriveAgendaItem>, after: List<DriveAgendaItem>, timings: List<DriveLegTiming>, route: List<DriveRouteLeg>,
) {
    val old = before.associateBy { it.id }
    val changed = after.filter { old[it.id]?.scheduleKey() != it.scheduleKey() }
    if (changed.isEmpty()) return // deletion and non-schedule edits can always repair old data
    if (changed.any { !validTravelScheduleFields(it, old[it.id]) }) throw TravelScheduleFieldsException()
    val ids = changed.map { "agenda:${it.id}" }.toSet()
    travelScheduleConflicts(after, timings, route).firstOrNull { it.first.id in ids || it.second.id in ids }
        ?.let { throw TravelScheduleConflictException(it) }
}

internal fun validateTravelTimingChange(
    before: List<DriveLegTiming>, after: List<DriveLegTiming>, agenda: List<DriveAgendaItem>, route: List<DriveRouteLeg>,
) {
    val old = before.associateBy { it.key }
    val ids = after.filter { old[it.key] != it }.map { "leg:${it.from}:${it.to}" }.toSet()
    if (ids.isEmpty()) return
    travelScheduleConflicts(agenda, after, route).firstOrNull { it.first.id in ids || it.second.id in ids }
        ?.let { throw TravelScheduleConflictException(it) }
}
