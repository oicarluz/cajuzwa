package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.domain.google.GoogleModule
import com.wa.beastclient.ui.components.CajuzExpandedSheet
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],application=Application::class,qualifiers="pt-rBR-w411dp-h860dp-xxhdpi")
class CajuzGoogleIntegrationPanelTest(private val dark:Boolean,private val largeFont:Boolean) {
    @get:Rule val ui=createComposeRule()
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name="dark={0}_large={1}")
        fun modes():List<Array<Any>> = listOf(arrayOf<Any>(false,false),arrayOf<Any>(true,false),arrayOf<Any>(false,true))
    }
    private val mode get()=if(largeFont)"large_font" else if(dark)"dark" else "light"

    @Test fun configuredModulesHaveCompactActionsAndRetainExactCallbacks() {
        if(largeFont)RuntimeEnvironment.setFontScale(1.3f)
        var modules by mutableStateOf(setOf(GoogleModule.CALENDAR,GoogleModule.DRIVE))
        var busy by mutableStateOf(false)
        val managed=mutableListOf<GoogleModule>()
        val disabled=mutableListOf<GoogleModule>()
        ui.setContent {
            WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                useSystemFont=true,assetManager=LocalContext.current.assets) {
                Box(Modifier.fillMaxSize()) {
                    CajuzExpandedSheet(onDismissRequest={}) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text("Integrações Google")
                            CajuzGoogleIntegrationPanel("teste@example.com",modules,busy,false,
                                onManage={managed.add(it)},onDisable={disabled.add(it);modules=modules-it})
                        }
                    }
                }
            }
        }
        ui.onNodeWithTag("google-integration-account").assertIsDisplayed()
        ui.onNodeWithTag("google-integration-module-CALENDAR").assertIsDisplayed()
        ui.onNodeWithTag("google-integration-module-DRIVE").assertIsDisplayed()
        ui.onNodeWithTag("google-integration-module-GMAIL").assertDoesNotExist()
        ui.onNodeWithTag("cajuz-expanded-sheet").captureRoboImage("build/outputs/roborazzi/cajuz_google_integration_${mode}.png")
        ui.onNodeWithTag("google-integration-menu-CALENDAR").performClick()
        ui.onNodeWithTag("google-integration-manage-CALENDAR").performClick()
        ui.onNodeWithTag("google-integration-menu-DRIVE").performClick()
        ui.onNodeWithTag("google-integration-disable-DRIVE").performClick()
        ui.onNodeWithTag("google-integration-connect-DRIVE").assertExists().performClick()
        ui.runOnIdle {
            assertEquals(listOf(GoogleModule.CALENDAR,GoogleModule.DRIVE),managed)
            assertEquals(listOf(GoogleModule.DRIVE),disabled)
            assertEquals(setOf(GoogleModule.CALENDAR),modules)
            busy=true
        }
        ui.onNodeWithTag("google-integration-connect-DRIVE").assertIsNotEnabled()
        ui.onNodeWithTag("google-integration-menu-CALENDAR").assertIsNotEnabled()
    }
}
