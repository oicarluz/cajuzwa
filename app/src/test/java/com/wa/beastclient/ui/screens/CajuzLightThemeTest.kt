package com.wa.beastclient.ui.screens

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.google.DriveNoteStyle
import com.wa.beastclient.ui.theme.CajuzAppearanceMode
import com.wa.beastclient.ui.theme.colorsForTheme
import com.wa.beastclient.ui.theme.paletteContrast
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
            assertEquals(WuppThemeMode.LIGHT, result.appearanceMode.resolve(systemDark = true))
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

    @Test fun onlyApprovedPalettesAndAppearanceModesAreAvailable() {
        val context = RuntimeEnvironment.getApplication()
        val accent = mutableStateOf(WuppAccentColor.DEFAULT)
        val mode = mutableStateOf(CajuzAppearanceMode.LIGHT)
        ui.setContent {
            ThemeSelectorGrid(
                selectedAccent = accent.value,
                onSelectAccent = { accent.value = it },
                appearanceMode = mode.value,
                onSelectAppearanceMode = { mode.value = it }
            )
        }
        val choices = listOf(WuppAccentColor.DEFAULT, WuppAccentColor.EMERALD, WuppAccentColor.OCEAN,
            WuppAccentColor.VIOLET, WuppAccentColor.ROSE, WuppAccentColor.AMBER, WuppAccentColor.CYAN)
        assertEquals(choices, WuppAccentColor.carluzChoices)
        ui.onNodeWithContentDescription(context.getString(WuppAccentColor.PINK.labelRes)).assertDoesNotExist()
        ui.onNodeWithContentDescription(context.getString(WuppAccentColor.OCEAN.labelRes)).performClick()
        ui.onNodeWithText(context.getString(CajuzAppearanceMode.DARK.labelRes)).performClick()
        ui.runOnIdle {
            assertEquals(CajuzAppearanceMode.DARK, mode.value)
            assertEquals(WuppAccentColor.OCEAN, accent.value)
        }
        ui.onNodeWithText(context.getString(CajuzAppearanceMode.LIGHT.labelRes)).assertExists()
        ui.onNodeWithText(context.getString(CajuzAppearanceMode.SYSTEM.labelRes)).assertExists()
        for (id in listOf(R.string.ui_theme_picker_outgoing_bubble_tint,
            R.string.ui_theme_picker_material_you_dynamic_colors, R.string.ui_theme_picker_pure_black_oled_mode)) {
            ui.onNodeWithText(context.getString(id)).assertDoesNotExist()
        }
    }

    @Test fun modePersistsIndependentlyAndFollowsBothSystemStates() {
        val prefs = RuntimeEnvironment.getApplication()
            .getSharedPreferences("carluz-mode-regression", Context.MODE_PRIVATE)
        for (mode in CajuzAppearanceMode.entries) {
            prefs.edit()
                .putString("carluz_appearance_mode", mode.storageKey)
                .putString("app_accent_color", "pink")
                .commit()
            val saved = StealthMatrixManager.readConfigFromPrefs(prefs, 0L)
            assertEquals(mode, saved.appearanceMode)
            assertEquals(WuppAccentColor.ROSE, saved.accentColor)
            assertEquals(mode == CajuzAppearanceMode.DARK,
                colorsForTheme(saved.appearanceMode.resolve(false), saved.accentColor).isDark)
            assertEquals(mode != CajuzAppearanceMode.LIGHT,
                colorsForTheme(saved.appearanceMode.resolve(true), saved.accentColor).isDark)
        }
    }

    @Test fun notesHeadingsTitlesAndChecklistUseDarkThemeInkNotInheritedBlack() {
        val context = RuntimeEnvironment.getApplication()
        val ink = Color(0xFFF5F7FA)
        val mutedInk = Color(0xFFBCC5D0)
        val dark = darkColorScheme(surface = Color(0xFF111418), onSurface = ink, onSurfaceVariant = mutedInk)
        ui.setContent {
            MaterialTheme(colorScheme = dark) {
                CompositionLocalProvider(LocalContentColor provides Color.Black) {
                    CajuzNotesWall(
                        notes = listOf(
                            CajuzWallNote("a", "Nota verde", "- [ ] Revisar", DriveNoteStyle(pinned = true, tone = "mint")),
                            CajuzWallNote("b", "Nota lilás", "Texto", DriveNoteStyle(tone = "lilac")),
                        ),
                        bottom = 0.dp, ready = true, busy = false, onNew = {}, onOpen = {},
                    )
                }
            }
        }
        for (label in listOf(
            context.getString(R.string.cajuz_wall_pinned), context.getString(R.string.cajuz_wall_title),
            "Nota verde", "Nota lilás", "Revisar",
        )) {
            val layouts = mutableListOf<TextLayoutResult>()
            ui.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(label, if (label == "Revisar") mutedInk else ink, layouts.single().layoutInput.style.color)
        }
    }

    @Test fun allFourteenVariantsHaveReadableAccentsAndOutgoingBubbles() {
        for (mode in listOf(WuppThemeMode.LIGHT, WuppThemeMode.AMOLED)) {
            val outgoing = WuppAccentColor.carluzChoices.map { accent ->
                val colors = colorsForTheme(mode, accent)
                for (surface in listOf(colors.appSurface, colors.elevatedBar)) {
                    assertTrue("$mode $accent accent", paletteContrast(colors.accentGreen, surface) >= 4.5f)
                    assertTrue("$mode $accent bright", paletteContrast(colors.brightGreen, surface) >= 4.5f)
                }
                assertTrue("$mode $accent pill", paletteContrast(colors.pillActiveText, colors.pillActiveBg) >= 4.5f)
                assertTrue("$mode $accent bubble", paletteContrast(colors.textPrimary, colors.outgoingBubble) >= 4.5f)
                colors.outgoingBubble
            }
            assertEquals(7, outgoing.toSet().size)
        }
    }
}
