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
import com.wa.beastclient.domain.google.SharedKanbanStage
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
    @Test fun workspaceSettingsExposeOnlyOneGlobalStageCatalogue() {
        val one=board("Projeto A")
        val two=board("Projeto B")
        val col=DriveOp.create("column",data=mapOf("boardId" to one.entityId,"title" to "A fazer","position" to 1024.0))
        val other=DriveOp.create("column",data=mapOf("boardId" to two.entityId,"title" to "A fazer","position" to 1024.0))
        val stage=SharedKanbanStage(col.entityId,"A fazer",mapOf(one.entityId to col.entityId,two.entityId to other.entityId))
        var added=false
        var renamed:String?=null
        var deleted:String?=null
        ui.setContent { MaterialTheme {Surface(Modifier.fillMaxSize()){
            CajuzWorkspaceManagement(listOf(one,two),true,false,{}, {},
                stages=listOf(stage),onNewStage={added=true},
                onEditStage={renamed=it.id},onDeleteStage={deleted=it.id})
        }} }
        ui.onNodeWithTag("workspace-open-${one.entityId}").assertDoesNotExist()
        ui.onNodeWithTag("workspace-open-${two.entityId}").assertDoesNotExist()
        ui.onNodeWithTag("workspace-global-stages").performClick()
        ui.onAllNodesWithText("A fazer").assertCountEquals(1)
        ui.onNodeWithTag("workspace-add-column").performClick()
        ui.onNodeWithTag("workspace-rename-column-${stage.id}").performClick()
        ui.onNodeWithTag("workspace-delete-column-${stage.id}").performClick()
        ui.runOnIdle{assertTrue(added);assertEquals(stage.id,renamed);assertEquals(stage.id,deleted)}
        ui.onNodeWithTag("workspace-management").captureRoboImage("build/outputs/roborazzi/cajuz_kanban_global_stages.png")
        ui.onNodeWithTag("workspace-settings-back").performClick()
        ui.onNodeWithTag("workspace-edit-${two.entityId}").assertIsDisplayed()
    }
    @Test fun sharedStageMutationsUnavailableOffline() {
        val one=board("Projeto A")
        val stage=SharedKanbanStage(one.entityId,"A fazer",emptyMap())
        ui.setContent { MaterialTheme {Surface(Modifier.fillMaxSize()){
            CajuzWorkspaceManagement(listOf(one),true,false,{}, {},stages=listOf(stage),structureReady=false)
        }} }
        ui.onNodeWithTag("workspace-new").assertIsNotEnabled()
        ui.onNodeWithTag("workspace-global-stages").performClick()
        ui.onNodeWithTag("workspace-add-column").assertIsNotEnabled()
        ui.onNodeWithTag("workspace-rename-column-${stage.id}").assertIsNotEnabled()
        ui.onNodeWithTag("workspace-delete-column-${stage.id}").assertIsNotEnabled()
    }
}
