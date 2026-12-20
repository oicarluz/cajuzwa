package com.wa.beastclient.domain.google

import org.json.JSONArray
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.UUID

private val agendaUuid = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
private val agendaLocal = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}(T[0-9]{2}:[0-9]{2})?")
private val agendaOffset = Regex("[+-](0[0-9]|1[0-4]):(00|15|30|45)")

internal data class DriveAgendaItem(
    val id: String, val stopId: String, val type: String, val title: String,
    val address: String, val link: String, val startLocal: String, val startOffset: String,
    val endLocal: String, val endOffset: String, val done: Boolean,
) {
    fun fields(): Map<String, Any> = mapOf(
        "id" to id, "stopId" to stopId, "type" to type, "title" to title, "address" to address,
        "link" to link, "startLocal" to startLocal, "startOffset" to startOffset,
        "endLocal" to endLocal, "endOffset" to endOffset, "done" to done,
    )
    companion object {
        fun newId() = UUID.randomUUID().toString()
        fun from(data: Map<String, Any>) = DriveAgendaItem(
            data.getValue("id") as String, data.getValue("stopId") as String, data.getValue("type") as String,
            data.getValue("title") as String, data.getValue("address") as String, data.getValue("link") as String,
            data.getValue("startLocal") as String, data.getValue("startOffset") as String,
            data.getValue("endLocal") as String, data.getValue("endOffset") as String, data.getValue("done") as Boolean,
        )
    }
}

private fun agendaZone(value: String): ZoneOffset? {
    if (!agendaOffset.matches(value) || value == "-00:00" ||
        (value.substring(1, 3) == "14" && !value.endsWith(":00"))) return null
    return runCatching { ZoneOffset.of(value) }.getOrNull()
}

internal fun agendaInstant(value: String, offset: String, inclusiveDay: Boolean): Instant? {
    val zone = agendaZone(offset) ?: return null
    if (!agendaLocal.matches(value) || value.startsWith("0000")) return null
    return runCatching {
        if (value.length == 10) {
            val date = LocalDate.parse(value)
            (if (inclusiveDay) date.plusDays(1) else date).atStartOfDay().toInstant(zone)
        } else LocalDateTime.parse(value).toInstant(zone)
    }.getOrNull()
}

internal fun validAgendaLink(value: String): Boolean = value.isEmpty() || runCatching {
    val uri = URI(value)
    (uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) &&
        !uri.host.isNullOrEmpty() && uri.userInfo == null
}.getOrDefault(false)

internal fun validDriveAgendaItem(item: DriveAgendaItem): Boolean {
    fun optional(value: String, max: Int) = value.length <= max && value == trimDriveTripField(value)
    if (!agendaUuid.matches(item.id) || (item.stopId !in setOf("origin", "destination") && !agendaUuid.matches(item.stopId)) ||
        item.type !in setOf("activity", "stay", "flight", "flightCheckIn") || !validDriveTripField(item.title) ||
        !optional(item.address, 300) || !optional(item.link, 2048) || !validAgendaLink(item.link)) return false
    if (item.startLocal.isEmpty()) return item.startOffset.isEmpty() && item.endLocal.isEmpty() && item.endOffset.isEmpty()
    val start = agendaInstant(item.startLocal, item.startOffset, false) ?: return false
    if (item.endLocal.isEmpty()) return item.endOffset.isEmpty()
    val endStart = agendaInstant(item.endLocal, item.endOffset, false) ?: return false
    return if (item.endLocal.length == 10) agendaInstant(item.endLocal, item.endOffset, true)?.isAfter(start) == true
        else !endStart.isBefore(start)
}

internal fun parseDriveAgenda(value: Any?): List<Map<String, Any>> {
    val array = value as? JSONArray ?: throw DriveIntegrityException()
    val ids = hashSetOf<String>()
    return (0 until array.length()).map { index ->
        val row = array.optJSONObject(index) ?: throw DriveIntegrityException()
        val keys = listOf("id", "stopId", "type", "title", "address", "link", "startLocal",
            "startOffset", "endLocal", "endOffset")
        if (row.keys().asSequence().toSet() != keys.toSet() + "done") throw DriveIntegrityException()
        val fields = keys.associateWith { row.opt(it) as? String ?: throw DriveIntegrityException() } +
            ("done" to (row.opt("done") as? Boolean ?: throw DriveIntegrityException()))
        val item = DriveAgendaItem.from(fields)
        if (!validDriveAgendaItem(item) || !ids.add(item.id)) throw DriveIntegrityException()
        fields
    }
}

internal data class DriveAgendaVersion(val opId: String, val items: List<DriveAgendaItem>, val pending: Boolean)
internal data class DriveAgendaVersions(val versions: List<DriveAgendaVersion>, val incomplete: Boolean) {
    val editable get() = !incomplete && versions.size <= 1
}
internal class DriveAgendaSizeException : IllegalStateException()

internal fun agendaOperation(tripId: String, parent: String?, items: List<DriveAgendaItem>) =
    DriveOp.create("tripAgenda", tripId, listOfNotNull(parent), data = mapOf("items" to items.map { it.fields() }))

internal fun projectDriveAgenda(records: List<DriveRecord>, tripId: String): DriveAgendaVersions {
    if (records.any { !DriveNamespace.TRAVEL_AGENDA.accepts(it.op.kind) }) throw DriveIntegrityException()
    val target = records.filter { it.op.entityId == tripId }
    val ops = target.map { it.op }
    val ids = ops.map { it.opId }.toSet()
    val heads = driveHeads(ops).singleOrNull().orEmpty()
    val incomplete = ops.any { it.parents.any { parent -> parent !in ids } }
    val children = mutableMapOf<String, MutableList<String>>()
    for (op in ops) for (parent in op.parents) children.getOrPut(parent) { mutableListOf() }.add(op.opId)
    val pending = target.filter { it.pending }.map { it.op.opId }.toMutableSet()
    val work = ArrayDeque(pending)
    while (work.isNotEmpty()) for (child in children[work.removeFirst()].orEmpty()) if (pending.add(child)) work.addLast(child)
    return DriveAgendaVersions(heads.map { op ->
        @Suppress("UNCHECKED_CAST")
        val rows = op.data?.get("items") as? List<Map<String, Any>> ?: throw DriveIntegrityException()
        DriveAgendaVersion(op.opId, rows.map { DriveAgendaItem.from(it) }, op.opId in pending)
    }, incomplete)
}

internal data class TripAgendaDays(
    val current: List<DriveAgendaItem>, val pastByDay: Map<String, List<DriveAgendaItem>>,
    val next: DriveAgendaItem?, val underway: DriveAgendaItem?,
)

internal fun tripAgendaDays(items: List<DriveAgendaItem>, now: Instant): TripAgendaDays {
    val (past, current) = items.partition { item ->
        val end = if (item.endLocal.isNotEmpty()) agendaInstant(item.endLocal, item.endOffset, true)
        else if (item.startLocal.isNotEmpty()) agendaInstant(item.startLocal.take(10), item.startOffset, true)
        else null
        item.done || (end?.let { !now.isBefore(it) } ?: false)
    }
    val byStart = compareBy<DriveAgendaItem>({ agendaInstant(it.startLocal, it.startOffset, false) ?: Instant.MAX }, { it.id })
    val ordered = current.sortedWith(byStart)
    val next = ordered.firstOrNull { item -> agendaInstant(item.startLocal, item.startOffset, false)?.isAfter(now) == true }
    val underway = ordered.firstOrNull { item -> agendaInstant(item.startLocal, item.startOffset, false)?.let { !it.isAfter(now) } == true }
    return TripAgendaDays(ordered, past.sortedWith(byStart)
        .groupBy { it.endLocal.ifEmpty { it.startLocal }.take(10) }.toSortedMap(reverseOrder()), next, underway)
}
