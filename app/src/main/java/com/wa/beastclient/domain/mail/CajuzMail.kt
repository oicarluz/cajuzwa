package com.wa.beastclient.domain.mail

import kotlinx.serialization.Serializable

/** Legacy local record format: must remain readable after retiring e-mail. */
@Serializable
internal class MailHeader(val id: String, val subject: String, val sender: String, val date: String, val seen: Boolean,
    val timestampMillis: Long? = null, val senderAddress: String? = null, val outgoing: Boolean = false,
    val threadId: String? = null, val snippet: String? = null)
@Serializable
internal class MailInbox(val binding: String, val address: String, val items: List<MailHeader>)
@Serializable
internal class ImapAccount(val address: String, val host: String, val secret: String) {
    val id: String get() = "$host:${address.lowercase()}"
    override fun toString(): String = "ImapAccount(redacted)"
}
