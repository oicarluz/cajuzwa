package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.core.i18n.AppStrings
import com.wa.beastclient.domain.google.DriveOp
import com.wa.beastclient.ui.theme.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Fixture of the production board; no Google owner, credentials, writes, or network. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class KanbanPolishTest(private val dark: Boolean, private val largeFont: Boolean) {
    @get:Rule val composeRule = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}_largeFont={1}")
        fun modes(): List<Array<Any>> =
            listOf(arrayOf<Any>(false, false), arrayOf<Any>(true, false), arrayOf<Any>(false, true))
    }

    private val modeName get() = if (largeFont) "large_font" else if (dark) "dark" else "light"

    @Test fun actualBoardUsesExpressiveHeaderAndPreservesActions() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        AppStrings.init(RuntimeEnvironment.getApplication())
        if (largeFont) RuntimeEnvironment.setFontScale(1.3f)
        val board = DriveOp.create("board", data = mapOf("title" to "Projetos"))
        val secondBoard = DriveOp.create("board", data = mapOf("title" to "Pessoal"))
        val todo = DriveOp.create("column", data = mapOf("boardId" to board.entityId, "title" to "A fazer", "position" to 1024.0))
        val doing = DriveOp.create("column", data = mapOf("boardId" to board.entityId, "title" to "Em andamento", "position" to 2048.0))
        val first = DriveOp.create("card", data = mapOf("boardId" to board.entityId, "columnId" to todo.entityId,
            "title" to "Planejar reunião", "body" to "Organizar as próximas entregas.", "position" to 1024.0))
        val second = DriveOp.create("card", data = mapOf("boardId" to board.entityId, "columnId" to todo.entityId,
            "title" to "Revisar agenda", "body" to "Conferir calendário", "position" to 2048.0))
        var query by mutableStateOf("")
        var selected by mutableStateOf(board)
        var newBoard = 0
        var newColumn = 0
        var editBoard: String? = null
        var editColumn: String? = null
        var editCard: String? = null
        var addedCard: String? = null
        var moved: Pair<String, String>? = null
        composeRule.setContent {
            WuppTheme(
                themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                accentColor = WuppAccentColor.EMERALD,
                bubbleStyle = WuppBubbleStyle.STACK,
                use24HourFormat = true,
                assetManager = LocalContext.current.assets,
            ) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(vertical = 8.dp)) {
                    CajuzKanbanBoardContent(
                        boards = listOf(board, secondBoard), selectedBoard = selected,
                        columns = if (selected == board) listOf(todo, doing) else emptyList(),
                        allCards = if (selected == board) listOf(first, second) else emptyList(),
                        query = query, onQueryChange = { query = it }, ready = true, busy = false,
                        onSelectBoard = { selected = it; query = "" },
                        onNewBoard = { newBoard++ }, onEditBoard = { editBoard = it.entityId },
                        onNewColumn = { newColumn++ }, onEditColumn = { editColumn = it.entityId },
                        onNewCard = { addedCard = it.entityId }, onEditCard = { editCard = it.entityId },
                        onMoveCard = { card, target -> moved = card.entityId to target.entityId },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_kanban_board_$modeName.png")
        composeRule.onAllNodesWithText("Projetos").assertCountEquals(1)
        composeRule.onNodeWithTag("kanban-selector-${board.entityId}").assertIsSelected()
        composeRule.onNodeWithTag("kanban-card-${first.entityId}").assertIsDisplayed()
        composeRule.onNodeWithTag("kanban-new-board").performClick()
        composeRule.onNodeWithTag("kanban-new-column").performClick()
        composeRule.onNodeWithTag("kanban-edit-board").performClick()
        composeRule.onNodeWithTag("kanban-edit-column-${todo.entityId}").performClick()
        composeRule.onNodeWithTag("kanban-new-card-${todo.entityId}").performClick()
        composeRule.onNodeWithTag("kanban-card-${first.entityId}").performClick()
        composeRule.onNodeWithTag("kanban-card-prev-${first.entityId}").assertIsNotEnabled()
        composeRule.onNodeWithTag("kanban-card-next-${first.entityId}").performClick()
        composeRule.runOnIdle {
            assertEquals(1, newBoard)
            assertEquals(1, newColumn)
            assertEquals(board.entityId, editBoard)
            assertEquals(todo.entityId, editColumn)
            assertEquals(todo.entityId, addedCard)
            assertEquals(first.entityId, editCard)
            assertEquals(first.entityId to doing.entityId, moved)
        }
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Conferir")
        composeRule.onNodeWithTag("kanban-card-${first.entityId}").assertDoesNotExist()
        composeRule.onNodeWithTag("kanban-card-${second.entityId}").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("")
        composeRule.onNodeWithTag("kanban-card-${first.entityId}").assertExists()
        composeRule.onNodeWithTag("kanban-selector-${secondBoard.entityId}").performClick()
        composeRule.onNodeWithTag("kanban-selector-${secondBoard.entityId}").assertIsSelected()
        composeRule.onNodeWithTag("kanban-card-${first.entityId}").assertDoesNotExist()
    }
}
