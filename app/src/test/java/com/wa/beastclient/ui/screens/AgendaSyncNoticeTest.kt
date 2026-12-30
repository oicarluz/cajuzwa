package com.wa.beastclient.ui.screens
import org.junit.Assert.*
import org.junit.Test
class AgendaSyncNoticeTest {
    @Test fun manualRefreshWaitsForGoogleOnly() {
        val started = AgendaSyncAttempt(1)
        assertFalse(started.finished)
        assertFalse(started.confirmed)
        assertTrue(started.copy(google = AgendaSyncResult.SUCCESS).confirmed)
    }
    @Test fun failuresAndNoSourceCannotShowSuccess() {
        val attempt = AgendaSyncAttempt(2)
        assertFalse(attempt.copy(google = AgendaSyncResult.FAILURE).confirmed)
        assertFalse(attempt.copy(google = AgendaSyncResult.NO_SOURCE).confirmed)
    }
}
