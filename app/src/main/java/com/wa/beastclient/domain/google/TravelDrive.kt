package com.wa.beastclient.domain.google

internal enum class DriveNamespace(val schema: String, val journalSuffix: String) {
    NOTES("1", ""),
    FINANCE("finance-1", "_finance"),
    FINANCE_WALLETS("finance-wallets-1", "_finance_wallets"),
    FINANCE_LEDGER("finance-ledger-1", "_finance_ledger"),
    FINANCE_CATEGORIES("finance-categories-1", "_finance_categories"),
    TRAVEL("travel-1", "_travel"),
    TRAVEL_STOPS("travel-stops-1", "_travel_stops"),
    TRAVEL_TIMING("travel-timing-1", "_travel_timing"),
    TRAVEL_AGENDA("travel-agenda-1", "_travel_agenda"),
    TRAVEL_DETAILS("travel-details-1", "_travel_details"),
    TRAVEL_COVER("travel-cover-1", "_travel_cover");

    fun accepts(kind: String): Boolean = when (this) {
        NOTES -> kind in setOf("note", "board", "column", "card")
        FINANCE -> kind == "financeEntry"
        FINANCE_WALLETS -> kind in financeWalletKinds
        FINANCE_LEDGER -> kind in financeLedgerKinds
        FINANCE_CATEGORIES -> kind in financeCategoryKinds
        TRAVEL -> kind == "trip"
        TRAVEL_STOPS -> kind == "tripStops"
        TRAVEL_TIMING -> kind == "tripTiming"
        TRAVEL_AGENDA -> kind == "tripAgenda"
        TRAVEL_DETAILS -> kind == "tripDetails"
        TRAVEL_COVER -> kind == "tripCover"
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
    private fun payload() = mapOf("title" to title, "origin" to origin, "destination" to destination)

    fun operation(entityId: String? = null) = if (entityId == null) DriveOp.create("trip", data = payload())
        else DriveOp.create("trip", entityId, data = payload())

    fun editOperation(entityId: String, parent: String) =
        DriveOp.create("trip", entityId, parents = listOf(parent), data = payload())

    companion object {
        fun draft(title: String, origin: String, destination: String): DriveTrip? {
            val fields = listOf(title, origin, destination).map(::trimDriveTripField)
            return if (fields.all(::validDriveTripField)) DriveTrip(fields[0], fields[1], fields[2]) else null
        }
    }
}

internal data class DriveTripVersion(val key: String, val trip: DriveTrip?, val pending: Boolean)

internal data class DriveTripItem(val key: String, val versions: List<DriveTripVersion>) {
    val trip: DriveTrip get() = versions.firstNotNullOf { it.trip }
    val pending: Boolean get() = versions.any { it.pending }
    val conflict: Boolean get() = versions.size > 1
    val editableVersion: DriveTripVersion? get() = versions.singleOrNull()?.takeIf { it.trip != null }
}

internal class DriveTripStaleException : IllegalStateException("Travel revision changed")

internal fun projectDriveTrips(records: List<DriveRecord>): List<DriveTripItem> {
    if (records.any { !DriveNamespace.TRAVEL.accepts(it.op.kind) }) throw DriveIntegrityException()
    val ops = records.map { it.op }
    val headsByEntity = driveHeads(ops)
    val children = mutableMapOf<String, MutableList<String>>()
    for (op in ops) for (parent in op.parents) children.getOrPut(parent) { mutableListOf() }.add(op.opId)
    val pending = records.filter { it.pending }.map { it.op.opId }.toMutableSet()
    val work = ArrayDeque(pending)
    while (work.isNotEmpty()) {
        for (child in children[work.removeFirst()].orEmpty()) if (pending.add(child)) work.addLast(child)
    }
    // A head uploaded before its parent is not yet visible to another client.
    return headsByEntity.mapNotNull { heads ->
        val versions = heads.map { op ->
            DriveTripVersion(op.opId, op.data?.let { data ->
                DriveTrip(data.getValue("title") as String, data.getValue("origin") as String,
                    data.getValue("destination") as String)
            }, op.opId in pending)
        }
        if (versions.all { it.trip == null }) null else DriveTripItem(heads.first().entityId, versions)
    }.sortedWith(compareBy({ it.trip.title }, { it.key }))
}
