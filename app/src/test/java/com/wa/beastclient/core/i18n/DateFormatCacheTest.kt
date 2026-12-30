package com.wa.beastclient.core.i18n

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

class DateFormatCacheTest {

    private lateinit var savedZone: TimeZone
    private lateinit var savedLocale: Locale

    @Before
    fun save() {
        savedZone = TimeZone.getDefault()
        savedLocale = Locale.getDefault()
    }

    @After
    fun restore() {
        TimeZone.setDefault(savedZone)
        Locale.setDefault(savedLocale)
    }

    @Test
    fun formatsLikeAFreshFormatter() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Karachi"))
        val ts = 1_764_700_000_000L
        for (pattern in listOf("h:mm a", "HH:mm:ss", "EEE", "MMMM d, yyyy", "EEEE, d MMM")) {
            for (locale in listOf(Locale.US, Locale.FRANCE, Locale.forLanguageTag("ar"), Locale.forLanguageTag("tr"))) {
                val expected = SimpleDateFormat(pattern, locale).format(Date(ts))
                assertEquals("$pattern / $locale", expected, DateFormatCache.format(pattern, ts, locale))
            }
        }
    }

    @Test
    fun reusesTheSameFormatter() {
        assertSame(DateFormatCache.get("h:mm a", Locale.US), DateFormatCache.get("h:mm a", Locale.US))
    }

    @Test
    fun followsTimeZoneChanges() {
        val ts = 1_764_700_000_000L
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        val utc = DateFormatCache.get("HH:mm", Locale.US)
        val utcText = DateFormatCache.format("HH:mm", ts, Locale.US)

        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Karachi"))
        assertNotSame(utc, DateFormatCache.get("HH:mm", Locale.US))
        val pkText = DateFormatCache.format("HH:mm", ts, Locale.US)

        // Karachi is UTC+5 all year.
        val utcHour = utcText.substringBefore(":").toInt()
        val pkHour = pkText.substringBefore(":").toInt()
        assertEquals((utcHour + 5) % 24, pkHour)
    }

    @Test
    fun brazilianChatFormatsUse24HourAndDayFirst() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        // Dec 10, 2026, 15:12:09 UTC. An Android system 12-hour preference must
        // not introduce AM/PM into the app's Brazilian UI.
        val stamp = java.time.Instant.parse("2026-12-10T15:12:09Z").toEpochMilli()
        val ptBR = Locale.forLanguageTag("pt-BR")
        assertEquals("15:12", DateFormatCache.formatChatClock(stamp, false, false, ptBR))
        assertEquals("15:12:09", DateFormatCache.formatChatClock(stamp, true, false, ptBR))
        assertEquals("10/12/2026", DateFormatCache.formatChatShortDate(stamp, ptBR))
        assertEquals("10 de dezembro de 2026", DateFormatCache.formatChatLongDate(stamp, ptBR))
        assertEquals("10/12", DateFormatCache.formatChatDayMonth(stamp, ptBR))

        // Exercise the functions used by the list, call history, bubbles and Feed.
        Locale.setDefault(ptBR)
        assertEquals("15:12", com.wa.beastclient.ui.components.formatMessageClock(stamp, false, false))
        assertEquals("15:12", com.wa.beastclient.ui.components.formatChatListTime(
            stamp, nowMs = stamp + 600_000L, includeSeconds = false, use24Hour = false
        ))
        assertEquals("10/12/2026", com.wa.beastclient.ui.components.formatChatListTime(
            stamp, nowMs = stamp + 8 * 86_400_000L, includeSeconds = false, use24Hour = false
        ))

        // A timezone change must only change the rendered time, not stored timestamps.
        TimeZone.setDefault(TimeZone.getTimeZone("America/Belem"))
        assertEquals("12:12", DateFormatCache.formatChatClock(stamp, false, false, ptBR))
    }

    @Test
    fun otherLocalesRespectClockAndDateConventions() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        val stamp = java.time.Instant.parse("2026-12-10T15:12:09Z").toEpochMilli()
        assertEquals("3:12 PM", DateFormatCache.formatChatClock(stamp, false, false, Locale.US))
        assertEquals("15:12", DateFormatCache.formatChatClock(stamp, false, true, Locale.US))
        assertEquals("December 10, 2026", DateFormatCache.formatChatLongDate(stamp, Locale.US))
        val formatter = java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, Locale.FRANCE)
        assertEquals(formatter.format(Date(stamp)), DateFormatCache.formatChatShortDate(stamp, Locale.FRANCE))
        assertEquals("", DateFormatCache.formatChatClock(0L, false, false, Locale.US))
    }

    @Test
    fun followsLanguageChanges() {
        val ts = 1_764_700_000_000L
        assertEquals(
            SimpleDateFormat("MMMM", Locale.FRANCE).format(Date(ts)),
            DateFormatCache.format("MMMM", ts, Locale.FRANCE)
        )
        assertEquals(
            SimpleDateFormat("MMMM", Locale.US).format(Date(ts)),
            DateFormatCache.format("MMMM", ts, Locale.US)
        )
    }
}
