package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class CajuzSocialScreenshotTest(private val dark: Boolean) {
    @get:Rule val composeRule = createComposeRule()
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun modes(): List<Array<Any>> = listOf(arrayOf<Any>(false),arrayOf<Any>(true))
    }
    @Test fun socialConsentShowsNoPrivateDataBeforeAuthorization(){
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        composeRule.setContent {
            WuppTheme(themeMode=if(dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                assetManager=LocalContext.current.assets) {
                Box(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface)){
                    GoogleSocialScreen("synthetic-fixture",1L,72.dp,onBack={},isCurrent={true})
                }
            }
        }
        composeRule.onNodeWithTag("social-screen").assertExists()
        composeRule.onNodeWithText("Espaços privados").assertExists()
        composeRule.onNodeWithText("Conectar Social").assertExists()
        composeRule.onNodeWithText("Nenhum arquivo ainda.").assertDoesNotExist()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_social_${if(dark) "dark" else "light"}.png")
    }
}
