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

    @Test fun blocksCannotBePulledOrPushedThroughOtherBlocks() {
        val state = newRetroBlocks(0)
        val left = stepRetroBlocks(state, RetroDirection.LEFT)
        assertEquals(state.boxes, left.boxes)
        assertTrue(stepRetroBlocks(state, RetroDirection.RIGHT).won)
        val double = state.copy(boxes = setOf(RetroCell(3,2), RetroCell(4,2)))
        assertEquals(double, stepRetroBlocks(double, RetroDirection.RIGHT))
        assertEquals(left, stepRetroBlocks(left, RetroDirection.LEFT))
    }

    @Test fun allOriginalLevelsHaveWalkableSolutions() {
        for (level in 0 until retroBlockLevels) {
            val initial = newRetroBlocks(level)
            val seen = mutableSetOf(initial.player to initial.boxes)
            val open = ArrayDeque<RetroBlocks>().apply { add(initial) }
            var found = false
            while (open.isNotEmpty() && seen.size < 250_000) {
                val state = open.removeFirst()
                if (state.won) { found = true; break }
                for (direction in RetroDirection.entries) {
                    val next = stepRetroBlocks(state, direction)
                    if (seen.add(next.player to next.boxes)) open.addLast(next)
                }
            }
            assertTrue("unsolved level ${level + 1}", found)
        }
    }
}
