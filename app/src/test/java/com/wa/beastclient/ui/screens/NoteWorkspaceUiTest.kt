package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.domain.google.DriveNoteStyle
import com.wa.beastclient.ui.theme.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The production note card and editor; all names and content in this fixture are fictitious. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class NoteWorkspaceUiTest(private val dark: Boolean) {
    @get:Rule val composeRule = createComposeRule()
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun modes(): List<Array<Any>> = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
    }

    @Test fun workspaceBadgeAndEditorControlUseRealScreens() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        var clicks = 0
        var openedId = ""
        composeRule.setContent {
            WuppTheme(
                themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                accentColor = WuppAccentColor.EMERALD,
                bubbleStyle = WuppBubbleStyle.STACK,
                use24HourFormat = true,
                assetManager = LocalContext.current.assets,
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    var open by remember { mutableStateOf(false) }
                    CajuzNotesWall(
                        notes = listOf(
                            CajuzWallNote("tagged", "Reunião", "Pauta da semana",
                                DriveNoteStyle(tone = "lilac"), NoteDriveStatus.CONFIRMED, "Clube Oficina"),
                            CajuzWallNote("plain", "Compras", "Frutas e pão"),
                        ),
                        bottom = 0.dp, ready = true, busy = false, onNew = {},
                        onOpen = { openedId = it.id; open = true },
                    )
                    if (open) {
                        var workspace by remember { mutableStateOf("Clube Oficina") }
                        CajuzCompactNoteEditor(
                            "Reunião", "Pauta da semana", DriveNoteStyle(), 300, 100_000, false,
                            onTitle = {}, onBody = {}, onStyle = {}, onBack = { open = false }, onDelete = null,
                            workspaceControl = {
                                TextButton(onClick = { workspace = "Projeto Estúdio"; clicks++ },
                                    modifier = Modifier.testTag("fixture-workspace-picker")) {
                                    Text(workspace)
                                }
                            },
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag("note-workspace-tagged", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Clube Oficina", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("note-workspace-plain", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_notes_workspace_${if (dark) "dark" else "light"}.png")
        composeRule.onNode(hasSetTextAction()).performTextReplacement("oficina")
        composeRule.onNodeWithText("Compras").assertDoesNotExist()
        composeRule.onNodeWithText("Reunião").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals("tagged", openedId) }
        composeRule.onNodeWithTag("fixture-workspace-picker").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Projeto Estúdio").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(1, clicks) }
    }
}
