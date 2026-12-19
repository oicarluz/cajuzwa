package com.wa.beastclient.domain.google

internal const val DRIVE_TRAVEL_MERGE_LIMIT = 128

/** Resolves only the exact, complete set of revisions the user reviewed. */
internal fun travelConflictOperation(
    records: List<DriveRecord>, kind: String, entityId: String,
    expectedHeads: List<String>, chosen: String,
): DriveOp {
    if (kind !in setOf("trip", "tripStops", "tripTiming", "tripAgenda") ||
        expectedHeads.size !in 2..DRIVE_TRAVEL_MERGE_LIMIT ||
        expectedHeads.size != expectedHeads.toSet().size || chosen !in expectedHeads
    ) throw DriveTripStaleException()
    val source = records.map { it.op }.filter { it.entityId == entityId && it.kind == kind }
    val ids = source.map { it.opId }.toSet()
    if (source.any { op -> op.parents.any { it !in ids } }) throw DriveTripStaleException()
    val current = driveHeads(source).singleOrNull().orEmpty()
    val parents = expectedHeads.sorted()
    if (parents != current.map { it.opId }.sorted()) throw DriveTripStaleException()
    val selected = current.single { it.opId == chosen }
    val payload = selected.data ?: throw DriveTripStaleException()
    val merge = DriveOp.create(kind, entityId, parents, payload)
    if (merge.json().toString().encodeToByteArray().size > 262_144) throw DriveIntegrityException()
    return merge
}
