package com.wa.beastclient.ui.components

import android.app.Application
import android.content.pm.verify.domain.DomainVerificationUserState
import android.provider.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.core.links.*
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
class CajuzLinkSetupTest {
    @get:Rule val ui = createComposeRule()
    @Test fun masterSwitchOffMeansNoEnabledHosts() {
        val statuses=mapOf("wa.me" to DomainVerificationUserState.DOMAIN_STATE_SELECTED,
            "api.whatsapp.com" to DomainVerificationUserState.DOMAIN_STATE_VERIFIED,
            "chat.whatsapp.com" to DomainVerificationUserState.DOMAIN_STATE_NONE,
            "example.org" to DomainVerificationUserState.DOMAIN_STATE_VERIFIED)
        assertEquals(setOf("wa.me","api.whatsapp.com"),enabledWhatsAppHosts(true,statuses))
        assertTrue(enabledWhatsAppHosts(false,statuses).isEmpty())
        assertEquals(-1, LinkSetupSnapshot(null,emptyList()).enabledCount)
    }

    @Test fun nativeSettingsTargetsOnlyOwnOrKnownOfficialPackages() {
        val own="br.cajuz.messenger"
        val links=linkDefaultsIntents(own,"com.whatsapp",true)
        assertEquals(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,links.first().action)
        assertEquals("package:com.whatsapp",links.first().dataString)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,links.last().action)
        assertEquals("package:$own", linkDefaultsIntents(own,own,false).single().dataString)
        assertTrue(linkDefaultsIntents(own,"other.app",true).isEmpty())
    }

    @Test fun incompleteStatusOffersReleaseAndOwnSettingsThenReflectsCompletedState() {
        val own="br.cajuz.messenger"
        val initial=setOf("b.whatsapp.com","www.wa.me")
        var snapshot by mutableStateOf(LinkSetupSnapshot(initial,listOf(
            OfficialLinkApp("com.whatsapp",WhatsAppLinks.HOSTS-initial),
            OfficialLinkApp("com.whatsapp.w4b",emptySet()))))
        val opened=mutableListOf<String>()
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.LIGHT,assetManager=LocalContext.current.assets) {
            CajuzLinkSetupContent(snapshot,own,{}){opened.add(it)}
        } }
        ui.onNodeWithTag("carluz-link-count").assertTextContains("2 de 10", substring = true)
        ui.onNodeWithTag("carluz-link-release-com.whatsapp").assertExists()
        ui.onNodeWithTag("carluz-link-release-com.whatsapp.w4b").assertDoesNotExist()
        ui.onNodeWithTag("cajuz-expanded-sheet").captureRoboImage("build/outputs/roborazzi/cajuz_link_setup_light.png")
        ui.onNodeWithTag("carluz-link-release-com.whatsapp").performScrollTo().performClick()
        ui.onNodeWithTag("carluz-link-open-own").performClick()
        ui.runOnIdle {
            assertEquals(listOf("com.whatsapp",own),opened)
            snapshot=LinkSetupSnapshot(WhatsAppLinks.HOSTS,listOf(OfficialLinkApp("com.whatsapp",emptySet())))
        }
        ui.onNodeWithTag("carluz-link-release-com.whatsapp").assertDoesNotExist()
        ui.onNodeWithTag("carluz-link-open-own").assertExists()
    }
}
