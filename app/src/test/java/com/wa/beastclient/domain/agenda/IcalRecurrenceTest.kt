package com.wa.beastclient.domain.agenda

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IcalRecurrenceTest {
    private fun parse(vararg records: String, zone: ZoneId = ZoneOffset.UTC): CajuzCalendarFeed {
        val feed = "BEGIN:VCALENDAR\nVERSION:2.0\n" +
            records.joinToString("\n") { "BEGIN:VEVENT\n${it.trimIndent()}\nEND:VEVENT" } + "\nEND:VCALENDAR"
        return CajuzCalendarParser.parse(feed, zone, LocalDate.of(2026, 12, 15))
    }

    @Test fun expandsAnOldAnnualHolidayForFutureYears() {
        val feed = parse("""
            UID:jun
            DTSTART;VALUE=DATE:20240624
            RRULE:FREQ=YEARLY;BYMONTH=6;BYMONTHDAY=24
            SUMMARY:São João
        """)
        assertFalse(feed.incomplete)
        assertEquals(listOf("2026-06-24", "2027-06-24", "2028-06-24"), feed.events.map { it.start.toLocalDate().toString() })
        assertTrue(feed.events.all { it.allDay && it.end == it.start.plusDays(1) })
        assertEquals(3, feed.events.map { it.id }.toSet().size)
    }

    @Test fun honorsRepeatedExdateRdateAndCountWithoutReplacingSkippedOccurrences() {
        val feed = parse("""
            UID:weeks
            DTSTART:20261202T130000Z
            RRULE:FREQ=WEEKLY;COUNT=4
            EXDATE:20261209T130000Z
            EXDATE:20261216T130000Z
            RDATE:20261226T130000Z
            RDATE:20261227T130000Z
        """)
        assertFalse(feed.incomplete)
        assertEquals(listOf(2, 23, 26, 27), feed.events.map { it.start.dayOfMonth })
    }

    @Test fun overridesOriginalSlotAndSuppressesCanceledSlotWithoutStart() {
        val feed = parse("""
            UID:weeks
            DTSTART:20261202T130000Z
            RRULE:FREQ=WEEKLY;COUNT=3
            SUMMARY:Reunião
        """, """
            UID:weeks
            RECURRENCE-ID:20261209T130000Z
            DTSTART:20261210T140000Z
        """, """
            UID:weeks
            RECURRENCE-ID:20261216T130000Z
            STATUS:CANCELLED
        """)
        assertFalse(feed.incomplete)
        assertEquals(listOf(2, 10), feed.events.map { it.start.dayOfMonth })
        assertEquals("Reunião", feed.events.last().title)
        assertTrue(feed.events.last().id.endsWith("2026-12-09T13:00:00Z"))
    }

    @Test fun expandsInSourceZoneBeforeConvertingAndIncludesUntil() {
        val feed = parse("""
            UID:tz
            DTSTART;TZID=America/New_York:20260301T090000
            DTEND;TZID=America/New_York:20260301T100000
            RRULE:FREQ=WEEKLY;UNTIL=20260315T130000Z
        """, zone = ZoneId.of("America/Maceio"))
        assertFalse(feed.incomplete)
        assertEquals(listOf(11, 10, 10), feed.events.map { it.start.hour })
        assertEquals(listOf(12, 11, 11), feed.events.map { it.end?.hour })
    }

    @Test fun dailyAndMonthlyRulesHonorByDayIntervalAndPosition() {
        val feed = parse("""
            UID:monthly
            DTSTART;VALUE=DATE:20261030
            RRULE:FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=-1;COUNT=3
        """, """
            UID:daily
            DTSTART;VALUE=DATE:20261101
            RRULE:FREQ=DAILY;INTERVAL=2;COUNT=3
        """)
        assertFalse(feed.incomplete)
        assertEquals(listOf("2026-10-30", "2026-11-01", "2026-11-03", "2026-11-05", "2026-11-30", "2026-12-31"),
            feed.events.map { it.start.toLocalDate().toString() })
    }
    @Test fun identifiesRepeatedWallTimesByTheirDistinctInstants() {
        val feed = parse("""
            UID:fall-back
            DTSTART;TZID=America/New_York:20261101T013000
            RRULE:FREQ=YEARLY;COUNT=1
            RDATE:20261101T063000Z
            EXDATE:20261101T053000Z
        """, zone = ZoneId.of("America/New_York"))
        assertFalse(feed.incomplete)
        assertEquals(1, feed.events.size)
        assertTrue(feed.events.single().id.endsWith("2026-11-01T06:30:00Z"))
    }
}
