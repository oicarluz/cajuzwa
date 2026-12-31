package com.wa.beastclient.ui.screens

import android.app.Activity
import android.graphics.Color
import android.view.WindowManager
import com.wa.beastclient.ui.components.scrollEdgeFadeStops
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CajuzConversationSystemBarsTest {
    @Suppress("DEPRECATION")
    @Test fun conversationUsesTransparentSystemBarAndRestoresWindowWithoutChangingSecurity() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val window = controller.get().window
        window.navigationBarColor = Color.BLACK
        window.isNavigationBarContrastEnforced = true
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val flags = window.attributes.flags
        val originalColor = window.navigationBarColor
        val restore = window.beginCajuzConversationNavigation()
        assertEquals(Color.TRANSPARENT, window.navigationBarColor)
        assertFalse(window.isNavigationBarContrastEnforced)
        assertEquals(flags, window.attributes.flags)
        assertTrue(window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        restore()
        assertTrue(window.isNavigationBarContrastEnforced)
        assertEquals(originalColor, window.navigationBarColor)
        assertEquals(flags, window.attributes.flags)
        controller.pause().stop().destroy()
    }

    @Test fun hiddenKeyboardResidualInsetDoesNotCropSystemBar() {
        assertEquals(0, cajuzEffectiveImeBottomPx(48, 48, false))
        assertEquals(0, cajuzEffectiveImeBottomPx(24, 48, false))
        assertEquals(0, cajuzEffectiveImeBottomPx(0, 48, false))
        assertEquals(260, cajuzEffectiveImeBottomPx(260, 48, true))
        assertEquals(130, cajuzEffectiveImeBottomPx(130, 48, false))
        assertEquals(40, cajuzEffectiveImeBottomPx(40, 48, true))
    }

    @Test fun conversationFadeKeepsBottomOpaqueWhileOtherScreensRetainFade() {
        val conversation = scrollEdgeFadeStops(860f, 56f, 0f, 14f, fadeBottom = false)
        assertEquals(1f to 1f, conversation.last())
        assertEquals(0f, conversation.first().second, 0f)
        assertEquals(1f to 0f, scrollEdgeFadeStops(860f, 56f, 0f, 14f).last())
    }
}
