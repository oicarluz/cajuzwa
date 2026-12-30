package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.domain.agenda.CajuzCalendarEvent
import com.wa.beastclient.ui.theme.*
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Production agenda components exercised using a synthetic calendar; no account or network. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class AgendaDisplayPolishTest(private val dark: Boolean, private val largeFont: Boolean) {
    @get:Rule val ui = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}_largeFont={1}")
        fun modes(): List<Array<Any>> = listOf(
            arrayOf<Any>(false, false), arrayOf<Any>(true, false), arrayOf<Any>(false, true)
        )
    }

    private val day = LocalDate.of(2026, 12, 30)
    private val allDay = CajuzCalendarEvent("range", "Projeto de fim de ano", "", "",
        day.minusDays(5).atStartOfDay(), day.plusDays(8).atStartOfDay(), true, "Trabalho", "work")
    private val timed = CajuzCalendarEvent("timed", "Reunião de planejamento", "", "",
        day.atTime(14, 30), day.atTime(15, 45), false, "Pessoal", "personal")

    @Test fun labelsUseBrazilianClockAndInclusiveAllDayRange() {
        assertEquals("14:30 – 15:45", agendaEventScheduleLabel(timed, day, "Dia inteiro"))
        assertEquals("30/12/2026 14:30 – 15:45", agendaEventScheduleLabel(timed, null, "Dia inteiro"))
        assertEquals("14:30", agendaEventScheduleLabel(timed.copy(end = null), day, "Dia inteiro"))
        assertEquals("25/12/2026 – 06/01/2027 · Dia inteiro", agendaEventScheduleLabel(allDay, day, "Dia inteiro"))
        assertEquals("Dia inteiro", agendaEventScheduleLabel(allDay.copy(
            start = day.atStartOfDay(), end = day.plusDays(1).atStartOfDay()), day, "Dia inteiro"))
        val overnight = timed.copy(start = day.atTime(23, 0), end = day.plusDays(1).atTime(1, 15))
        assertEquals("30/12/2026 23:00 – 31/12/2026 01:15", agendaEventScheduleLabel(overnight, day.plusDays(1), "Dia inteiro"))
    }

    @Test fun agendaDisplay() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        if (largeFont) RuntimeEnvironment.setFontScale(1.3f)
        val locale = Locale.forLanguageTag("pt-BR")
        var calendarSelected by mutableStateOf(true)
        var selected by mutableStateOf(day)
        var eventOpened by mutableStateOf("")
        val events = listOf(allDay, timed)
        val tints = mapOf("work" to Color(0xFF74BBA7), "personal" to Color(0xFF8BAEE2))
        ui.setContent {
            WuppTheme(
                themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                accentColor = WuppAccentColor.EMERALD,
                bubbleStyle = WuppBubbleStyle.STACK,
                use24HourFormat = true,
                assetManager = LocalContext.current.assets,
            ) {
                Column(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface).padding(top = 12.dp)) {
                    Text("Agenda", fontSize = 30.sp, color = LocalWaColors.current.textPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp))
                    AgendaSectionStrip(calendarSelected, true) { calendarSelected = it }
                    if (calendarSelected) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AgendaMonth(YearMonth.from(selected), selected, day, events, locale, tints,
                            onMonth = { selected = it.atDay(1) }, onDay = { selected = it })
                        AgendaFiveDays(selected, day, locale) { selected = it }
                        Text(brazilianDateLabel(selected.toString()), fontSize = WuppTextSize.Title,
                            color = LocalWaColors.current.textPrimary)
                        events.filter { it.occursOn(selected) }.forEach { event ->
                            AgendaEventCard(event, selected, tints.getValue(event.calendarId), showCalendar = true,
                                onClick = { eventOpened = event.id })
                        }
                    }
                }
            }
        }
        ui.onNodeWithText("Calendário").assertIsSelected()
        ui.onNodeWithTag("agenda-month-day-$day").assertIsSelected()
        ui.onNodeWithTag("agenda-five-day-$day").assertIsSelected()
        ui.onNodeWithText("14:30 – 15:45", useUnmergedTree = true).assertExists()
        ui.onNodeWithText("25/12/2026 – 06/01/2027 · Dia inteiro", useUnmergedTree = true).assertExists()
        ui.waitForIdle()
        val mode = if (largeFont) "large_font" else if (dark) "dark" else "light"
        ui.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_agenda_display_$mode.png")
        ui.onNodeWithTag("cajuz-agenda-event-range").performClick()
        ui.runOnIdle { assertEquals("range", eventOpened) }
        val next = day.plusDays(1)
        ui.onNodeWithTag("agenda-five-day-$next").performClick()
        ui.onNodeWithTag("agenda-month-day-$next").assertIsSelected()
        ui.onNodeWithTag("agenda-five-day-$next").assertIsSelected()
        ui.onNodeWithTag("cajuz-agenda-event-timed").assertDoesNotExist()
        ui.onNodeWithText("Kanban").performClick().assertIsSelected()
        ui.onNodeWithText("Calendário").performClick().assertIsSelected()
    }
}
