package com.wa.beastclient.ui.screens

import android.graphics.Color
import android.os.Build
import android.view.Window

/**
 * While the personal app owns the window, let Android draw its system
 * icons over the actual scrolling content, including the three-button mode.
 * Restore the prior system bar policy as soon as that window scope is left.
 * Never touches the screenshot/recents security flags or navigation gestures.
 */
@Suppress("DEPRECATION")
internal fun Window.beginCajuzConversationNavigation(): () -> Unit {
    val previousStatusColor = statusBarColor
    val previousStatusContrast = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isStatusBarContrastEnforced else null
    val previousColor = navigationBarColor
    val previousContrast = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) isNavigationBarContrastEnforced else null
    navigationBarColor = Color.TRANSPARENT
    statusBarColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isNavigationBarContrastEnforced = false
        isStatusBarContrastEnforced = false
    }
    return {
        navigationBarColor = previousColor
        statusBarColor = previousStatusColor
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && previousStatusContrast != null) {
            isStatusBarContrastEnforced = previousStatusContrast
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && previousContrast != null) {
            isNavigationBarContrastEnforced = previousContrast
        }
    }
}
