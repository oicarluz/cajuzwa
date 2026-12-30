package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.DriveNoteStyle
import org.junit.Assert.assertEquals
import com.wa.beastclient.ui.theme.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The production notes screen with synthetic data; no Google account or Drive mutation. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class CajuzWorkspaceSearchPolishTest(private val dark: Boolean) {
    @get:Rule val composeRule = createComposeRule()
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun modes(): List<Array<Any>> = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
    }

    @Test fun noteSearchRemainsUsable() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        composeRule.setContent {
            WuppTheme(
                themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                accentColor = WuppAccentColor.EMERALD,
                bubbleStyle = WuppBubbleStyle.STACK,
                use24HourFormat = true,
                assetManager = LocalContext.current.assets
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    CajuzNotesWall(
                        notes = listOf(
                            CajuzWallNote("n1", "Reunião", "Organizar as próximas entregas",
                                DriveNoteStyle(tone = "lilac", pinned = true), NoteDriveStatus.CONFIRMED),
                            CajuzWallNote("n2", "Compras", "Pão e café"),
                        ),
                        bottom = 0.dp, ready = true, busy = false, onNew = {}, onOpen = {}, onPin = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("Reunião").assertIsDisplayed()
        composeRule.onNodeWithText("Compras").assertIsDisplayed()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_notes_search_${if (dark) "dark" else "light"}.png")
        val search = composeRule.onNode(hasSetTextAction())
        search.performTextReplacement("reuniao")
        composeRule.onNodeWithText("Reunião").assertIsDisplayed()
        composeRule.onNodeWithText("Compras").assertDoesNotExist()
        search.performTextReplacement("")
        composeRule.onNodeWithText("Compras").assertIsDisplayed()
    }

    @Test fun commonBrazilianDatePickerConfirmAndCancel() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        val initial = "2026-12-30"
        var calls = 0
        var received = ""
        composeRule.setContent {
            WuppTheme(
                themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                accentColor = WuppAccentColor.EMERALD,
                bubbleStyle = WuppBubbleStyle.STACK,
                use24HourFormat = true,
                assetManager = LocalContext.current.assets,
            ) {
                BrazilianDateButton(initial, R.string.carluz_google_event_start, true, {
                    calls++
                    received = it
                })
            }
        }
        composeRule.onNodeWithText("30/12/2026").performClick()
        composeRule.onNodeWithText("Cancelar").performClick()
        assertEquals(0, calls)
        composeRule.onNodeWithText("30/12/2026").performClick()
        composeRule.onNodeWithText("Salvar").performClick()
        assertEquals(1, calls)
        assertEquals(initial, received)
    }
}
