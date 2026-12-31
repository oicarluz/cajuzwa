package com.wa.beastclient.domain.mail

import org.jsoup.Jsoup
import org.jsoup.nodes.TextNode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.*

@Serializable
internal class MailHeader(val id: String, val subject: String, val sender: String, val date: String, val seen: Boolean,
    val timestampMillis: Long? = null, val senderAddress: String? = null, val outgoing: Boolean = false,
    val threadId: String? = null, val snippet: String? = null)
@Serializable
internal class MailInbox(val binding: String, val address: String, val items: List<MailHeader>)
internal enum class MailProblem { AUTH, ACCESS, CONFIG, NETWORK, TOO_LARGE, STALE, FOLDER, BODY_NOT_DOWNLOADED }
internal class MailException(val problem: MailProblem) : Exception()

@Serializable
internal class ImapAccount(val address: String, val host: String, val secret: String) {
    val id: String get() = "$host:${address.lowercase()}"
    override fun toString(): String = "ImapAccount(redacted)"
}

internal fun mailAccount(address: String, host: String, secret: String): ImapAccount? {
    val email = address.trim()
    if (email.length !in 3..254 || !email.matches(Regex("[^@\\s<>]+@[A-Za-z0-9.-]+")) || email.any(Char::isISOControl)) return null
    val mx = host.trim().lowercase().ifEmpty {
        if (email.endsWith("@gmail.com", true) || email.endsWith("@googlemail.com", true)) "imap.gmail.com"
        else return null
    }
    if (mx.length > 253 || !mx.split('.').all { it.matches(Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")) } || '.' !in mx) return null
    val password = if (mx == "imap.gmail.com") secret.filterNot(Char::isWhitespace) else secret
    if (password.length !in 1..256 || password.any(Char::isISOControl)) return null
    return ImapAccount(email, mx, password)
}

internal enum class MailFolder(val specialUse: String) {
    INBOX(""), SENT("\\Sent"), SPAM("\\Junk"), TRASH("\\Trash"), DRAFT(""), ARCHIVED(""), LATER("");
}

internal fun mailFolderFromAttributes(attributes: Array<String>): MailFolder? =
    MailFolder.entries.firstOrNull { folder ->
        folder != MailFolder.INBOX && folder.specialUse.isNotEmpty() && attributes.any { it.equals(folder.specialUse, ignoreCase = true) }
    }

internal fun imapFolderBinding(accountId: String, kind: MailFolder, path: String, validity: Long): String {
    val scope = listOf(accountId, kind.name, path).joinToString("") { "${it.length}:$it" }
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(scope.encodeToByteArray())
    return digest.joinToString("") { "%02x".format(it.toInt() and 255) } + ":" + validity
}

internal interface MailSource {
    suspend fun inbox(refresh: Boolean): MailInbox
    suspend fun read(binding: String, id: String): String
}

internal fun messageText(part: Part, depth: Int = 0, budget: IntArray = intArrayOf(48), formatted: Boolean = false): String? {
    if (depth > 5 || budget[0]-- <= 0 || Part.ATTACHMENT.equals(part.disposition, true) ||
        !part.fileName.isNullOrBlank()) return null
    if (part.isMimeType("text/plain")) return (part.content as? String)?.take(60_000)
    if (part.isMimeType("text/html")) return (part.content as? String)?.let {
        if (formatted) encodeFormattedMail(it) else emailHtmlText(it)
    }
    if (!part.isMimeType("multipart/*")) return null
    val parts = part.content as? Multipart ?: return null
    val candidates = (0 until minOf(parts.count, 24)).map(parts::getBodyPart)
    if (!part.isMimeType("multipart/alternative")) return candidates.firstNotNullOfOrNull {
        messageText(it, depth + 1, budget, formatted)?.takeIf(String::isNotBlank)
    }
    // Versions of the same body: start with sanitized HTML, but do not discard
    // an otherwise readable message solely because one version is broken.
    var firstFailure: Exception? = null
    for (candidate in candidates.sortedBy { if (it.isMimeType("text/html")) 0 else 1 }) {
        try {
            messageText(candidate, depth + 1, budget, formatted)?.takeIf(String::isNotBlank)?.let { return it }
        } catch (error: MessagingException) {
            if (firstFailure == null) firstFailure = error
        } catch (error: java.io.IOException) {
            if (firstFailure == null) firstFailure = error
        }
    }
    firstFailure?.let { throw it }
    return null
}

/** Render only visible text. No browser, scripts, image requests, or tracking pixels. */
internal fun emailHtmlText(html: String): String {
    val document = Jsoup.parse(html.take(2 * 1024 * 1024))
    val body = document.body()
    body.select("head, title, style, script, noscript, template, iframe, object, svg, form, [hidden]").remove()
    removeHiddenMailContent(body)
    body.getAllElements().forEach { element ->
        if (element.closest("pre") == null) element.textNodes().forEach {
            it.text(it.wholeText.replace(Regex("\\s+"), " "))
        }
    }
    body.select("a[href]").asSequence().take(80).toList().forEach { anchor ->
        val url = mailWebLink(anchor.attr("href"))
        if (url != null && anchor.text() != url) anchor.after(TextNode(" <$url>"))
    }
    body.select("li").forEach { it.prependChild(TextNode("• ")) }
    body.select("p, h1, h2, h3, h4, h5, h6, blockquote").forEach { it.after(TextNode("\n\n")) }
    body.select("div, li, tr, section").forEach { it.after(TextNode("\n")) }
    body.select("td, th").forEach { it.after(TextNode(" ")) }
    return body.wholeText().replace(Regex("[^\\S\\n]+"), " ")
        .replace(Regex(" *\n *"), "\n").replace(Regex("\n{3,}"), "\n\n").trim().take(60_000)
}


private val sentMailIdPattern = Regex("s_[a-f0-9]{24}_[0-9]{1,20}_[0-9]{1,20}")
internal fun parseSentMailId(id: String): Long? =
    id.takeIf(sentMailIdPattern::matches)?.substringAfterLast('_')?.toLongOrNull()?.takeIf { it > 0 }


// Don't place a group mailing or BCC in somebody's one-to-one timeline.
internal fun sentMailPeer(message: Message): InternetAddress? {
    if (!message.getRecipients(Message.RecipientType.CC).isNullOrEmpty() ||
        !message.getRecipients(Message.RecipientType.BCC).isNullOrEmpty()) return null
    return (message.getRecipients(Message.RecipientType.TO)?.singleOrNull() as? InternetAddress)
        ?.takeUnless { it.isGroup }
}

/** HTTP links are only opened by an explicit tap, never while rendering or syncing mail. */
internal fun mailWebLink(value: String): String? {
    val raw = value.trim().takeIf { it.length in 9..3000 && it.none { ch -> ch.isWhitespace() || ch.isISOControl() } }
        ?: return null
    val url = raw.toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    return url.toString()
}

internal fun unwrapMailLinks(body: String): String =
    Regex("""<{1,2}(https?://[^<>]{1,3000})>{1,2}""", RegexOption.IGNORE_CASE).replace(body) { match ->
        val candidate = match.groupValues[1]
        val joined = if (candidate.any { it == '\n' || it == '\r' }) candidate.filterNot(Char::isWhitespace) else candidate
        mailWebLink(joined) ?: match.value
    }
