package com.wa.beastclient.domain.mail

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.mail.internet.InternetAddress

internal data class MailConversation(
    val key: String,
    val name: String,
    val address: String?,
    val messages: List<MailHeader>,
) {
    val latest get() = messages.first()
    val latestIncoming get() = messages.firstOrNull { !it.outgoing }
    val unreadCount get() = messages.count { !it.outgoing && !it.seen }
}

private data class MailSender(val name: String, val address: String?)

private fun mailSender(header: MailHeader): MailSender {
    val parsed = runCatching { InternetAddress.parseHeader(header.sender, true).singleOrNull() }
        .getOrNull()?.takeUnless { it.isGroup }
    val address = (header.senderAddress ?: parsed?.address)?.trim()?.takeIf {
        it.length in 3..254 && '@' in it && it.substringBeforeLast('@').isNotBlank() &&
            it.substringAfterLast('@').isNotBlank() && it.none { ch -> ch.isISOControl() }
    }
    val name = parsed?.personal?.trim()?.takeIf { it.isNotEmpty() }
        ?: address?.substringBeforeLast('@')
        ?: header.sender.trim()
    return MailSender(name, address)
}

/** Group a single mailbox only. Display names never determine sender identity. */
internal fun mailConversations(items: List<MailHeader>, showSentOnly: Boolean = false): List<MailConversation> =
    items.distinctBy { it.id }
        .sortedByDescending { it.timestampMillis ?: Long.MIN_VALUE }
        .map { it to mailSender(it) }
        .groupBy { (header, sender) ->
            header.threadId?.let { "gmail-thread:$it" } ?: sender.address?.let {
                val domain = it.substringAfterLast('@').lowercase(Locale.ROOT)
                val local = it.substringBeforeLast('@')
                val stableLocal = if (domain == "gmail.com" || domain == "googlemail.com") local.lowercase(Locale.ROOT) else local
                "address:$stableLocal@$domain"
            } ?: "message:${header.id}"
        }
        .mapNotNull { (key, rows) ->
            val sender = rows.firstOrNull { !it.first.outgoing }?.second ?: if (showSentOnly || key.startsWith("gmail-thread:")) rows.first().second else return@mapNotNull null
            MailConversation(key, sender.name, sender.address, rows.map { it.first })
        }

private val mailSearchMarks = Regex("\\p{M}+")
private val mailSearchSpaces = Regex("\\s+")

internal fun normalizeMailSearch(text: String): String =
    Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(mailSearchMarks, "")

/** Search the displayed mailbox, including its local copy, without contacting the provider. */
internal fun filterMailConversations(
    groups: List<MailConversation>, query: String, indexedBodies: Map<String, String> = emptyMap(),
): List<MailConversation> {
    val terms = normalizeMailSearch(query).trim().split(mailSearchSpaces).filter(String::isNotBlank)
    if (terms.isEmpty()) return groups
    return groups.filter { group ->
        val contact = normalizeMailSearch("${group.name} ${group.address.orEmpty()}")
        val remaining = terms.filterNot { it in contact }
        remaining.isEmpty() || group.messages.any { message ->
            val subject = normalizeMailSearch(message.subject)
            remaining.all { it in subject || indexedBodies[message.id]?.contains(it) == true }
        }
    }
}

internal fun mailShortDate(
    timestampMillis: Long?,
    zone: ZoneId,
    today: LocalDate,
    yesterdayLabel: String,
): String {
    val value = timestampMillis?.let { Instant.ofEpochMilli(it).atZone(zone) } ?: return ""
    val date = value.toLocalDate()
    return when (date) {
        today -> value.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))
        today.minusDays(1) -> yesterdayLabel
        else -> value.format(DateTimeFormatter.ofPattern(if (today.year == date.year) "dd/MM" else "dd/MM/yy", Locale.ROOT))
    }
}
