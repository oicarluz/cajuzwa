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

    @Test fun workspacesShareStagesButPreserveIdentityAndActions() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        AppStrings.init(RuntimeEnvironment.getApplication())
        if (largeFont) RuntimeEnvironment.setFontScale(1.3f)
        val board = DriveOp.create("board", data = mapOf("title" to "Projetos"))
        val secondBoard = DriveOp.create("board", data = mapOf("title" to "Pessoal"))
        val todo = DriveOp.create("column", data = mapOf("boardId" to board.entityId, "title" to "A fazer", "position" to 1024.0))
        val doing = DriveOp.create("column", data = mapOf("boardId" to board.entityId, "title" to "Em andamento", "position" to 2048.0))
        val personalTodo = DriveOp.create("column", data = mapOf("boardId" to secondBoard.entityId, "title" to " a  FAZER ", "position" to 1024.0))
        val personalReview = DriveOp.create("column", data = mapOf("boardId" to secondBoard.entityId, "title" to "Revisão", "position" to 2048.0))
        val duplicateTodo = DriveOp.create("column", data = mapOf("boardId" to board.entityId, "title" to "A fazer", "position" to 3072.0))
        val first = DriveOp.create("card", data = mapOf("boardId" to board.entityId, "columnId" to todo.entityId,
            "title" to "Planejar reunião", "body" to "Organizar as próximas entregas.", "position" to 1024.0))
        val second = DriveOp.create("card", data = mapOf("boardId" to secondBoard.entityId, "columnId" to personalTodo.entityId,
            "title" to "Revisar agenda", "body" to "Conferir calendário", "position" to 1024.0))
        val allBoards = listOf(board, secondBoard)
        val allColumns = listOf(todo, doing, personalTodo, personalReview)
        val cards = listOf(first, second)
        val combined = projectKanbanWorkspace(allBoards, null, allColumns + duplicateTodo, cards)
        assertEquals(listOf(todo.entityId, personalTodo.entityId), combined.first().members.map { it.entityId })
        assertEquals(listOf(first.entityId, second.entityId), combined.first().cards.map { it.entityId })
        // A repeated same-name stage in one board keeps its own identity.
        assertEquals(listOf(duplicateTodo.entityId), combined.last().members.map { it.entityId })
        assertEquals(listOf(todo.entityId, doing.entityId, duplicateTodo.entityId),
            projectKanbanWorkspace(allBoards, board, allColumns + duplicateTodo, cards).map { it.key })
        assertEquals(listOf(first.entityId), projectKanbanWorkspace(allBoards, board, allColumns, cards).flatMap { it.cards }.map { it.entityId })

        var selected: DriveOp? by mutableStateOf(null)
        var activeBoards by mutableStateOf(allBoards)
        var newColumn = 0
        var editColumn: String? = null
        var editCard: String? = null
        var manage = 0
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
                    CajuzKanbanWorkspaceContent(
                        boards = activeBoards, selectedBoard = selected,
                        columns = allColumns, allCards = cards,
                        ready = true, busy = false,
                        onManage = { manage++ }, onNewColumn = { newColumn++ },
                        onEditColumn = { editColumn = it.entityId }, onEditCard = { editCard = it.entityId },
                        onMoveCard = { card, target -> moved = card.entityId to target.entityId },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_kanban_workspace_all_$modeName.png")
        composeRule.onNodeWithTag("kanban-search").assertDoesNotExist()
        composeRule.onNodeWithTag("kanban-board-selector").assertDoesNotExist()
        composeRule.onNodeWithTag("kanban-new-card-${todo.entityId}").assertDoesNotExist()
        composeRule.onNodeWithTag("kanban-column-menu-${todo.entityId}").assertDoesNotExist()
        composeRule.onNodeWithTag("kanban-card-${first.entityId}").assertIsDisplayed()
        composeRule.onNodeWithTag("kanban-card-${second.entityId}").assertIsDisplayed()
        composeRule.onNodeWithTag("kanban-card-workspace-${first.entityId}", useUnmergedTree = true).assertTextEquals("Projetos").assertIsDisplayed()
        composeRule.onNodeWithTag("kanban-card-workspace-${second.entityId}", useUnmergedTree = true).assertTextEquals("Pessoal").assertIsDisplayed()
        composeRule.onNodeWithTag("kanban-card-${first.entityId}").performClick()
        composeRule.onNodeWithTag("kanban-card-prev-${first.entityId}").assertDoesNotExist()
        composeRule.onNodeWithTag("kanban-card-next-${first.entityId}").performClick()
        composeRule.runOnIdle {
            assertEquals(first.entityId, editCard)
            assertEquals(first.entityId to doing.entityId, moved)
        }
        composeRule.onNodeWithTag("kanban-card-next-${second.entityId}").performClick()
        composeRule.runOnIdle { assertEquals(second.entityId to personalReview.entityId, moved) }

        composeRule.runOnIdle { selected = board }
        composeRule.onNodeWithTag("kanban-card-${second.entityId}").assertDoesNotExist()
        composeRule.onNodeWithTag("kanban-card-workspace-${first.entityId}", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("kanban-card-${first.entityId}").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_kanban_workspace_selected_$modeName.png")
        composeRule.onNodeWithTag("kanban-column-menu-${todo.entityId}").performClick()
        composeRule.onNodeWithTag("kanban-edit-column-${todo.entityId}").performClick()
        composeRule.onNodeWithTag("kanban-column-menu-${todo.entityId}").performClick()
        composeRule.onNodeWithTag("kanban-new-column").performClick()
        composeRule.runOnIdle {
            assertEquals(todo.entityId, editColumn)
            assertEquals(1, newColumn)
        }

        composeRule.runOnIdle { selected = secondBoard }
        composeRule.onNodeWithTag("kanban-card-${first.entityId}").assertDoesNotExist()
        composeRule.onNodeWithTag("kanban-card-${second.entityId}").assertIsDisplayed()
        composeRule.runOnIdle { selected = null; activeBoards = emptyList() }
        composeRule.onNodeWithTag("kanban-manage").performClick()
        composeRule.runOnIdle { assertEquals(1, manage) }
    }
}
