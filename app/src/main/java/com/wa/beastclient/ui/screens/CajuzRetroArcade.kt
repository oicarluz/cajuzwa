package com.wa.beastclient.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.wa.beastclient.R
import com.wa.beastclient.domain.retro.RetroBlocks
import com.wa.beastclient.domain.retro.RetroCell
import com.wa.beastclient.domain.retro.RetroDirection
import com.wa.beastclient.domain.retro.RetroGame
import com.wa.beastclient.domain.retro.RetroSnake
import com.wa.beastclient.domain.retro.newRetroBlocks
import com.wa.beastclient.domain.retro.newRetroSnake
import com.wa.beastclient.domain.retro.retroBlockLevels
import com.wa.beastclient.domain.retro.stepRetroBlocks
import com.wa.beastclient.domain.retro.stepRetroSnake
import kotlinx.coroutines.delay
import kotlin.math.abs

private val LcdShell = Color(0xFFE0EAC9)
private val LcdSurface = Color(0xFFCBD9A8)
private val LcdGrid = Color(0xFF8A9B71)
private val LcdInk = Color(0xFF243A27)
private val LcdMid = Color(0xFF4C6740)
private val LcdLight = Color(0xFFE8F0D4)
private const val SnakeTickMillis = 200L

@Composable
internal fun CajuzRetroArcade(game: RetroGame, onClose: () -> Unit, modifier: Modifier = Modifier) {
    var snake by remember(game) { mutableStateOf(newRetroSnake()) }
    var queuedTurn by remember(game) { mutableStateOf<RetroDirection?>(null) }
    var running by remember(game) { mutableStateOf(false) }
    var level by remember(game) { mutableIntStateOf(0) }
    var blocks by remember(game) { mutableStateOf(newRetroBlocks(0)) }
    val snakeMode = game == RetroGame.SNAKE

    if (snakeMode) {
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { running = false }
        LaunchedEffect(running, game) {
            while (running && !snake.ended && !snake.won) {
                delay(SnakeTickMillis)
                if (!running) break
                snake = stepRetroSnake(snake, queuedTurn)
                queuedTurn = null
            }
            running = false
        }
    }

    val move: (RetroDirection) -> Unit = { direction ->
        if (snakeMode) {
            if (!snake.ended && !snake.won) {
                // One turn per tick. Reject a U-turn without consuming the pending turn slot.
                if (queuedTurn == null && direction != snake.direction && !oppositeRetroTurn(snake.direction, direction)) {
                    queuedTurn = direction
                }
                running = true
            }
        } else if (!blocks.won) {
            blocks = stepRetroBlocks(blocks, direction)
        }
    }

    val score = if (snakeMode) stringResource(R.string.cajuz_retro_score, snake.score)
    else stringResource(R.string.cajuz_retro_level_moves, level + 1, blocks.moves)
    val status = when {
        snakeMode && snake.won -> stringResource(R.string.cajuz_retro_snake_win)
        snakeMode && snake.ended -> stringResource(R.string.cajuz_retro_game_over)
        !snakeMode && blocks.won -> stringResource(
            if (level + 1 < retroBlockLevels) R.string.cajuz_retro_level_complete else R.string.cajuz_retro_blocks_win
        )
        else -> null
    }
    val restart: () -> Unit = {
        if (snakeMode) {
            running = false
            queuedTurn = null
            snake = newRetroSnake()
        } else {
            blocks = newRetroBlocks(level)
        }
    }

    Column(
        modifier = modifier.testTag("cajuz-retro-arcade").fillMaxSize().background(LcdShell)
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(if (snakeMode) R.string.cajuz_retro_snake else R.string.cajuz_retro_blocks),
                modifier = Modifier.weight(1f),
                color = LcdInk,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black,
                fontSize = 22.sp
            )
            IconButton(onClick = { running = false; onClose() }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, stringResource(R.string.cajuz_retro_close), tint = LcdInk)
            }
        }

        Text(score, color = LcdInk, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        if (snakeMode) {
            RetroBoard(snake.size, snake.size, move, enabled = !snake.ended && !snake.won) { cell ->
                drawSnake(snake, cell)
            }
        } else {
            RetroBoard(blocks.width, blocks.height, move, enabled = !blocks.won) { cell ->
                drawBlocks(blocks, cell)
            }
        }
        if (status != null) {
            Text(status, color = LcdInk, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        } else {
            Text(
                stringResource(R.string.cajuz_retro_controls),
                color = LcdMid,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }

        RetroPad(enabled = if (snakeMode) !snake.ended && !snake.won else !blocks.won, onMove = move)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = restart, colors = ButtonDefaults.textButtonColors(contentColor = LcdInk)) {
                Text(stringResource(R.string.cajuz_retro_restart))
            }
            if (snakeMode && !snake.ended && !snake.won) {
                Button(
                    onClick = { running = !running },
                    colors = ButtonDefaults.buttonColors(containerColor = LcdInk, contentColor = LcdLight)
                ) { Text(stringResource(if (running) R.string.cajuz_retro_pause else R.string.cajuz_retro_start)) }
            } else if (!snakeMode && blocks.won && level + 1 < retroBlockLevels) {
                Button(
                    onClick = {
                        level += 1
                        blocks = newRetroBlocks(level)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = LcdInk, contentColor = LcdLight)
                ) { Text(stringResource(R.string.cajuz_retro_next)) }
            }
        }
    }
}

private fun oppositeRetroTurn(a: RetroDirection, b: RetroDirection): Boolean = when (a) {
    RetroDirection.UP -> b == RetroDirection.DOWN
    RetroDirection.DOWN -> b == RetroDirection.UP
    RetroDirection.LEFT -> b == RetroDirection.RIGHT
    RetroDirection.RIGHT -> b == RetroDirection.LEFT
}

@Composable
private fun RetroBoard(
    columns: Int,
    rows: Int,
    onMove: (RetroDirection) -> Unit,
    enabled: Boolean,
    pieces: DrawScope.(Float) -> Unit
) {
    val latestMove by rememberUpdatedState(onMove)
    val boardLabel = stringResource(R.string.cajuz_retro_board)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val ratio = columns.toFloat() / rows.toFloat()
        val boardWidth = minOf(maxWidth, 300.dp, 262.dp * ratio)
        Canvas(
            Modifier.testTag("cajuz-retro-board").width(boardWidth).aspectRatio(ratio).clip(RoundedCornerShape(4.dp))
                .background(LcdSurface)
                .semantics { contentDescription = boardLabel }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    var delta = Offset.Zero
                    detectDragGestures(
                        onDragStart = { delta = Offset.Zero },
                        onDragCancel = { delta = Offset.Zero },
                        onDragEnd = {
                            val major = maxOf(abs(delta.x), abs(delta.y))
                            if (major >= 15.dp.toPx()) {
                                latestMove(
                                    if (abs(delta.x) >= abs(delta.y)) {
                                        if (delta.x > 0f) RetroDirection.RIGHT else RetroDirection.LEFT
                                    } else {
                                        if (delta.y > 0f) RetroDirection.DOWN else RetroDirection.UP
                                    }
                                )
                            }
                            delta = Offset.Zero
                        }
                    ) { change, amount ->
                        change.consume()
                        delta += amount
                    }
                }
        ) {
            val cell = minOf(size.width / columns, size.height / rows)
            val gridWidth = cell * columns
            val gridHeight = cell * rows
            for (x in 1 until columns) drawLine(
                LcdGrid.copy(alpha = 0.35f), Offset(x * cell, 0f), Offset(x * cell, gridHeight)
            )
            for (y in 1 until rows) drawLine(
                LcdGrid.copy(alpha = 0.35f), Offset(0f, y * cell), Offset(gridWidth, y * cell)
            )
            pieces(cell)
            drawRect(LcdInk, style = Stroke(width = 2.dp.toPx()))
        }
    }
}

private fun DrawScope.retroTile(cell: RetroCell, side: Float, tint: Color, insetFraction: Float) {
    val gap = side * insetFraction
    drawRect(
        color = tint,
        topLeft = Offset(cell.x * side + gap, cell.y * side + gap),
        size = Size(side - gap * 2, side - gap * 2)
    )
}

private fun DrawScope.drawSnake(snake: RetroSnake, cell: Float) {
    snake.body.forEachIndexed { index, pos ->
        retroTile(pos, cell, if (index == 0) LcdInk else LcdMid, 0.08f)
    }
    snake.food?.let { dot ->
        drawCircle(LcdInk, radius = cell * 0.28f, center = Offset((dot.x + 0.5f) * cell, (dot.y + 0.5f) * cell))
    }
}

private fun DrawScope.drawBlocks(blocks: RetroBlocks, cell: Float) {
    blocks.walls.forEach { retroTile(it, cell, LcdInk, 0.02f) }
    blocks.targets.forEach { target ->
        drawCircle(
            color = LcdMid, radius = cell * 0.23f,
            center = Offset((target.x + 0.5f) * cell, (target.y + 0.5f) * cell),
            style = Stroke(width = cell * 0.07f)
        )
    }
    blocks.boxes.forEach { box ->
        retroTile(box, cell, LcdInk, 0.10f)
        retroTile(box, cell, if (box in blocks.targets) LcdSurface else LcdMid, 0.23f)
        if (box in blocks.targets) retroTile(box, cell, LcdInk, 0.40f)
    }
    drawCircle(
        LcdInk, radius = cell * 0.33f,
        center = Offset((blocks.player.x + 0.5f) * cell, (blocks.player.y + 0.5f) * cell)
    )
    drawCircle(
        LcdLight, radius = cell * 0.10f,
        center = Offset((blocks.player.x + 0.5f) * cell, (blocks.player.y + 0.5f) * cell)
    )
}

@Composable
private fun RetroPad(enabled: Boolean, onMove: (RetroDirection) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RetroArrow(RetroDirection.UP, enabled, onMove)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            RetroArrow(RetroDirection.LEFT, enabled, onMove)
            RetroArrow(RetroDirection.DOWN, enabled, onMove)
            RetroArrow(RetroDirection.RIGHT, enabled, onMove)
        }
    }
}

@Composable
private fun RetroArrow(direction: RetroDirection, enabled: Boolean, onMove: (RetroDirection) -> Unit) {
    val (icon, label) = when (direction) {
        RetroDirection.UP -> Icons.Rounded.ArrowUpward to R.string.cajuz_retro_up
        RetroDirection.DOWN -> Icons.Rounded.ArrowDownward to R.string.cajuz_retro_down
        RetroDirection.LEFT -> Icons.Rounded.ArrowBack to R.string.cajuz_retro_left
        RetroDirection.RIGHT -> Icons.Rounded.ArrowForward to R.string.cajuz_retro_right
    }
    IconButton(
        onClick = { onMove(direction) },
        modifier = Modifier.testTag("cajuz-retro-arrow-${direction.name.lowercase()}").size(48.dp),
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = LcdSurface,
            contentColor = LcdInk,
            disabledContainerColor = LcdShell,
            disabledContentColor = LcdGrid
        )
    ) {
        Icon(icon, stringResource(label))
    }
}
