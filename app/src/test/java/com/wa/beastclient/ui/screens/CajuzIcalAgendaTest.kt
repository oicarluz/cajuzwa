package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.agenda.CajuzCalendarFeed
import com.wa.beastclient.domain.agenda.CajuzCalendarParser
import com.wa.beastclient.domain.agenda.CajuzCalendarSource
import com.wa.beastclient.domain.agenda.CajuzCalendarEvent
import com.wa.beastclient.domain.agenda.CajuzCalendarSnapshot
import com.wa.beastclient.domain.agenda.decodeCalendarSnapshot
import com.wa.beastclient.domain.agenda.encodeCalendarSnapshot
import com.wa.beastclient.domain.agenda.nextCalendarEventToday
import com.wa.beastclient.domain.agenda.CajuzCalendarSubscription
import com.wa.beastclient.domain.agenda.decodeCalendarStore
import com.wa.beastclient.domain.agenda.encodeCalendarStore
import com.wa.beastclient.domain.agenda.readCajuzCalendars
import com.wa.beastclient.domain.agenda.restoreCajuzCalendarOutcomes
import com.wa.beastclient.domain.agenda.inboxCalendarEvents
import com.wa.beastclient.domain.agenda.upsertCalendar
import com.wa.beastclient.domain.agenda.updateCalendarSubscription
import com.wa.beastclient.domain.cfs.CfsResult
import kotlinx.coroutines.runBlocking
import com.wa.beastclient.domain.agenda.IcalProblem
import com.wa.beastclient.domain.agenda.IcalReadFailure
import com.wa.beastclient.domain.agenda.httpIcalProblem
import com.wa.beastclient.domain.agenda.icalSameOriginRedirect
import com.wa.beastclient.domain.agenda.parseIcalResponse
import com.wa.beastclient.domain.agenda.validCajuzCalendarUrl
import java.time.LocalDate
import java.time.Instant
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

    @Test fun calendarCanShowJustOneSourceAndRestoreAllSources() {
        val base = TestSource(true)
        val school = CajuzCalendarSubscription("school", "Escola", "https://example.invalid/school.ics")
        val personal = CajuzCalendarSubscription("personal", "Pessoal", "https://example.invalid/personal.ics")
        base.calendars = listOf(school, personal)
        val now = LocalDateTime.of(2026, 12, 12, 12, 0)
        val source = object : CajuzCalendarSource by base {
            override suspend fun download(address: String, zone: ZoneId): CajuzCalendarFeed =
                CajuzCalendarFeed(listOf(if (address == school.address) todayEvent("school", "Reunião", 7, school)
                    else todayEvent("personal", "Caminhada", 8, personal)))
        }
        ui.setContent {
            CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source, nowOverride = now)
        }
        ui.onNodeWithTag("agenda-calendar-filter").performClick()
        ui.onNodeWithTag("agenda-calendar-choice-personal").performClick()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Caminhada"))
        ui.onNodeWithText("Caminhada").assertIsDisplayed()
        ui.onNodeWithText("Reunião").assertDoesNotExist()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasTestTag("agenda-calendar-filter"))
        ui.onNodeWithTag("agenda-calendar-filter").performClick()
        ui.onNodeWithTag("agenda-calendar-all").performClick()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Reunião"))
        ui.onNodeWithText("Reunião").assertIsDisplayed()
    }

    @Test fun inboxSyncStatusSeparatesExpiredEventsFromAnEmptyCalendar() {
        val base = TestSource(true)
        val empty = CajuzCalendarSubscription("empty", "Agenda vazia", "https://example.invalid/empty.ics")
        val finished = CajuzCalendarSubscription("finished", "Agenda encerrada", "https://example.invalid/finished.ics")
        base.calendars = listOf(empty, finished)
        val now = LocalDateTime.of(2026, 12, 12, 12, 0)
        val source = object : CajuzCalendarSource by base {
            override suspend fun download(address: String, zone: ZoneId): CajuzCalendarFeed =
                CajuzCalendarFeed(if (address == empty.address) emptyList() else
                    listOf(todayEvent("ended", "Evento encerrado", 8, finished).copy(end = now)))
        }
        ui.setContent {
            CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source,
                today = now.toLocalDate(), nowOverride = now)
        }
        ui.onNodeWithTag("agenda-inbox-sync-status").performClick()
        ui.onNodeWithText("Nenhum evento hoje.").assertIsDisplayed()
        ui.onNodeWithText("Os eventos importados de hoje já terminaram.").assertIsDisplayed()
    }

    @Test fun inboxSyncShowsNetworkFailureWithoutClaimingTheCalendarIsEmpty() {
        val source = TestSource(true).also { it.problem = IcalProblem.NETWORK }
        val now = LocalDateTime.of(2026, 12, 12, 12, 0)
        ui.setContent {
            CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source,
                today = now.toLocalDate(), nowOverride = now)
        }
        ui.onNodeWithTag("agenda-inbox-sync-status").performClick()
        ui.onNode(hasText("Nenhuma sincronização concluída.") and
            hasAnyAncestor(hasTestTag("agenda-inbox-sync-legacy"))).assertIsDisplayed()
        ui.onNodeWithText("Nenhum evento hoje.").assertDoesNotExist()
    }

    @Test fun calendarFollowsMidnightButDoesNotInterruptBrowsingAnOlderMonth() {
        val source = TestSource(true)
        val calendar = source.calendars.single()
        var now by mutableStateOf(LocalDateTime.of(2026, 12, 31, 23, 59))
        source.overrideFeed = CajuzCalendarFeed(listOf(
            todayEvent("before", "Último dia do ano", 8, calendar).copy(start = LocalDateTime.of(2026, 12, 31, 8, 0)),
            todayEvent("after", "Primeiro dia do ano", 8, calendar).copy(start = LocalDateTime.of(2027, 1, 1, 8, 0)),
            todayEvent("later", "Segundo dia do ano", 8, calendar).copy(start = LocalDateTime.of(2027, 1, 2, 8, 0)),
        ))
        ui.setContent {
            CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source, nowOverride = now)
        }
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Último dia do ano"))
        ui.runOnIdle { now = now.plusMinutes(1) }
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Primeiro dia do ano"))
        ui.onNodeWithTag("cajuz-agenda-body")
            .performScrollToNode(androidx.compose.ui.test.hasContentDescription("Mês anterior"))
        ui.onNodeWithContentDescription("Mês anterior").performClick()
        ui.runOnIdle { now = now.plusDays(1) }
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasTestTag("cajuz-agenda-back-today"))
        ui.onNodeWithTag("cajuz-agenda-back-today").performClick()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Segundo dia do ano"))
    }

    @Test fun returnsToTodaysEventsAfterBrowsingAnotherMonth() {
        val source = TestSource(true)
        ui.setContent {
            CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source,
                today = LocalDate.of(2026, 12, 12), nowOverride = LocalDateTime.of(2026, 12, 12, 8, 0))
        }
        ui.onNodeWithTag("cajuz-agenda-back-today").assertDoesNotExist()
        ui.onNodeWithContentDescription("Mês anterior").performClick()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasTestTag("cajuz-agenda-back-today"))
        ui.onNodeWithTag("cajuz-agenda-back-today").performClick()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Feira, leitura"))
        ui.onNodeWithText("Feira, leitura").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-agenda-back-today").assertDoesNotExist()
    }

    @Test fun inboxCanUseCachedTodayBeforeTheNetworkAndOlderEventsCannotDisplaceIt() = runBlocking {
        val now = LocalDateTime.of(2026, 12, 15, 12, 0)
        val calendar = CajuzCalendarSubscription("legacy", "Calendário", "https://example.org/ical")
        val event = CajuzCalendarEvent("today", "Compromisso de hoje", "", "", now.plusHours(2), null, false)
        val old = (1..120).map { i ->
            event.copy(id = "old-$i", start = now.minusDays(2).plusMinutes(i.toLong()))
        }
        val zone = ZoneOffset.UTC
        val encoded = encodeCalendarSnapshot(calendar, zone, CajuzCalendarSnapshot(
            CajuzCalendarFeed(old + event), now.toInstant(zone),
        ))
        val snapshot = decodeCalendarSnapshot(encoded, calendar, zone)
        val source = object : CajuzCalendarSource by TestSource(true) {
            override suspend fun download(address: String, zone: ZoneId): CajuzCalendarFeed =
                error("Cache restoration must not depend on the network")
            override suspend fun restoreCalendar(calendar: CajuzCalendarSubscription, zone: ZoneId) =
                decodeCalendarSnapshot(encoded, calendar, zone)
        }
        val restored = restoreCajuzCalendarOutcomes(source, listOf(calendar), zone, emptyList())
        val todays = inboxCalendarEvents(restored.single().feed!!.events, now)
        assertEquals(listOf("today"), todays.map { it.id })
        assertEquals("Calendário", todays.single().calendarName)
        assertEquals(emptyList<CajuzCalendarEvent>(), inboxCalendarEvents(snapshot!!.feed.events, now.plusDays(1)))
        val replacement = CajuzCalendarSubscription("legacy", "Novo", "https://other.example/ical")
        assertNull(restoreCajuzCalendarOutcomes(source, listOf(replacement), zone, restored).single().feed)
        assertTrue(restoreCajuzCalendarOutcomes(source, emptyList(), zone, restored).isEmpty())
    }

    @Test fun agendaShowsSavedEventsWithoutWaitingForDownload() {
        val base = TestSource(true)
        val calendar = base.calendars.single()
        val cached = todayEvent("cached", "Compromisso salvo", 8, calendar)
        base.feedSnapshots[calendar.id] = CajuzCalendarSnapshot(CajuzCalendarFeed(listOf(cached)),
            Instant.parse("2026-12-12T06:30:00Z"))
        val download = kotlinx.coroutines.CompletableDeferred<CajuzCalendarFeed>()
        val source = object : CajuzCalendarSource by base {
            override suspend fun download(address: String, zone: ZoneId) = download.await()
        }
        try {
            ui.setContent {
                CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source,
                    today = LocalDate.of(2026, 12, 12))
            }
            ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Compromisso salvo"))
            ui.onNodeWithText("Compromisso salvo").assertIsDisplayed()
            assertFalse(download.isCompleted)
        } finally {
            download.complete(CajuzCalendarFeed(emptyList()))
        }
    }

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
        assertEquals("Reunião semanal", parsed.issues.single().title)
        assertEquals(LocalDate.of(2026, 12, 18), parsed.issues.single().date)
        assertEquals(com.wa.beastclient.domain.agenda.CalendarImportReason.RECURRENCE, parsed.issues.single().reason)
    }

    @Test fun partialImportListsTheSkippedEventAndReason() {
        val source = TestSource(true)
        ui.setContent { CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source) }
        ui.onNodeWithTag("agenda-import-details").performClick()
        ui.onNodeWithText("Reunião semanal").assertIsDisplayed()
        ui.onNodeWithText("Recorrência não suportada", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Fechar").performClick()
        ui.onNodeWithText("Reunião semanal").assertDoesNotExist()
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
                today = LocalDate.of(2026, 12, 12), nowOverride = LocalDateTime.of(2026, 12, 12, 8, 0))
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

    @Test fun readsExistingSchoolsAgendaAndRefreshesItAlongsideIcalByGesture() {
        val source = TestSource(true)
        var siteReads = 0
        var linksReads = 0
        val links: suspend (ZoneId) -> CfsResult<CajuzCalendarFeed> = {
            linksReads++
            CfsResult.Ok(CajuzCalendarFeed(listOf(CajuzCalendarEvent("one", "Reunião pedagógica", "", "",
                LocalDateTime.of(2026, 12, 12, 14, 0), null, false, "Agenda pedagógica", "ical-cfs-12"))))
        }
        val schools: suspend (ZoneId) -> CfsResult<CajuzCalendarFeed> = {
            siteReads++
            CfsResult.Ok(CajuzCalendarFeed(listOf(CajuzCalendarEvent("one", "Encontro do Schools", "Auditório", "",
                LocalDateTime.of(2026, 12, 12, 12, 0), null, false))))
        }
        ui.setContent {
            CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source,
                today = LocalDate.of(2026, 12, 12),
                nowOverride = LocalDateTime.of(2026, 12, 12, 18, 0), schoolsOverride = schools, schoolsLinksOverride = links)
        }
        ui.onNodeWithText("Atualizar", substring = false).assertDoesNotExist()
        ui.onNodeWithTag("cajuz-agenda-body").performTouchInput { swipeDown() }
        ui.runOnIdle { assertEquals(2, siteReads); assertEquals(2, linksReads); assertEquals(2, source.calls) }
        ui.onNodeWithText("Próximos eventos").performClick()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Encontro do Schools"))
        ui.onNodeWithText("Encontro do Schools").assertIsDisplayed().performClick()
        ui.onNodeWithTag("cajuz-agenda-detail-location", useUnmergedTree = true)
            .assertTextEquals("Auditório").assertIsDisplayed()
        ui.onNodeWithText("Fechar").performClick()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Reunião pedagógica"))
        ui.onNodeWithText("Agenda pedagógica").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Feira, leitura"))
        ui.onNodeWithText("Feira, leitura").assertIsDisplayed()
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
                sourceOverride = if (account == "old") old else next, today = LocalDate.of(2026, 12, 12), nowOverride = LocalDateTime.of(2026, 12, 12, 8, 0))
        }
        ui.onNodeWithText("Próximos eventos").performClick()
        ui.onNodeWithText("Reunião com a equipe").assertIsDisplayed()
        ui.runOnIdle { account = "next" }
        ui.onNodeWithText("Nenhuma agenda conectada.").assertIsDisplayed()
        ui.onNodeWithText("Reunião com a equipe").assertDoesNotExist()
        assertEquals(0, next.calls)
    }

    @Test fun agendaRetriesOnlyTheFailedSourceAndKeepsCachedAndOtherEvents() {
        val first = CajuzCalendarSubscription("work", "Escola", "https://example.invalid/work.ics")
        val second = CajuzCalendarSubscription("home", "Casa", "https://example.invalid/home.ics")
        val source = TestSource(false).apply {
            calendars = listOf(first, second)
            failedAddress = first.address
            feedSnapshots[first.id] = CajuzCalendarSnapshot(
                CajuzCalendarFeed(listOf(todayEvent("work:old", "Evento preservado", 9, first))),
                Instant.parse("2026-12-12T06:30:00Z"),
            )
        }
        ui.setContent {
            CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source,
                today = LocalDate.of(2026, 12, 12), nowOverride = LocalDateTime.of(2026, 12, 12, 8, 0))
        }
        ui.onNodeWithText("Última sincronização:", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Mostrando os últimos eventos carregados.").assertIsDisplayed()
        assertEquals(1, source.downloads[first.address])
        assertEquals(1, source.downloads[second.address])
        ui.onNodeWithText("Próximos eventos").performClick()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Evento preservado"))
        ui.onNodeWithText("Evento preservado").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasText("Reunião com a equipe"))
        ui.onNodeWithText("Reunião com a equipe").assertIsDisplayed()
        ui.runOnIdle { source.failedAddress = null }
        ui.onNodeWithTag("cajuz-agenda-body").performScrollToNode(hasTestTag("cajuz-ical-retry-work"))
        ui.onNodeWithTag("cajuz-ical-retry-work").performClick()
        ui.onNodeWithTag("cajuz-ical-retry-work").assertDoesNotExist()
        assertEquals(2, source.downloads[first.address])
        assertEquals(1, source.downloads[second.address])
    }

    @Test fun nextTodayCardOpensDetailsWithSourceAndDisappearsWhenNotUpcoming() {
        val calendar = CajuzCalendarSubscription("work", "Agenda da escola", "https://example.invalid/work.ics")
        val source = TestSource(false).apply {
            calendars = listOf(calendar)
            overrideFeed = CajuzCalendarFeed(listOf(todayEvent("soon", "Próximo compromisso", 11, calendar)))
        }
        var now by mutableStateOf(LocalDateTime.of(2026, 12, 12, 8, 0))
        ui.setContent {
            CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true, sourceOverride = source,
                today = LocalDate.of(2026, 12, 12), nowOverride = now)
        }
        ui.onNodeWithTag("cajuz-ical-next-today").assertIsDisplayed().performClick()
        ui.onNodeWithText("Agenda da escola").assertIsDisplayed()
        ui.onNodeWithText("Fechar").performClick()
        ui.runOnIdle { now = now.plusHours(5) }
        ui.onNodeWithTag("cajuz-ical-next-today").assertDoesNotExist()
    }

    @Test fun boundedCachePayloadRoundTripRestoresOnlyMatchingFeedAndTimezone() {
        val calendar = CajuzCalendarSubscription("work", "Escola", "https://example.invalid/private.ics?token=fixture")
        val moment = Instant.parse("2026-12-12T06:30:00Z")
        val snapshot = CajuzCalendarSnapshot(CajuzCalendarFeed(listOf(todayEvent("work:one", "Reunião", 9, calendar))), moment)
        val contents = encodeCalendarSnapshot(calendar, ZoneOffset.UTC, snapshot)
        assertFalse(contents.decodeToString().contains("token=fixture"))
        val restored = requireNotNull(decodeCalendarSnapshot(contents, calendar, ZoneOffset.UTC))
        assertEquals(moment, restored.lastSuccessfulSync)
        assertEquals("work:one", restored.feed.events.single().id)
        assertNull(decodeCalendarSnapshot(contents, calendar, ZoneId.of("America/Maceio")))
        val changed = CajuzCalendarSubscription("work", "Escola", "https://example.invalid/changed.ics")
        assertNull(decodeCalendarSnapshot(contents, changed, ZoneOffset.UTC))
        assertEquals(2, calendarTintSlots(listOf("work", "home")).values.distinct().size)
        assertEquals(calendarTintSlots(listOf("work", "home")), calendarTintSlots(listOf("home", "work")))
        assertNull(nextCalendarEventToday(snapshot.feed.events, LocalDateTime.of(2026, 12, 12, 10, 0)))
    }

    private fun todayEvent(id: String, title: String, hour: Int, calendar: CajuzCalendarSubscription) =
        CajuzCalendarEvent(id, title, "", "", LocalDateTime.of(2026, 12, 12, hour, 0),
            null, false, calendar.name, calendar.id)

    private inner class TestSource(connected: Boolean) : CajuzCalendarSource {
        var calls = 0
        var overrideFeed: CajuzCalendarFeed? = null
        val downloads = mutableMapOf<String, Int>()
        val feedSnapshots = mutableMapOf<String, CajuzCalendarSnapshot>()
        override suspend fun restoreCalendar(calendar: CajuzCalendarSubscription, zone: ZoneId) = feedSnapshots[calendar.id]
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
            downloads[address] = (downloads[address] ?: 0) + 1
            if (address == failedAddress) throw IcalReadFailure(IcalProblem.ACCESS)
            problem?.let { throw IcalReadFailure(it) }
            return overrideFeed ?: CajuzCalendarParser.parse(fixture, zone)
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
        SUMMARY:Reunião semanal
        DTSTART:20261218T113000Z
        RRULE:FREQ=HOURLY;COUNT=10
        END:VEVENT
        END:VCALENDAR
    """.trimIndent()
}
