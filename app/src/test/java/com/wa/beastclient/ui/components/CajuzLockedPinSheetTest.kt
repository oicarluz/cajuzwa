package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],application=Application::class,qualifiers="pt-rBR-w411dp-h860dp-xxhdpi")
class CajuzLockedPinSheetTest {
    @get:Rule val ui=createComposeRule()

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun credentialWindowIsSecureAndNormalPanelsInherit() {
        assertEquals(SecureFlagPolicy.SecureOn,cajuzExpandedSheetProperties(true).securePolicy)
        assertEquals(SecureFlagPolicy.Inherit,cajuzExpandedSheetProperties(false).securePolicy)
    }

    @Test fun unlockPresentationMasksPinAndNeverSubmitsIncompleteOrBusy() {
        var pin by mutableStateOf("")
        var open by mutableStateOf(true)
        var busy by mutableStateOf(false)
        var submitted=0
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.LIGHT,assetManager=LocalContext.current.assets) {
            if(open) CajuzLockedPinSheet(pin,"","",false,false,busy,null,{pin=it},{},{},
                {open=false;pin=""},{submitted++;busy=true})
        } }
        ui.onNodeWithTag("locked-pin-panel").assertExists()
        ui.onNodeWithTag("locked-pin-input").assertIsFocused()
        val panel=ui.onNodeWithTag("locked-pin-panel").getBoundsInRoot()
        assertTrue("Compact login should wrap content, not fill the screen",panel.bottom-panel.top<360.dp)
        ui.onNodeWithTag("locked-pin-input").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        ui.onNodeWithTag("locked-pin-submit").assertIsNotEnabled()
        ui.onNodeWithTag("locked-pin-input").performTextReplacement("123")
        ui.onNodeWithTag("locked-pin-submit").assertIsNotEnabled()
        ui.onNodeWithTag("locked-pin-input").performTextReplacement("1234")
        ui.onNodeWithTag("locked-pin-submit").assertIsEnabled().performClick()
        ui.onNodeWithTag("locked-pin-submit").assertIsNotEnabled()
        ui.onNodeWithTag("locked-pin-input").assertIsNotEnabled()
        ui.runOnIdle{assertEquals(1,submitted)}
        ui.onNodeWithTag("locked-pin-cancel").performClick()
        ui.onNodeWithTag("locked-pin-input").assertDoesNotExist()
        ui.runOnIdle{assertEquals("",pin)}
    }

    @Test fun enrollmentRequiresMatchingConfirmationAndLegacyWhenRequired() {
        var pin by mutableStateOf("")
        var confirm by mutableStateOf("")
        var legacy by mutableStateOf("")
        var submits=0
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.AMOLED,assetManager=LocalContext.current.assets) {
            CajuzLockedPinSheet(pin,confirm,legacy,true,true,false,R.string.cajuz_locked_pin_wrong,
                {pin=it},{confirm=it},{legacy=it},{},{submits++})
        } }
        ui.onNodeWithTag("locked-pin-confirmation").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        ui.onNodeWithTag("locked-pin-legacy").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        ui.onNodeWithTag("locked-pin-error").assertExists()
        ui.onNodeWithTag("locked-pin-input").performTextReplacement("1234")
        ui.onNodeWithTag("locked-pin-confirmation").performTextReplacement("4321")
        ui.onNodeWithTag("locked-pin-submit").assertIsNotEnabled()
        ui.onNodeWithTag("locked-pin-confirmation").performTextReplacement("1234")
        ui.onNodeWithTag("locked-pin-submit").assertIsNotEnabled()
        ui.onNodeWithTag("locked-pin-legacy").performTextReplacement("test")
        ui.onNodeWithTag("locked-pin-submit").assertIsEnabled().performClick()
        ui.runOnIdle{assertEquals(1,submits)}
    }
}
