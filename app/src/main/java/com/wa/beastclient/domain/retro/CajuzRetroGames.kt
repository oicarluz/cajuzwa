package com.wa.beastclient.domain.retro

import kotlin.random.Random

internal enum class RetroGame { SNAKE, BLOCK }

internal fun retroGameForSearch(query: String): RetroGame? = when (query.trim().lowercase()) {
    "snack" -> RetroGame.SNAKE
    "block" -> RetroGame.BLOCK
    else -> null
}

internal data class RetroCell(val x: Int, val y: Int) {
    fun shifted(direction: RetroDirection) = RetroCell(x + direction.dx, y + direction.dy)
}

internal enum class RetroDirection(val dx: Int, val dy: Int) {
    UP(0, -1), DOWN(0, 1), LEFT(-1, 0), RIGHT(1, 0);
    fun reverses(other: RetroDirection) = dx == -other.dx && dy == -other.dy
}

internal data class RetroSnake(
    val size: Int,
    val body: List<RetroCell>,
    val food: RetroCell?,
    val direction: RetroDirection,
    val score: Int,
    val ended: Boolean,
    val won: Boolean,
)

internal fun newRetroSnake() = RetroSnake(
    size = 13,
    body = listOf(RetroCell(5, 6), RetroCell(4, 6), RetroCell(3, 6)),
    food = RetroCell(9, 6),
    direction = RetroDirection.RIGHT,
    score = 0,
    ended = false,
    won = false,
)

internal fun stepRetroSnake(state: RetroSnake, turn: RetroDirection?): RetroSnake =
    stepSnake(state, turn, Random.Default)

internal fun stepSnake(state: RetroSnake, turn: RetroDirection?, random: Random): RetroSnake {
    if (state.ended) return state
    val direction = turn?.takeUnless { it.reverses(state.direction) } ?: state.direction
    val next = state.body.first().shifted(direction)
    val eats = next == state.food
    // The tail vacates this square on an ordinary move, but stays put when the snake grows.
    val occupied = if (eats) state.body else state.body.dropLast(1)
    if (next.x !in 0 until state.size || next.y !in 0 until state.size || next in occupied) {
        return state.copy(ended = true, direction = direction)
    }
    val body = listOf(next) + occupied
    if (!eats) return state.copy(body = body, direction = direction)
    val allFilled = body.size == state.size * state.size
    val free = if (allFilled) emptyList() else buildList {
        val cells = body.toHashSet()
        for (y in 0 until state.size) for (x in 0 until state.size) {
            val cell = RetroCell(x, y)
            if (cell !in cells) add(cell)
        }
    }
    return state.copy(body = body, direction = direction, food = free.randomOrNull(random),
        score = state.score + 1, ended = allFilled, won = allFilled)
}

internal enum class RetroStackEnd { CRUSHED, FULL }

internal data class RetroBlocks(
    val width: Int,
    val height: Int,
    val boxes: Set<RetroCell>,
    val player: RetroCell,
    val lines: Int,
    val score: Int,
    val dropColumn: Int,
    val dropIn: Int,
    val jumpHang: Int,
    val randomState: Int,
    val end: RetroStackEnd? = null,
) {
    val ended: Boolean get() = end != null
}

internal fun newRetroBlocks(seed: Int = Random.nextInt()): RetroBlocks {
    val width = 10
    val height = 11
    val rng = if (seed == 0) 1 else seed
    // Start away from the worker so a new player is never crushed by the very first crate.
    val firstColumn = if ((rng and 1) == 0) 2 else width - 3
    return RetroBlocks(width, height, emptySet(), RetroCell(width / 2, height - 1),
        lines = 0, score = 0, dropColumn = firstColumn, dropIn = 3, jumpHang = 0, randomState = rng)
}

private fun RetroBlocks.contains(cell: RetroCell): Boolean =
    cell.x in 0 until width && cell.y in 0 until height

private fun RetroBlocks.grounded(cell: RetroCell, occupied: Set<RetroCell> = boxes): Boolean =
    cell.y + 1 == height || cell.shifted(RetroDirection.DOWN) in occupied

/** Push one crate sideways, jump one crate high, or end a jump early. No instant repeat. */
internal fun stepRetroBlocks(state: RetroBlocks, direction: RetroDirection): RetroBlocks {
    if (state.ended) return state
    val player = state.player
    val next = player.shifted(direction)
    return when (direction) {
        RetroDirection.UP ->
            if (!state.grounded(player) || !state.contains(next) || next in state.boxes) state
            else state.copy(player = next, jumpHang = 2)
        RetroDirection.DOWN ->
            if (!state.contains(next) || next in state.boxes) state
            else state.copy(player = next, jumpHang = 0)
        RetroDirection.LEFT, RetroDirection.RIGHT -> {
            if (!state.contains(next)) return state
            val boxes = if (next in state.boxes) {
                val beyond = next.shifted(direction)
                if (!state.contains(beyond) || beyond in state.boxes) return state
                state.boxes - next + beyond
            } else state.boxes
            clearRetroStackRows(state.copy(player = next, boxes = boxes))
        }
    }
}

/** Move crates bottom-first, then advance the worker, clear rows and let the next crate in. */
internal fun tickRetroBlocks(state: RetroBlocks): RetroBlocks {
    if (state.ended) return state
    val boxes = state.boxes.toMutableSet()
    for (box in state.boxes.sortedByDescending(RetroCell::y)) {
        val below = box.shifted(RetroDirection.DOWN)
        if (!state.contains(below) || below in boxes) continue
        boxes.remove(box)
        boxes.add(below)
        if (below == state.player) return state.copy(boxes = boxes, end = RetroStackEnd.CRUSHED)
    }
    var player = state.player
    if (state.jumpHang == 0 && !state.grounded(player, boxes)) player = player.shifted(RetroDirection.DOWN)
    val afterRows = clearRetroStackRows(
        state.copy(boxes = boxes, player = player, jumpHang = (state.jumpHang - 1).coerceAtLeast(0))
    )
    if (afterRows.dropIn > 1) return afterRows.copy(dropIn = afterRows.dropIn - 1)

    val spawn = RetroCell(afterRows.dropColumn, 0)
    if (spawn == afterRows.player) return afterRows.copy(end = RetroStackEnd.CRUSHED)
    if (spawn in afterRows.boxes) return afterRows.copy(end = RetroStackEnd.FULL)

    // Repeatable with an explicit seed; different rounds are intentionally fresh by default.
    var rng = afterRows.randomState
    rng = rng xor (rng shl 13)
    rng = rng xor (rng ushr 17)
    rng = rng xor (rng shl 5)
    val nextColumn = (rng ushr 1) % afterRows.width
    val spawnInterval = (7 - afterRows.lines / 3).coerceAtLeast(3)
    return afterRows.copy(boxes = afterRows.boxes + spawn, dropColumn = nextColumn,
        dropIn = spawnInterval, randomState = rng)
}

private fun clearRetroStackRows(state: RetroBlocks): RetroBlocks {
    val counts = IntArray(state.height)
    state.boxes.forEach { counts[it.y]++ }
    val complete = counts.indices.filter { counts[it] == state.width }.toSet()
    if (complete.isEmpty()) return state
    fun afterClear(cell: RetroCell): RetroCell = RetroCell(cell.x, cell.y + complete.count { it > cell.y })
    val boxes = state.boxes.filterNot { it.y in complete }.mapTo(linkedSetOf(), ::afterClear)
    val clearedLines = complete.size
    return state.copy(boxes = boxes, player = afterClear(state.player), lines = state.lines + clearedLines,
        score = state.score + 100 * clearedLines * clearedLines)
}
