package com.wa.beastclient.domain.google

import org.json.JSONObject

internal data class DriveCoverVersion(val opId: String, val attachmentId: String?)
internal data class DriveTripCover(val versions: List<DriveCoverVersion>, val incomplete: Boolean) {
    val heads: List<String> get() = versions.map { it.opId }.sorted()
    val attachmentId: String? get() = if (incomplete) null else versions.singleOrNull()?.attachmentId
}

internal fun projectTripCover(records: List<DriveRecord>, tripId: String): DriveTripCover {
    if (records.any { !DriveNamespace.TRAVEL_COVER.accepts(it.op.kind) }) throw DriveIntegrityException()
    val ops = records.filter { it.op.entityId == tripId }.map { it.op }
    val ids = ops.map { it.opId }.toSet()
    val available = driveHeads(ops).singleOrNull().orEmpty()
    return DriveTripCover(available.map { DriveCoverVersion(it.opId, it.data?.get("attachmentId") as? String) },
        ops.any { op -> op.parents.any { it !in ids } })
}

internal fun tripCoverOperation(tripId: String, expectedHeads: List<String>, attachmentId: String?) =
    DriveOp.create("tripCover", tripId, expectedHeads.sorted(), mapOf("attachmentId" to (attachmentId ?: JSONObject.NULL)))
