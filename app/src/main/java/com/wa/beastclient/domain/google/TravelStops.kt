package com.wa.beastclient.domain.google

import java.util.UUID

internal data class DriveStop(val id: String, val place: String) {
    companion object {
        fun draft(place: String) = trimDriveTripField(place).takeIf(::validDriveTripField)
            ?.let { DriveStop(UUID.randomUUID().toString(), it) }
    }
}

internal data class DriveStopVersion(val opId: String, val stops: List<DriveStop>, val pending: Boolean)
internal data class DriveStopOrder(val versions: List<DriveStopVersion>, val incomplete: Boolean) {
    val editable get() = !incomplete && versions.size <= 1
}
internal class DriveStopSizeException : IllegalStateException("Stop record exceeds transport size")

internal fun stopOrderOperation(tripId: String, parent: String?, stops: List<DriveStop>) =
    DriveOp.create("tripStops", tripId, listOfNotNull(parent), data = mapOf(
        "stops" to stops.map { mapOf("id" to it.id, "place" to it.place) },
    ))

internal fun projectDriveStops(records: List<DriveRecord>, tripId: String): DriveStopOrder {
    if (records.any { !DriveNamespace.TRAVEL_STOPS.accepts(it.op.kind) }) throw DriveIntegrityException()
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
    return DriveStopOrder(heads.map { op ->
        @Suppress("UNCHECKED_CAST")
        val stops = op.data?.get("stops") as? List<Map<String, String>> ?: throw DriveIntegrityException()
        DriveStopVersion(op.opId, stops.map { DriveStop(it.getValue("id"), it.getValue("place")) }, op.opId in pending)
    }, incomplete)
}
