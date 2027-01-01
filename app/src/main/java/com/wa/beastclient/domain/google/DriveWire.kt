package com.wa.beastclient.domain.google

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class DriveNoteStyle(val pinned: Boolean = false, val tone: String = "plain") {
    companion object {
        val tones = listOf("plain", "rose", "lilac", "mint", "sand")
    }
}

/** Wire schema shared with Carluz Web 0.16.1. The Drive file ID is not an operation ID. */
internal class DriveOp private constructor(
    val opId: String, val entityId: String, val kind: String, val parents: List<String>,
    val deleted: Boolean, val data: Map<String, Any>?, private val extras: String, val noteStyle: DriveNoteStyle?,
    /** null = legacy/implicit inheritance; empty = explicitly untagged; UUID = board/workspace ID. */
    val noteWorkspace: String?,
) {
    fun json(): JSONObject = JSONObject(extras).apply {
        put("schema", 1).put("opId", opId).put("entityId", entityId).put("kind", kind)
            .put("parents", JSONArray(parents)).put("deleted", deleted)
            .put("data", data?.let { fields -> JSONObject().apply { fields.forEach { (key, value) -> put(key, if ((kind == "tripStops" && key == "stops") || (kind == "tripTiming" && key == "legs") || (kind == "tripAgenda" && key == "items") || (kind == "tripDetails" && key in setOf("transports", "hotels"))) JSONArray(value as List<*>) else value) } } } ?: JSONObject.NULL)
    }

    fun sameContent(other: DriveOp): Boolean = extras == other.extras && opId == other.opId &&
        entityId == other.entityId && kind == other.kind && parents == other.parents &&
        deleted == other.deleted && data == other.data

    companion object {
        private val id = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        private val keys = setOf("schema", "opId", "entityId", "kind", "parents", "deleted", "data")
        private val fields = mapOf(
            "tripStops" to listOf("stops"),
            "tripTiming" to listOf("legs"),
            "tripAgenda" to listOf("items"),
            "tripDetails" to listOf("startDate", "endDate", "transports", "hotels"),
            "tripCover" to listOf("attachmentId"),
            "trip" to listOf("title", "origin", "destination"),
            "financeEntry" to listOf("title", "day", "direction", "cents"),
            "financeBank" to listOf("wallet", "title", "color", "opening"),
            "financePocket" to listOf("wallet", "bankId", "title", "opening"),
            "financeCard" to listOf("wallet", "bankId", "title", "color", "limit", "closing", "due"),
            "financeWalletEntry" to listOf("wallet", "target", "title", "day", "direction", "cents"),
            "note" to listOf("title", "body"),
            "board" to listOf("title"),
            "column" to listOf("boardId", "title", "position"),
            "card" to listOf("boardId", "columnId", "title", "body", "position"),
            "financeCategoryCatalog" to listOf("wallet", "name", "label", "archived"),
        ) + financeLedgerShapes

        private fun requireId(value: Any?): String =
            (value as? String)?.takeIf(id::matches) ?: throw DriveIntegrityException()

        private fun extrasCanonical(value: Any?): String = when (value) {
            null, JSONObject.NULL -> "null"
            is JSONObject -> value.keys().asSequence().sorted().joinToString(",", "{", "}") {
                JSONObject.quote(it) + ":" + extrasCanonical(value.get(it))
            }
            is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") {
                extrasCanonical(value.get(it))
            }
            is String -> JSONObject.quote(value)
            is Boolean -> value.toString()
            is Number -> value.toString().toBigDecimal().stripTrailingZeros().toString()
            else -> throw DriveIntegrityException()
        }

        fun read(raw: JSONObject): DriveOp {
            fun good(m: Boolean) { if (!m) throw DriveIntegrityException() }
            good((raw.opt("schema") as? Number)?.toDouble() == 1.0)
            val opId = requireId(raw.opt("opId"))
            val entityId = requireId(raw.opt("entityId"))
            val kind = raw.opt("kind") as? String ?: throw DriveIntegrityException()
            val shape = fields[kind] ?: throw DriveIntegrityException()
            val array = raw.optJSONArray("parents") ?: throw DriveIntegrityException()
            val parents = (0 until array.length()).map { requireId(array.get(it)) }
            good(opId !in parents && parents.size == parents.distinct().size)
            val deleted = raw.opt("deleted") as? Boolean ?: throw DriveIntegrityException()
            if (kind in setOf("tripStops", "tripTiming", "tripAgenda", "tripCover", "tripDetails")) good(!deleted && parents.size <= DRIVE_TRAVEL_MERGE_LIMIT)
            val payload = if (deleted) {
                good(raw.has("data") && raw.isNull("data"))
                null
            } else {
                val data = raw.optJSONObject("data") ?: throw DriveIntegrityException()
                good(data.keys().asSequence().toSet() == shape.toSet())
                shape.associateWith { key ->
                    val field = data.get(key)
                    if (kind == "trip") {
                        (field as? String)?.takeIf(::validDriveTripField)
                            ?: throw DriveIntegrityException()
                    } else if (kind == "tripTiming") {
                        val legs = field as? JSONArray ?: throw DriveIntegrityException()
                        val seen = hashSetOf<DriveLegKey>()
                        (0 until legs.length()).map { i ->
                            val rawLeg = legs.optJSONObject(i) ?: throw DriveIntegrityException()
                            good(rawLeg.keys().asSequence().toSet() == DriveLegTiming.keys)
                            val fields = DriveLegTiming.keys.associateWith { field ->
                                rawLeg.opt(field) as? String ?: throw DriveIntegrityException()
                            }
                            val leg = DriveLegTiming.decode(fields)
                            good(leg.valid() && seen.add(leg.key))
                            fields
                        }
                    } else if (kind == "tripDetails") {
                        parseTripDetailField(key, field)
                    } else if (kind == "tripAgenda") {
                        parseDriveAgenda(field)
                    } else if (kind == "tripCover") {
                        if (field === JSONObject.NULL) JSONObject.NULL else requireId(field)
                    } else if (kind == "tripStops") {
                        val stops = field as? JSONArray ?: throw DriveIntegrityException()
                        val seen = hashSetOf<String>()
                        (0 until stops.length()).map { i ->
                            val stop = stops.optJSONObject(i) ?: throw DriveIntegrityException()
                            good(stop.keys().asSequence().toSet() == setOf("id", "place"))
                            val id = requireId(stop.opt("id"))
                            good(seen.add(id))
                            val place = (stop.opt("place") as? String)?.takeIf(::validDriveTripField)
                                ?: throw DriveIntegrityException()
                            mapOf("id" to id, "place" to place)
                        }
                    } else if (kind in financeLedgerKinds || kind in financeCategoryKinds) {
                        financeLedgerField(key, field)
                    } else if (kind in financeWalletKinds) {
                        financeWalletField(key, field)
                    } else when (key) {
                        "boardId", "columnId" -> requireId(field)
                        "day" -> (field as? String)?.takeIf { parseFinanceDate(it) != null } ?: throw DriveIntegrityException()
                        "direction" -> (field as? String)?.takeIf { it == "income" || it == "expense" } ?: throw DriveIntegrityException()
                        "cents" -> (field as? String)?.takeIf { it.matches(Regex("[1-9][0-9]{0,10}")) } ?: throw DriveIntegrityException()
                        "position" -> {
                            val v = (field as? Number)?.toDouble() ?: throw DriveIntegrityException()
                            good(v.isFinite())
                            if (v == 0.0) 0.0 else v
                        }
                        else -> (field as? String)?.takeIf { it.length <= if (key == "title") 300 else 100_000 }
                            ?: throw DriveIntegrityException()
                    }
                }
            }
            val style = if (raw.has("noteStyle")) {
                good(kind == "note" && !deleted)
                val styleData = raw.optJSONObject("noteStyle") ?: throw DriveIntegrityException()
                good(styleData.length() == 2)
                val pinned = styleData.opt("pinned") as? Boolean ?: throw DriveIntegrityException()
                val tone = styleData.opt("tone") as? String ?: throw DriveIntegrityException()
                good(tone in DriveNoteStyle.tones)
                DriveNoteStyle(pinned, tone)
            } else null
            val noteWorkspace = if (raw.has("noteWorkspace")) {
                good(kind == "note" && !deleted)
                val value = raw.opt("noteWorkspace") as? String ?: throw DriveIntegrityException()
                if (value.isEmpty()) value else requireId(value)
            } else null
            if (kind == "tripDetails" && payload != null) requireTripDetails(payload)
            if (kind in financeLedgerKinds && payload != null) requireFinanceLedger(kind,payload)
            for (key in listOf("financeExternalKey","financeExternalId")) if(raw.has(key)) good(kind=="financeWalletEntry" && !deleted && (raw.opt(key) as? String)?.matches(Regex("[0-9a-f]{64}"))==true)
            for (key in listOf("financePassportAccountKey","financePassportStart","financePassportBalanceStamp","financePassportObservedBalance","financePassportObservedAvailable"))
                if(raw.has(key)) {
                    good(kind in setOf("financeBank","financeCard") && !deleted)
                    val v=raw.opt(key) as? String ?: throw DriveIntegrityException()
                    good(when(key){
                        "financePassportAccountKey"->v.matches(Regex("[0-9a-f]{64}"))
                        "financePassportStart"->parseFinanceDate(v)!=null
                        "financePassportBalanceStamp"->v.length<=64&&runCatching{java.time.Instant.parse(v)}.isSuccess
                        else->v.matches(Regex("-?(0|[1-9][0-9]{0,10})"))
                    })
                }
            if(raw.has("financePassportStatus")) good(kind=="financeWalletEntry"&&!deleted&&raw.optString("financePassportStatus") in setOf("PENDING","POSTED"))
            if(raw.has("financePassportCycle")) good(kind=="financeWalletEntry"&&!deleted&&runCatching{
                val m=java.time.YearMonth.parse(raw.optString("financePassportCycle"));m.year in 2000..2099&&m.toString()==raw.optString("financePassportCycle")
            }.getOrDefault(false))
            if(raw.has("financePassportRows")) {
                good(kind in setOf("financeTransfer","financePayment","financeInstallment","financeWalletEntry")&&!deleted)
                val a=raw.optJSONArray("financePassportRows")?:throw DriveIntegrityException()
                good(a.length() in 1..240)
                val rows=(0 until a.length()).map{a.opt(it) as? String ?: throw DriveIntegrityException()}
                good(rows.distinct().size==rows.size&&rows.all{it.matches(Regex("[0-9a-f]{64}"))})
            }
            if (raw.has("financeCategory")) good(kind=="financeWalletEntry" && !deleted && (raw.opt("financeCategory") as? String)?.let(::validFinanceCategory)==true)
            if (raw.has("financeArchived")) good(kind in setOf("financeBank","financeCard","financePocket") && !deleted && raw.opt("financeArchived") is Boolean)
            if (raw.has("financeBrand")) good(kind in setOf("financeBank","financeCard") && !deleted && FinanceBrand.from(kind,raw.opt("financeBrand") as? String)!=null)
            if (raw.has("financeGoal")) good(kind=="financePocket" && !deleted && (raw.opt("financeGoal") as? String)?.matches(Regex("(0|[1-9][0-9]{0,10})"))==true)
            val metadata = JSONObject()
            raw.keys().asSequence().filterNot(keys::contains).forEach { metadata.put(it, raw.get(it)) }
            return DriveOp(opId, entityId, kind, parents, deleted, payload, extrasCanonical(metadata), style, noteWorkspace)
        }

        fun create(kind: String, entityId: String = UUID.randomUUID().toString(), parents: List<String> = emptyList(),
                   data: Map<String, Any>?, noteStyle: DriveNoteStyle? = null, financeCategory: String? = null, financeArchived: Boolean? = null, financeGoal: String? = null, financeBrand: String? = null, financeTags: List<String>? = null, noteWorkspace: String? = null, financeExternalKey: String? = null, financeExternalId: String? = null): DriveOp = read(JSONObject()
            .put("schema", 1).put("opId", UUID.randomUUID().toString()).put("entityId", entityId)
            .put("kind", kind).put("parents", JSONArray(parents)).put("deleted", data == null)
            .put("data", data?.let { fields -> JSONObject().apply { fields.forEach { (key, value) -> put(key, if ((kind == "tripStops" && key == "stops") || (kind == "tripTiming" && key == "legs") || (kind == "tripAgenda" && key == "items") || (kind == "tripDetails" && key in setOf("transports", "hotels"))) JSONArray(value as List<*>) else value) } } } ?: JSONObject.NULL)
            .apply {
                if (data != null && noteStyle != null) put("noteStyle",
                    JSONObject().put("pinned", noteStyle.pinned).put("tone", noteStyle.tone))
                if (noteWorkspace != null) put("noteWorkspace", noteWorkspace)
                if (financeCategory != null) put("financeCategory", financeCategory)
                if (financeExternalKey != null) put("financeExternalKey", financeExternalKey)
                if (financeExternalId != null) put("financeExternalId", financeExternalId)
                if (financeArchived != null) put("financeArchived", financeArchived)
                if (financeGoal != null) put("financeGoal", financeGoal)
                if (financeBrand != null) put("financeBrand", financeBrand)
                if (financeTags != null) { require(validFinanceTags(financeTags)); put("financeTags", JSONArray(financeTags)) }
            })
    }
}

internal class DriveIntegrityException : IllegalStateException("Invalid or conflicting Drive operation")

/** Defer incomplete ancestry instead of mistaking a partially loaded edit for an independent head. */
internal fun driveHeads(operations: Collection<DriveOp>): List<List<DriveOp>> {
    val ids = linkedMapOf<String, DriveOp>()
    for (op in operations) {
        val prior = ids.putIfAbsent(op.opId, op)
        if (prior != null && !prior.sameContent(op)) throw DriveIntegrityException()
    }
    val state = mutableMapOf<String, Boolean?>()
    fun complete(start: DriveOp): Boolean {
        val work = ArrayDeque<Pair<DriveOp, Boolean>>()
        work.addLast(start to false)
        while (work.isNotEmpty()) {
            val (op, exit) = work.removeLast()
            if (exit) {
                state[op.opId] = op.parents.all { state[it] == true }
                continue
            }
            if (state.containsKey(op.opId)) {
                if (state[op.opId] == null) throw DriveIntegrityException()
                continue
            }
            state[op.opId] = null
            work.addLast(op to true)
            for (parentId in op.parents) {
                val parent = ids[parentId] ?: continue
                if (parent.kind != op.kind || parent.entityId != op.entityId) throw DriveIntegrityException()
                work.addLast(parent to false)
            }
        }
        return state[start.opId] == true
    }
    return ids.values.filter(::complete).groupBy { it.kind to it.entityId }.values.map { ops ->
        val consumed = ops.flatMap { it.parents }.toSet()
        ops.filterNot { it.opId in consumed }.sortedBy { it.opId }
    }.filter { it.isNotEmpty() }
}
