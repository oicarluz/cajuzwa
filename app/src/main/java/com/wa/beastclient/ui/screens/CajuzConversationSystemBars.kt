package com.wa.beastclient.ui.screens

import android.graphics.Color
import android.os.Build
import android.view.Window

/**
 * While the conversation owns the main activity, let Android draw its navigation
 * icons over the actual scrolling content, including the three-button mode.
 * Restore the prior system bar policy as soon as the chat route is left.
 * Never touches the screenshot/recents security flags or navigation gestures.
 */
@Suppress("DEPRECATION")
internal fun Window.beginCajuzConversationNavigation(): () -> Unit {
    val previousColor = navigationBarColor
    val previousContrast = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isNavigationBarContrastEnforced else null
    navigationBarColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isNavigationBarContrastEnforced = false
    return {
        navigationBarColor = previousColor
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && previousContrast != null) {
            isNavigationBarContrastEnforced = previousContrast
        }
    }
}
