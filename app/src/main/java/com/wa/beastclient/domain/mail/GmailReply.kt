package com.wa.beastclient.domain.mail

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Properties
import javax.activation.DataHandler
import javax.mail.AuthenticationFailedException
import javax.mail.Message
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import javax.mail.internet.MimeUtility
import javax.mail.util.ByteArrayDataSource

internal const val GMAIL_ATTACHMENT_LIMIT = 8 * 1024 * 1024
internal val ImapAccount.canReplyWithGmail: Boolean
    get() = host == "imap.gmail.com" &&
        address.substringAfterLast('@').lowercase() in setOf("gmail.com", "googlemail.com")

internal data class GmailReplyTarget(
    val mailboxId: String,
    val binding: String,
    val messageUid: String,
    val from: String,
    val to: String,
    val subject: String,
    val inReplyTo: String,
    val references: String,
)
internal class GmailAttachment(val name: String, val bytes: ByteArray)
internal enum class GmailSendResult { ACCEPTED, AUTH_FAILED, UNAVAILABLE, UNCERTAIN }

private val messageIdPattern = Regex("<[!-;=?-~]{1,250}@[!-;=?-~]{1,200}>")
private fun messageId(raw: String): Boolean =
    raw.matches(messageIdPattern) && raw.count { it == '@' } == 1 && raw.length <= 350
private fun safeAddress(value: InternetAddress?): String? {
    val address = value?.address ?: return null
    if (value.isGroup || address.length !in 3..254 || address.count { it == '@' } != 1 ||
        address.any { it.isWhitespace() || it.isISOControl() || it in "<>,;\\" }) return null
    return runCatching { InternetAddress(address, true).validate(); address }.getOrNull()
}

internal fun gmailReplyTarget(account: ImapAccount, binding: String, uid: String, original: MimeMessage): GmailReplyTarget {
    if (!account.canReplyWithGmail) throw MailException(MailProblem.CONFIG)
    if (original.getHeader("List-Post") != null) throw MailException(MailProblem.ACCESS)
    val from = safeAddress(InternetAddress(account.address, true)) ?: throw MailException(MailProblem.CONFIG)
    val to = safeAddress(original.replyTo?.singleOrNull() as? InternetAddress) ?: throw MailException(MailProblem.ACCESS)
    val id = original.messageID?.trim()?.takeIf(::messageId) ?: throw MailException(MailProblem.STALE)
    val subject = original.subject.orEmpty().map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().take(200)
    val responseSubject = if (subject.startsWith("Re:", ignoreCase = true)) subject else "Re: $subject"
    val references = (original.getHeader("References").orEmpty().asSequence().take(4)
        .flatMap { messageIdPattern.findAll(it.take(4000)).map { match -> match.value } }
        .filter { it != id && messageId(it) }.toList().takeLast(3) + id)
    val bounded = references.dropWhileIndexedToFit(760)
    return GmailReplyTarget(account.id, binding, uid, from, to, responseSubject, id, bounded)
}

private fun List<String>.dropWhileIndexedToFit(limit: Int): String {
    var start = 0
    while (start < lastIndex && subList(start, size).sumOf { it.length + 1 } > limit) start++
    return subList(start, size).joinToString(" ")
}

internal fun replyAttachmentName(raw: String): String =
    raw.substringAfterLast('/').substringAfterLast('\\').filterNot { it.isISOControl() }
        .trim().take(90).ifBlank { "anexo" }

internal fun gmailReplyMessage(session: Session, target: GmailReplyTarget, body: String, attachment: GmailAttachment?): MimeMessage {
    require(body.isNotBlank() && body.length <= 24_000)
    require(attachment == null || attachment.bytes.size in 1..GMAIL_ATTACHMENT_LIMIT)
    return MimeMessage(session).apply {
        setFrom(InternetAddress(target.from, true))
        setRecipient(Message.RecipientType.TO, InternetAddress(target.to, true))
        setSubject(target.subject, "UTF-8")
        setHeader("In-Reply-To", target.inReplyTo)
        setHeader("References", MimeUtility.fold(12, target.references))
        if (attachment == null) setText(body, "UTF-8")
        else setContent(MimeMultipart("mixed").apply {
            addBodyPart(MimeBodyPart().apply { setText(body, "UTF-8") })
            addBodyPart(MimeBodyPart().apply {
                dataHandler = DataHandler(ByteArrayDataSource(attachment.bytes, "application/octet-stream"))
                fileName = MimeUtility.encodeText(replyAttachmentName(attachment.name), "UTF-8", null)
                disposition = "attachment"
            })
        })
        saveChanges()
    }
}

internal fun interface GmailReplySender {
    suspend fun send(account: ImapAccount, target: GmailReplyTarget, body: String, attachment: GmailAttachment?): GmailSendResult
}

internal object GmailSmtpReplySender : GmailReplySender {
    override suspend fun send(account: ImapAccount, target: GmailReplyTarget, body: String,
        attachment: GmailAttachment?): GmailSendResult = withContext(Dispatchers.IO) {
        if (!account.canReplyWithGmail || target.mailboxId != account.id || target.from != account.address)
            return@withContext GmailSendResult.UNAVAILABLE
        val session = Session.getInstance(Properties().apply {
            setProperty("mail.smtps.auth", "true")
            setProperty("mail.smtps.ssl.enable", "true")
            setProperty("mail.smtps.ssl.checkserveridentity", "true")
            setProperty("mail.smtps.ssl.protocols", "TLSv1.2 TLSv1.3")
            setProperty("mail.smtps.connectiontimeout", "8000")
            setProperty("mail.smtps.timeout", "30000")
            setProperty("mail.smtps.writetimeout", "30000")
            setProperty("mail.smtps.quitwait", "false")
        })
        val message = try { gmailReplyMessage(session, target, body, attachment) }
        catch (_: Exception) { return@withContext GmailSendResult.UNAVAILABLE }
        val smtp = try { session.getTransport("smtps") }
        catch (_: Exception) { return@withContext GmailSendResult.UNAVAILABLE }
        var submissionStarted = false
        try {
            smtp.connect("smtp.gmail.com", 465, account.address, account.secret)
            submissionStarted = true
            smtp.sendMessage(message, message.allRecipients)
            // Gmail copies accepted SMTP mail to Sent. Do not append a duplicate.
            GmailSendResult.ACCEPTED
        } catch (e: CancellationException) { throw e }
        catch (_: AuthenticationFailedException) { GmailSendResult.AUTH_FAILED }
        catch (_: Exception) { if (submissionStarted) GmailSendResult.UNCERTAIN else GmailSendResult.UNAVAILABLE }
        finally { runCatching { smtp.close() } }
    }
}
