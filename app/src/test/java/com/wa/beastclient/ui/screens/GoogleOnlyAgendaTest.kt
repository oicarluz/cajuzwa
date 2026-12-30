package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.agenda.inboxCalendarEvents
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class GoogleOnlyAgendaTest {
    @get:Rule val ui = createComposeRule()

    @Test fun disconnectedAgendaOffersOnlyGoogleSettings() {
        var opened = 0
        ui.setContent {
            CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, accountScope = "fixture-no-calendar",
                nowOverride = LocalDateTime.of(2026, 12, 30, 9, 0),
                reducedMotion = true, onOpenGoogleProfile = { opened++ })
        }
        ui.onNodeWithTag("cajuz-agenda-body").assertExists()
        ui.onNodeWithTag("cajuz-ical-open-profile").assertDoesNotExist()
        ui.onNodeWithText("Nenhuma agenda conectada.").assertDoesNotExist()
        ui.onNodeWithText("Adicionar agenda").assertDoesNotExist()
        ui.onNodeWithTag("cajuz-agenda-add-event").performClick()
        ui.runOnIdle { assertEquals(1, opened) }
    }

    @Test fun googleInboxUsesSameEventConversionAndEndRule() {
        val day = LocalDateTime.of(2026, 12, 30, 9, 0)
        val raw = JSONObject("""{"id":"google-event","summary":"Reunião","start":{"dateTime":"2026-12-30T10:00:00Z"},"end":{"dateTime":"2026-12-30T11:00:00Z"}}""")
        val event = requireNotNull(googleOccurrence(raw, ZoneOffset.UTC, "test-calendar" to "Agenda Google"))
        assertEquals("google:test-calendar", event.calendarId)
        assertEquals(listOf(event), inboxCalendarEvents(listOf(event), day))
        assertTrue(inboxCalendarEvents(listOf(event), day.plusHours(2)).isEmpty())
        assertTrue(inboxCalendarEvents(listOf(event), day.plusDays(1)).isEmpty())
    }
}
