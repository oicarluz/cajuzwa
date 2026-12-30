package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.core.i18n.AppStrings
import com.wa.beastclient.ui.theme.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class,qualifiers="pt-rBR-w411dp-h860dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CajuzProfileQuickToolsTest {
    @get:Rule val ui=createComposeRule()

    @Test fun threeDirectRowsOpenOriginalDestinations() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        val opened=mutableListOf<String>()
        val rows=cajuzProfileQuickTools(17,3,{opened+="history"},{opened+="scheduled"},{opened+="stickers"})
        assertEquals(3,rows.size)
        ui.setContent {
            WuppTheme(themeMode=WuppThemeMode.AMOLED,accentColor=WuppAccentColor.EMERALD,
                useSystemFont=true,assetManager=LocalContext.current.assets) {
                Surface(Modifier.fillMaxSize()) {
                    Column { CajuzProfileQuickToolRows(rows) }
                }
            }
        }
        rows.forEach { ui.onNodeWithText(it.label).assertHasClickAction().performClick() }
        ui.runOnIdle { assertEquals(listOf("history","scheduled","stickers"),opened) }
        ui.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_profile_direct_tools_dark.png")
    }
}
