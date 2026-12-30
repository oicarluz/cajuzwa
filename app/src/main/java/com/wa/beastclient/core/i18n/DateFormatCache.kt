package com.wa.beastclient.core.i18n

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Reuses date formatters instead of building a new [SimpleDateFormat] for every timestamp.
 *
 * Every chat bubble and chat row formats its time each time it's drawn. Building a
 * SimpleDateFormat loads locale data and allocates a calendar, so doing it per row while
 * scrolling adds up. Formatters are cached per thread (SimpleDateFormat isn't thread-safe) and
 * per pattern, locale and time zone, so a language or time zone change still takes effect.
 */
object DateFormatCache {

    private val perThread = ThreadLocal<HashMap<String, SimpleDateFormat>>()

    fun get(pattern: String, locale: Locale = Locale.getDefault()): SimpleDateFormat {
        val zone = TimeZone.getDefault()
        val key = pattern + '\u0000' + locale.toLanguageTag() + '\u0000' + zone.id
        val map = perThread.get() ?: HashMap<String, SimpleDateFormat>().also { perThread.set(it) }
        return map.getOrPut(key) {
            SimpleDateFormat(pattern, locale).apply { timeZone = zone }
        }
    }

    fun format(pattern: String, epochMs: Long, locale: Locale = Locale.getDefault()): String =
        get(pattern, locale).format(Date(epochMs))

    /** Cajuz's Brazilian UI uses the conventional 24-hour clock and day-first dates. */
    internal fun usesBrazilianChatDates(locale: Locale = Locale.getDefault()): Boolean =
        locale.language == "pt" && (locale.country.isEmpty() || locale.country == "BR")

    fun formatChatClock(
        epochMs: Long,
        includeSeconds: Boolean,
        use24Hour: Boolean,
        locale: Locale = Locale.getDefault()
    ): String {
        if (epochMs <= 0L) return ""
        val hour24 = use24Hour || usesBrazilianChatDates(locale)
        val pattern = when {
            hour24 && includeSeconds -> "HH:mm:ss"
            hour24 -> "HH:mm"
            includeSeconds -> "h:mm:ss a"
            else -> "h:mm a"
        }
        return format(pattern, epochMs, locale)
    }

    fun formatChatShortDate(epochMs: Long, locale: Locale = Locale.getDefault()): String {
        val pattern = if (usesBrazilianChatDates(locale)) {
            "dd/MM/yyyy"
        } else {
            (java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, locale) as? SimpleDateFormat)
                ?.toPattern() ?: "d/M/yy"
        }
        return format(pattern, epochMs, locale)
    }

    fun formatChatLongDate(epochMs: Long, locale: Locale = Locale.getDefault()): String {
        val pattern = if (usesBrazilianChatDates(locale)) {
            "d 'de' MMMM 'de' yyyy"
        } else {
            (java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, locale) as? SimpleDateFormat)
                ?.toPattern() ?: "MMMM d, yyyy"
        }
        return format(pattern, epochMs, locale)
    }

    /** Compact date for the timestamp shown beside an edited or deleted message. */
    fun formatChatDayMonth(epochMs: Long, locale: Locale = Locale.getDefault()): String =
        format(if (usesBrazilianChatDates(locale)) "dd/MM" else "MMM d", epochMs, locale)
}
