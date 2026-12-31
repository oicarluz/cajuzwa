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
import com.wa.beastclient.domain.stealth.AutoDownloadNetwork
import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.domain.stealth.ReadPopupPosition
import com.wa.beastclient.domain.stealth.ReadPopupScope
import com.wa.beastclient.ui.screens.globalSettingsHits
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
class CajuzSimplifiedSettingsTest {
    @get:Rule val ui=createComposeRule()
    @Test fun legacyReadReceiptCombinationsKeepTheirEffectiveMeaning() {
        assertEquals(CajuzReceiptMode.NORMAL,CajuzReceiptMode.fromFlags(false,false))
        assertEquals(CajuzReceiptMode.NEVER,CajuzReceiptMode.fromFlags(true,false))
        assertEquals(CajuzReceiptMode.AFTER_REPLY,CajuzReceiptMode.fromFlags(false,true))
        assertEquals(CajuzReceiptMode.AFTER_REPLY,CajuzReceiptMode.fromFlags(true,true))
        CajuzReceiptMode.entries.forEach{assertEquals(it,CajuzReceiptMode.fromFlags(it.hide,it.afterReply))}
        CajuzVisualMaskMode.entries.forEach{assertEquals(it,CajuzVisualMaskMode.fromFlags(it.names,it.photos))}
        assertEquals(4,CajuzVisualMaskMode.entries.size)
    }
    @Test fun settingsSearchUsesConsolidatedRoutesAndRetainsRecovery() {
        val ids=globalSettingsHits{it.toString()}.map{it.target.id}.toSet()
        assertFalse(ids.any{it=="ACCOUNT"||it.startsWith("ACCOUNT:")})
        assertTrue(ids.containsAll(setOf("GOOGLE:links","PRIVACY:blocked","PRIVACY:privacy","ALL:linked","PRIVACY:receipts","PRIVACY:visualmask","MEDIA:downloads","ALERTS:readpopup","UPDATES:backup","UPDATES:restore")))
    }
    @Test fun popupPositionIsHiddenWhenOffAndRetainedWhenEnabled() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        var scope by mutableStateOf(ReadPopupScope.OFF)
        var position by mutableStateOf(ReadPopupPosition.TOP)
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.LIGHT,assetManager=LocalContext.current.assets) {
            CajuzReadPopupPanel(scope,position,{scope=it},{position=it},{})
        } }
        ui.onNodeWithTag("read-popup-position").assertDoesNotExist()
        ui.onNodeWithTag("read-popup-scope-BOTH").performClick()
        ui.onNodeWithTag("read-popup-position-TOP").assertIsSelected()
        ui.onNodeWithTag("cajuz-expanded-sheet").captureRoboImage("build/outputs/roborazzi/cajuz_settings_read_popup_light.png")
        ui.onNodeWithTag("read-popup-position-BOTTOM").performClick()
        ui.onNodeWithTag("read-popup-scope-OFF").performClick()
        ui.runOnIdle { assertEquals(ReadPopupPosition.BOTTOM,position) }
        ui.onNodeWithTag("read-popup-position").assertDoesNotExist()
    }

    @Test fun downloadsOnlyExposeNetworkChoicesWhileEnabled() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        var config by mutableStateOf(GlobalStealthConfig(autoDownloadEnabled=false))
        val original=Triple(config.autoDownloadMobileMask,config.autoDownloadWifiMask,config.autoDownloadRoamingMask)
        var network:AutoDownloadNetwork?=null
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.AMOLED,assetManager=LocalContext.current.assets) {
            CajuzMediaDownloadPanel(config,onEnabled={config=config.copy(autoDownloadEnabled=it)},onNetwork={network=it},onDismiss={})
        } }
        ui.onNodeWithText(appString(R.string.home_when_connected_on_wi_fi)).assertDoesNotExist()
        ui.onNodeWithTag("media-download-toggle").performClick()
        ui.onNodeWithText(appString(R.string.home_when_connected_on_wi_fi)).assertIsDisplayed().performClick()
        ui.onNodeWithTag("cajuz-expanded-sheet").captureRoboImage("build/outputs/roborazzi/cajuz_settings_download_dark.png")
        ui.onNodeWithTag("media-download-toggle").performClick()
        ui.onNodeWithText(appString(R.string.home_when_connected_on_wi_fi)).assertDoesNotExist()
        ui.runOnIdle {
            assertEquals(AutoDownloadNetwork.WIFI,network)
            assertEquals(original,Triple(config.autoDownloadMobileMask,config.autoDownloadWifiMask,config.autoDownloadRoamingMask))
        }
    }
    @Test fun backupAndRestoreStayDistinctExecutableChoices() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        val selected=mutableListOf<SettingsBackupMode>()
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.LIGHT,assetManager=LocalContext.current.assets) {
            CajuzBackupChoicePanel({selected.add(it)},{})
        } }
        ui.onNodeWithText(appString(R.string.settings_backup_row_title)).performClick()
        ui.onNodeWithText(appString(R.string.settings_restore_row_title)).performClick()
        ui.runOnIdle { assertEquals(listOf(SettingsBackupMode.BACKUP,SettingsBackupMode.RESTORE),selected) }
    }
}
