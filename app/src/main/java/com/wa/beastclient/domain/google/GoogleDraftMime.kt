package com.wa.beastclient.domain.google

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.Properties
import javax.mail.Message
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

internal fun draftRecipient(value: String): InternetAddress? {
    val cleaned = value.trim()
    if (cleaned.length !in 3..254 || cleaned.count { it == '@' } != 1 ||
        cleaned.any { it.isWhitespace() || it.isISOControl() || it in "<>,;" }) return null
    return runCatching { InternetAddress(cleaned, true).also { it.validate() } }
        .getOrNull()?.takeUnless { it.isGroup }
}

internal fun newGoogleDraftRaw(from: String, to: String, subject: String, text: String): String {
    require(subject.length <= 300 && subject.none(Char::isISOControl))
    require(text.length <= 24_000)
    val message = MimeMessage(Session.getInstance(Properties())).apply {
        setFrom(requireNotNull(draftRecipient(from)))
        setRecipient(Message.RecipientType.TO, requireNotNull(draftRecipient(to)))
        setSubject(subject, "UTF-8")
        setText(text, "UTF-8")
        saveChanges()
    }
    val bytes = ByteArrayOutputStream().also { message.writeTo(it) }.toByteArray()
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
