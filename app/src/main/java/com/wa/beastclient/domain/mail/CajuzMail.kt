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
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Properties
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.*

@Serializable
internal class MailHeader(val id: String, val subject: String, val sender: String, val date: String, val seen: Boolean,
    val timestampMillis: Long? = null, val senderAddress: String? = null, val outgoing: Boolean = false)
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
    INBOX(""), SENT("\\Sent"), SPAM("\\Junk"), TRASH("\\Trash");
}

internal fun mailFolderFromAttributes(attributes: Array<String>): MailFolder? =
    MailFolder.entries.firstOrNull { folder ->
        folder != MailFolder.INBOX && attributes.any { it.equals(folder.specialUse, ignoreCase = true) }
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
    private suspend fun <T> connectedStore(block: (Store) -> T): T = withContext(Dispatchers.IO) {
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
        try {
            store.connect(account.host, 993, account.address, account.secret)
            block(store)
        } catch (e: MailException) { throw e }
        catch (e: CancellationException) { throw e }
        catch (_: AuthenticationFailedException) { throw MailException(MailProblem.AUTH) }
        catch (_: Exception) { throw MailException(MailProblem.NETWORK) }
        finally { runCatching { store.close() } }
    }

    private fun <T> withReadFolder(folder: IMAPFolder, block: (IMAPFolder) -> T): T {
        folder.open(Folder.READ_ONLY)
        try { return block(folder) } finally { runCatching { folder.close(false) } }
    }

    private suspend fun <T> inboxFolder(block: (IMAPFolder, Store) -> T): T = connectedStore { store ->
        withReadFolder(store.getFolder("INBOX") as IMAPFolder) { block(it, store) }
    }

    @Volatile private var folderPaths: Map<MailFolder, String>? = null

    private fun discoverFolders(store: Store, refresh: Boolean = false): Map<MailFolder, String> {
        if (!refresh) folderPaths?.let { return it }
        return buildMap {
            for (folder in store.defaultFolder.list("*").asSequence().filterIsInstance<IMAPFolder>().take(500)) {
                val kind = mailFolderFromAttributes(folder.attributes) ?: continue
                if ((folder.type and Folder.HOLDS_MESSAGES) != 0 && kind !in this) put(kind, folder.fullName)
            }
        }.also { folderPaths = it }
    }

    suspend fun availableFolders(): List<MailFolder> = connectedStore { store ->
        val paths = discoverFolders(store, refresh = true)
        MailFolder.entries.filter { it == MailFolder.INBOX || it in paths }
    }

    private fun findFolder(store: Store, kind: MailFolder, refresh: Boolean = false): IMAPFolder? {
        val name = discoverFolders(store, refresh)[kind] ?: return null
        return (store.getFolder(name) as? IMAPFolder)?.takeIf { it.exists() && (it.type and Folder.HOLDS_MESSAGES) != 0 }
    }

    fun sourceFor(kind: MailFolder): MailSource {
        if (kind == MailFolder.INBOX) return this
        return object : MailSource {
            override suspend fun inbox(refresh: Boolean): MailInbox = connectedStore { store ->
                val selected = findFolder(store, kind, refresh) ?: throw MailException(MailProblem.FOLDER)
                withReadFolder(selected) { folder ->
                    MailInbox(imapFolderBinding(account.id, kind, folder.fullName, folder.uidValidity), account.address,
                        recent(folder, outgoing = kind == MailFolder.SENT, folderOnly = true))
                }
            }

            override suspend fun read(binding: String, id: String): String = connectedStore { store ->
                val selected = findFolder(store, kind) ?: throw MailException(MailProblem.FOLDER)
                withReadFolder(selected) { folder ->
                    if (imapFolderBinding(account.id, kind, folder.fullName, folder.uidValidity) != binding)
                        throw MailException(MailProblem.STALE)
                    readBody(folder, id.toLongOrNull()?.takeIf { it > 0 } ?: throw MailException(MailProblem.STALE))
                }
            }
        }
    }

    private fun readBody(folder: IMAPFolder, uid: Long): String {
        val message = folder.getMessageByUID(uid) ?: throw MailException(MailProblem.STALE)
        if (message.size !in 1..(2 * 1024 * 1024)) throw MailException(MailProblem.TOO_LARGE)
        return messageText(message, formatted = true).orEmpty()
    }

    private fun <T> withSentFolder(store: Store, block: (IMAPFolder) -> T): T? {
        val folder = findFolder(store, MailFolder.SENT) ?: return null
        return withReadFolder(folder, block)
    }

    private fun recent(folder: IMAPFolder, outgoing: Boolean, folderOnly: Boolean = false): List<MailHeader> {
        val n = folder.messageCount
        val messages = if (n > 0) folder.getMessages((n - 39).coerceAtLeast(1), n) else emptyArray()
        if (messages.isNotEmpty()) folder.fetch(messages, FetchProfile().apply {
            add(FetchProfile.Item.ENVELOPE); add(FetchProfile.Item.FLAGS); add(UIDFolder.FetchProfileItem.UID)
        })
        return messages.reversed().mapNotNull { message ->
            val uid = folder.getUID(message)
            if (uid <= 0L) return@mapNotNull null
            val peer = when {
                !outgoing -> message.from?.firstOrNull()
                folderOnly -> message.allRecipients?.singleOrNull()
                else -> sentMailPeer(message) ?: return@mapNotNull null
            }
            val date = message.sentDate ?: message.receivedDate
            val id = if (outgoing && !folderOnly) sentId(folder, uid) else uid.toString()
            MailHeader(id, message.subject.orEmpty().take(1000), (peer?.toString() ?: if (outgoing && folderOnly)
                    message.allRecipients?.joinToString(", ").orEmpty() else "").take(1000),
                date?.toString().orEmpty(), outgoing || message.isSet(Flags.Flag.SEEN), date?.time,
                (peer as? InternetAddress)?.address?.take(254), outgoing)
        }
    }

    override suspend fun inbox(refresh: Boolean): MailInbox = inboxFolder { folder, store ->
        val received = recent(folder, outgoing = false)
        val outgoing = try { withSentFolder(store) { recent(it, outgoing = true) }.orEmpty() }
        catch (e: CancellationException) { throw e }
        catch (_: MessagingException) { emptyList() }
        MailInbox(folder.uidValidity.toString(), account.address, received + outgoing)
    }

    override suspend fun read(binding: String, id: String): String = inboxFolder { inbox, store ->
        if (inbox.uidValidity.toString() != binding) throw MailException(MailProblem.STALE)
        val sent = parseSentMailId(id)
        if (sent != null) withSentFolder(store) { folder ->
            if (sentId(folder, sent) != id) throw MailException(MailProblem.STALE)
            readBody(folder, sent)
        } ?: throw MailException(MailProblem.STALE)
        else readBody(inbox, id.toLongOrNull()?.takeIf { it > 0 } ?: throw MailException(MailProblem.STALE))
    }

    suspend fun downloadRecent(binding: String, ids: List<String>, onBody: (String, String) -> Unit): Unit =
        inboxFolder { inbox, store ->
            if (inbox.uidValidity.toString() != binding) throw MailException(MailProblem.STALE)
            var remaining = 12 * 1024 * 1024
            fun download(folder: IMAPFolder, requested: List<Long>, outgoing: Boolean) {
                if (requested.isEmpty() || remaining <= 0) return
                val active = folder.getMessagesByUID(requested.toLongArray()).filterNotNull().toTypedArray()
                if (active.isNotEmpty()) folder.fetch(active, FetchProfile().apply {
                    add(UIDFolder.FetchProfileItem.UID); add(IMAPFolder.FetchProfileItem.SIZE)
                })
                for (message in active) {
                    val size = message.size
                    if (size !in 1..minOf(remaining, 2 * 1024 * 1024)) continue
                    remaining -= size
                    val body = try { messageText(message, formatted = true).orEmpty() }
                    catch (e: CancellationException) { throw e }
                    catch (_: MessagingException) { continue }
                    catch (_: java.io.IOException) { continue }
                    val uid = folder.getUID(message)
                    val id = if (outgoing) sentId(folder, uid) else uid.toString()
                    if (id in ids) onBody(id, body)
                }
            }
            download(inbox, ids.mapNotNull(String::toLongOrNull), false)
            if (ids.any { parseSentMailId(it) != null }) withSentFolder(store) { folder ->
                download(folder, ids.mapNotNull { id -> parseSentMailId(id)?.takeIf { sentId(folder, it) == id } }, true)
            }
        }

    private fun sentId(folder: IMAPFolder, uid: Long): String {
        val namespace = java.security.MessageDigest.getInstance("SHA-256")
            .digest(folder.fullName.encodeToByteArray()).take(12).joinToString("") { "%02x".format(it.toInt() and 255) }
        return "s_${namespace}_${folder.uidValidity}_$uid"
    }

    val canReply get() = account.canReplyWithGmail

    suspend fun prepareGmailReply(binding: String, id: String): GmailReplyTarget = inboxFolder { folder, _ ->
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
    body.select("[style]").asSequence().filter { node ->
        node.attr("style").split(';').any {
            val declaration = it.lowercase().replace(Regex("\\s+"), "").substringBefore("!important")
            declaration == "display:none" || declaration == "visibility:hidden"
        }
    }.toList().forEach { it.remove() }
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
