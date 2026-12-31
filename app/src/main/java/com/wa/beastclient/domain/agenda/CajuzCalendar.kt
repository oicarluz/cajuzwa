package com.wa.beastclient.domain.agenda

import java.time.LocalDate
import java.time.LocalDateTime

internal data class CajuzCalendarEvent(
    val id: String,
    val title: String,
    val location: String,
    val description: String,
    val start: LocalDateTime,
    val end: LocalDateTime?,
    val allDay: Boolean,
    val calendarName: String = "",
    val calendarId: String = "",
    val recurringInstance: Boolean = false,
    val cached: Boolean = false,
) {
    fun occursOn(day: LocalDate): Boolean =
        start.toLocalDate() <= day && (end?.let { it > day.atStartOfDay() } ?: (start.toLocalDate() == day))
}

/** Show sessions on every day they overlap, including before today's start time. */
internal fun inboxCalendarEvents(events: List<CajuzCalendarEvent>, now: LocalDateTime): List<CajuzCalendarEvent> =
    events.asSequence()
        .filter { it.occursOn(now.toLocalDate()) && (it.end == null || now < it.end) }
        .distinctBy { it.calendarId to it.id }
        .sortedWith(compareBy({ !it.allDay }, { it.start }, { it.title }, { it.calendarId }, { it.id }))
        .toList()

/** Keep ongoing and future events; a missing end does not expire today's event early. */
internal fun upcomingCalendarEvents(events: List<CajuzCalendarEvent>, now: LocalDateTime): List<CajuzCalendarEvent> =
    events.filter { event ->
        (event.start.toLocalDate() > now.toLocalDate() || event.occursOn(now.toLocalDate())) &&
            (event.end == null || now < event.end)
    }

internal fun nextCalendarEventToday(events: List<CajuzCalendarEvent>, now: LocalDateTime): CajuzCalendarEvent? =
    events.asSequence()
        .filter { !it.allDay && it.start.toLocalDate() == now.toLocalDate() && it.start >= now }
        .minWithOrNull(compareBy({ it.start }, { it.title }, { it.id }))

