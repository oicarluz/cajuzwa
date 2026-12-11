package com.wa.beastclient.ui.navigation

/** Use the two-pane layout only when the actual app window has enough space. */
internal fun useDesktopLayout(widthDp: Float): Boolean = widthDp.isFinite() && widthDp >= 1000f
