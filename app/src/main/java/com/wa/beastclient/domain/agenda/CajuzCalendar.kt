package com.wa.beastclient.domain.agenda

import com.wa.beastclient.domain.cfs.CfsError
import com.wa.beastclient.domain.cfs.CfsResult
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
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

/** Keep today's in-memory agenda during a transient outage, never after access is denied. */
internal fun updateInboxSiteEvents(
    previous: List<CajuzCalendarEvent>,
    result: CfsResult<CajuzCalendarFeed>,
): List<CajuzCalendarEvent> = when (result) {
    is CfsResult.Ok -> result.value.events
    is CfsResult.Error -> when (result.reason) {
        CfsError.NETWORK, CfsError.SERVER -> previous
        else -> emptyList()
    }
}

/** Keep ongoing and future events; a missing end does not expire today's event early. */
internal fun upcomingCalendarEvents(events: List<CajuzCalendarEvent>, now: LocalDateTime): List<CajuzCalendarEvent> =
    events.filter { event ->
        (event.start.toLocalDate() > now.toLocalDate() || event.occursOn(now.toLocalDate())) &&
            (event.end == null || now < event.end)
    }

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

/** Imports explicit events and materializes recurring sessions in a bounded display window. */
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

    fun parse(source: String, deviceZone: ZoneId, today: LocalDate = LocalDate.now(deviceZone)): CajuzCalendarFeed {
        require(source.length <= MAX_BYTES)
        val components = ArrayDeque<String>()
        var active: MutableMap<String, Property>? = null
        val series = mutableListOf<Map<String, Property>>()
        val exceptions = mutableListOf<Map<String, Property>>()
        var scanBudget = 3_000_000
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
                        when {
                            fields.containsKey("RECURRENCE-ID") -> exceptions += fields
                            fields["STATUS"]?.value.equals("CANCELLED", true) -> Unit
                            fields.keys.any { it.substringBefore('#') in recurring } -> series += fields
                            else -> {
                                val event = runCatching { event(fields, deviceZone) }.getOrNull()
                                when {
                                    event == null -> skip(fields, CalendarImportReason.INVALID)
                                    event.id in events -> {
                                        skip(fields, CalendarImportReason.DUPLICATE)
                                        events[event.id] = event
                                    }
                                    else -> events[event.id] = event
                                }
                            }
                        }
                    }
                }
                "VERSION" -> if (components.size == 1) versionSeen = value == "2.0"
                in supported -> if (components.lastOrNull() == "VEVENT") {
                    active?.let { fields ->
                        val key = if (name in listProperties) name + "#" + lineCount else name
                        fields.putIfAbsent(key, Property(head.drop(1), value))
                    }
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
        val first = today.minusMonths(12).atStartOfDay()
        val last = today.plusMonths(24).plusDays(1).atStartOfDay()
        val rootByUid = series.associateBy { it["UID"]?.value }
        val overridden = mutableSetOf<String>()
        fun putInstance(fields: Map<String, Property>, occurrence: CajuzCalendarEvent) {
            if (events.size >= MAX_EVENTS && occurrence.id !in events) {
                if (!incomplete || issues.none { it.reason == CalendarImportReason.LIMIT }) skip(fields, CalendarImportReason.LIMIT)
            } else events[occurrence.id] = occurrence
        }
        fun inWindow(occurrence: CajuzCalendarEvent) =
            occurrence.start < last && (occurrence.end?.let { it > first } ?: (occurrence.start >= first))

        // Process overrides before generating the master series. A canceled exception
        // may have no DTSTART; its RECURRENCE-ID alone identifies the removed slot.
        for (fields in exceptions) {
            runCatching {
                val uid = requireNotNull(fields["UID"]?.value?.takeIf(String::isNotBlank))
                val key = requireNotNull(fields["RECURRENCE-ID"])
                // RANGE=THISANDFUTURE must never be interpreted as a single-date override.
                if (key.param("RANGE") != null) throw UnsupportedRecurrence()
                val anchor = rootByUid[uid]?.get("DTSTART")
                val id = recurringId(seriesPrefix(uid), localTime(key), fieldZone(key) ?: anchor?.let(::fieldZone))
                overridden += id
                if (!fields["STATUS"]?.value.equals("CANCELLED", true)) {
                    val inherited = rootByUid[uid].orEmpty().filterKeys { it in setOf("SUMMARY", "LOCATION", "DESCRIPTION") }
                    val occurrence = event(inherited + fields, deviceZone).copy(id = id)
                    if (inWindow(occurrence)) putInstance(fields, occurrence)
                }
            }.onFailure { skip(fields, if (it is UnsupportedRecurrence) CalendarImportReason.RECURRENCE else CalendarImportReason.INVALID) }
        }
        for (fields in series) {
            runCatching {
                val template = event(fields, deviceZone)
                val anchor = requireNotNull(fields["DTSTART"])
                val anchorLocal = localTime(anchor)
                val origin = fieldZone(anchor)
                val duration = template.end?.let { end ->
                    if (template.allDay || origin == null) Duration.between(template.start, end)
                    else fields["DTEND"]?.let { endField ->
                        Duration.between(anchorLocal.atZone(origin).toInstant(),
                            localTime(endField).atZone(fieldZone(endField) ?: origin).toInstant())
                    } ?: Duration.between(template.start, end)
                }
                val prefix = seriesPrefix(template.id)
                val omitted = propertyDates(fields, "EXDATE").map { field ->
                    recurringId(prefix, localTime(field), fieldZone(field) ?: origin)
                }.toSet()
                val additions = propertyDates(fields, "RDATE")
                if (fields.containsKey("EXRULE")) throw UnsupportedRecurrence()
                val rule = fields["RRULE"]?.let { parseRule(it.value, anchor, deviceZone) }
                fun record(sourceLocal: LocalDateTime, sourceZone: ZoneId?) {
                    val id = recurringId(prefix, sourceLocal, sourceZone)
                    if (id in omitted || id in overridden) return
                    val start = toDevice(sourceLocal, sourceZone, deviceZone)
                    val end = duration?.let { d ->
                        if (sourceZone == null) start.plus(d)
                        else sourceLocal.atZone(sourceZone).plus(d).withZoneSameInstant(deviceZone).toLocalDateTime()
                    }
                    val occurrence = template.copy(id = id, start = start, end = end)
                    if (inWindow(occurrence)) putInstance(fields, occurrence)
                }
                record(anchorLocal, origin)
                additions.forEach { field -> record(localTime(field), fieldZone(field) ?: origin) }
                if (rule != null) {
                    val localLast = origin?.let { last.atZone(deviceZone).withZoneSameInstant(it).toLocalDateTime() } ?: last
                    // Skip inactive periods when no COUNT depends on earlier instances.
                    val lowerBound = if (rule.count == null) first.minus(duration ?: Duration.ZERO).minusDays(2).toLocalDate()
                        else anchorLocal.toLocalDate()
                    expand(rule, anchorLocal, lowerBound, localLast.plusDays(1).toLocalDate(), origin, deviceZone,
                        spend = { if (--scanBudget < 0) throw RecurrenceLimit() }, record = { record(it, origin) })
                }
            }.onFailure { skip(fields, when (it) {
                is UnsupportedRecurrence -> CalendarImportReason.RECURRENCE
                is RecurrenceLimit -> CalendarImportReason.LIMIT
                else -> CalendarImportReason.INVALID
            }) }
        }
        return CajuzCalendarFeed(events.values.sortedWith(compareBy({ it.start }, { it.title }, { it.id })), incomplete, issues)
    }

    private val listProperties = setOf("RDATE", "EXDATE")
    private val recurring = setOf("RRULE", "RDATE", "EXDATE", "EXRULE", "RECURRENCE-ID")
    private val supported = setOf("UID", "DTSTART", "DTEND", "DURATION", "SUMMARY", "LOCATION", "DESCRIPTION", "STATUS") + recurring

    private fun localTime(field: Property): LocalDateTime =
        if (field.dayOnly()) LocalDate.parse(field.value, date).atStartOfDay()
        else LocalDateTime.parse(field.value.removeSuffix("Z"), time)

    private fun fieldZone(field: Property): ZoneId? =
        if (field.dayOnly()) null else if (field.value.endsWith('Z')) ZoneId.of("UTC") else field.param("TZID")?.let(ZoneId::of)

    private fun dateTime(field: Property, deviceZone: ZoneId): LocalDateTime =
        toDevice(localTime(field), fieldZone(field), deviceZone)

    private fun toDevice(local: LocalDateTime, origin: ZoneId?, deviceZone: ZoneId): LocalDateTime =
        origin?.let { local.atZone(it).withZoneSameInstant(deviceZone).toLocalDateTime() } ?: local

    private fun seriesPrefix(uid: String): String = "recurring:" +
        MessageDigest.getInstance("SHA-256").digest(uid.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun recurringId(prefix: String, start: LocalDateTime, origin: ZoneId?): String =
        "$prefix:${origin?.let { start.atZone(it).toInstant() } ?: start}"

    private fun propertyDates(fields: Map<String, Property>, name: String): List<Property> =
        fields.entries.filter { it.key.startsWith("$name#") }.flatMap { (_, field) ->
            field.value.split(',').map {
                if ('/' in it) throw UnsupportedRecurrence() // PERIOD may supply its own duration.
                field.copy(value = it)
            }
        }

    private class UnsupportedRecurrence : IllegalArgumentException()
    private class RecurrenceLimit : IllegalArgumentException()

    private enum class Frequency { DAILY, WEEKLY, MONTHLY, YEARLY }
    private data class Weekday(val day: DayOfWeek, val nth: Int?)
    private data class Rule(
        val frequency: Frequency, val step: Long, val count: Int?, val until: LocalDateTime?,
        val days: Set<Weekday>, val monthDays: Set<Int>, val months: Set<Int>, val positions: Set<Int>,
        val weekStart: DayOfWeek,
    )
    private val weekdays = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")
    private fun weekday(key: String): DayOfWeek = DayOfWeek.of(weekdays.indexOf(key) + 1)

    private fun parseRule(value: String, anchor: Property, zone: ZoneId): Rule {
        val pairs = value.uppercase(Locale.ROOT).split(';').map {
            require('=' in it)
            it.substringBefore('=') to it.substringAfter('=')
        }
        val parts = pairs.toMap()
        require(parts.size == pairs.size)
        if (parts.keys.any { it !in setOf("FREQ", "INTERVAL", "COUNT", "UNTIL", "BYDAY", "BYMONTHDAY", "BYMONTH", "BYSETPOS", "WKST") }) {
            throw UnsupportedRecurrence()
        }
        val freq = Frequency.values().firstOrNull { it.name == parts["FREQ"] } ?: throw UnsupportedRecurrence()
        fun numbers(key: String, min: Int, max: Int) = parts[key]?.split(',')?.map {
            it.toInt().also { n -> require(n != 0 && n in min..max) }
        }?.toSet().orEmpty()
        val days = parts["BYDAY"]?.split(',')?.map { item ->
            val ordinal = item.dropLast(2).takeIf { it.isNotEmpty() }?.toInt()
            require(ordinal == null || (ordinal != 0 && ordinal in -53..53 &&
                freq in setOf(Frequency.MONTHLY, Frequency.YEARLY)))
            Weekday(weekday(item.takeLast(2)), ordinal)
        }?.toSet().orEmpty()
        val count = parts["COUNT"]?.toInt()?.also { require(it > 0) }
        val until = parts["UNTIL"]?.let {
            require(count == null)
            val effective = if (!it.endsWith('Z') && it.length > 8) anchor.copy(value = it) else Property(emptyList(), it)
            dateTime(effective, zone).let { dt -> if (effective.dayOnly() && !anchor.dayOnly()) dt.plusDays(1).minusNanos(1) else dt }
        }
        val monthDays = numbers("BYMONTHDAY", -31, 31)
        val months = numbers("BYMONTH", 1, 12)
        val positions = numbers("BYSETPOS", -366, 366)
        require(freq != Frequency.WEEKLY || monthDays.isEmpty())
        require(positions.isEmpty() || days.isNotEmpty() || monthDays.isNotEmpty() || months.isNotEmpty())
        return Rule(freq, parts["INTERVAL"]?.toInt()?.also { require(it > 0) }?.toLong() ?: 1L, count, until,
            days, monthDays, months, positions, parts["WKST"]?.let(::weekday) ?: DayOfWeek.MONDAY)
    }

    private fun expand(
        rule: Rule, anchor: LocalDateTime, lower: LocalDate, upper: LocalDate,
        origin: ZoneId?, deviceZone: ZoneId, spend: () -> Unit,
        record: (LocalDateTime) -> Unit,
    ) {
        val anchorDay = anchor.toLocalDate()
        fun period(day: LocalDate): LocalDate = when (rule.frequency) {
            Frequency.DAILY -> day
            Frequency.WEEKLY -> day.minusDays(Math.floorMod(day.dayOfWeek.value - rule.weekStart.value, 7).toLong())
            Frequency.MONTHLY -> day.withDayOfMonth(1)
            Frequency.YEARLY -> day.withDayOfYear(1)
        }
        val unit = when (rule.frequency) {
            Frequency.DAILY -> ChronoUnit.DAYS
            Frequency.WEEKLY -> ChronoUnit.WEEKS
            Frequency.MONTHLY -> ChronoUnit.MONTHS
            Frequency.YEARLY -> ChronoUnit.YEARS
        }
        val initial = period(anchorDay)
        val distance = unit.between(initial, period(maxOf(anchorDay, lower)))
        var current = initial.plus((distance / rule.step) * rule.step, unit)
        var count = 1 // DTSTART is always the first occurrence, even when excluded by EXDATE.
        while (current < upper && (rule.count == null || count < rule.count)) {
            val periodEnd = current.plus(1, unit)
            val candidates = ArrayList<LocalDateTime>()
            var day = current
            while (day < periodEnd) {
                spend()
                val candidate = day.atTime(anchor.toLocalTime())
                if (matches(rule, day, anchorDay) && origin?.rules?.getValidOffsets(candidate)?.isNotEmpty() != false) candidates += candidate
                day = day.plusDays(1)
            }
            val selected = if (rule.positions.isEmpty()) candidates else rule.positions.mapNotNull { index ->
                candidates.getOrNull(if (index > 0) index - 1 else candidates.size + index)
            }.distinct().sorted()
            for (local in selected) {
                if (local <= anchor) continue
                val at = toDevice(local, origin, deviceZone)
                if (rule.until?.let { at > it } == true) return
                count++
                if (local.toLocalDate() >= lower) record(local)
                if (rule.count == count) return
            }
            current = current.plus(rule.step, unit)
        }
    }

    private fun matches(rule: Rule, day: LocalDate, anchor: LocalDate): Boolean {
        if (rule.months.isNotEmpty() && day.monthValue !in rule.months) return false
        if (rule.monthDays.isNotEmpty() && day.dayOfMonth !in rule.monthDays &&
            day.dayOfMonth - day.lengthOfMonth() - 1 !in rule.monthDays) return false
        if (rule.days.isNotEmpty()) {
            val yearScope = rule.frequency == Frequency.YEARLY && rule.months.isEmpty()
            val index = if (yearScope) day.dayOfYear else day.dayOfMonth
            val length = if (yearScope) day.lengthOfYear() else day.lengthOfMonth()
            return rule.days.any {
                it.day == day.dayOfWeek && (it.nth == null || it.nth == (index - 1) / 7 + 1 ||
                    it.nth == -((length - index) / 7 + 1))
            }
        }
        return when (rule.frequency) {
            Frequency.DAILY -> true
            Frequency.WEEKLY -> day.dayOfWeek == anchor.dayOfWeek
            Frequency.MONTHLY -> rule.monthDays.isNotEmpty() || day.dayOfMonth == anchor.dayOfMonth
            Frequency.YEARLY -> rule.monthDays.isNotEmpty() ||
                (day.dayOfMonth == anchor.dayOfMonth && (rule.months.isNotEmpty() || day.month == anchor.month))
        }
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
