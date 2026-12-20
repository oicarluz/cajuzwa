package com.wa.beastclient.domain.accounts

internal const val OFFICIAL_WHATSAPP_REMINDER_PREFS = "carluz_official_whatsapp_reminder"
internal const val OFFICIAL_WHATSAPP_REMINDER_INTERVAL_MS = 10L * 24L * 60L * 60L * 1000L
internal const val OFFICIAL_WHATSAPP_OPEN_CONFIRM_WINDOW_MS = 5_000L

internal fun officialWhatsAppReminderDue(anchorMillis: Long, nowMillis: Long): Boolean =
    anchorMillis > 0 && nowMillis >= anchorMillis &&
        nowMillis - anchorMillis >= OFFICIAL_WHATSAPP_REMINDER_INTERVAL_MS

// Android only reports the launch being accepted and our activity being paused. We do not
// inspect the other application's screen, account, sessions, or usage history.
internal fun officialWhatsAppHandoffAccepted(
    acceptedRequestAtElapsed: Long?,
    pauseAtElapsed: Long,
    sameAccount: Boolean,
): Boolean = sameAccount && acceptedRequestAtElapsed != null &&
    pauseAtElapsed >= acceptedRequestAtElapsed &&
    pauseAtElapsed - acceptedRequestAtElapsed <= OFFICIAL_WHATSAPP_OPEN_CONFIRM_WINDOW_MS
