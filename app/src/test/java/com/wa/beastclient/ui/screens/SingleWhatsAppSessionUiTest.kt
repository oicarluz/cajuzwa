package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.core.service.OwnProfileUi
import com.wa.beastclient.isInactiveWhatsAppNotificationTarget
import com.wa.beastclient.ui.components.SettingsProfileHeaderCard
import com.wa.beastclient.ui.theme.*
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
class SingleWhatsAppSessionUiTest {
    @get:Rule val ui=createComposeRule()

    @Test fun staleNotificationNeverChangesVisibleSession() {
        assertFalse(isInactiveWhatsAppNotificationTarget(null,"current"))
        assertFalse(isInactiveWhatsAppNotificationTarget("","current"))
        assertFalse(isInactiveWhatsAppNotificationTarget("current","current"))
        assertFalse(isInactiveWhatsAppNotificationTarget("previous",null))
        assertTrue(isInactiveWhatsAppNotificationTarget("previous","current"))
        assertTrue(isInactiveWhatsAppNotificationTarget("unknown","current"))
    }
    @Test fun profileCardStillOpensEditorWithoutSeparateHeaderAction() {
        var opened=0
        ui.setContent {
            WuppTheme(themeMode=WuppThemeMode.LIGHT,accentColor=WuppAccentColor.EMERALD,useSystemFont=true,
                assetManager=LocalContext.current.assets) {
                Surface(Modifier.fillMaxSize()) {
                    Column { SettingsProfileHeaderCard("",OwnProfileUi(pushName="Perfil de teste"),null){opened++} }
                }
            }
        }
        ui.onNodeWithText("Perfil de teste").assertHasClickAction().performClick()
        ui.runOnIdle{assertEquals(1,opened)}
        ui.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_profile_card_light.png")
    }
}
