package com.wa.beastclient.domain.mail

import org.jsoup.Jsoup
import org.jsoup.nodes.TextNode
import com.sun.mail.imap.IMAPFolder
import com.wa.beastclient.domain.cfs.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.Credentials
import java.util.Properties
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.*

@Serializable
internal class MailHeader(val id: String, val subject: String, val sender: String, val date: String, val seen: Boolean,
    val timestampMillis: Long? = null, val senderAddress: String? = null)
@Serializable
internal class MailInbox(val binding: String, val address: String, val items: List<MailHeader>)
internal enum class MailProblem { AUTH, ACCESS, CONFIG, NETWORK, TOO_LARGE, STALE }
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

internal interface MailSource {
    suspend fun inbox(refresh: Boolean): MailInbox
    suspend fun read(binding: String, id: String): String
}

internal class SchoolMailSource(
    private val connection: CfsConnection,
    private val transport: CfsTransport = CfsOkHttpTransport,
) : MailSource {
    private suspend fun request(path: String, params: Map<String, String> = emptyMap(), body: String? = null): JsonObject {
        val config = normalizedCfsConnection(connection) ?: throw MailException(MailProblem.CONFIG)
        val base = validCfsBaseUrl(config.baseUrl) ?: throw MailException(MailProblem.CONFIG)
        val url = base.newBuilder().encodedPath(base.encodedPath.trimEnd('/') + "/")
            .addQueryParameter("rest_route", "/cfs/v1/email$path").apply {
                params.forEach { (k, v) -> addQueryParameter(k, v) }
            }.build()
        val response = transport.request(url, Credentials.basic(config.username, config.applicationPassword, Charsets.UTF_8), body)
        val value = (response as? CfsResult.Ok)?.value ?: throw MailException(
            if ((response as? CfsResult.Error)?.reason == CfsError.TOO_LARGE) MailProblem.TOO_LARGE else MailProblem.NETWORK)
        if (value.status != 200) throw MailException(when (value.status) {
            401 -> MailProblem.AUTH
            403 -> MailProblem.ACCESS
            404, 409 -> if (path == "/message") MailProblem.STALE else MailProblem.CONFIG
            413 -> MailProblem.TOO_LARGE
            else -> MailProblem.NETWORK
        })
        return try { Json.parseToJsonElement(value.body) as? JsonObject ?: throw MailException(MailProblem.NETWORK) }
        catch (_: IllegalArgumentException) { throw MailException(MailProblem.NETWORK) }
    }

    override suspend fun inbox(refresh: Boolean): MailInbox {
        var list = request("", mapOf("folder" to "inbox"))
        if (refresh && (list["imap_available"] as? JsonPrimitive)?.booleanOrNull == true) {
            val account = list.binding()
            request("/sync", body = buildJsonObject { put("account", account) }.toString())
            list = request("", mapOf("folder" to "inbox"))
            if (list.binding() != account) throw MailException(MailProblem.STALE)
        }
        val items = list["items"] as? JsonArray ?: throw MailException(MailProblem.NETWORK)
        return MailInbox(list.binding(), list.str("address").take(254), items.take(80).mapNotNull { entry ->
            val row = entry as? JsonObject ?: return@mapNotNull null
            val id = row.str("id")
            if (!id.matches(Regex("[0-9]{1,12}:[0-9]{1,12}"))) return@mapNotNull null
            MailHeader(id, row.str("subject").take(1000), row.str("from").take(1000), row.str("date").take(100),
                (row["seen"] as? JsonPrimitive)?.booleanOrNull == true,
                (row["ts"] as? JsonPrimitive)?.longOrNull?.takeIf { it in 1..253_402_300_799L }?.times(1000))
        }.distinctBy { it.id })
    }

    override suspend fun read(binding: String, id: String): String {
        if (!binding.matches(Regex("[a-f0-9]{64}")) || !id.matches(Regex("[0-9]{1,12}:[0-9]{1,12}")))
            throw MailException(MailProblem.STALE)
        return request("/message", mapOf("id" to id, "account" to binding)).str("body").take(60_000)
    }

    private fun JsonObject.str(key: String): String = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
    private fun JsonObject.binding(): String = str("account").takeIf { it.matches(Regex("[a-f0-9]{64}")) }
        ?: throw MailException(MailProblem.CONFIG)
}

internal class ImapMailSource(private val account: ImapAccount) : MailSource {
    private suspend fun <T> inboxFolder(block: (IMAPFolder) -> T): T = withContext(Dispatchers.IO) {
        val props = Properties().apply {
            setProperty("mail.imaps.ssl.enable", "true")
            setProperty("mail.imaps.ssl.checkserveridentity", "true")
            setProperty("mail.imaps.ssl.protocols", "TLSv1.2 TLSv1.3")
            setProperty("mail.imaps.connectiontimeout", "8000")
            setProperty("mail.imaps.timeout", "12000")
            setProperty("mail.imaps.writetimeout", "10000")
            setProperty("mail.imaps.peek", "true")
        }
        val store = Session.getInstance(props).getStore("imaps")
        var inbox: IMAPFolder? = null
        try {
            store.connect(account.host, 993, account.address, account.secret)
            val opened = store.getFolder("INBOX") as IMAPFolder
            inbox = opened
            opened.open(Folder.READ_ONLY)
            block(opened)
        } catch (e: MailException) { throw e }
        catch (e: CancellationException) { throw e }
        catch (_: AuthenticationFailedException) { throw MailException(MailProblem.AUTH) }
        catch (_: Exception) { throw MailException(MailProblem.NETWORK) }
        finally {
            runCatching { inbox?.let { if (it.isOpen) it.close(false) } }
            runCatching { store.close() }
        }
    }

    override suspend fun inbox(refresh: Boolean): MailInbox = inboxFolder { folder ->
        val n = folder.messageCount
        val messages = if (n > 0) folder.getMessages((n - 39).coerceAtLeast(1), n) else emptyArray()
        if (messages.isNotEmpty()) folder.fetch(messages, FetchProfile().apply {
            add(FetchProfile.Item.ENVELOPE); add(FetchProfile.Item.FLAGS); add(UIDFolder.FetchProfileItem.UID)
        })
        val headers = messages.reversed().mapNotNull { message ->
            val uid = folder.getUID(message)
            val from = message.from?.firstOrNull()
            val date = message.sentDate ?: message.receivedDate
            if (uid <= 0L) null else MailHeader(uid.toString(), message.subject.orEmpty().take(1000),
                from?.toString().orEmpty().take(1000), date?.toString().orEmpty(),
                message.isSet(Flags.Flag.SEEN), date?.time, (from as? InternetAddress)?.address?.take(254))
        }
        MailInbox(folder.uidValidity.toString(), account.address, headers)
    }

    override suspend fun read(binding: String, id: String): String = inboxFolder { folder ->
        val uid = id.toLongOrNull()?.takeIf { it > 0 } ?: throw MailException(MailProblem.STALE)
        if (folder.uidValidity.toString() != binding) throw MailException(MailProblem.STALE)
        val message = folder.getMessageByUID(uid) ?: throw MailException(MailProblem.STALE)
        if (message.size !in 1..(2 * 1024 * 1024)) throw MailException(MailProblem.TOO_LARGE)
        messageText(message, 0, intArrayOf(48)).orEmpty().take(60_000)
    }

    suspend fun downloadRecent(
        binding: String,
        ids: List<String>,
        onBody: (String, String) -> Unit,
    ) = inboxFolder { folder ->
        if (folder.uidValidity.toString() != binding) throw MailException(MailProblem.STALE)
        val messages = folder.getMessagesByUID(ids.mapNotNull(String::toLongOrNull).toLongArray())
        val active = messages.filterNotNull().toTypedArray()
        if (active.isNotEmpty()) folder.fetch(active, FetchProfile().apply {
            add(UIDFolder.FetchProfileItem.UID); add(IMAPFolder.FetchProfileItem.SIZE)
        })
        var remaining = 12 * 1024 * 1024
        for (message in active) {
            val size = message.size
            if (size !in 1..minOf(remaining, 2 * 1024 * 1024)) continue
            remaining -= size
            val body = try { messageText(message, 0, intArrayOf(48)).orEmpty() }
            catch (e: CancellationException) { throw e }
            catch (_: MessagingException) { continue }
            catch (_: java.io.IOException) { continue }
            onBody(folder.getUID(message).toString(), body)
        }
    }

    val canReply get() = account.canReplyWithGmail

    suspend fun prepareGmailReply(binding: String, id: String): GmailReplyTarget = inboxFolder { folder ->
        if (!canReply || folder.uidValidity.toString() != binding) throw MailException(MailProblem.STALE)
        val uid = id.toLongOrNull()?.takeIf { it > 0 } ?: throw MailException(MailProblem.STALE)
        val original = folder.getMessageByUID(uid) as? MimeMessage ?: throw MailException(MailProblem.STALE)
        gmailReplyTarget(account, binding, id, original)
    }

    suspend fun sendGmailReply(target: GmailReplyTarget, body: String, attachment: GmailAttachment?): GmailSendResult {
        if (target.mailboxId != account.id || target != prepareGmailReply(target.binding, target.messageUid))
            throw MailException(MailProblem.STALE)
        return GmailSmtpReplySender.send(account, target, body, attachment)
    }

    private fun messageText(part: Part, depth: Int, budget: IntArray): String? {
        if (depth > 5 || budget[0]-- <= 0 || Part.ATTACHMENT.equals(part.disposition, true) || !part.fileName.isNullOrBlank()) return null
        if (part.isMimeType("text/plain")) return (part.content as? String)?.take(60_000)
        if (part.isMimeType("text/html")) return (part.content as? String)?.let(::emailHtmlText)
        if (part.isMimeType("multipart/*")) {
            val parts = part.content as? Multipart ?: return null
            val candidates = (0 until minOf(parts.count, 24)).map(parts::getBodyPart)
                .sortedBy { if (it.isMimeType("text/plain")) 0 else 1 }
            return candidates.firstNotNullOfOrNull { messageText(it, depth + 1, budget)?.takeIf(String::isNotBlank) }
        }
        return null
    }
}


/** Render only visible text. No browser, scripts, image requests, or tracking pixels. */
internal fun emailHtmlText(html: String): String {
    val document = Jsoup.parse(html.take(2 * 1024 * 1024))
    val body = document.body()
    body.select("head, title, style, script, noscript, template, iframe, object, svg, form, [hidden]").remove()
    body.select("[style]").asSequence().filter { node ->
        node.attr("style").split(';').any {
            val declaration = it.lowercase().replace(Regex("\\s+"), "").substringBefore("!important")
            declaration == "display:none" || declaration == "visibility:hidden"
        }
    }.toList().forEach { it.remove() }
    body.select("p, div, h1, h2, h3, h4, h5, h6, li, tr, blockquote, section").forEach { it.after(TextNode("\n")) }
    body.select("td, th").forEach { it.after(TextNode(" ")) }
    return body.wholeText().replace(Regex("[^\\S\\n]+"), " ")
        .replace(Regex(" *\n *"), "\n").replace(Regex("\n{3,}"), "\n\n").trim().take(60_000)
}
