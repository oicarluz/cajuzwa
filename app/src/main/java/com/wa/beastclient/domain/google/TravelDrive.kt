package com.wa.beastclient.domain.google

internal enum class DriveNamespace(val schema: String, val journalSuffix: String) {
    NOTES("1", ""),
    FINANCE("finance-1", "_finance"),
    TRAVEL("travel-1", "_travel");

    fun accepts(kind: String): Boolean = when (this) {
        NOTES -> kind in setOf("note", "board", "column", "card")
        FINANCE -> kind == "financeEntry"
        TRAVEL -> kind == "trip"
    }
}

internal const val DRIVE_TRIP_FIELD_LIMIT = 160

// Identical to ECMAScript String.trim() on the companion Web client.
internal fun trimDriveTripField(value: String): String = value.trim {
    it in '\u0009'..'\u000d' || it == '\u0020' || it == '\u00a0' || it == '\u1680' ||
        it in '\u2000'..'\u200a' || it == '\u2028' || it == '\u2029' || it == '\u202f' ||
        it == '\u205f' || it == '\u3000' || it == '\ufeff'
}

internal fun validDriveTripField(value: String): Boolean =
    value.length in 1..DRIVE_TRIP_FIELD_LIMIT && value == trimDriveTripField(value)

internal data class DriveTrip(val title: String, val origin: String, val destination: String) {
    fun operation() = DriveOp.create("trip", data = mapOf(
        "title" to title, "origin" to origin, "destination" to destination,
    ))

    companion object {
        fun draft(title: String, origin: String, destination: String): DriveTrip? {
            val fields = listOf(title, origin, destination).map(::trimDriveTripField)
            return if (fields.all(::validDriveTripField)) DriveTrip(fields[0], fields[1], fields[2]) else null
        }
    }
}

internal data class DriveTripItem(val key: String, val trip: DriveTrip, val pending: Boolean, val conflict: Boolean)

internal fun projectDriveTrips(records: List<DriveRecord>): List<DriveTripItem> {
    if (records.any { !DriveNamespace.TRAVEL.accepts(it.op.kind) }) throw DriveIntegrityException()
    val pending = records.filter { it.pending }.map { it.op.opId }.toSet()
    return driveHeads(records.map { it.op }).flatMap { heads ->
        heads.mapNotNull { op ->
            val data = op.data ?: return@mapNotNull null
            DriveTripItem(op.opId, DriveTrip(data.getValue("title") as String,
                data.getValue("origin") as String, data.getValue("destination") as String),
                op.opId in pending, heads.size > 1)
        }
    }.sortedWith(compareBy({ it.trip.title }, { it.key }))
}
