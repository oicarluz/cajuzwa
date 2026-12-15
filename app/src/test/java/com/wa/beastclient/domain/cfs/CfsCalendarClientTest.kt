package com.wa.beastclient.domain.cfs

import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Credentials
import okhttp3.HttpUrl
import org.junit.Assert.*
import org.junit.Test

class CfsCalendarClientTest {
    private val cfg = CfsConnection("https://example.test/school", "example", "1234 5678")
    private val tz = """{"timezone_string":"America/Maceio","gmt_offset":-3}"""
    private data class Hit(val url: HttpUrl, val auth: String, val body: String?)
    private class Fake(vararg responses: Pair<Int, String>) : CfsTransport {
        val hits = mutableListOf<Hit>()
        private val queue = ArrayDeque(responses.toList())
        override suspend fun request(url: HttpUrl, authorization: String, jsonBody: String?): CfsResult<CfsHttpResponse> {
            hits += Hit(url, authorization, jsonBody)
            val (code, body) = queue.removeFirst()
            return CfsResult.Ok(CfsHttpResponse(code, body))
        }
    }

    private fun session(id: String, day: String, start: String, last: String, end: String) = buildJsonObject {
        put("id",id); put("start_date",day); put("start_time",start); put("end_date",last); put("end_time",end)
    }
    private fun record(
        id: Int, kind: String = "event", sessions: List<JsonObject> = emptyList(),
        status: String = "planned", archived: Boolean = false,
    ) = buildJsonObject {
        put("id",id); put("title","Evento $id"); put("kind",kind); put("status",status)
        put("archived",archived); put("sessions", JsonArray(sessions))
    }
    private fun listing(items: kotlinx.serialization.json.JsonElement, total: Int, page: Int = 1) = buildJsonObject {
        put("page",page); put("pages",(total+99)/100); put("total",total); put("items",items)
    }.toString()

    @Test fun syncsDiscontinuousAndOvernightSessionsWithWordPressTimezone() = runBlocking {
        val src = Fake(200 to tz, 200 to listing(JsonArray(listOf(
            record(1,sessions=listOf(
                session("a","2026-12-18","22:15","2026-12-19","01:30"),
                session("b","2026-12-20","08:00","2026-12-20","09:15"),
            )),
            record(2,kind="task"),
            record(3,status="cancelled"),
            record(4,archived=true),
        )),4))
        val f = (CfsCalendarClient(cfg,src).listEvents(ZoneId.of("UTC")) as CfsResult.Ok).value
        assertFalse(f.incomplete)
        assertEquals(listOf("cfs:1:a","cfs:1:b"),f.events.map { it.id })
        assertEquals(LocalDateTime.parse("2026-12-19T01:15"),f.events.first().start)
        assertEquals(LocalDateTime.parse("2026-12-19T04:30"),f.events.first().end)
        assertEquals(LocalDateTime.parse("2026-12-20T11:00"),f.events.last().start)
        assertTrue(f.events.all { it.calendarId==CFS_SITE_CALENDAR_ID && it.location.isEmpty() && it.description.isEmpty() })
        assertEquals("/",src.hits[0].url.queryParameter("rest_route"))
        assertEquals("",src.hits[0].auth)
        assertEquals("/school/",src.hits.last().url.encodedPath)
        assertEquals(Credentials.basic("example","12345678", Charsets.UTF_8),src.hits.last().auth)
        assertTrue(src.hits.all { it.body == null })
        val projection=src.hits.last().url.queryParameter("_fields")!!.split(',')
        assertTrue(setOf("items.0.sessions","items.0.title","items.0.archived").all(projection::contains))
        assertFalse(projection.any { it.endsWith("description") || it.endsWith("attachments") || it == "items" })
    }

    @Test fun consumesSparseWordPressObjectWithoutRepeatingIDs() = runBlocking {
        val rows = JsonArray((1..25).map { record(it,kind="task") })
        val idx = JsonObject(mapOf("25" to record(26,sessions=listOf(
            session("one","2026-12-21","16:00","2026-12-21","17:00")
        ))))
        val src = Fake(200 to tz, 200 to listing(rows,26), 200 to listing(idx,26))
        val f = (CfsCalendarClient(cfg,src).listEvents(ZoneId.of("America/Maceio")) as CfsResult.Ok).value
        assertEquals("cfs:26:one",f.events.single().id)
        assertFalse(f.incomplete)
        assertTrue(src.hits.last().url.queryParameter("_fields")!!.contains("items.25.id"))
    }

    @Test fun failsClosedWhenResponseDropsRowsInsteadOfClaimingEmpty() = runBlocking {
        val src = Fake(200 to tz, 200 to listing(JsonArray(emptyList()),2))
        assertEquals(CfsResult.Error(CfsError.INVALID_RESPONSE),CfsCalendarClient(cfg,src).listEvents())
        assertEquals(2,src.hits.size)
    }

    @Test fun usesFractionalSiteOffsetAndMarksMalformedSessionAsPartial() = runBlocking {
        val src = Fake(200 to """{"timezone_string":"","gmt_offset":"5.5"}""", 200 to listing(JsonArray(listOf(
            record(1,sessions=listOf(
                session("valid","2026-12-20","08:15","2026-12-20","09:00"),
                session("bad","2026-02-30","22:15","2026-12-19","01:30"),
            ))
        )),1))
        val f = (CfsCalendarClient(cfg,src).listEvents(ZoneId.of("UTC")) as CfsResult.Ok).value
        assertTrue(f.incomplete)
        assertEquals(1, f.issues.size)
        assertEquals(com.wa.beastclient.domain.agenda.CalendarImportReason.INVALID, f.issues.single().reason)
        assertEquals(LocalDateTime.parse("2026-12-20T02:45"),f.events.single().start)
    }

    @Test fun neverLoadsAgendaWhenTimezoneIsUnknown() = runBlocking {
        val src = Fake(200 to """{"timezone_string":"invalid", "gmt_offset":0}""")
        assertEquals(CfsResult.Error(CfsError.INVALID_RESPONSE),CfsCalendarClient(cfg,src).listEvents())
        assertEquals(1,src.hits.size)
    }

    @Test fun distinguishesAuthorizationFailureAndDoesNotAttemptAnAlternateRoute() = runBlocking {
        val src = Fake(200 to tz, 403 to "{\"error\":\"private\"}")
        assertEquals(CfsResult.Error(CfsError.FORBIDDEN,403),CfsCalendarClient(cfg,src).listEvents())
        assertEquals(2,src.hits.size)
    }

    @Test fun emptySiteResponseIsAConfirmedEmptyAgenda() = runBlocking {
        val src = Fake(200 to tz, 200 to listing(JsonArray(emptyList()),0))
        val f = (CfsCalendarClient(cfg,src).listEvents() as CfsResult.Ok).value
        assertTrue(f.events.isEmpty())
        assertFalse(f.incomplete)
    }

    private fun linked(id: String, key: String, name: String, allDay: Boolean, location: String) = buildJsonObject {
        put("id",id); put("title","Evento $id"); put("calendar",name); put("calendar_key",key)
        val fixture = session(id,"2026-12-18",if (allDay) "00:00" else "22:00","2026-12-18",if (allDay) "23:59" else "23:00")
        put("sessions", JsonArray(listOf(JsonObject(fixture + mapOf("all_day" to JsonPrimitive(allDay),"location" to JsonPrimitive(location))))))
    }

    @Test fun linkedCalendarsCarryDistinctSourceKeysAndFloatingAllDayDates() = runBlocking {
        val linked = buildJsonObject {
            put("items", JsonArray(listOf(
                linked("ical-cfs-13-aa","ical-cfs-13","Coordenação",true,"Pátio"),
                linked("ical-old-44-bb","ical-44","Esportes",false,"Quadra"),
            )))
            put("pages",1); put("total",2)
        }.toString()
        val src = Fake(200 to tz, 200 to linked)
        val f = (CfsCalendarClient(cfg,src).listLinkedFeeds(ZoneId.of("UTC")) as CfsResult.Ok).value
        assertFalse(f.incomplete)
        assertEquals(listOf("cfs-site-feed:ical-cfs-13","cfs-site-feed:ical-44"),f.events.map { it.calendarId })
        assertEquals(listOf("Coordenação","Esportes"),f.events.map { it.calendarName })
        assertEquals(listOf("Pátio","Quadra"),f.events.map { it.location })
        assertTrue(f.events[0].allDay)
        assertEquals(LocalDateTime.parse("2026-12-18T00:00"),f.events[0].start)
        assertEquals(LocalDateTime.parse("2026-12-19T00:00"),f.events[0].end)
        assertEquals(LocalDateTime.parse("2026-12-19T01:00"),f.events[1].start)
        assertEquals("/cfs/v1/agenda/ical-events",src.hits.last().url.queryParameter("rest_route"))
        val fields = src.hits.last().url.queryParameter("_fields")!!.split(',')
        assertTrue(fields.contains("items.0.calendar_key"))
        assertFalse(fields.any { it.endsWith("description") || it.endsWith("attachments") || it == "items" })
        assertTrue(src.hits.all { it.body == null })
    }

    @Test fun linkedFeedsDoNotBypassAnAdministratorOnlyResponse() = runBlocking {
        val src = Fake(200 to tz, 403 to "private")
        assertEquals(CfsResult.Error(CfsError.FORBIDDEN,403),CfsCalendarClient(cfg,src).listLinkedFeeds())
        assertEquals(2,src.hits.size)
    }
}
