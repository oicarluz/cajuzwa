package com.wa.beastclient.domain.google

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.Properties
import javax.mail.Message
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMultipart
import javax.mail.internet.MimeUtility
import javax.mail.util.ByteArrayDataSource
import javax.activation.DataHandler

internal fun draftRecipient(value: String): InternetAddress? {
    val cleaned = value.trim()
    if (cleaned.length !in 3..254 || cleaned.count { it == '@' } != 1 ||
        cleaned.any { it.isWhitespace() || it.isISOControl() || it in "<>,;" }) return null
    return runCatching { InternetAddress(cleaned, true).also { it.validate() } }
        .getOrNull()?.takeUnless { it.isGroup }
}

internal const val MAIL_ATTACHMENT_LIMIT = 8 * 1024 * 1024
internal data class GoogleMailAttachment(val name: String, val mimeType: String, val bytes: ByteArray)

internal fun draftRecipients(value: String): List<InternetAddress>? {
    if (value.isBlank()) return emptyList()
    val parts = value.split(',', ';').map(String::trim).filter(String::isNotEmpty)
    if (parts.size !in 1..50 || value.length > 12_800) return null
    return parts.map { draftRecipient(it) ?: return null }
        .distinctBy { it.address.lowercase(java.util.Locale.ROOT) }
}

internal fun newGoogleDraftRaw(from: String, to: String, subject: String, text: String,
    cc: String = "", attachments: List<GoogleMailAttachment> = emptyList()): String {
    require(subject.length <= 300 && subject.none(Char::isISOControl))
    require(text.length <= 24_000)
    require(attachments.size <= 10 && attachments.sumOf { it.bytes.size.toLong() } <= MAIL_ATTACHMENT_LIMIT)
    val recipients = requireNotNull(draftRecipients(to))
    val copies = requireNotNull(draftRecipients(cc))
    val message = MimeMessage(Session.getInstance(Properties())).apply {
        setFrom(requireNotNull(draftRecipient(from)))
        if (recipients.isNotEmpty()) setRecipients(Message.RecipientType.TO, recipients.toTypedArray())
        if (copies.isNotEmpty()) setRecipients(Message.RecipientType.CC, copies.toTypedArray())
        setSubject(subject, "UTF-8")
        if (attachments.isEmpty()) setText(text, "UTF-8")
        else {
            val multipart = MimeMultipart("mixed")
            multipart.addBodyPart(MimeBodyPart().apply { setText(text, "UTF-8") })
            for (attachment in attachments) {
                val type = attachment.mimeType.takeIf { it.matches(Regex("[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_-]+")) } ?: "application/octet-stream"
                val safeName = attachment.name.filterNot { it.isISOControl() || it == '/' || it == '\\' }.take(180).ifBlank { "attachment" }
                multipart.addBodyPart(MimeBodyPart().apply {
                    dataHandler = DataHandler(ByteArrayDataSource(attachment.bytes, type))
                    fileName = MimeUtility.encodeText(safeName, "UTF-8", null)
                    disposition = javax.mail.Part.ATTACHMENT
                })
            }
            setContent(multipart)
        }
        saveChanges()
    }
    val bytes = ByteArrayOutputStream().also { message.writeTo(it) }.toByteArray()
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
