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
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.DriveNoteStyle
import com.wa.beastclient.ui.theme.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        composeRule.onNodeWithContentDescription(
            RuntimeEnvironment.getApplication().getString(R.string.cajuz_wall_layout)
        ).assertDoesNotExist()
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

    @Test fun initialReadNeverShowsBlankOrFalseEmptyStateAndCanRetry() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        var ready by mutableStateOf(false)
        var failed by mutableStateOf(false)
        var notes by mutableStateOf(emptyList<CajuzWallNote>())
        var retries = 0
        var opened = ""
        composeRule.setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    CajuzNotesWall(notes, 0.dp, ready, busy = false, showSearch = false,
                        loadFailed = failed, onRetry = { retries++; failed = false },
                        onNew = {}, onOpen = { opened = it.id })
                }
            }
        }
        composeRule.onNodeWithTag("notes-loading").assertIsDisplayed()
        val empty = RuntimeEnvironment.getApplication().getString(R.string.cajuz_wall_empty)
        composeRule.onNodeWithText(empty).assertDoesNotExist()
        composeRule.runOnIdle { failed = true }
        composeRule.onNodeWithTag("notes-load-error").assertIsDisplayed()
        composeRule.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.cajuz_mail_retry)).performClick()
        composeRule.runOnIdle { assertEquals(1, retries); notes = listOf(CajuzWallNote("cached", "Nota local", "Texto")); ready = true }
        composeRule.onNodeWithTag("notes-loading").assertDoesNotExist()
        composeRule.onNodeWithText("Nota local").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals("cached", opened) }
    }

    @Test fun notesMainWallUsesAdaptiveGridWithoutEmptyToolbar() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        var opened = ""
        composeRule.setContent {
            WuppTheme(
                themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                accentColor = WuppAccentColor.EMERALD,
                bubbleStyle = WuppBubbleStyle.STACK,
                use24HourFormat = true,
                assetManager = LocalContext.current.assets,
            ) {
                Surface(Modifier.fillMaxSize().testTag("notes-root"), color = MaterialTheme.colorScheme.surface) {
                    CajuzNotesWall(
                        notes = listOf(
                            CajuzWallNote("a", "Fixada A", "Conteúdo A", DriveNoteStyle(pinned = true)),
                            CajuzWallNote("b", "Fixada B", "Conteúdo B", DriveNoteStyle(pinned = true)),
                            CajuzWallNote("c", "Nota C", "Conteúdo C")
                        ),
                        bottom = 0.dp, ready = true, busy = false, showSearch = false,
                        onNew = {}, onOpen = { opened = it.id },
                    )
                }
            }
        }
        val context = RuntimeEnvironment.getApplication()
        composeRule.onNodeWithContentDescription(context.getString(R.string.cajuz_wall_layout)).assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
        val root = composeRule.onNodeWithTag("notes-root").getBoundsInRoot()
        val heading = composeRule.onNodeWithText(context.getString(R.string.cajuz_wall_pinned)).getBoundsInRoot()
        assertTrue("No empty toolbar before notes", heading.top - root.top <= 14.dp)
        val first = composeRule.onNodeWithText("Fixada A").getBoundsInRoot()
        val second = composeRule.onNodeWithText("Fixada B").getBoundsInRoot()
        assertTrue("Two notes share the same row", kotlin.math.abs((first.top - second.top).value) < 2f)
        assertTrue("Two distinct adaptive columns", second.left > first.left + 100.dp)
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_notes_grid_${if (dark) "dark" else "light"}.png")
        composeRule.onNodeWithText("Fixada B").performClick()
        composeRule.runOnIdle { assertEquals("b", opened) }
    }
    @Test fun tonalCardsPreservePinChecklistAndSyncActions() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        val context = RuntimeEnvironment.getApplication()
        var notes by mutableStateOf(listOf(
            CajuzWallNote("fixed", "Lista fixa", "- [ ] Frutas", DriveNoteStyle(pinned = true),
                NoteDriveStatus.CONFIRMED, "Projeto"),
            CajuzWallNote("plain", "", "Uma nota sem título", driveStatus = NoteDriveStatus.OFFLINE),
            CajuzWallNote("colored", "Referências", "Paleta e tipos", DriveNoteStyle(tone = "lilac"),
                NoteDriveStatus.PENDING),
        ))
        var opened = ""
        composeRule.setContent {
            WuppTheme(themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                assetManager = LocalContext.current.assets) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    CajuzNotesWall(notes, 0.dp, ready = true, busy = false, showSearch = false,
                        onNew = {}, onOpen = { opened = it.id },
                        onPin = { target ->
                            notes = notes.map {
                                if (it.id == target.id) it.copy(style = it.style.copy(pinned = !it.style.pinned)) else it
                            }
                        },
                        onToggle = { target, body ->
                            notes = notes.map { if (it.id == target.id) it.copy(body = body) else it }
                        })
                }
            }
        }
        composeRule.onAllNodesWithText("Uma nota sem título", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithContentDescription(context.getString(R.string.carluz_note_synced),
            useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.carluz_note_offline),
            useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.carluz_note_pending),
            useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.cajuz_notes_pin),
            useUnmergedTree = true).assertDoesNotExist()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_notes_tonal_${if (dark) "dark" else "light"}.png")
        composeRule.onNode(isToggleable()).performClick()
        composeRule.runOnIdle { assertEquals("- [x] Frutas", notes.first { it.id == "fixed" }.body) }
        composeRule.onNodeWithTag("note-card-plain").performTouchInput { longClick(center) }
        composeRule.onNodeWithText(context.getString(R.string.cajuz_notes_pin)).assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertTrue(notes.first { it.id == "plain" }.style.pinned) }
        composeRule.onNodeWithTag("note-card-plain").performClick()
        composeRule.runOnIdle { assertEquals("plain", opened) }
    }

}
