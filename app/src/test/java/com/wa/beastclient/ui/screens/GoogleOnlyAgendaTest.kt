package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.runtime.*
import java.time.LocalDate
import java.util.Locale
import com.wa.beastclient.domain.agenda.CajuzCalendarEvent
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.test.runTest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.agenda.inboxCalendarEvents
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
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

    @Test fun fiveDayStripSelectsAcrossMonth() {
        val today = LocalDate.of(2026, 12, 31)
        var selected by mutableStateOf(today)
        ui.setContent { AgendaFiveDays(selected, today, Locale.forLanguageTag("pt-BR")) { selected = it } }
        ui.onNodeWithTag("agenda-five-day-2026-12-31").assertIsSelected()
        ui.onNodeWithTag("agenda-five-day-2027-01-01").performClick()
        ui.onNodeWithTag("agenda-five-day-2027-01-01").assertIsSelected()
        ui.runOnIdle { assertEquals(LocalDate.of(2027, 1, 1), selected) }
        assertEquals((29..31).map { LocalDate.of(2026, 12, it) } +
            listOf(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 2)), agendaFiveDayWindow(today))
    }

    @Test fun expressiveEventEditorUsesDatePickersAndExplicitSave() {
        var saved: JSONObject? = null
        var dismissed = false
        val day = LocalDate.of(2026, 12, 30)
        ui.setContent {
            GoogleCalendarEditor(null, day, ZoneId.of("America/Maceio"), false,
                close = { dismissed = true }, commit = { _, fields, _ -> saved = fields })
        }
        ui.onNodeWithTag("agenda-event-editor").assertIsDisplayed()
        ui.onNodeWithTag("agenda-event-save").assertIsNotEnabled()
        ui.onNodeWithTag("agenda-event-title").performTextReplacement("Reunião")
        ui.onNodeWithTag("agenda-event-start-date").assertTextContains("30/12/2026")
        ui.onNodeWithTag("agenda-event-end-date").assertTextContains("30/12/2026")
        val groupBounds = ui.onNodeWithTag("agenda-event-schedule").getBoundsInRoot()
        val labelBounds = ui.onNodeWithTag("agenda-event-start-label").getBoundsInRoot()
        val startBounds = ui.onNodeWithTag("agenda-event-start-date").getBoundsInRoot()
        assertTrue(groupBounds.bottom - groupBounds.top <= 192.dp)
        assertTrue(labelBounds.right <= startBounds.left && labelBounds.top < startBounds.bottom && startBounds.top < labelBounds.bottom)
        ui.onNodeWithTag("agenda-event-start-date").performClick()
        ui.onNodeWithTag("agenda-event-date-picker").assertExists()
        ui.onNodeWithText("Cancelar").performClick()
        ui.onNodeWithTag("agenda-event-start-time").assertDoesNotExist()
        ui.onNodeWithTag("agenda-event-all-day").performClick()
        ui.onNodeWithTag("agenda-event-start-time").assertTextContains("09:00")
        ui.onNodeWithTag("agenda-event-end-time").assertTextContains("10:00")
        ui.onNodeWithTag("agenda-event-start-time").performClick()
        ui.onNodeWithTag("agenda-event-time-picker").assertExists()
        ui.onNodeWithText("Cancelar").performClick()
        ui.onNodeWithTag("agenda-event-all-day").performClick()
        ui.onNodeWithTag("agenda-event-start-time").assertDoesNotExist()
        ui.onNodeWithTag("agenda-event-save").performClick()
        ui.runOnIdle {
            assertFalse(dismissed)
            assertEquals("Reunião", saved?.getString("summary"))
            assertEquals("2026-12-30", saved?.getJSONObject("start")?.getString("date"))
            assertEquals("2026-12-31", saved?.getJSONObject("end")?.getString("date"))
        }
    }

    @Test fun calendarSelectorsPreserveTimezoneAndInclusiveEnd() {
        val day = LocalDate.of(2026, 12, 31)
        assertEquals(day, agendaPickerDate(agendaPickerMillis(day)))
        val allDay = AgendaEventSchedule(true, day, day.plusDays(1))
        assertEquals("2027-01-02", allDay.payload(ZoneId.of("America/Maceio")).second.getString("date"))
        val timed = AgendaEventSchedule(false, day, day, LocalTime.of(9, 30), LocalTime.of(10, 0))
        assertTrue(timed.valid(ZoneId.of("America/Maceio")))
        assertEquals("2026-12-31T09:30-03:00", timed.payload(ZoneId.of("America/Maceio")).first.getString("dateTime"))
        assertEquals("09:30", agendaTimeLabel(LocalTime.of(9, 30)))
        assertFalse(timed.copy(endTime = LocalTime.of(9, 30)).valid(ZoneId.of("America/Maceio")))
        assertFalse(allDay.copy(endDate = day.minusDays(1)).valid(ZoneId.of("America/Maceio")))
        val gap = AgendaEventSchedule(false, LocalDate.of(2026,3,8), LocalDate.of(2026,3,8), LocalTime.of(2,30), LocalTime.of(4,0))
        assertFalse(gap.valid(ZoneId.of("America/New_York")))
    }

    @Test fun allReadableCalendarsRetainSourceAndHandleOneFailure() = runTest {
        fun source(id: String, role: String, primary: Boolean = false) =
            JSONObject().put("id", id).put("summary", id).put("accessRole", role).put("primary", primary)
        val calendars = readableGoogleCalendars(listOf(
            source("personal", "owner", true), source("work", "owner"), source("holidays", "reader"),
            source("unreadable", "freeBusyReader"), source("hidden", "owner").put("hidden", true),
            source("work", "owner")
        ))
        assertEquals(listOf("personal", "work", "holidays"), calendars.map { it.id })
        assertEquals("personal", newEventDestination(calendars)?.id)
        assertFalse(calendars.last().owned)
        assertNull(newEventDestination(calendars.filterNot { it.primary }.plus(GoogleCalendarSource("other", "other", true, false))))
        val raw = JSONObject("""{"id":"same-event","summary":"Compromisso","start":{"dateTime":"2026-12-30T10:00:00Z"}}""")
        val reads = loadGoogleCalendarCollection(calendars) { calendar ->
            if (calendar.id == "holidays") throw java.io.IOException("fixture partial failure")
            listOf(raw)
        }
        assertEquals(1, reads.count { it.failed })
        val events = reads.flatMap { read -> read.rows.orEmpty().mapNotNull { googleOccurrence(it, ZoneOffset.UTC, read.source.pair) } }
        assertEquals(listOf("google:personal", "google:work"), events.map { it.calendarId })
        assertEquals(2, events.map(::agendaEventKey).distinct().size)
        assertEquals(2, reads.take(2).map { it.etagKey("same-event") }.distinct().size)
        assertEquals(2, inboxCalendarEvents(events, LocalDateTime.of(2026,12,30,9,0)).size)
    }

    @Test fun existingTimedEventCanBeRescheduledAndDraftSurvivesFailure() {
        val day = LocalDate.of(2026, 12, 31)
        val event = CajuzCalendarEvent("instance-1", "Original", "Sala", "Descrição",
            day.atTime(15, 30), day.plusDays(1).atTime(9, 15), false, "Pessoal", "google:calendar",
            recurringInstance = true)
        var failure by mutableStateOf<AgendaMutationFailure?>(null)
        var closed = false
        val ids = mutableListOf<String>()
        var saved: JSONObject? = null
        ui.setContent {
            GoogleCalendarEditor(event, day.minusDays(3), ZoneId.of("America/Maceio"), false,
                close = { closed = true }, commit = { id, fields, _ ->
                    ids.add(id); saved = fields; failure = AgendaMutationFailure.RETRY
                }, mutationFailure = failure)
        }
        ui.onNodeWithTag("agenda-event-start-date").assertTextContains("31/12/2026")
        ui.onNodeWithTag("agenda-event-end-date").assertTextContains("01/01/2027")
        ui.onNodeWithTag("agenda-event-start-time").assertTextContains("15:30")
        ui.onNodeWithTag("agenda-event-end-time").assertTextContains("09:15")
        ui.onNodeWithTag("agenda-event-start-date").performClick()
        ui.onNodeWithTag("agenda-event-date-picker").assertExists()
        ui.onNodeWithText("Cancelar").performClick()
        ui.onNodeWithTag("agenda-event-title").performTextReplacement("Rascunho preservado")
        ui.onNodeWithTag("agenda-event-all-day").performClick()
        ui.onNodeWithTag("agenda-event-save").performClick()
        ui.waitForIdle()
        ui.onNodeWithTag("agenda-event-editor").assertExists()
        ui.onNodeWithTag("agenda-event-title").assertTextContains("Rascunho preservado")
        ui.onNodeWithTag("agenda-event-start-time").assertDoesNotExist()
        ui.onNodeWithTag("agenda-event-save").assertIsEnabled().performClick()
        ui.runOnIdle {
            assertFalse(closed)
            assertEquals(2, ids.size)
            assertEquals(ids.first(), ids.last())
            assertEquals("Rascunho preservado", saved?.getString("summary"))
            assertEquals("2026-12-31", saved?.getJSONObject("start")?.getString("date"))
            assertEquals("2027-01-02", saved?.getJSONObject("end")?.getString("date"))
            assertFalse(saved!!.has("recurrence"))
            failure = AgendaMutationFailure.CONFLICT
        }
        ui.onNodeWithTag("agenda-event-conflict").assertExists()
        ui.onNodeWithTag("agenda-event-save").assertIsNotEnabled()
        ui.onNodeWithTag("agenda-event-title").assertTextContains("Rascunho preservado")
    }

    @Test fun existingAllDayKeepsInclusiveRangeAndUnchangedTextPatchOmitsDates() {
        val zone = ZoneId.of("America/Maceio")
        val day = LocalDate.of(2026, 12, 31)
        val raw = JSONObject("""{"id":"instance-2","recurringEventId":"series","summary":"Férias","start":{"date":"2026-12-31"},"end":{"date":"2027-01-03"}}""")
        val event = requireNotNull(googleOccurrence(raw, zone, "calendar" to "Pessoal"))
        assertTrue(event.recurringInstance)
        val schedule = agendaInitialSchedule(event, day.minusDays(2))
        assertEquals(day, schedule.startDate)
        assertEquals(LocalDate.of(2027,1,2), schedule.endDate)
        val unchanged = agendaEventFields(event, schedule, schedule, zone, "Atualizado", "", "")
        assertFalse(unchanged.has("start"))
        assertFalse(unchanged.has("end"))
        val moved = schedule.copy(startDate = day.plusDays(1), endDate = day.plusDays(3))
        val payload = agendaEventFields(event, schedule, moved, zone, "Atualizado", "", "")
        assertEquals("2027-01-01", payload.getJSONObject("start").getString("date"))
        assertEquals("2027-01-04", payload.getJSONObject("end").getString("date"))
        assertFalse(payload.has("recurrence"))
    }

    @Test fun dateTimeRetryComparisonAndMutationFailureAreSafe() = runTest {
        val wanted = JSONObject("""{"summary":"Reunião","location":"","description":"","start":{"dateTime":"2026-12-31T09:30-03:00"},"end":{"dateTime":"2026-12-31T10:00-03:00"}}""")
        val remote = JSONObject("""{"summary":"Reunião","start":{"dateTime":"2026-12-31T12:30:00Z"},"end":{"dateTime":"2026-12-31T13:00:00Z"}}""")
        assertTrue(agendaFieldsMatch(wanted, remote))
        remote.put("summary", "Outro título")
        assertFalse(agendaFieldsMatch(wanted, remote))
        assertEquals(AgendaMutationFailure.RETRY, attemptAgendaMutation { throw java.io.IOException("offline") })
        assertEquals(AgendaMutationFailure.CONFLICT, attemptAgendaMutation { throw GoogleApiError(412) })
        assertNull(attemptAgendaMutation { })
        var cancelled = false
        try { attemptAgendaMutation { throw kotlinx.coroutines.CancellationException("cancel") } }
        catch (_: kotlinx.coroutines.CancellationException) { cancelled = true }
        assertTrue(cancelled)
    }

    @Test fun unspecifiedGoogleEndRemainsUnspecifiedWhenEditingOnlyText() {
        val zone = ZoneOffset.UTC
        val raw = JSONObject("""{"id":"no-end","endTimeUnspecified":true,"summary":"Compromisso","start":{"dateTime":"2026-12-31T10:00:00Z"},"end":{"dateTime":"2026-12-31T11:00:00Z"}}""")
        val event = requireNotNull(googleOccurrence(raw, zone, "calendar" to "Agenda"))
        assertNull(event.end)
        val initial = agendaInitialSchedule(event, LocalDate.of(2026,12,31))
        val textOnly = agendaEventFields(event, initial, initial, zone, "Novo título", "", "")
        assertFalse(textOnly.has("end"))
        val timed = agendaEventFields(event, initial, initial.copy(endTime=LocalTime.of(12,0)), zone, "Novo título", "", "")
        assertFalse(timed.getBoolean("endTimeUnspecified"))
    }
}
