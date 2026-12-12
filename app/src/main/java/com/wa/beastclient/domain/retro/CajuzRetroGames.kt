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

internal data class RetroBlocks(
    val width: Int,
    val height: Int,
    val walls: Set<RetroCell>,
    val targets: Set<RetroCell>,
    val boxes: Set<RetroCell>,
    val player: RetroCell,
    val moves: Int,
    val won: Boolean,
)

// Small original maps. A wall boundary and deliberate floor geometry keep the D-pad play readable.
private val blockMaps = listOf(
    listOf("#######", "#     #", "# @$. #", "#     #", "#######"),
    listOf("#######", "#  .  #", "#  $  #", "# . $ #", "#   @ #", "#######"),
    listOf("########", "#  ... #", "# #    #", "# $$$  #", "#  @ # #", "#      #", "########"),
    listOf("########", "#  ..  #", "#  ##  #", "# $  $ #", "#   @  #", "#      #", "########"),
)

internal val retroBlockLevels get() = blockMaps.size

internal fun newRetroBlocks(level: Int): RetroBlocks {
    val rows = blockMaps[level.coerceIn(0, blockMaps.lastIndex)]
    val walls = linkedSetOf<RetroCell>()
    val targets = linkedSetOf<RetroCell>()
    val boxes = linkedSetOf<RetroCell>()
    var player = RetroCell(1, 1)
    rows.forEachIndexed { y, row ->
        row.forEachIndexed { x, ch ->
            val cell = RetroCell(x, y)
            if (ch == '#') walls += cell
            if (ch in ".*+") targets += cell
            if (ch in "$*") boxes += cell
            if (ch in "@+") player = cell
        }
    }
    return RetroBlocks(rows.first().length, rows.size, walls, targets, boxes, player, 0, false)
}

internal fun stepRetroBlocks(state: RetroBlocks, direction: RetroDirection): RetroBlocks {
    if (state.won) return state
    val next = state.player.shifted(direction)
    fun open(cell: RetroCell) =
        cell.x in 0 until state.width && cell.y in 0 until state.height && cell !in state.walls
    if (!open(next)) return state
    val updated = if (next in state.boxes) {
        val beyond = next.shifted(direction)
        if (!open(beyond) || beyond in state.boxes) return state
        state.boxes - next + beyond
    } else state.boxes
    return state.copy(player = next, boxes = updated, moves = state.moves + 1,
        won = updated.isNotEmpty() && state.targets.containsAll(updated))
}
