package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.core.i18n.AppStrings
import com.wa.beastclient.core.service.OwnProfileUi
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],application=Application::class,qualifiers="pt-rBR-w411dp-h860dp-xxhdpi")
class CajuzProfileReconnectTest {
    @get:Rule val ui=createComposeRule()

    @Test fun qrActionOpensRecoveryWithoutSavingOrDiscardingProfileDraft() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        var opens=0
        var saves=0
        var dismisses=0
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.LIGHT,assetManager=LocalContext.current.assets) {
            ProfileEditorDialog(initialProfile=OwnProfileUi(phone="+5500000000000",pushName="Perfil fictício",about="Recado",syncSupported=true),
                onSaveName={saves++;Result.success(Unit)},onSaveAbout={saves++;Result.success(Unit)},
                onDismiss={dismisses++},onConnection={opens++})
        } }
        ui.onNodeWithTag("profile-reconnect").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-expanded-sheet").captureRoboImage("build/outputs/roborazzi/cajuz_profile_reconnect_light.png")
        ui.onNodeWithTag("profile-edit-name").performTextReplacement("Rascunho")
        ui.onNodeWithTag("profile-reconnect").performScrollTo().performClick()
        ui.onNodeWithTag("profile-edit-name").assertTextContains("Rascunho")
        ui.runOnIdle{assertEquals(1,opens);assertEquals(0,saves);assertEquals(0,dismisses)}
    }

    @Test fun reconnectRemainsAvailableWithoutLinkedPhone() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        var opens=0
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.AMOLED,assetManager=LocalContext.current.assets) {
            ProfileEditorDialog(initialProfile=OwnProfileUi(),onSaveName={Result.success(Unit)},onSaveAbout={Result.success(Unit)},
                onDismiss={},onConnection={opens++})
        } }
        ui.onNodeWithTag("profile-reconnect").assertIsEnabled().performClick()
        ui.runOnIdle{assertEquals(1,opens)}
    }
}
