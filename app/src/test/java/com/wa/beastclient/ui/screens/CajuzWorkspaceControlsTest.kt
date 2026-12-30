package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.domain.google.DriveOp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class,qualifiers="pt-rBR-w411dp-h860dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CajuzWorkspaceControlsTest {
    @get:Rule val ui=createComposeRule()
    private fun board(title:String)=DriveOp.create("board",data=mapOf("title" to title))
    @Test fun filterSelectionAndOwnerIsolation() {
        val one=board("Projeto A")
        val two=board("Projeto B")
        val state=CajuzWorkspaceFilterState()
        state.bind("owner-a")
        state.publish("owner-a",listOf(one,two))
        var opened=false
        ui.setContent { MaterialTheme {Surface(Modifier.fillMaxSize()) {
            Column { CajuzWorkspaceFilterButton(state){opened=true} }
        }} }
        ui.onNodeWithTag("workspace-header-filter").performClick()
        ui.onNodeWithText("Projeto B").performClick()
        ui.runOnIdle{assertEquals(two.entityId,state.selectedId)}
        ui.onNodeWithTag("workspace-header-filter").performClick()
        ui.onNodeWithText("Todos").performClick()
        ui.runOnIdle{assertNull(state.selectedId)}
        ui.onNodeWithTag("workspace-header-filter").performClick()
        ui.onNodeWithText("Espaços de trabalho").performClick()
        ui.runOnIdle{assertTrue(opened);state.select(one.entityId);state.bind("owner-b")
            state.publish("owner-a",listOf(one,two));assertTrue(state.boards.isEmpty());assertNull(state.selectedId)}
    }
    @Test fun settingsCreateRenameCallbacksAndEditorSelection() {
        val one=board("Projeto A")
        var created=false
        var edited:String?=null
        ui.setContent { MaterialTheme {Surface(Modifier.fillMaxSize()) {
            CajuzWorkspaceManagement(listOf(one),true,false,{created=true},{edited=it.entityId})
        }} }
        ui.onNodeWithTag("workspace-new").performClick()
        ui.onNodeWithTag("workspace-edit-${one.entityId}").performClick()
        ui.runOnIdle{assertTrue(created);assertEquals(one.entityId,edited)}
        ui.onNodeWithTag("workspace-management").captureRoboImage("build/outputs/roborazzi/cajuz_kanban_workspace_settings.png")
    }
    @Test fun workspaceSettingsOwnStageManagement() {
        val one=board("Projeto A")
        val two=board("Projeto B")
        val col=DriveOp.create("column",data=mapOf("boardId" to one.entityId,"title" to "A fazer","position" to 1024.0))
        val other=DriveOp.create("column",data=mapOf("boardId" to two.entityId,"title" to "Outra etapa","position" to 1024.0))
        var added:String?=null
        var renamed:String?=null
        var deleted:String?=null
        ui.setContent { MaterialTheme {Surface(Modifier.fillMaxSize()){
            CajuzWorkspaceManagement(listOf(one,two),true,false,{}, {},
                columns=listOf(col,other),
                onNewColumn={added=it.entityId},onEditColumn={renamed=it.entityId},onDeleteColumn={deleted=it.entityId})
        }} }
        ui.onNodeWithTag("workspace-open-${one.entityId}").performClick()
        ui.onNodeWithText("A fazer").assertIsDisplayed()
        ui.onNodeWithText("Outra etapa").assertDoesNotExist()
        ui.onNodeWithTag("workspace-add-column").performClick()
        ui.onNodeWithTag("workspace-rename-column-${col.entityId}").performClick()
        ui.onNodeWithTag("workspace-delete-column-${col.entityId}").performClick()
        ui.runOnIdle{assertEquals(one.entityId,added);assertEquals(col.entityId,renamed);assertEquals(col.entityId,deleted)}
        ui.onNodeWithTag("workspace-management").captureRoboImage("build/outputs/roborazzi/cajuz_kanban_workspace_settings_columns.png")
        ui.onNodeWithTag("workspace-settings-back").performClick()
        ui.onNodeWithTag("workspace-open-${two.entityId}").assertIsDisplayed()
    }
}
