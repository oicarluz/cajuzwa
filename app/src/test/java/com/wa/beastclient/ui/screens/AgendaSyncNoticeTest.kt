package com.wa.beastclient.ui.screens

import com.wa.beastclient.domain.agenda.CajuzCalendarFeed
import com.wa.beastclient.domain.agenda.CajuzCalendarOutcome
import com.wa.beastclient.domain.agenda.CajuzCalendarSubscription
import com.wa.beastclient.domain.agenda.IcalProblem
import org.junit.Assert.*
import org.junit.Test

class AgendaSyncNoticeTest {
    @Test fun manualRefreshWaitsForBothSources() {
        val started = AgendaSyncAttempt(1)
        assertFalse(started.finished)
        assertFalse(started.copy(ical = AgendaSyncResult.SUCCESS).confirmed)
        assertFalse(started.copy(google = AgendaSyncResult.SUCCESS).confirmed)
        assertTrue(started.copy(ical = AgendaSyncResult.SUCCESS, google = AgendaSyncResult.SUCCESS).confirmed)
        assertTrue(started.copy(ical = AgendaSyncResult.SUCCESS, google = AgendaSyncResult.NO_SOURCE).confirmed)
        assertTrue(started.copy(ical = AgendaSyncResult.NO_SOURCE, google = AgendaSyncResult.SUCCESS).confirmed)
    }

    @Test fun failuresAndNoSourceCannotShowSuccess() {
        val attempt = AgendaSyncAttempt(2)
        for (a in AgendaSyncResult.entries) {
            assertFalse(attempt.copy(ical = AgendaSyncResult.FAILURE, google = a).confirmed)
            assertFalse(attempt.copy(ical = a, google = AgendaSyncResult.FAILURE).confirmed)
        }
        assertFalse(attempt.copy(ical = AgendaSyncResult.NO_SOURCE, google = AgendaSyncResult.NO_SOURCE).confirmed)
    }

    @Test fun cachedFailureOrMissingFeedDoesNotConfirmEvenWhenOtherCalendarSucceeds() {
        val one = CajuzCalendarSubscription("one", "One", "https://example.invalid/one")
        val two = CajuzCalendarSubscription("two", "Two", "https://example.invalid/two")
        val empty = CajuzCalendarFeed(emptyList())
        val first = CajuzCalendarOutcome(one, empty)
        assertEquals(AgendaSyncResult.SUCCESS, agendaIcalSyncResult(listOf(first), null))
        assertEquals(AgendaSyncResult.FAILURE, agendaIcalSyncResult(listOf(first), "two"))
        assertEquals(AgendaSyncResult.NO_SOURCE, agendaIcalSyncResult(emptyList(), null))
        assertEquals(AgendaSyncResult.FAILURE, agendaIcalSyncResult(listOf(first, CajuzCalendarOutcome(two, empty, IcalProblem.NETWORK)), null))
        assertEquals(AgendaSyncResult.FAILURE, agendaIcalSyncResult(listOf(first, CajuzCalendarOutcome(two, null)), null))
    }
}
