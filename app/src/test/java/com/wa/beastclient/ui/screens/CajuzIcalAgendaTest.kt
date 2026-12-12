package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.agenda.CajuzCalendarFeed
import com.wa.beastclient.domain.agenda.CajuzCalendarParser
import com.wa.beastclient.domain.agenda.CajuzCalendarSource
import com.wa.beastclient.domain.agenda.IcalProblem
import com.wa.beastclient.domain.agenda.IcalReadFailure
import com.wa.beastclient.domain.agenda.httpIcalProblem
import com.wa.beastclient.domain.agenda.icalSameOriginRedirect
import com.wa.beastclient.domain.agenda.parseIcalResponse
import com.wa.beastclient.domain.agenda.validCajuzCalendarUrl
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzIcalAgendaTest {
    @get:Rule val ui = createComposeRule()

    @Test fun importsTimedAndAllDaySessionsWithoutInventingRecurrences() {
        val zone = ZoneId.of("America/Maceio")
        val parsed = CajuzCalendarParser.parse(fixture, zone)
        assertEquals(listOf("one", "two"), parsed.events.map { it.id })
        assertEquals("Feira, leitura", parsed.events.first().title)
        assertEquals("Parágrafo\nSegunda linha", parsed.events.first().description)
        assertTrue(parsed.events.first().allDay)
        assertTrue(parsed.events.first().occursOn(LocalDate.of(2026, 12, 12)))
        assertTrue(parsed.events.first().occursOn(LocalDate.of(2026, 12, 13)))
        assertFalse(parsed.events.first().occursOn(LocalDate.of(2026, 12, 14)))
        assertEquals(LocalDateTime.of(2026, 12, 16, 8, 30), parsed.events.last().start)
        assertTrue(parsed.incomplete)
    }

    @Test fun rejectsUnsafeUrlAndMalformedFeed() {
        assertNull(validCajuzCalendarUrl("http://example.invalid/a.ics"))
        assertNull(validCajuzCalendarUrl("https://user:pass@example.invalid/a.ics"))
        assertNull(validCajuzCalendarUrl("https://example.invalid/a.ics#fragment"))
        assertNull(validCajuzCalendarUrl("file:///data/schedule.ics"))
        assertEquals("/a.ics", validCajuzCalendarUrl("https://example.invalid/a.ics?key=fixture")?.encodedPath)
        val zone = ZoneOffset.UTC
        assertTrue(runCatching { CajuzCalendarParser.parse("<html>Login</html>", zone) }.isFailure)
        assertTrue(runCatching { CajuzCalendarParser.parse(fixture.replace("END:VCALENDAR", ""), zone) }.isFailure)
        assertTrue(runCatching { CajuzCalendarParser.parse(" ".repeat(CajuzCalendarParser.MAX_BYTES + 1), zone) }.isFailure)
    }

    @Test fun opensDetailsAndMovesFromCalendarToUpcomingBySwipeOrTap() {
        val source = TestSource(true)
        ui.setContent {
            CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source,
                today = LocalDate.of(2026, 12, 12))
        }
        ui.onNodeWithText("Calendário").assertIsSelected()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Feira, leitura"))
        ui.onNodeWithText("Feira, leitura").performClick()
        ui.onNodeWithText("Parágrafo\nSegunda linha").assertIsDisplayed()
        ui.onNodeWithText("Fechar").performClick()
        ui.onNodeWithTag("cajuz-agenda-body").performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.2f) }
        ui.onNodeWithText("Próximos eventos").assertIsSelected()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Reunião com a equipe"))
        ui.onNodeWithText("Reunião com a equipe").assertIsDisplayed()
        ui.onNodeWithText("Calendário").performClick().assertIsSelected()
    }

    @Test fun optInScreenHasNoDemoDataAndMakesNoRequestUntilConnected() {
        val source = TestSource(false)
        ui.setContent { CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source) }
        ui.onNodeWithText("Nenhuma agenda conectada.").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-ical-open-profile").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-ical-url").assertDoesNotExist()
        ui.onNodeWithText("Demonstração · dados fictícios · nenhuma escola conectada").assertDoesNotExist()
        assertEquals(0, source.calls)
    }

    @Test fun savingRequiresAValidCalendarAndSupportsDisconnect() {
        val source = TestSource(false)
        ui.setContent {
            CajuzIcalProfileSettings(accountScope = "person", accountGeneration = 1, sourceOverride = source)
        }
        ui.onNodeWithTag("cajuz-ical-profile").performClick()
        ui.onNodeWithTag("cajuz-ical-url").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("https://example.invalid/a.ics"))
        }
        ui.onNodeWithTag("cajuz-ical-submit").performClick()
        ui.onNodeWithText("Link da agenda").assertIsDisplayed()
        assertEquals(1, source.calls)
        assertTrue(source.saved)
        ui.onNodeWithText("Link da agenda").performClick()
        ui.onNodeWithText("Desconectar").performClick()
        ui.onNodeWithText("Conectar agenda").assertIsDisplayed()
        assertFalse(source.saved)
    }

    @Test fun failedReplacementInProfileKeepsPriorCalendarAddress() {
        val source = TestSource(true)
        source.problem = IcalProblem.ACCESS
        ui.setContent {
            CajuzIcalProfileSettings(accountScope = "person", accountGeneration = 1, sourceOverride = source)
        }
        ui.onNodeWithText("Link da agenda").performClick()
        ui.onNodeWithTag("cajuz-ical-url").performSemanticsAction(SemanticsActions.SetText) {
            it(AnnotatedString("https://example.invalid/not-a-calendar"))
        }
        ui.onNodeWithTag("cajuz-ical-submit").performClick()
        ui.onNodeWithText("O link pede login ou o acesso foi negado. Use o link direto de assinatura.").assertIsDisplayed()
        assertTrue(source.saved)
        assertEquals(0, source.replacements)
    }

    @Test fun categorizesErrorsAndNeverForwardsTheSecretToADifferentOrigin() {
        val good = requireNotNull(validCajuzCalendarUrl("webcal://example.invalid/private.ics?token=fixture"))
        assertEquals("https", good.scheme)
        assertEquals(null, icalSameOriginRedirect(good, "/final.ics").query)
        fun failure(block: () -> Any?): IcalProblem? =
            (runCatching(block).exceptionOrNull() as? IcalReadFailure)?.problem
        assertEquals(IcalProblem.REDIRECT, failure { icalSameOriginRedirect(good, "https://else.invalid/final.ics") })
        assertEquals(IcalProblem.REDIRECT, failure { icalSameOriginRedirect(good, "http://example.invalid/final.ics") })
        assertEquals(IcalProblem.ACCESS, failure { icalSameOriginRedirect(good, "/wp-login.php") })
        assertEquals(IcalProblem.ACCESS, httpIcalProblem(403))
        assertEquals(IcalProblem.MISSING, httpIcalProblem(404))
        assertEquals(IcalProblem.SERVER, httpIcalProblem(503))
        assertEquals(IcalProblem.ACCESS, failure {
            parseIcalResponse("<html><input type='password'></html>", ZoneOffset.UTC)
        })
        assertEquals(IcalProblem.FORMAT, failure { parseIcalResponse("<html>Not a feed</html>", ZoneOffset.UTC) })
        assertEquals(IcalProblem.FORMAT, failure { parseIcalResponse("{\"data\":0}", ZoneOffset.UTC) })
        assertEquals(2, parseIcalResponse(fixture, ZoneOffset.UTC).events.size)
    }

    @Test fun changingAccountClearsPreviousCalendarsEvents() {
        val old = TestSource(true)
        val next = TestSource(false)
        var account by mutableStateOf("old")
        ui.setContent {
            CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, accountScope = account,
                sourceOverride = if (account == "old") old else next, today = LocalDate.of(2026, 12, 12))
        }
        ui.onNodeWithText("Próximos eventos").performClick()
        ui.onNodeWithText("Reunião com a equipe").assertIsDisplayed()
        ui.runOnIdle { account = "next" }
        ui.onNodeWithText("Nenhuma agenda conectada.").assertIsDisplayed()
        ui.onNodeWithText("Reunião com a equipe").assertDoesNotExist()
        assertEquals(0, next.calls)
    }

    private inner class TestSource(val connected: Boolean) : CajuzCalendarSource {
        var calls = 0
        var replacements = 0
        var problem: IcalProblem? = null
        var saved = connected
        override suspend fun configuredAddress() = if (saved) "https://example.invalid/a.ics?token=fixture" else null
        override suspend fun saveAddress(address: String) { check(calls > 0); replacements++; saved = true }
        override suspend fun disconnect() { saved = false }
        override suspend fun download(address: String, zone: ZoneId): CajuzCalendarFeed {
            calls += 1
            problem?.let { throw IcalReadFailure(it) }
            return CajuzCalendarParser.parse(fixture, zone)
        }
    }

    private val fixture = """
        BEGIN:VCALENDAR
        VERSION:2.0
        BEGIN:VEVENT
        UID:one
        DTSTART;VALUE=DATE:20261212
        DTEND;VALUE=DATE:20261214
        SUMMARY:Feira\, lei
         tura
        DESCRIPTION:Parágrafo\nSegunda linha
        END:VEVENT
        BEGIN:VEVENT
        UID:two
        DTSTART:20261216T113000Z
        SUMMARY:Reunião com a equipe
        END:VEVENT
        BEGIN:VEVENT
        UID:cancelled
        DTSTART:20261218T113000Z
        STATUS:CANCELLED
        END:VEVENT
        BEGIN:VEVENT
        UID:weekly
        DTSTART:20261218T113000Z
        RRULE:FREQ=WEEKLY;COUNT=10
        END:VEVENT
        END:VCALENDAR
    """.trimIndent()
}
