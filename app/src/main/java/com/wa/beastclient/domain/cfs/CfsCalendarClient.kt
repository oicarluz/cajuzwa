package com.wa.beastclient.domain.cfs

import com.wa.beastclient.domain.agenda.CalendarImportIssue
import com.wa.beastclient.domain.agenda.CalendarImportReason
import com.wa.beastclient.domain.agenda.MAX_IMPORT_ISSUES
import com.wa.beastclient.domain.agenda.CajuzCalendarEvent
import com.wa.beastclient.domain.agenda.CajuzCalendarFeed
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.Credentials

internal const val CFS_SITE_CALENDAR_ID = "cfs-site-agenda"

/** Reads published CFS Agenda sessions with the current owner's existing site connection. No writes. */
internal class CfsCalendarClient(
    connection: CfsConnection,
    private val transport: CfsTransport = CfsOkHttpTransport,
) {
    private val config = normalizedCfsConnection(connection)

    suspend fun listEvents(
        deviceZone: ZoneId = ZoneId.systemDefault(),
        calendarName: String = "CAJUZ for Schools",
    ): CfsResult<CajuzCalendarFeed> = withTimeoutOrNull(70_000L) {
        val events = linkedMapOf<String, CajuzCalendarEvent>()
        val zoneResult = get("/", "timezone_string,gmt_offset", useAuth = false).parseCalendar(::parseSiteZone)
        val siteZone = when (zoneResult) {
            is CfsResult.Error -> return@withTimeoutOrNull zoneResult
            is CfsResult.Ok -> zoneResult.value
        }
        var pages: Int? = null
        var total: Int? = null
        var incomplete = false
        val issues = mutableListOf<CalendarImportIssue>()
        val seenRecords = mutableSetOf<Long>()
        for (page in 1..MAX_CALENDAR_PAGES) {
            var first = 0
            var pageSize = CALENDAR_RECORDS_PER_PAGE
            while (first < pageSize) {
                var last = minOf(first + CALENDAR_FIELD_BATCH, pageSize)
                var response = getBatch(page, first, last)
                while (response is CfsResult.Error && response.reason == CfsError.TOO_LARGE && last > first + 1) {
                    last = first + (last - first) / 2
                    response = getBatch(page, first, last)
                }
                val parsed = response.parseCalendar { json ->
                    val p = json.calendarNumber("page")?.intOrNull ?: error("page")
                    val n = json.calendarNumber("pages")?.intOrNull ?: error("pages")
                    val t = json.calendarNumber("total")?.intOrNull ?: error("total")
                    require(p == page && t >= 0 && n >= 0 &&
                        n.toLong() == (t.toLong() + CALENDAR_RECORDS_PER_PAGE - 1) / CALENDAR_RECORDS_PER_PAGE)
                    require(total == null || (total == t && pages == n))
                    val size = (t - (page - 1) * CALENDAR_RECORDS_PER_PAGE).coerceIn(0, CALENDAR_RECORDS_PER_PAGE)
                    val expected = (minOf(first, size) until minOf(last, size)).toList()
                    val rows = indexedCalendarRows(json)
                    require(rows.map { it.first }.sorted() == expected)
                    val decoded = rows.sortedBy { it.first }.map { (_, row) ->
                        val record = row as? JsonObject ?: error("record")
                        require(record.keys == CALENDAR_RECORD_FIELDS.toSet())
                        val id = record.calendarNumber("id")?.longOrNull?.takeIf { it > 0L } ?: error("id")
                        val kind = record.calendarText("kind") ?: error("kind")
                        val archived = record.calendarNumber("archived")?.booleanOrNull ?: error("archived")
                        val status = record.calendarText("status") ?: error("status")
                        id to if (kind == "event" && !archived && status != "cancelled") {
                            extractSessions(id, record, siteZone, deviceZone, calendarName)
                        } else null
                    }
                    CalendarBatch(n, t, size, decoded)
                }
                val value = when (parsed) {
                    is CfsResult.Error -> return@withTimeoutOrNull parsed
                    is CfsResult.Ok -> parsed.value
                }
                pages = value.pages
                total = value.total
                pageSize = value.pageSize
                for ((id, feed) in value.records) {
                    if (!seenRecords.add(id)) return@withTimeoutOrNull CfsResult.Error(CfsError.INVALID_RESPONSE)
                    if (feed == null) continue
                    incomplete = incomplete || feed.incomplete
                    issues += feed.issues.take((MAX_IMPORT_ISSUES - 1 - issues.size).coerceAtLeast(0))
                    for (entry in feed.events) {
                        if (events.size >= MAX_CALENDAR_EVENTS) { incomplete = true; if (issues.none { it.reason == CalendarImportReason.LIMIT }) issues += CalendarImportIssue(CalendarImportReason.LIMIT); break }
                        events.putIfAbsent(entry.id, entry)
                    }
                }
                first = last
            }
            if (page >= (pages ?: 0)) break
            if (page == MAX_CALENDAR_PAGES) {
                incomplete = true
                if (issues.none { it.reason == CalendarImportReason.LIMIT }) issues += CalendarImportIssue(CalendarImportReason.LIMIT)
            }
        }
        CfsResult.Ok(CajuzCalendarFeed(events.values.sortedWith(compareBy({ it.start }, { it.title }, { it.id })), incomplete, issues))
    } ?: CfsResult.Error(CfsError.NETWORK)

    /** Reads only the site's already-cached iCal events. The server retains its admin-only gate. */
    suspend fun listLinkedFeeds(deviceZone: ZoneId = ZoneId.systemDefault()): CfsResult<CajuzCalendarFeed> =
        withTimeoutOrNull(90_000L) {
            val zoneResult = get("/", "timezone_string,gmt_offset", useAuth = false).parseCalendar(::parseSiteZone)
            val siteZone = when (zoneResult) {
                is CfsResult.Error -> return@withTimeoutOrNull zoneResult
                is CfsResult.Ok -> zoneResult.value
            }
            val events = linkedMapOf<String, CajuzCalendarEvent>()
            var pages: Int? = null
            var total: Int? = null
            var incomplete = false
            val issues = mutableListOf<CalendarImportIssue>()
            for (page in 1..MAX_LINKED_PAGES) {
                var first = 0
                var pageSize = LINKED_RECORDS_PER_PAGE
                while (first < pageSize) {
                    val last = minOf(first + CALENDAR_FIELD_BATCH, pageSize)
                    val fields = (listOf("pages", "total") + (first until last).flatMap { index ->
                        LINKED_RECORD_FIELDS.map { column -> "items.$index.$column" }
                    }).joinToString(",")
                    val batch = get("/cfs/v1/agenda/ical-events", fields, page, useAuth = true).parseCalendar { json ->
                        val n = json.calendarNumber("pages")?.intOrNull ?: error("pages")
                        val t = json.calendarNumber("total")?.intOrNull ?: error("total")
                        require(t >= 0 && n >= 0 && n.toLong() == (t.toLong() + LINKED_RECORDS_PER_PAGE - 1) / LINKED_RECORDS_PER_PAGE)
                        require(total == null || (total == t && pages == n))
                        val size = (t - (page - 1) * LINKED_RECORDS_PER_PAGE).coerceIn(0, LINKED_RECORDS_PER_PAGE)
                        val expected = (minOf(first, size) until minOf(last, size)).toList()
                        val rows = indexedCalendarRows(json)
                        require(rows.map { it.first }.sorted() == expected)
                        val parsed = rows.sortedBy { it.first }.map { (_, value) ->
                            val record = value as? JsonObject ?: error("record")
                            require(record.keys == LINKED_RECORD_FIELDS.toSet())
                            record to runCatching { parseLinkedEvent(record, siteZone, deviceZone) }.getOrNull()
                        }
                        LinkedBatch(n, t, size, parsed)
                    }
                    val value = when (batch) {
                        is CfsResult.Error -> return@withTimeoutOrNull batch
                        is CfsResult.Ok -> batch.value
                    }
                    pages = value.pages
                    total = value.total
                    pageSize = value.pageSize
                    for ((record, entry) in value.events) {
                        val issue = when {
                            entry == null -> parseImportIssue(record, CalendarImportReason.INVALID)
                            events.putIfAbsent(entry.id, entry) != null ->
                                parseImportIssue(record, CalendarImportReason.DUPLICATE)
                            else -> null
                        }
                        if (issue != null) {
                            incomplete = true
                            if (issues.size < MAX_IMPORT_ISSUES - 1) issues += issue
                        }
                    }
                    first = last
                }
                if (page >= (pages ?: 0)) break
                if (page == MAX_LINKED_PAGES) {
                    incomplete = true
                    issues += CalendarImportIssue(CalendarImportReason.LIMIT)
                }
            }
            CfsResult.Ok(CajuzCalendarFeed(events.values.sortedWith(compareBy({ it.start }, { it.title }, { it.id })), incomplete, issues))
        } ?: CfsResult.Error(CfsError.NETWORK)

    private data class LinkedBatch(
        val pages: Int, val total: Int, val pageSize: Int, val events: List<Pair<JsonObject, CajuzCalendarEvent?>>,
    )

    private suspend fun getBatch(page: Int, first: Int, last: Int): CfsResult<JsonObject> {
        val fields = (listOf("page", "pages", "total") + (first until last).flatMap { index ->
            CALENDAR_RECORD_FIELDS.map { column -> "items.$index.$column" }
        }).joinToString(",")
        return get("/cfs/v1/agenda/records", fields, page, useAuth = true)
    }

    private suspend fun get(
        route: String, fields: String, page: Int? = null, useAuth: Boolean,
    ): CfsResult<JsonObject> {
        val current = config ?: return CfsResult.Error(CfsError.INVALID_CONNECTION)
        val base = validCfsBaseUrl(current.baseUrl) ?: return CfsResult.Error(CfsError.INVALID_CONNECTION)
        val url = base.newBuilder().encodedPath(base.encodedPath.trimEnd('/') + "/")
            .addQueryParameter("rest_route", route).addQueryParameter("_fields", fields)
            .apply { if (page != null) addQueryParameter("page", page.toString()) }.build()
        // The REST index is public, and receives no WordPress application password.
        val authorization = if (useAuth) Credentials.basic(current.username, current.applicationPassword, Charsets.UTF_8) else ""
        val result = transport.request(url, authorization, null)
        if (result is CfsResult.Error) return result
        val (status, body) = (result as CfsResult.Ok).value
        if (status !in 200..299) return CfsResult.Error(calendarHttpError(status), status)
        if (body.length > CALENDAR_RESPONSE_CAP || body.toByteArray(Charsets.UTF_8).size > CALENDAR_RESPONSE_CAP) {
            return CfsResult.Error(CfsError.TOO_LARGE, status)
        }
        return result.parseCalendar { Json.parseToJsonElement(body) as? JsonObject ?: error("json") }
    }

    private data class CalendarBatch(
        val pages: Int, val total: Int, val pageSize: Int, val records: List<Pair<Long, CajuzCalendarFeed?>>,
    )
}

internal const val CFS_LINKED_CALENDAR_ID_PREFIX = "cfs-site-feed:"
private const val MAX_LINKED_PAGES = 2
private const val LINKED_RECORDS_PER_PAGE = 500
private val LINKED_RECORD_FIELDS = listOf("id", "title", "calendar", "calendar_key", "sessions")
private val LINKED_CALENDAR_KEY = Regex("ical-(?:cfs-)?[0-9]{1,20}")
private const val MAX_CALENDAR_PAGES = 5
private const val MAX_CALENDAR_EVENTS = 5_000
private const val CALENDAR_RECORDS_PER_PAGE = 100
private const val CALENDAR_FIELD_BATCH = 25
private const val CALENDAR_RESPONSE_CAP = 384 * 1024
private val CALENDAR_RECORD_FIELDS = listOf("id", "title", "kind", "archived", "status", "sessions")
private val CALENDAR_SESSION_FIELDS = setOf("id", "start_date", "start_time", "end_date", "end_time")
private val SESSION_ID = Regex("[A-Za-z0-9_-]{1,80}")
private val SITE_TIMESTAMP = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

private fun parseSiteZone(index: JsonObject): ZoneId {
    val zoneName = index.calendarText("timezone_string") ?: error("timezone_string")
    require(zoneName.length <= 80)
    if (zoneName.isNotBlank()) return ZoneId.of(zoneName)
    val offset = (index["gmt_offset"] as? JsonPrimitive)?.doubleOrNull ?: error("gmt_offset")
    require(offset.isFinite() && offset in -14.0..14.0)
    val minutes = offset * 60.0
    val rounded = kotlin.math.round(minutes)
    require(kotlin.math.abs(minutes - rounded) < 0.01)
    return ZoneOffset.ofTotalSeconds(rounded.toInt() * 60)
}

private fun indexedCalendarRows(json: JsonObject) = when (val a = json["items"]) {
    is JsonArray -> a.mapIndexed { i, v -> i to v }
    is JsonObject -> a.entries.map { (k, v) ->
        val index = k.toIntOrNull() ?: error("index")
        require(index.toString() == k)
        index to v
    }
    else -> error("items")
}

private fun parseLinkedEvent(record: JsonObject, siteZone: ZoneId, deviceZone: ZoneId): CajuzCalendarEvent {
    val id = record.calendarText("id")?.takeIf(SESSION_ID::matches) ?: error("id")
    val key = record.calendarText("calendar_key")?.takeIf(LINKED_CALENDAR_KEY::matches) ?: error("calendar key")
    val calendar = record.calendarText("calendar")
        ?.takeIf { it.isNotBlank() && it.length <= 600 } ?: error("calendar")
    val title = record.calendarText("title")
        ?.takeIf { it.isNotBlank() && it.length <= 600 } ?: error("title")
    val s = (record["sessions"] as? JsonArray)?.singleOrNull() as? JsonObject ?: error("session")
    val allDay = s.calendarNumber("all_day")?.booleanOrNull ?: error("all day")
    val location = s.calendarText("location")?.take(1024) ?: ""
    val start: LocalDateTime
    val end: LocalDateTime?
    if (allDay) {
        val first = LocalDate.parse(s.calendarText("start_date") ?: error("start date"))
        val last = LocalDate.parse(s.calendarText("end_date") ?: error("end date"))
        require(last >= first)
        start = first.atStartOfDay()
        // CFS returns inclusive dates and 23:59; the shared event model uses an exclusive end.
        end = last.plusDays(1).atStartOfDay()
    } else {
        val begin = parseSessionTime(s, "start", siteZone)
        val finish = parseSessionTime(s, "end", siteZone)
        require(finish >= begin)
        start = LocalDateTime.ofInstant(begin, deviceZone)
        end = finish.takeIf { it > begin }?.let { LocalDateTime.ofInstant(it, deviceZone) }
    }
    return CajuzCalendarEvent(
        "cfs-feed:$key:$id", title, location, "", start, end, allDay, calendar, CFS_LINKED_CALENDAR_ID_PREFIX + key,
    )
}

private fun parseImportIssue(
    record: JsonObject, reason: CalendarImportReason, rawSession: JsonObject? = null,
): CalendarImportIssue {
    val session = rawSession ?: (record["sessions"] as? JsonArray)?.singleOrNull() as? JsonObject
    return CalendarImportIssue(reason, record.calendarText("title")?.take(250).orEmpty(),
        session?.calendarText("start_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        record.calendarText("calendar")?.take(120).orEmpty())
}

private fun extractSessions(
    recordId: Long, record: JsonObject, siteZone: ZoneId, deviceZone: ZoneId, name: String,
): CajuzCalendarFeed {
    val title = record.calendarText("title")?.trim()?.takeIf { it.isNotEmpty() && it.length <= 600 }
        ?: return CajuzCalendarFeed(emptyList(), incomplete = true, issues = listOf(parseImportIssue(record, CalendarImportReason.INVALID)))
    val rawSessions = record["sessions"] as? JsonArray ?: return CajuzCalendarFeed(emptyList(), incomplete = true, issues = listOf(parseImportIssue(record, CalendarImportReason.INVALID)))
    if (rawSessions.isEmpty() || rawSessions.size > 160) return CajuzCalendarFeed(emptyList(), incomplete = true, issues = listOf(parseImportIssue(record, CalendarImportReason.INVALID)))
    val sessions = linkedMapOf<String, CajuzCalendarEvent>()
    val issues = mutableListOf<CalendarImportIssue>()
    for (row in rawSessions) {
        val event = runCatching {
            val s = row as? JsonObject ?: error("session")
            require(s.keys.containsAll(CALENDAR_SESSION_FIELDS))
            val id = s.calendarText("id")?.takeIf(SESSION_ID::matches) ?: error("session id")
            val start = parseSessionTime(s, "start", siteZone)
            val end = parseSessionTime(s, "end", siteZone)
            require(end >= start)
            val localStart = LocalDateTime.ofInstant(start, deviceZone)
            val localEnd = end.takeIf { it > start }?.let { LocalDateTime.ofInstant(it, deviceZone) }
            CajuzCalendarEvent("cfs:$recordId:$id", title, "", "", localStart, localEnd, false, name, CFS_SITE_CALENDAR_ID)
        }.getOrNull()
        when {
            event == null -> issues += parseImportIssue(record, CalendarImportReason.INVALID, row as? JsonObject)
            sessions.putIfAbsent(event.id, event) != null ->
                issues += parseImportIssue(record, CalendarImportReason.DUPLICATE, row as? JsonObject)
        }
    }
    return CajuzCalendarFeed(sessions.values.toList(), issues.isNotEmpty(), issues)
}

private fun parseSessionTime(session: JsonObject, field: String, zone: ZoneId): java.time.Instant {
    val date = session.calendarText("${field}_date")?.takeIf { it.length == 10 } ?: error("session date")
    val time = session.calendarText("${field}_time")?.takeIf { it.length == 5 } ?: error("session time")
    val local = LocalDateTime.parse("${date}T$time", SITE_TIMESTAMP)
    // Reject gaps rather than fabricating a timestamp the school did not enter.
    val offset = zone.rules.getValidOffsets(local).firstOrNull() ?: error("invalid local time")
    return local.toInstant(offset)
}

private fun JsonObject.calendarText(key: String) =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.calendarNumber(key: String) =
    (this[key] as? JsonPrimitive)?.takeUnless { it.isString }

private inline fun <T, U> CfsResult<T>.parseCalendar(f: (T) -> U): CfsResult<U> = when (this) {
    is CfsResult.Error -> this
    is CfsResult.Ok -> try { CfsResult.Ok(f(value)) }
    catch (_: IllegalArgumentException) { CfsResult.Error(CfsError.INVALID_RESPONSE) }
    catch (_: IllegalStateException) { CfsResult.Error(CfsError.INVALID_RESPONSE) }
    catch (_: java.time.DateTimeException) { CfsResult.Error(CfsError.INVALID_RESPONSE) }
}

private fun calendarHttpError(status: Int) = when (status) {
    401 -> CfsError.UNAUTHORIZED
    403 -> CfsError.FORBIDDEN
    404 -> CfsError.NOT_FOUND
    413 -> CfsError.TOO_LARGE
    in 300..399 -> CfsError.REDIRECT
    in 500..599 -> CfsError.SERVER
    else -> CfsError.REJECTED
}
