package com.wa.beastclient.domain.google

import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

private val localShape = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}")
private val localFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)
private val offsetShape = Regex("[+-](?:0[0-9]|1[0-4]):(?:00|15|30|45)")
private val nodeIdShape = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

private fun legInstant(local: String, offset: String) = runCatching {
    require(localShape.matches(local) && offsetShape.matches(offset) && offset != "-00:00")
    val date = LocalDateTime.parse(local, localFormat)
    require(date.year in 1..9999)
    val zone = ZoneOffset.of(offset)
    require(kotlin.math.abs(zone.totalSeconds) <= 14 * 3600)
    date.toInstant(zone)
}.getOrNull()

internal data class DriveLegKey(val from: String, val to: String)
internal data class DriveLegTiming(
    val from: String, val to: String, val departLocal: String, val departOffset: String,
    val arriveLocal: String, val arriveOffset: String,
) {
    val key get() = DriveLegKey(from, to)
    fun departureInstant() = legInstant(departLocal, departOffset)
    fun arrivalInstant() = legInstant(arriveLocal, arriveOffset)
    fun valid(): Boolean {
        if (from == to || from != "origin" && !nodeIdShape.matches(from) ||
            to != "destination" && !nodeIdShape.matches(to)) return false
        val departure = legInstant(departLocal, departOffset) ?: return false
        val arrival = legInstant(arriveLocal, arriveOffset) ?: return false
        return arrival.isAfter(departure)
    }
    fun payload() = mapOf("from" to from, "to" to to, "departLocal" to departLocal,
        "departOffset" to departOffset, "arriveLocal" to arriveLocal, "arriveOffset" to arriveOffset)

    companion object {
        val keys = setOf("from", "to", "departLocal", "departOffset", "arriveLocal", "arriveOffset")
        fun decode(fields: Map<String, String>) = DriveLegTiming(
            fields.getValue("from"), fields.getValue("to"), fields.getValue("departLocal"),
            fields.getValue("departOffset"), fields.getValue("arriveLocal"), fields.getValue("arriveOffset"),
        )
    }
}

internal data class DriveRouteLeg(val key: DriveLegKey, val from: String, val to: String)
internal fun travelRouteLegs(trip: DriveTrip, order: DriveStopOrder): List<DriveRouteLeg>? {
    if (!order.editable) return null
    val nodes = listOf("origin" to trip.origin) + order.versions.singleOrNull()?.stops.orEmpty()
        .map { it.id to it.place } + listOf("destination" to trip.destination)
    return nodes.zipWithNext { (from, a), (to, b) -> DriveRouteLeg(DriveLegKey(from, to), a, b) }
}

// Separate edge IDs preserve all existing outbound stop, activity and transport associations.
internal val directReturnKey = DriveLegKey(
    "d07a0a17-9ba1-4a21-82a1-3d458b686d01", "d07a0a17-9ba1-4a21-82a1-3d458b686d02"
)
internal fun directReturnLeg(trip: DriveTrip) = DriveRouteLeg(directReturnKey, trip.destination, trip.origin)

/** A second stop-order entity in the existing compatible journal. Existing direct return edges retain their IDs. */
internal fun returnStopsId(tripId: String): String =
    java.util.UUID.nameUUIDFromBytes("carluz-return-stops-v1:$tripId".encodeToByteArray()).toString()

internal fun travelReturnLegs(trip: DriveTrip, order: DriveStopOrder): List<DriveRouteLeg>? {
    if (!order.editable) return null
    val stops = order.versions.singleOrNull()?.stops.orEmpty()
    if (stops.any { it.id == directReturnKey.from || it.id == directReturnKey.to }) return null
    val nodes = listOf(directReturnKey.from to trip.destination) +
        stops.map { it.id to it.place } + listOf(directReturnKey.to to trip.origin)
    return nodes.zipWithNext { (from, a), (to, b) -> DriveRouteLeg(DriveLegKey(from, to), a, b) }
}

internal fun travelRouteWithReturn(trip: DriveTrip, order: DriveStopOrder,
                                   returnOrder: DriveStopOrder = DriveStopOrder(emptyList(), false)): List<DriveRouteLeg>? {
    val outbound = travelRouteLegs(trip, order) ?: return null
    val returning = travelReturnLegs(trip, returnOrder) ?: return null
    val outboundIds = order.versions.singleOrNull()?.stops.orEmpty().map { it.id }.toSet()
    if (returnOrder.versions.singleOrNull()?.stops.orEmpty().any { it.id in outboundIds }) return null
    return outbound + returning
}
internal fun plannedReturn(trip: DriveTrip, order: DriveStopOrder, keys: Set<DriveLegKey>): Boolean =
    order.editable && (order.versions.isNotEmpty() ||
        travelReturnLegs(trip, order).orEmpty().any { it.key in keys })

internal class ReturnStopsInUseException : IllegalStateException()

/** A changed route must not hide an existing flight or strand a hotel/activity at a removed stop. */
internal fun validateReturnStopChange(trip: DriveTrip, outbound: DriveStopOrder, previous: List<DriveStop>,
    next: List<DriveStop>, timings: List<DriveLegTiming>, transportKeys: Set<DriveLegKey>, agenda: List<DriveAgendaItem>) {
    fun order(stops: List<DriveStop>) = DriveStopOrder(listOf(DriveStopVersion("", stops, false)), false)
    val old = travelReturnLegs(trip, order(previous)) ?: throw DriveTripStaleException()
    val future = travelReturnLegs(trip, order(next)) ?: throw DriveTripStaleException()
    val removed = old.map { it.key }.toSet() - future.map { it.key }.toSet()
    val removedStops = previous.map { it.id }.toSet() - next.map { it.id }.toSet()
    if (timings.any { it.key in removed } || transportKeys.any { it in removed } || agenda.any { it.stopId in removedStops })
        throw ReturnStopsInUseException()
    val route = travelRouteWithReturn(trip, outbound, order(next)) ?: throw DriveTripStaleException()
    val oldRoute = travelRouteWithReturn(trip, outbound, order(previous)) ?: throw DriveTripStaleException()
    val existing = travelScheduleConflicts(agenda, timings, oldRoute).map { setOf(it.first.id, it.second.id) }.toSet()
    travelScheduleConflicts(agenda, timings, route).firstOrNull { setOf(it.first.id, it.second.id) !in existing }
        ?.let { throw TravelScheduleConflictException(it) }
}

internal data class DriveTimingVersion(val opId: String, val legs: List<DriveLegTiming>, val pending: Boolean)
internal data class DriveTimingOrder(val versions: List<DriveTimingVersion>, val incomplete: Boolean) {
    val editable get() = !incomplete && versions.size <= 1
}
internal class DriveTimingSizeException : IllegalStateException("Timing record exceeds transport size")

internal fun timingOrderOperation(tripId: String, parent: String?, legs: List<DriveLegTiming>) =
    DriveOp.create("tripTiming", tripId, listOfNotNull(parent), data = mapOf("legs" to legs.map { it.payload() }))

internal fun projectDriveTiming(records: List<DriveRecord>, tripId: String): DriveTimingOrder {
    if (records.any { !DriveNamespace.TRAVEL_TIMING.accepts(it.op.kind) }) throw DriveIntegrityException()
    val target = records.filter { it.op.entityId == tripId }
    val ids = target.map { it.op.opId }.toSet()
    val ops = target.map { it.op }
    val heads = driveHeads(ops).singleOrNull().orEmpty()
    val incomplete = ops.any { op -> op.parents.any { it !in ids } }
    val children = mutableMapOf<String, MutableList<String>>()
    for (op in ops) for (parent in op.parents) children.getOrPut(parent) { mutableListOf() }.add(op.opId)
    val pending = target.filter { it.pending }.map { it.op.opId }.toMutableSet()
    val work = ArrayDeque(pending)
    while (work.isNotEmpty()) {
        for (child in children[work.removeFirst()].orEmpty()) if (pending.add(child)) work.addLast(child)
    }
    return DriveTimingOrder(heads.map { op ->
        @Suppress("UNCHECKED_CAST")
        val legs = op.data?.get("legs") as? List<Map<String, String>> ?: throw DriveIntegrityException()
        DriveTimingVersion(op.opId, legs.map { DriveLegTiming.decode(it) }, op.opId in pending)
    }, incomplete)
}
