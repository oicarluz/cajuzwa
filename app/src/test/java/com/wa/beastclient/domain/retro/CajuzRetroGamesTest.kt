package com.wa.beastclient.domain.retro

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class CajuzRetroGamesTest {
    @Test fun onlyExactKeywordsMatchAndNormalSearchStaysNormal() {
        assertEquals(RetroGame.SNAKE, retroGameForSearch(" snack "))
        assertEquals(RetroGame.BLOCK, retroGameForSearch("BLOCK"))
        for (query in listOf("", "snacks", "snack bar", "unblock", "block party", "snake")) {
            assertNull(retroGameForSearch(query))
        }
    }

    @Test fun snakeGrowsIgnoresReverseAndNeverSpawnsFoodOnTheBody() {
        var state = newRetroSnake()
        repeat(4) { state = stepSnake(state, RetroDirection.LEFT, Random(0)) }
        assertEquals(RetroDirection.RIGHT, state.direction)
        assertEquals(1, state.score)
        assertEquals(4, state.body.size)
        assertFalse(state.food in state.body)
    }

    @Test fun snakeCanEnterVacatingTailButWallAndBodyEndRun() {
        val d = RetroDirection.UP
        val initial = RetroSnake(5, listOf(RetroCell(1,1), RetroCell(1,2),
            RetroCell(2,2), RetroCell(2,1)), RetroCell(4,4), d, 0, false, false)
        assertFalse(stepRetroSnake(initial, RetroDirection.RIGHT).ended)
        assertTrue(stepRetroSnake(initial.copy(body = initial.body + RetroCell(3,1)),
            RetroDirection.RIGHT).ended)
        assertTrue(stepRetroSnake(initial.copy(body = listOf(RetroCell(1,0))), d).ended)
    }

    @Test fun fullBoardEndsWithWinWithoutTryingToSpawnMoreFood() {
        val initial = RetroSnake(2, listOf(RetroCell(0,0), RetroCell(0,1), RetroCell(1,1)),
            RetroCell(1,0), RetroDirection.UP, 0, false, false)
        val result = stepRetroSnake(initial, RetroDirection.RIGHT)
        assertTrue(result.ended && result.won)
        assertNull(result.food)
        assertEquals(4, result.body.size)
    }

    @Test fun stackWorkerPushesOneCrateAndCannotPushTwoOrPushOutside() {
        val crate = RetroCell(6, 10)
        val start = newRetroBlocks(42).copy(boxes = setOf(crate))
        val moved = stepRetroBlocks(start, RetroDirection.RIGHT)
        assertEquals(crate, moved.player)
        assertEquals(setOf(RetroCell(7, 10)), moved.boxes)
        val double = start.copy(boxes = start.boxes + RetroCell(7, 10))
        assertEquals(double, stepRetroBlocks(double, RetroDirection.RIGHT))
        val edge = start.copy(player = RetroCell(8, 10), boxes = setOf(RetroCell(9, 10)))
        assertEquals(edge, stepRetroBlocks(edge, RetroDirection.RIGHT))
    }

    @Test fun workerCanJumpOnTopOfACrateButCannotClimbDuringTheJump() {
        val initial = newRetroBlocks(42).copy(boxes = setOf(RetroCell(6, 10)))
        val jumping = stepRetroBlocks(initial, RetroDirection.UP)
        assertEquals(RetroCell(5, 9), jumping.player)
        assertEquals(jumping, stepRetroBlocks(jumping, RetroDirection.UP))
        val onCrate = stepRetroBlocks(jumping, RetroDirection.RIGHT)
        var state = onCrate
        repeat(4) { state = tickRetroBlocks(state) }
        assertEquals(RetroCell(6, 9), state.player)
        assertFalse(state.ended)
    }

    @Test fun warnedCrateIsReleasedAndFallsWithoutPlayerInput() {
        val start = newRetroBlocks(42)
        val afterTwo = tickRetroBlocks(tickRetroBlocks(start))
        assertEquals(1, afterTwo.dropIn)
        assertTrue(afterTwo.boxes.isEmpty())
        val released = tickRetroBlocks(afterTwo)
        assertEquals(setOf(RetroCell(start.dropColumn, 0)), released.boxes)
        assertEquals(setOf(RetroCell(start.dropColumn, 1)), tickRetroBlocks(released).boxes)
    }

    @Test fun crateCrushesUnmovedWorkerButSidesteppingSavesHim() {
        val start = newRetroBlocks(42)
        val danger = start.copy(boxes = setOf(start.player.shifted(RetroDirection.UP)))
        val crushed = tickRetroBlocks(danger)
        assertEquals(RetroStackEnd.CRUSHED, crushed.end)
        assertTrue(crushed.player in crushed.boxes)
        assertEquals(crushed, tickRetroBlocks(crushed))
        assertEquals(crushed, stepRetroBlocks(crushed, RetroDirection.RIGHT))
        val escaped = tickRetroBlocks(stepRetroBlocks(danger, RetroDirection.RIGHT))
        assertFalse(escaped.ended)
        assertEquals(RetroCell(6, 10), escaped.player)
    }

    @Test fun crossingCrateFinishesAFullRowAndEverythingAboveDrops() {
        val start = newRetroBlocks(42)
        val nearFull = (0 until start.width).filter { it != 1 }.map { RetroCell(it, 10) }.toSet()
        val closesRow = start.copy(
            boxes = nearFull + RetroCell(1, 9) + RetroCell(8, 7),
            player = RetroCell(0, 9)
        )
        val result = tickRetroBlocks(closesRow)
        assertEquals(1, result.lines)
        assertEquals(100, result.score)
        assertEquals(setOf(RetroCell(8, 9)), result.boxes)
        assertEquals(RetroCell(0, 10), result.player)
        assertFalse(result.ended)
    }

    @Test fun fullDropColumnEndsRunAndFreshGameResetsBoardAndScore() {
        val start = newRetroBlocks(42)
        val topped = start.copy(
            boxes = (0 until start.height).map { RetroCell(start.dropColumn, it) }.toSet(),
            lines = 3, score = 500, dropIn = 1
        )
        val result = tickRetroBlocks(topped)
        assertEquals(RetroStackEnd.FULL, result.end)
        assertEquals(newRetroBlocks(42), start)
        val restarted = newRetroBlocks(17)
        assertFalse(restarted.ended)
        assertEquals(0, restarted.lines)
        assertEquals(0, restarted.score)
        assertTrue(restarted.boxes.isEmpty())
        assertEquals(RetroCell(restarted.width / 2, restarted.height - 1), restarted.player)
    }
}
