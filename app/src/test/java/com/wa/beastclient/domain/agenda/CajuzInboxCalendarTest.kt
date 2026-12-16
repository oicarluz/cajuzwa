package com.wa.beastclient.domain.agenda

import com.wa.beastclient.domain.cfs.CfsError
import com.wa.beastclient.domain.cfs.CfsResult
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class CajuzInboxCalendarTest {
    private val day = LocalDateTime.parse("2026-12-15T00:00:00")

    @Test fun upcomingSkipsEndedEventsButKeepsNoEndAndFutureEvents() {
        val ended = item("ended", 8, 10)
        val ongoing = item("ongoing", -1, 11)
        val noEnd = item("no-end", 8, null)
        val future = item("future", 25, 26)
        val oldNoEnd = item("old", -4, null)
        val events = listOf(ended, ongoing, noEnd, future, oldNoEnd)
        assertEquals(listOf(ongoing, noEnd, future), upcomingCalendarEvents(events, day.plusHours(10)))
        assertEquals(listOf(future), upcomingCalendarEvents(events, day.plusDays(1)))
    }

    @Test fun temporarySiteOutageRetainsEventsButRevokedAccessAndEmptyRefreshClearThem() {
        val events = listOf(item("site", 8, 10))
        assertEquals(events, updateInboxSiteEvents(events, CfsResult.Error(CfsError.NETWORK)))
        assertEquals(events, updateInboxSiteEvents(events, CfsResult.Error(CfsError.SERVER)))
        for (error in listOf(CfsError.UNAUTHORIZED, CfsError.FORBIDDEN, CfsError.NOT_FOUND,
            CfsError.INVALID_CONNECTION, CfsError.REDIRECT)) {
            assertEquals(emptyList<CajuzCalendarEvent>(), updateInboxSiteEvents(events, CfsResult.Error(error)))
        }
        assertEquals(emptyList<CajuzCalendarEvent>(), updateInboxSiteEvents(events, CfsResult.Ok(CajuzCalendarFeed(emptyList()))))
        val replacement = listOf(item("new", 10, 12))
        assertEquals(replacement, updateInboxSiteEvents(events, CfsResult.Ok(CajuzCalendarFeed(replacement))))
        assertEquals(emptyList<CajuzCalendarEvent>(), inboxCalendarEvents(events, day.plusHours(10)))
    }

    @Test fun showsTodaysUpcomingAndOngoingEventsButNotPastOrTomorrow() {
        val events = listOf(item("tomorrow", 24, 25), item("ongoing", 7, 10),
            item("expired", 6, 8), item("upcoming", 15, 17), item("yesterday", -4, -2))
        assertEquals(listOf("ongoing", "upcoming"), inboxCalendarEvents(events, day.plusHours(8)).map { it.id })
    }

    @Test fun eventsWithoutAnEndLastUntilMidnight() {
        val event = item("no-end", 9, null)
        assertEquals(listOf(event), inboxCalendarEvents(listOf(event), day.plusHours(23).plusMinutes(59)))
        assertEquals(emptyList<CajuzCalendarEvent>(), inboxCalendarEvents(listOf(event), day.plusDays(1)))
    }

    @Test fun spansMidnightWithoutLosingOngoingEventsAndTreatsEndAsExclusive() {
        val late = item("late", -1, 1)
        val allDay = item("all-day", -24, 48).copy(allDay = true)
        val endedAtMidnight = item("end-midnight", -24, 0).copy(allDay = true)
        val events = listOf(late, allDay, endedAtMidnight)
        assertEquals(listOf(allDay, late), inboxCalendarEvents(events, day))
        assertEquals(listOf(allDay), inboxCalendarEvents(events, day.plusHours(1)))
        assertEquals(emptyList<CajuzCalendarEvent>(), inboxCalendarEvents(events, day.plusDays(2)))
    }

    @Test fun sameEventIdOnDifferentCalendarsRemainsDistinct() {
        val first = item("uid", 9, null).copy(calendarId = "one")
        val second = first.copy(calendarId = "two")
        assertEquals(listOf(first, second), inboxCalendarEvents(listOf(first, first, second), day))
    }

    private fun item(id: String, start: Long, end: Long?) = CajuzCalendarEvent(
        id, id, "", "", day.plusHours(start), end?.let(day::plusHours), false,
    )
}
