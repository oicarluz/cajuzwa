package com.wa.beastclient.domain.google

/**
 * The note's workspace is metadata on the immutable journal revision, not a new
 * data key or entity kind. Older clients can edit the body and omit the metadata
 * without erasing the assignment. Empty metadata is an explicit clear.
 */
internal data class NoteWorkspaceResolution(
    val candidates: Set<String?>,
    val complete: Boolean,
) {
    val workspaceId: String?
        get() = if (complete && candidates.size == 1) candidates.single() else null
    val ambiguous: Boolean
        get() = !complete || candidates.size > 1
}

/** One index per journal snapshot, shared by all note cards and their editors. */
internal class NoteWorkspaceIndex(operations: Collection<DriveOp>) {
    private val byId = mutableMapOf<String, DriveOp>()
    private val resolved = mutableMapOf<String, NoteWorkspaceResolution>()
    private val unknown = NoteWorkspaceResolution(emptySet(), false)
    private val untagged = NoteWorkspaceResolution(setOf(null), true)

    init {
        operations.filter { it.kind == "note" }.forEach { op ->
            val prior = byId.putIfAbsent(op.opId, op)
            if (prior != null && !prior.sameContent(op)) throw DriveIntegrityException()
        }
    }

    fun resolve(op: DriveOp): NoteWorkspaceResolution {
        if (op.kind != "note") return unknown
        val prior = byId[op.opId] ?: return unknown
        if (!prior.sameContent(op)) throw DriveIntegrityException()
        resolved[op.opId]?.let { return it }

        // Iterative DFS avoids stack growth with long offline editing histories.
        // Only explicit metadata can settle disagreements; neither age nor op ID wins.
        val stack = ArrayDeque<Pair<DriveOp, Boolean>>()
        val visiting = mutableSetOf<String>()
        stack.addLast(op to false)
        while (stack.isNotEmpty()) {
            val (current, exit) = stack.removeLast()
            if (current.opId in resolved) continue
            if (exit) {
                val parents = current.parents.map { id ->
                    val parent = byId[id]
                    if (parent == null || parent.entityId != current.entityId) unknown
                    else resolved[id] ?: unknown
                }
                resolved[current.opId] = NoteWorkspaceResolution(
                    parents.flatMap { it.candidates }.toSet(),
                    parents.all { it.complete },
                )
                visiting.remove(current.opId)
                continue
            }

            val explicit = current.noteWorkspace
            if (explicit != null) {
                resolved[current.opId] = NoteWorkspaceResolution(setOf(explicit.takeIf { it.isNotEmpty() }), true)
            } else if (current.parents.isEmpty()) {
                resolved[current.opId] = untagged
            } else {
                if (!visiting.add(current.opId)) throw DriveIntegrityException()
                stack.addLast(current to true)
                current.parents.forEach { id ->
                    val parent = byId[id]
                    if (parent != null && parent.entityId == current.entityId && id !in resolved) {
                        stack.addLast(parent to false)
                    }
                }
            }
        }
        return resolved[op.opId] ?: unknown
    }

    fun workspaceOf(op: DriveOp): String? = resolve(op).workspaceId

    /**
     * A board cannot be removed while any live note head still references it, even
     * if that head inherited competing assignments in a legacy conflict merge.
     */
    fun referencesWorkspace(workspaceId: String, heads: Collection<DriveOp>): Boolean =
        heads.asSequence().any { !it.deleted && it.kind == "note" &&
            workspaceId in resolve(it).candidates }
}

internal fun noteWorkspaceOf(op: DriveOp, operations: Collection<DriveOp>): String? =
    NoteWorkspaceIndex(operations).workspaceOf(op)
