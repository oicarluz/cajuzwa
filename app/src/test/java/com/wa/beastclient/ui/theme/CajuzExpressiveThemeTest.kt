package com.wa.beastclient.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test

class CajuzExpressiveThemeTest {
    @Test fun eachSupportedPaletteHasDistinctSurfacesAndReadableContent() {
        for (mode in listOf(WuppThemeMode.LIGHT, WuppThemeMode.AMOLED)) {
            for (accent in WuppAccentColor.carluzChoices) {
                val c = colorsForTheme(mode, accent)
                assertNotEquals(c.appSurface, c.elevatedBar)
                assertNotEquals(c.incomingBubble, c.outgoingBubble)
                for (surface in listOf(c.appSurface, c.chatCanvas, c.elevatedBar, c.incomingBubble, c.outgoingBubble, c.pillInactiveBg)) {
                    assertTrue("$mode $accent primary on $surface", paletteContrast(c.textPrimary, surface) >= 4.5f)
                }
                for (surface in listOf(c.appSurface, c.elevatedBar, c.incomingBubble, c.pillInactiveBg)) {
                    assertTrue("$mode $accent secondary on $surface", paletteContrast(c.textSecondary, surface) >= 4.5f)
                }
                assertTrue(paletteContrast(c.pillActiveText, c.pillActiveBg) >= 4.5f)
                val m = buildWuppMaterialColorScheme(c, mode, false, null)
                assertEquals(c.appSurface, m.surface)
                assertEquals(c.pillActiveBg, m.primaryContainer)
                assertEquals(c.pillActiveText, m.onPrimaryContainer)
                assertEquals(c.textPrimary, m.onSurface)
            }
        }
    }

    @Test fun conversationSurfacesRemainMutedAndReadableInEveryTheme() {
        for (mode in listOf(WuppThemeMode.LIGHT, WuppThemeMode.AMOLED)) {
            for (accent in WuppAccentColor.carluzChoices) {
                val c = colorsForTheme(mode, accent)
                val row = com.wa.beastclient.ui.screens.cajuzConversationListSurface(c)
                val tab = com.wa.beastclient.ui.screens.cajuzConversationSegmentSurface(c)
                assertNotEquals(c.appSurface, row)
                assertNotEquals(row, tab)
                assertTrue(paletteContrast(c.textPrimary, row) >= 4.5f)
                assertTrue(paletteContrast(c.textSecondary, row) >= 4.5f)
                assertTrue(paletteContrast(c.textPrimary, tab) >= 4.5f)
                assertTrue(paletteContrast(c.accentGreen, c.appSurface) >= 4.5f)
            }
        }
    }

    @Test fun groupSenderNamesKeepContrastAcrossAccentsAndThemes() {
        for (mode in listOf(WuppThemeMode.LIGHT, WuppThemeMode.AMOLED)) {
            for (accent in WuppAccentColor.carluzChoices) {
                val c = colorsForTheme(mode, accent)
                for (key in listOf("A", "B", "C", "D", "E", "F")) {
                    for (surface in listOf(c.chatCanvas, c.incomingBubble)) {
                        val label = com.wa.beastclient.ui.screens.cajuzGroupSenderColor(key, c.isDark, c.textPrimary, surface)
                        assertTrue("$mode $accent $key", paletteContrast(label, surface) >= 4.5f)
                    }
                }
            }
        }
    }

    @Test fun defaultDarkIsTonalAndExplicitOledRemainsBlack() {
        assertNotEquals(Color.Black, colorsForTheme(WuppThemeMode.AMOLED).appSurface)
        assertEquals(Color.Black, colorsForTheme(WuppThemeMode.AMOLED, pureBlackOled = true).appSurface)
    }
}
