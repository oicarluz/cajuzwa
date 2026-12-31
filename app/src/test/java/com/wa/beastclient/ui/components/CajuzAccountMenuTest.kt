package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.AppStrings
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.core.service.AccountPrivacyUi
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
class CajuzAccountMenuTest {
    @get:Rule val ui=createComposeRule()
    @Test fun relocatedAccountEntriesRetainTheTwoFunctionalActions() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        val actions=mutableListOf<String>()
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.LIGHT,assetManager=LocalContext.current.assets) {
            androidx.compose.foundation.layout.Column {
                CajuzAccountPrivacyEntry{actions.add("privacy")}
                CajuzLinkPreferenceEntry(1){actions.add("links")}
            }
        } }
        ui.onNodeWithText("Conexão do WhatsApp").assertDoesNotExist()
        ui.onNodeWithText("Privacidade do WhatsApp").assertIsDisplayed().performClick()
        ui.onNodeWithText("Links do WhatsApp").assertIsDisplayed().performClick()
        ui.onNodeWithText("1 de 10 endereços ativos").assertIsDisplayed()
        ui.onNodeWithText(appString(R.string.settings_account_limits_title)).assertDoesNotExist()
        ui.onNodeWithText(appString(R.string.settings_blocked_contacts_title)).assertDoesNotExist()
        ui.onNodeWithText("Links do WhatsApp").assertIsDisplayed()
        ui.runOnIdle{assertEquals(listOf("privacy","links"),actions)}
    }

    @Test fun blockedContactsStillReachableFromAccountPrivacy() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        var open by mutableStateOf(true)
        var reached=false
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.AMOLED,assetManager=LocalContext.current.assets) {
            if(open) WhatsAppAccountPrivacyDialog(0,
                onLoadPrivacy={Result.success(AccountPrivacyUi(defaultDisappearingSec=0))},
                onUpdateCategory={_,_->Result.success(AccountPrivacyUi(defaultDisappearingSec=0))},
                onUpdateDefaultTimer={Result.success(Unit)},onOpenBlockedContacts={reached=true},
                onDismiss={open=false})
        } }
        ui.onNodeWithText(appString(R.string.whats_app_settings_blocked_contacts_2)).performScrollTo().performClick()
        ui.runOnIdle{assertTrue(reached);assertFalse(open)}
    }
}
