package com.wa.beastclient.domain.reminders

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

internal object ChatReminderTimes {
    fun later(now: ZonedDateTime): Long = now.plusHours(1).toInstant().toEpochMilli()

    fun tomorrow(now: ZonedDateTime): Long =
        now.toLocalDate().plusDays(1).atTime(9, 0).atZone(now.zone).toInstant().toEpochMilli()

    fun custom(date: LocalDate, time: LocalTime, zone: ZoneId): Long =
        date.atTime(time).atZone(zone).toInstant().toEpochMilli()

    fun valid(now: Long, triggerAt: Long): Boolean =
        triggerAt > now && triggerAt <= now + Duration.ofDays(366).toMillis()
}

internal fun canRemindChat(chatKnownPublic: Boolean, isChannel: Boolean): Boolean = chatKnownPublic && !isChannel
