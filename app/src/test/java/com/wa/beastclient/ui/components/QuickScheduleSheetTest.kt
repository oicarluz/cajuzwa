package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.*
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Long-press Send uses the shared date and 24-hour time pickers and delivers a future epoch only.
 *
 * Frames go to app/build/outputs/roborazzi when run with -Proborazzi.record=true.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class QuickScheduleSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun usesCommonPickersAndSchedulesAFutureTime() {
        RuntimeEnvironment.setQualifiers("en-w360dp-h780dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        var picked: Long? = null
        composeRule.setContent {
            WuppTheme(
                themeMode = WuppThemeMode.AMOLED,
                assetManager = androidx.compose.ui.platform.LocalContext.current.assets
            ) {
                Box(Modifier.fillMaxSize()) {
                    QuickScheduleSheet(
                        colors = LocalWaColors.current,
                        onDismiss = {},
                        onSchedule = { picked = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Schedule message").assertExists()
        val sendNodes = composeRule.onAllNodesWithText("Send", substring = true).fetchSemanticsNodes()
        assertTrue("send button shows", sendNodes.isNotEmpty())
        captureScreenRoboImage("build/outputs/roborazzi/cajuz_quick_schedule_sheet.png")
        composeRule.onNodeWithTag("quick-schedule-date").performClick()
        composeRule.onNodeWithTag("quick-schedule-date-picker").assertExists()
        captureScreenRoboImage("build/outputs/roborazzi/cajuz_quick_schedule_date_picker.png")
        composeRule.onNodeWithTag("cajuz-date-picker-cancel").performClick()
        composeRule.waitForIdle()
        org.junit.Assert.assertNull(picked)
        composeRule.onNodeWithTag("quick-schedule-date").performClick()
        composeRule.onNodeWithTag("cajuz-date-picker-confirm").performClick()
        composeRule.onNodeWithTag("quick-schedule-time").performClick()
        composeRule.onNodeWithTag("quick-schedule-time-picker").assertExists()
        composeRule.onNodeWithTag("cajuz-time-picker-confirm").performClick()
        composeRule.onNodeWithTag("quick-schedule-confirm").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertNotNull(picked)
        assertTrue("picked time is in the future", picked!! > System.currentTimeMillis())
    }
}
