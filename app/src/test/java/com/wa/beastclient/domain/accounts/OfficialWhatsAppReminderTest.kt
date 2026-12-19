package com.wa.beastclient.domain.accounts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialWhatsAppReminderTest {
    @Test fun dueAfterExactlyTenDays() {
        val start = 1_750_000_000_000L
        val due = start + OFFICIAL_WHATSAPP_REMINDER_INTERVAL_MS
        assertFalse(officialWhatsAppReminderDue(0, due))
        assertFalse(officialWhatsAppReminderDue(start, start - 1))
        assertFalse(officialWhatsAppReminderDue(start, due - 1))
        assertTrue(officialWhatsAppReminderDue(start, due))
        assertTrue(officialWhatsAppReminderDue(start, due + OFFICIAL_WHATSAPP_REMINDER_INTERVAL_MS))
        assertFalse(officialWhatsAppReminderDue(due, due + 1))
    }

    @Test fun onlyRecentSuccessfulLaunchForSameAccountClearsReminder() {
        assertFalse(officialWhatsAppHandoffAccepted(null, 900, true))
        assertFalse(officialWhatsAppHandoffAccepted(1_000, 900, true))
        assertFalse(officialWhatsAppHandoffAccepted(1_000, 1_100, false))
        assertFalse(officialWhatsAppHandoffAccepted(1_000, 6_001, true))
        assertTrue(officialWhatsAppHandoffAccepted(1_000, 1_100, true))
    }
}
