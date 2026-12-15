package com.wa.beastclient.ui.screens

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.wa.beastclient.R
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.theme.WuppClockFormat
import com.wa.beastclient.ui.theme.WuppFontStyle
import com.wa.beastclient.ui.components.ThemeSelectorGrid
import com.wa.beastclient.ui.theme.WuppAccentColor
import com.wa.beastclient.ui.theme.WuppBubbleStyle
import com.wa.beastclient.ui.theme.WuppTickStyle
import com.wa.beastclient.ui.icons.WuppIconPack
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzLightThemeTest {
    @get:Rule val ui = createComposeRule()

    @Test fun legacyThemesLoadAsLightWithoutResettingOtherPreferences() {
        val prefs = RuntimeEnvironment.getApplication()
            .getSharedPreferences("cajuz-theme-regression", Context.MODE_PRIVATE)
        for (old in WuppThemeMode.entries + listOf(null)) {
            prefs.edit().clear()
                .putString("app_theme_mode", old?.storageKey)
                .putBoolean("dark_theme", true)
                .putString("clock_format_mode", "24h")
                .putBoolean("use_system_font", true)
                .putString("font_style", "custom")
                .putBoolean("classic_whatsapp_look", true)
                .putString("emoji_style", "apple")
                .putBoolean("composer_swap_camera_attach", true)
                .putBoolean("confirm_sticker_send", true)
                .putInt("sticker_size_dp", 130)
                .putBoolean("hide_home_camera_shortcut", true)
                .putBoolean("hide_stealth_status_badges", true)
                .putBoolean("separate_channels_tab", false)
                .putBoolean("hide_channels", true)
                .putBoolean("local_contact_fallback_enabled", false)
                .putBoolean("prefer_phonebook_contact_names", true)
                .putBoolean("chat_preview_on_long_press", true)
                .putBoolean("show_seconds_timestamps", true)
                .putBoolean("pure_black_oled", true)
                .putString("icon_pack", "outline")
                .putString("tick_style", "dots")
                .putString("bubble_style", "square")
                .putString("quick_reaction_emojis_json", "[\"🎉\"]")
                .putString("app_accent_color", WuppAccentColor.OCEAN.storageKey)
                .putBoolean("dynamic_material_you", true)
                .putBoolean("status_auto_advance", false)
                .putBoolean("always_show_contact_bio", false)
                .putString("smooth_mode", "off")
                .putBoolean("high_refresh_rate", false)
                .putBoolean("compact_chat_rows", true)
                .putInt("bubble_corner_radius_dp", 19)
                .putString("home_wallpaper_uri", "file:/example.jpg")
                .commit()
            val result = StealthMatrixManager.readConfigFromPrefs(prefs, 0L)
            assertEquals(WuppThemeMode.LIGHT, result.themeMode)
            assertEquals(WuppFontStyle.ROBO_CLEAN, result.fontStyle)
            assertFalse(result.useSystemFont)
            assertEquals("system", result.emojiStyle)
            assertFalse(result.classicFlatLook)
            assertFalse(result.composerSwapCameraAndAttach)
            assertFalse(result.confirmStickerSend)
            assertEquals(130, result.stickerSizeDp)
            assertEquals(WuppClockFormat.SYSTEM, result.clockFormat)
            assertFalse(result.hideHomeCameraShortcut)
            assertFalse(result.hideStealthStatusBadges)
            assertTrue(result.separateChannelsTab)
            assertFalse(result.hideChannels)
            assertFalse(result.localContactFallbackEnabled)
            assertTrue(result.preferPhonebookContactNames)
            assertFalse(result.chatPreviewOnLongPress)
            assertFalse(result.showSecondsInTimestamps)
            assertEquals(WuppIconPack.CLASSIC, result.iconPack)
            assertEquals(WuppTickStyle.CLASSIC, result.tickStyle)
            assertEquals(WuppBubbleStyle.STACK, result.bubbleStyle)
            assertEquals(listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "😊"), result.quickReactionEmojis)
            assertEquals(WuppAccentColor.OCEAN, result.accentColor)
            assertFalse(result.dynamicMaterialYou)
            assertTrue(result.statusAutoAdvance)
            assertTrue(result.alwaysShowContactBio)
            assertEquals("on", result.smoothMode)
            assertTrue(result.highRefreshRate)
            assertFalse(result.compactChatRows)
            assertEquals(19, result.bubbleCornerRadiusDp)
            assertEquals("file:/example.jpg", result.homeWallpaperUri)
        }
    }

    @Test fun fixedThemeAndMaterialYouAreNotListed() {
        val context = RuntimeEnvironment.getApplication()
        ui.setContent { ThemeSelectorGrid() }
        ui.onNodeWithText(context.getString(R.string.wupp_theme_mode_light_label)).assertDoesNotExist()
        ui.onNodeWithText(context.getString(R.string.ui_theme_picker_material_you_dynamic_colors)).assertDoesNotExist()
        ui.onNodeWithText(context.getString(R.string.theme_picker_typography, WuppFontStyle.ROBO_CLEAN.label)).assertDoesNotExist()
        for (mode in WuppThemeMode.entries - WuppThemeMode.LIGHT) {
            ui.onNodeWithText(context.getString(mode.labelRes)).assertDoesNotExist()
        }
        ui.onNodeWithText(context.getString(R.string.ui_theme_picker_pure_black_oled_mode))
            .assertDoesNotExist()
    }
}
