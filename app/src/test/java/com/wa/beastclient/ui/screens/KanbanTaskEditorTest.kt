package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.domain.google.DriveOp
import com.wa.beastclient.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class,qualifiers="pt-rBR-w411dp-h860dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KanbanTaskEditorTest(private val dark:Boolean) {
    @get:Rule val ui=createComposeRule()
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name="dark={0}")
        fun modes():List<Array<Any>> = listOf(arrayOf<Any>(false),arrayOf<Any>(true))
    }
    @Test fun fullScreenTaskEditorSelectsRealWorkspaceStageAndRequiresExplicitSave(){
        val board=DriveOp.create("board",data=mapOf("title" to "Projeto A"))
        val board2=DriveOp.create("board",data=mapOf("title" to "Projeto B"))
        val todo=DriveOp.create("column",data=mapOf("boardId" to board.entityId,"title" to "A fazer","position" to 1024.0))
        val doing=DriveOp.create("column",data=mapOf("boardId" to board.entityId,"title" to "Em andamento","position" to 2048.0))
        var payload:List<String>?=null
        var dismissed=false
        ui.setContent {
            WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                accentColor=WuppAccentColor.EMERALD,useSystemFont=true,assetManager=LocalContext.current.assets) {
                var title by remember{mutableStateOf("")}
                var body by remember{mutableStateOf("")}
                var workspace by remember{mutableStateOf<String?>(null)}
                var stage by remember{mutableStateOf("")}
                CajuzKanbanTaskEditor(title,body,workspace,stage,listOf(board,board2),
                    if(workspace==board.entityId)listOf(todo,doing)else emptyList(),false,false,
                    title.isNotBlank()&&workspace==board.entityId&&stage.isNotBlank(),
                    {title=it},{body=it},{workspace=it;stage=if(it==board.entityId)todo.entityId else ""},
                    {stage=it.entityId},{payload=listOf(title,body,workspace.orEmpty(),stage)},{dismissed=true})
            }
        }
        ui.onNodeWithTag("kanban-task-editor").assertIsDisplayed()
        ui.onNodeWithTag("kanban-task-save").assertIsNotEnabled()
        ui.onNodeWithTag("kanban-task-title").performTextReplacement("Planejar reunião")
        ui.onNodeWithTag("kanban-task-body").performTextReplacement("Definir pauta e horário")
        ui.onNodeWithTag("workspace-editor-selector").performClick()
        ui.onNodeWithText("Projeto A").performClick()
        ui.onNodeWithTag("kanban-selector-${doing.entityId}").performClick()
        ui.onNodeWithTag("kanban-task-editor").captureRoboImage("build/outputs/roborazzi/cajuz_kanban_task_editor_${if(dark)"dark" else "light"}.png")
        ui.runOnIdle{assertNull(payload);assertFalse(dismissed)}
        ui.onNodeWithTag("kanban-task-save").assertIsEnabled().performClick()
        ui.runOnIdle{assertEquals(listOf("Planejar reunião","Definir pauta e horário",board.entityId,doing.entityId),payload)}
    }
}
