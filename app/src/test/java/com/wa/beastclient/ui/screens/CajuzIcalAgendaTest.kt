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
import com.wa.beastclient.domain.agenda.CajuzCalendarSubscription
import com.wa.beastclient.domain.agenda.decodeCalendarStore
import com.wa.beastclient.domain.agenda.encodeCalendarStore
import com.wa.beastclient.domain.agenda.readCajuzCalendars
import com.wa.beastclient.domain.agenda.upsertCalendar
import com.wa.beastclient.domain.agenda.updateCalendarSubscription
import kotlinx.coroutines.runBlocking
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

    @Test fun profileAddsNamedCalendarsAndDisconnectsOnlySelected() {
        val source = TestSource(true)
        ui.setContent {
            CajuzIcalProfileSettings(accountScope = "person", accountGeneration = 1, sourceOverride = source, embedded = true)
        }
        ui.onNodeWithTag("cajuz-ical-profile").performClick()
        enterCalendar("Escola", "https://example.invalid/other.ics")
        ui.onNodeWithText("Escola").assertIsDisplayed()
        ui.onNodeWithText("Agenda conectada").assertIsDisplayed()
        assertEquals(1, source.calls)
        assertEquals(2, source.calendars.size)
        ui.onNodeWithText("Escola").performClick()
        ui.onNodeWithTag("cajuz-ical-remove").performClick()
        ui.onNodeWithTag("cajuz-ical-confirm-remove").performClick()
        ui.onNodeWithText("Agenda conectada").assertIsDisplayed()
        assertEquals(listOf("legacy"), source.calendars.map { it.id })
    }

    @Test fun failedReplacementInProfileKeepsPriorCalendarAddress() {
        val source = TestSource(true)
        source.problem = IcalProblem.ACCESS
        ui.setContent {
            CajuzIcalProfileSettings(accountScope = "person", accountGeneration = 1, sourceOverride = source, embedded = true)
        }
        ui.onNodeWithText("Agenda conectada").performClick()
        enterCalendar("Agenda existente", "https://example.invalid/not-a-calendar")
        ui.onNodeWithText("O link pede login ou o acesso foi negado. Use o link direto de assinatura.").assertIsDisplayed()
        assertEquals("https://example.invalid/a.ics?token=fixture", source.calendars.single().address)
        assertEquals(0, source.replacements)
    }

    private fun enterCalendar(name: String, url: String) {
        ui.onNodeWithTag("cajuz-ical-name").performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(name)) }
        ui.onNodeWithTag("cajuz-ical-url").performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(url)) }
        ui.onNodeWithTag("cajuz-ical-submit").performClick()
    }

    @Test fun keepsLegacyOnReadAndSaveAndDoesNotRecreateItAfterDisconnect() = runBlocking {
        val existing = decodeCalendarStore("https://example.invalid/a.ics?token=fixture")
        assertEquals(listOf("legacy"), existing.map { it.id })
        val source = TestSource(true)
        updateCalendarSubscription(source, null, "Escola", "https://EXAMPLE.invalid:443/extra.ics", ZoneOffset.UTC)
        val v2 = decodeCalendarStore(encodeCalendarStore(source.calendars).decodeToString())
        assertEquals(existing.single().address, v2.first().address)
        assertEquals("https://example.invalid/extra.ics", v2.last().address)
        assertEquals(source.calendars.map { it.id }, v2.map { it.id })
        val failure = runCatching {
            updateCalendarSubscription(source, null, "Duplicate", "webcal://example.invalid/extra.ics", ZoneOffset.UTC)
        }.exceptionOrNull() as? IcalReadFailure
        assertEquals(IcalProblem.DUPLICATE, failure?.problem)
        assertEquals(1, source.calls)
        updateCalendarSubscription(source, "legacy", "Antiga", "", ZoneOffset.UTC)
        assertEquals(1, source.calls)
        assertEquals("Antiga", source.calendars.first().name)
        source.calendars.toList().forEach { source.removeCalendar(it.id) }
        assertTrue(decodeCalendarStore(encodeCalendarStore(source.calendars).decodeToString()).isEmpty())
    }

    @Test fun calendarsWithSameEventUidRemainDistinctAndPartialFailureDoesNotHideOthers() = runBlocking {
        val source = TestSource(true)
        updateCalendarSubscription(source, null, "Pessoal", "https://example.invalid/personal.ics", ZoneOffset.UTC)
        val both = readCajuzCalendars(source, source.calendars, ZoneOffset.UTC)
        assertEquals(4, both.flatMap { it.feed?.events.orEmpty() }.map { it.id }.distinct().size)
        assertEquals("Pessoal", both[1].feed?.events?.first()?.calendarName)
        source.failedAddress = source.calendars[0].address
        val partial = readCajuzCalendars(source, source.calendars, ZoneOffset.UTC)
        assertEquals(IcalProblem.ACCESS, partial[0].failure)
        assertNull(partial[0].feed)
        assertEquals(2, partial[1].feed?.events?.size)
        val cached = readCajuzCalendars(source, source.calendars, ZoneOffset.UTC, both)
        assertEquals(2, cached[0].feed?.events?.size)
        val replacement = CajuzCalendarSubscription(source.calendars[0].id, "Nova", "https://other.invalid/new.ics")
        source.failedAddress = replacement.address
        assertNull(readCajuzCalendars(source, listOf(replacement), ZoneOffset.UTC, both)[0].feed)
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

    private inner class TestSource(connected: Boolean) : CajuzCalendarSource {
        var calls = 0
        var replacements = 0
        var problem: IcalProblem? = null
        var failedAddress: String? = null
        var calendars = if (connected) decodeCalendarStore("https://example.invalid/a.ics?token=fixture") else emptyList()
        override suspend fun configuredCalendars() = calendars
        override suspend fun saveCalendar(calendar: CajuzCalendarSubscription) {
            replacements++
            calendars = upsertCalendar(calendars, calendar)
        }
        override suspend fun removeCalendar(id: String) { calendars = calendars.filterNot { it.id == id } }
        override suspend fun download(address: String, zone: ZoneId): CajuzCalendarFeed {
            calls += 1
            if (address == failedAddress) throw IcalReadFailure(IcalProblem.ACCESS)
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
