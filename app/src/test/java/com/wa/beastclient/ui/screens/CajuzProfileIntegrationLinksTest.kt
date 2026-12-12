package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzProfileIntegrationLinksTest {
    @get:Rule val ui = createComposeRule()

    @Test fun nativeProfileRowsOpenTheCorrectSettingsAndRespectSearchFiltering() {
        var selection = ""
        var showCalendar by mutableStateOf(true)
        ui.setContent {
            CajuzProfileIntegrationLinks(
                showAgenda = showCalendar,
                onAgenda = { selection = "agenda" },
                onTasks = { selection = "tasks" },
            )
        }
        ui.onNodeWithText("Integrações").assertExists()
        ui.onNodeWithText("Agenda").performClick()
        ui.runOnIdle { assertEquals("agenda", selection); showCalendar = false }
        ui.onNodeWithText("Agenda").assertDoesNotExist()
        ui.onNodeWithText("Tarefas").performClick()
        ui.runOnIdle { assertEquals("tasks", selection) }
    }
}
