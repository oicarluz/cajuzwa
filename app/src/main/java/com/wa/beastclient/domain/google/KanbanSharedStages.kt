package com.wa.beastclient.domain.google

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

/** Owner-level catalog in optional metadata on a board lineage. Schema-1 clients
 * keep reading real board/column/card records. Retired member IDs and names
 * prevent stale siblings from reintroducing deleted stages. */
internal data class SharedKanbanStage(val id: String, val title: String, val members: Map<String, String>)
internal data class SharedKanbanCatalog(val stages: List<SharedKanbanStage>, val retired: Map<String, String>) {
    fun json() = JSONObject().put("stages", JSONArray().apply { stages.forEach { stage ->
        put(JSONObject().put("id", stage.id).put("title", stage.title).put("members",
            JSONObject().apply { stage.members.toSortedMap().forEach { (board, col) -> put(board, col) } }))
    } }).put("retired", JSONObject().apply { retired.toSortedMap().forEach { (id, title) -> put(id, title) } })
    companion object {
        fun read(obj: JSONObject): SharedKanbanCatalog {
            fun id(value: String): String { require(UUID.fromString(value).toString() == value); return value }
            fun title(value: String): String { require(value.length <= 300); return value }
            require(obj.keys().asSequence().toSet() == setOf("stages", "retired"))
            val array = obj.getJSONArray("stages")
            val stages = (0 until array.length()).map { i ->
                val row = array.getJSONObject(i)
                require(row.keys().asSequence().toSet() == setOf("id", "title", "members"))
                val members = row.getJSONObject("members")
                SharedKanbanStage(id(row.getString("id")), title(row.getString("title")),
                    members.keys().asSequence().associate { id(it) to id(members.getString(it)) })
            }
            val retired = obj.getJSONObject("retired").let { rows ->
                rows.keys().asSequence().associate { id(it) to title(rows.getString(it)) }
            }
            require(stages.map { it.id }.distinct().size == stages.size)
            val cols = stages.flatMap { it.members.values }
            require(cols.size == cols.distinct().size && cols.none { it in retired })
            return SharedKanbanCatalog(stages, retired)
        }
    }
}

internal fun sharedKanbanStageKey(title: String): String =
    Normalizer.normalize(title.trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

private fun DriveOp.field(key: String) = data?.get(key) as? String ?: ""
private fun DriveOp.position() = (data?.get("position") as? Number)?.toDouble() ?: 0.0
private val kanbanKinds = setOf("board", "column", "card")
private fun stableId(value: String): String = UUID.nameUUIDFromBytes(value.toByteArray(Charsets.UTF_8)).toString()

internal sealed interface SharedKanbanChange {
    data class Add(val title: String) : SharedKanbanChange
    data class Rename(val id: String, val title: String) : SharedKanbanChange
    data class Remove(val id: String) : SharedKanbanChange
    data class NewBoard(val title: String, val id: String) : SharedKanbanChange
}
internal class SharedKanbanOccupiedException : IllegalStateException("Move the tasks before deleting this stage")
internal class SharedKanbanUnavailableException : IllegalStateException("Refresh or resolve the Kanban before changing shared stages")

/** Structural token: card edits are permitted, but never bypass fresh deletion checks. */
internal fun sharedKanbanToken(ops: List<DriveOp>): Set<String> =
    driveHeads(ops).flatten().filter { it.kind in setOf("board", "column") }.map { it.opId }.toSet()

internal data class SharedKanbanSnapshot(
    val anchor: DriveOp?, val catalog: SharedKanbanCatalog?, val boards: List<DriveOp>,
    val columns: List<DriveOp>, val occupied: Set<String>, val blocked: Boolean,
)

/** The catalog anchor may be conflicted or deleted; do not permit generic board
 * deletion or selection to erase its metadata lineage. */
internal fun boardCarriesSharedKanbanCatalog(ops:List<DriveOp>,boardId:String):Boolean =
    ops.any { it.kind=="board" && it.entityId==boardId && it.json().has("kanbanStages") }

private fun inheritedSharedKanbanCatalogs(ops: List<DriveOp>, roots:List<DriveOp>): List<SharedKanbanCatalog> {
    val byId = ops.associateBy { it.opId }
    val pending = ArrayDeque<DriveOp>(); roots.forEach { pending.add(it) }
    val visited = hashSetOf<String>()
    val candidates = mutableListOf<SharedKanbanCatalog>()
    while (pending.isNotEmpty()) {
        val op = pending.removeFirst()
        if (!visited.add(op.opId)) continue
        val json = op.json()
        if (json.has("kanbanStages")) candidates += SharedKanbanCatalog.read(json.getJSONObject("kanbanStages"))
        else op.parents.mapNotNull(byId::get).forEach { pending.add(it) }
    }
    return candidates.distinct()
}

/** Generic title conflict selection may proceed only when stage versions agree.
 * A genuinely divergent catalog needs explicit structural resolution. */
internal fun divergentSharedKanbanCatalogs(ops:List<DriveOp>,versions:List<DriveOp>):Boolean =
    runCatching { inheritedSharedKanbanCatalogs(ops,versions).size>1 }.getOrDefault(true)

internal fun sharedKanbanSnapshot(ops: List<DriveOp>): SharedKanbanSnapshot {
    val relevant = driveHeads(ops).filter { it.first().kind in kanbanKinds }
    val ids = ops.map { it.opId }.toSet()
    val incomplete = ops.any { it.kind in kanbanKinds && it.parents.any { id -> id !in ids } }
    val active = relevant.mapNotNull { it.singleOrNull()?.takeUnless(DriveOp::deleted) }
    val boards = active.filter { it.kind == "board" }.sortedBy { it.entityId }
    val columns = active.filter { it.kind == "column" && boards.any { board -> board.entityId == it.field("boardId") } }
    val occupied = relevant.flatten().filter { it.kind == "card" && !it.deleted }.map { it.field("columnId") }.toSet()
    val anchorIds = ops.filter { it.kind == "board" && it.json().has("kanbanStages") }.map { it.entityId }.distinct()
    val anchor = if (anchorIds.size == 1) boards.singleOrNull { it.entityId == anchorIds.single() } else boards.firstOrNull()
    var blocked = incomplete || relevant.any { it.size != 1 } || anchorIds.size > 1 || (anchorIds.isNotEmpty() && anchor == null)
    val catalog = if (anchorIds.size == 1 && anchor != null) {
        // Old clients can omit metadata when renaming a board. Inherit it
        // through ancestry; conflicting or partial histories cannot be edited.
        try {
            val unique = inheritedSharedKanbanCatalogs(ops,listOf(anchor))
            if (unique.size != 1) { blocked = true; null } else unique.single()
        } catch (_: Exception) { blocked = true; null }
    } else null
    return SharedKanbanSnapshot(anchor, catalog, boards, columns, occupied, blocked)
}

private fun catalogOp(board: DriveOp, catalog: SharedKanbanCatalog): DriveOp = DriveOp.read(
    DriveOp.create("board", board.entityId, listOf(board.opId), board.data).json().put("kanbanStages", catalog.json())
)

private fun newBoardOp(id: String, title: String, catalog: SharedKanbanCatalog?): DriveOp {
    val root = DriveOp.create("board", id, data = mapOf("title" to title))
    return if (catalog == null) root else DriveOp.read(root.json().put("kanbanStages", catalog.json()))
}

/** Stable mirror retry identity includes exact payload and parent. */
private fun columnOp(id: String, prior: DriveOp?, data: Map<String, Any>?): DriveOp {
    val base = DriveOp.create("column", id, prior?.let { listOf(it.opId) }.orEmpty(), data)
    val signature = listOf(id, prior?.opId.orEmpty(), data?.get("boardId"), data?.get("title"), data?.get("position")).joinToString("|") { value ->
        val str = value?.toString().orEmpty(); "${str.length}:$str"
    }
    return DriveOp.read(base.json().put("opId", stableId("carluz.shared-stage.op.v1|$signature")))
}

/**
 * Only run after full successful sync under the journal lock. Catalog queued
 * before mirrors: interrupted batches can reconstruct missing mirrors on
 * reopening. Nothing is automatically changed in partial/conflicted history.
 */
internal fun planSharedKanban(
    ops: List<DriveOp>, defaults: List<String>, change: SharedKanbanChange? = null,
    expectedToken: Set<String>? = null,
): List<DriveOp> {
    val snapshot = sharedKanbanSnapshot(ops)
    if (snapshot.blocked) {
        if (change != null) throw SharedKanbanUnavailableException()
        return emptyList()
    }
    if (expectedToken != null && expectedToken != sharedKanbanToken(ops)) throw SharedKanbanUnavailableException()
    val boards = snapshot.boards.toMutableList()
    val heads = driveHeads(ops).mapNotNull { it.singleOrNull() }
    val columnHeads = heads.filter { it.kind == "column" }.associateBy { it.entityId }
    val occupied = snapshot.occupied
    val initial = snapshot.catalog
    val stages = initial?.stages.orEmpty().toMutableList()
    val retired = initial?.retired.orEmpty().toMutableMap()
    val planned = mutableListOf<DriveOp>()
    val newBoard = change as? SharedKanbanChange.NewBoard
    if (newBoard != null) require(newBoard.title.isNotBlank() && ops.none { it.entityId == newBoard.id })
    if (boards.isEmpty()) {
        if (newBoard == null) {
            if (change != null) throw SharedKanbanUnavailableException()
            return emptyList()
        }
        val firstStages = defaults.map { label ->
            val id = UUID.randomUUID().toString()
            SharedKanbanStage(id, label, mapOf(newBoard.id to stableId("carluz.shared-stage.member.v1|$id|${newBoard.id}")))
        }
        val catalog = SharedKanbanCatalog(firstStages, emptyMap())
        val root = newBoardOp(newBoard.id, newBoard.title.trim(), catalog)
        return listOf(root) + firstStages.mapIndexed { index, stage ->
            columnOp(stage.members.getValue(root.entityId), null, mapOf("boardId" to root.entityId, "title" to stage.title,
                "position" to (index + 1) * 1024.0))
        }
    }

    // Bootstrap legacy columns without merging duplicate same-name columns
    // in the same board. Older-Web additions are adopted only after full sync.
    val known = stages.flatMap { it.members.values }.toSet() + retired.keys
    snapshot.columns.filter { it.entityId !in known }
        .sortedWith(compareBy(DriveOp::position, { it.field("boardId") }, DriveOp::entityId)).forEach { col ->
            val boardId = col.field("boardId")
            val title = col.field("title").ifBlank { "Etapa" }
            val key = sharedKanbanStageKey(title)
            val index = stages.indexOfFirst { sharedKanbanStageKey(it.title) == key && boardId !in it.members }
            if (index >= 0) {
                stages[index] = stages[index].let { it.copy(members = it.members + (boardId to col.entityId)) }
            } else if (initial != null && (retired.values.any { sharedKanbanStageKey(it) == key } ||
                stages.any { sharedKanbanStageKey(it.title) == key })) {
                // A legacy Web client may upload its own default columns after
                // an Android sync already provisioned the board. Extra copies
                // are recovery-only, not new global stages.
                retired[col.entityId] = title
            } else {
                stages += SharedKanbanStage(col.entityId, title, mapOf(boardId to col.entityId))
            }
        }
    if (initial == null && stages.isEmpty()) {
        stages.addAll(defaults.map { SharedKanbanStage(UUID.randomUUID().toString(), it, emptyMap()) })
    }

    fun validatedTitle(title: String, except: String? = null): String {
        val clean = title.trim()
        require(clean.isNotBlank() && clean.length <= 300)
        require(stages.none { it.id != except && sharedKanbanStageKey(it.title) == sharedKanbanStageKey(clean) })
        return clean
    }

    when (change) {
        is SharedKanbanChange.Add -> stages += SharedKanbanStage(UUID.randomUUID().toString(), validatedTitle(change.title), emptyMap())
        is SharedKanbanChange.Rename -> {
            val index = stages.indexOfFirst { it.id == change.id }
            if (index < 0) throw SharedKanbanUnavailableException()
            stages[index] = stages[index].copy(title = validatedTitle(change.title, change.id))
        }
        is SharedKanbanChange.Remove -> {
            val index = stages.indexOfFirst { it.id == change.id }
            if (index < 0) throw SharedKanbanUnavailableException()
            val stage = stages[index]
            if (stage.members.values.any { it in occupied }) throw SharedKanbanOccupiedException()
            stages.removeAt(index)
            stage.members.values.forEach { retired[it] = stage.title }
        }
        is SharedKanbanChange.NewBoard -> boards += newBoardOp(change.id, change.title.trim(), null)
        null -> Unit
    }
    val complete = stages.map { stage ->
        val members = stage.members.toMutableMap()
        boards.forEach { board ->
            if (board.entityId !in members) members[board.entityId] = stableId("carluz.shared-stage.member.v1|${stage.id}|${board.entityId}")
        }
        stage.copy(members = members.toMap())
    }
    val nextCatalog = SharedKanbanCatalog(complete, retired.toMap())
    if (newBoard != null) planned += boards.last()
    val anchor = snapshot.anchor ?: throw SharedKanbanUnavailableException()
    if (nextCatalog != initial) planned += catalogOp(anchor, nextCatalog)
    val boardIds = boards.map { it.entityId }.toSet()
    complete.forEachIndexed { index, stage ->
        stage.members.filterKeys { it in boardIds }.toSortedMap().forEach { (boardId, id) ->
            val prior = columnHeads[id]
            val data: Map<String, Any> = mapOf("boardId" to boardId, "title" to stage.title, "position" to (index + 1) * 1024.0)
            if (prior != null && !prior.deleted && prior.field("boardId") != boardId) throw DriveIntegrityException()
            if (prior?.data != data) planned += columnOp(id, prior, data)
        }
    }
    // Stale offline cards sent to a removed stage stay visible in a distinct
    // recovery column with their original ID; never restore the global stage.
    retired.toSortedMap().forEach { (id, title) ->
        val prior = columnHeads[id] ?: return@forEach
        if (id !in occupied) {
            if (!prior.deleted) planned += columnOp(id, prior, null)
        } else {
            val history = ops.filter { it.kind == "column" && it.entityId == id && !it.deleted }
            val board = (prior.data ?: history.firstOrNull()?.data)?.get("boardId") as? String ?: return@forEach
            if (board in boardIds) {
                val recovery: Map<String, Any> = mapOf("boardId" to board, "title" to (title.take(274) + " (recuperação)"),
                    "position" to (complete.size + 1) * 1024.0)
                if (prior.data != recovery) planned += columnOp(id, prior, recovery)
            }
        }
    }
    return planned
}
