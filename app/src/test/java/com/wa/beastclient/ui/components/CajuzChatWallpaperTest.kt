package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.domain.stealth.ChatWallpaperOverride
import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppAccentColor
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
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp")
class CajuzChatWallpaperTest {
    @get:Rule val ui = createComposeRule()

    @Test fun legacyGlobalIsRetainedButThemeIsDefault() {
        val explicit = ChatWallpaperOverride(uri = "preset:warm_sand", dim = .4f, scale = 1.8f)
        val cfg = GlobalStealthConfig(
            chatWallpaperUri = "file:/saved.jpg",
            chatWallpaperDim = .36f,
            chatWallpaperScale = 1.6f,
            perChatWallpapers = mapOf("contact" to explicit)
        )
        assertTrue(cfg.chatWallpaperFollowTheme)
        assertEquals("", StealthMatrixManager.resolveChatWallpaper("other", cfg = cfg).uri)
        assertFalse(StealthMatrixManager.resolveChatWallpaper("other", cfg = cfg).showDoodle)
        assertEquals(explicit, StealthMatrixManager.resolveChatWallpaper("contact", cfg = cfg))
        val restored = StealthMatrixManager.resolveChatWallpaper("other", cfg = cfg.copy(chatWallpaperFollowTheme = false))
        assertEquals("file:/saved.jpg", restored.uri)
        assertEquals(.36f, restored.dim)
        assertEquals(1.6f, restored.scale)
        assertEquals("file:/saved.jpg", cfg.chatWallpaperUri)
    }

    @Test fun centerIsUntintedAndEdgesAdapt() {
        val center = Color(0xffe5ebef)
        val blue = cajuzChatBackgroundStops(center, Color.Blue, false)
        val green = cajuzChatBackgroundStops(center, Color.Green, false)
        assertEquals(listOf(0f, .16f, .84f, 1f), blue.map { it.first })
        assertEquals(center, blue[1].second)
        assertEquals(center, blue[2].second)
        assertNotEquals(blue[0].second, green[0].second)
        assertEquals(blue[0].second, blue[3].second)
        assertEquals(Color.Black, cajuzChatBackgroundStops(Color.Black, Color.Blue, true)[1].second)
    }

    @Test fun realLightCanvas() = checkRender(WuppThemeMode.LIGHT, "light")
    @Test fun realDarkCanvas() = checkRender(WuppThemeMode.AMOLED, "dark")

    private fun checkRender(mode: WuppThemeMode, name: String) {
        var center = Color.Unspecified
        ui.setContent {
            WuppTheme(themeMode = mode, accentColor = WuppAccentColor.OCEAN, assetManager = LocalContext.current.assets) {
                val canvas = LocalWaColors.current.chatCanvas
                SideEffect { center = canvas }
                DoodleBackground(
                    wallpaperUriOverride = "",
                    showDoodleOverride = false,
                    modifier = Modifier.fillMaxSize().testTag("chat-wallpaper")
                ) {}
            }
        }
        ui.waitForIdle()
        val node = ui.onNodeWithTag("chat-wallpaper")
        val image = node.captureToImage().toPixelMap()
        val x = image.width / 2
        val y = image.height / 2
        assertEquals(center.toArgb(), image[x, y].toArgb())
        assertEquals(center.toArgb(), image[x, image.height / 3].toArgb())
        assertNotEquals(center.toArgb(), image[x, image.height / 20].toArgb())
        assertNotEquals(center.toArgb(), image[x, image.height * 19 / 20].toArgb())
        node.captureRoboImage("build/outputs/roborazzi/cajuz_conversation_wallpaper_$name.png")
    }
}
