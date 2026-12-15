package com.wa.beastclient.domain.agenda

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

internal data class CajuzCalendarEvent(
    val id: String,
    val title: String,
    val location: String,
    val description: String,
    val start: LocalDateTime,
    val end: LocalDateTime?,
    val allDay: Boolean,
    val calendarName: String = "",
    val calendarId: String = "",
) {
    fun occursOn(day: LocalDate): Boolean =
        start.toLocalDate() <= day && (end?.let { it > day.atStartOfDay() } ?: (start.toLocalDate() == day))
}

/** Show sessions on every day they overlap, including before today's start time. */
internal fun inboxCalendarEvents(events: List<CajuzCalendarEvent>, now: LocalDateTime): List<CajuzCalendarEvent> =
    events.asSequence()
        .filter { it.occursOn(now.toLocalDate()) && (it.end == null || now < it.end) }
        .distinctBy { it.calendarId to it.id }
        .sortedWith(compareBy({ !it.allDay }, { it.start }, { it.title }, { it.calendarId }, { it.id }))
        .toList()

internal fun nextCalendarEventToday(events: List<CajuzCalendarEvent>, now: LocalDateTime): CajuzCalendarEvent? =
    events.asSequence()
        .filter { !it.allDay && it.start.toLocalDate() == now.toLocalDate() && it.start >= now }
        .minWithOrNull(compareBy({ it.start }, { it.title }, { it.id }))

internal const val MAX_IMPORT_ISSUES = 200

internal enum class CalendarImportReason { RECURRENCE, INVALID, DUPLICATE, LIMIT }

internal data class CalendarImportIssue(
    val reason: CalendarImportReason,
    val title: String = "",
    val date: LocalDate? = null,
    val source: String = "",
)

internal data class CajuzCalendarFeed(
    val events: List<CajuzCalendarEvent>,
    val incomplete: Boolean = false,
    val issues: List<CalendarImportIssue> = emptyList(),
)

/** The CFS export emits explicit sessions. Don't fabricate recurring instances from unsupported rules. */
internal object CajuzCalendarParser {
    const val MAX_BYTES = 3 * 1024 * 1024
    private const val MAX_EVENTS = 5000
    private const val MAX_LINES = 100_000
    private const val MAX_LINE_LENGTH = 32768
    private val date = DateTimeFormatter.ofPattern("uuuuMMdd", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
    private val time = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

    private data class Property(val params: List<String>, val value: String) {
        fun param(key: String): String? = params.firstOrNull { it.substringBefore('=').equals(key, true) }
            ?.substringAfter('=')?.trim('"')
        fun dayOnly(): Boolean = param("VALUE").equals("DATE", ignoreCase = true) || value.length == 8
    }

    fun parse(source: String, deviceZone: ZoneId): CajuzCalendarFeed {
        require(source.length <= MAX_BYTES)
        val components = ArrayDeque<String>()
        var active: MutableMap<String, Property>? = null
        val events = linkedMapOf<String, CajuzCalendarEvent>()
        var calendarStarted = false
        var versionSeen = false
        var calendarEnded = false
        val issues = mutableListOf<CalendarImportIssue>()
        var incomplete = false
        fun skip(fields: Map<String, Property>, reason: CalendarImportReason) {
            incomplete = true
            if (issues.size < MAX_IMPORT_ISSUES) issues += CalendarImportIssue(reason,
                decode(fields["SUMMARY"], 250),
                fields["DTSTART"]?.let { runCatching { dateTime(it, deviceZone).toLocalDate() }.getOrNull() })
        }
        var count = 0
        var lineCount = 0
        var pending = StringBuilder()
        fun accept(line: String) {
            if (line.isBlank()) return
            require(!calendarEnded)
            // Locate the property's actual delimiter, ignoring colons inside quoted parameters.
            var quote = false
            val colon = line.indexOfFirst {
                if (it == '"') quote = !quote
                it == ':' && !quote
            }
            if (colon <= 0) {
                require(components.isNotEmpty())
                return
            }
            val head = line.substring(0, colon).split(';')
            val name = head.first().uppercase(Locale.ROOT)
            val value = line.substring(colon + 1)
            when (name) {
                "BEGIN" -> {
                    val component = value.uppercase(Locale.ROOT)
                    when {
                        components.isEmpty() -> {
                            require(!calendarStarted && component == "VCALENDAR")
                            calendarStarted = true
                        }
                        component == "VEVENT" -> {
                            require(components.size == 1 && ++count <= MAX_EVENTS)
                            active = mutableMapOf()
                        }
                        else -> require(component != "VCALENDAR" && components.size < 8)
                    }
                    components.addLast(component)
                }
                "END" -> {
                    val component = value.uppercase(Locale.ROOT)
                    require(components.removeLastOrNull() == component)
                    if (component == "VCALENDAR") calendarEnded = true
                    if (component == "VEVENT") {
                        val fields = checkNotNull(active)
                        active = null
                        if (fields["STATUS"]?.value.equals("CANCELLED", true)) return
                        if (fields.keys.any { it in recurring }) {
                            skip(fields, CalendarImportReason.RECURRENCE)
                            return
                        }
                        val event = runCatching { event(fields, deviceZone) }.getOrNull()
                        when {
                            event == null -> skip(fields, CalendarImportReason.INVALID)
                            event.id in events -> {
                                skip(fields, CalendarImportReason.DUPLICATE)
                                events[event.id] = event // Preserve existing last-record behavior.
                            }
                            else -> events[event.id] = event
                        }
                    }
                }
                "VERSION" -> if (components.size == 1) versionSeen = value == "2.0"
                in supported -> if (components.lastOrNull() == "VEVENT") {
                    active?.putIfAbsent(name, Property(head.drop(1), value))
                }
                else -> require(components.isNotEmpty())
            }
        }
        source.removePrefix("\uFEFF").lineSequence().forEach { raw ->
            require(++lineCount <= MAX_LINES)
            if (raw.startsWith(' ') || raw.startsWith('\t')) {
                require(pending.length + raw.length <= MAX_LINE_LENGTH)
                pending.append(raw, 1, raw.length)
            } else {
                require(raw.length <= MAX_LINE_LENGTH)
                accept(pending.toString())
                pending = StringBuilder(raw)
            }
        }
        accept(pending.toString())
        require(calendarEnded && versionSeen && components.isEmpty())
        return CajuzCalendarFeed(events.values.sortedWith(compareBy({ it.start }, { it.title }, { it.id })), incomplete, issues)
    }

    private val recurring = setOf("RRULE", "RDATE", "EXDATE", "EXRULE", "RECURRENCE-ID")
    private val supported = setOf("UID", "DTSTART", "DTEND", "DURATION", "SUMMARY", "LOCATION", "DESCRIPTION", "STATUS") + recurring

    private fun dateTime(field: Property, deviceZone: ZoneId): LocalDateTime {
        if (field.dayOnly()) return LocalDate.parse(field.value, date).atStartOfDay()
        val parsed = LocalDateTime.parse(field.value.removeSuffix("Z"), time)
        val zone = if (field.value.endsWith('Z')) ZoneId.of("UTC") else field.param("TZID")?.let(ZoneId::of)
        return if (zone == null) parsed else parsed.atZone(zone).withZoneSameInstant(deviceZone).toLocalDateTime()
    }

    private fun event(fields: Map<String, Property>, deviceZone: ZoneId): CajuzCalendarEvent {
        val uid = requireNotNull(fields["UID"]?.value?.takeIf(String::isNotBlank))
        val starts = requireNotNull(fields["DTSTART"])
        val start = dateTime(starts, deviceZone)
        val allDay = starts.dayOnly()
        val end = fields["DTEND"]?.let {
            require(allDay == it.dayOnly())
            dateTime(it, deviceZone).also { end -> require(end > start) }
        } ?: fields["DURATION"]?.let {
            val duration = Duration.parse(it.value)
            require(!duration.isNegative && !duration.isZero)
            require(!allDay || (duration.seconds % 86_400L == 0L && duration.nano == 0))
            start.plus(duration)
        } ?: if (allDay) start.plusDays(1) else null
        return CajuzCalendarEvent(uid, decode(fields["SUMMARY"], 250), decode(fields["LOCATION"], 350),
            decode(fields["DESCRIPTION"], 2000), start, end, allDay)
    }

    private fun decode(property: Property?, limit: Int): String {
        val value = property?.value ?: return ""
        return buildString {
            var i = 0
            while (i < value.length && length < limit) {
                val c = value[i++]
                if (c == '\\' && i < value.length) {
                    when (val escaped = value[i++]) {
                        'n', 'N' -> append('\n')
                        '\\', ';', ',' -> append(escaped)
                        else -> append('\\').append(escaped)
                    }
                } else if (!c.isISOControl() || c == '\t') append(c)
            }
        }.trim()
    }
}
