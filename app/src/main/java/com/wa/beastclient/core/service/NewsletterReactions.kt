package com.wa.beastclient.core.service

import com.wa.beastclient.data.db.MessageEntity

/** Prefer the protocol's explicit server ID; only the bridge's own exact synthetic format is safe as a fallback. */
internal fun newsletterReactionServerId(message: MessageEntity): String? {
    if (!message.chatJid.endsWith("@newsletter")) return null
    val prefix = "nl_${message.chatJid.substringBefore("@")}_"
    val candidate = message.newsletterServerId.ifBlank {
        if (!message.id.startsWith(prefix)) return null
        message.id.removePrefix(prefix)
    }
    if (candidate.isEmpty() || candidate.any { it !in '0'..'9' }) return null
    return candidate.toULongOrNull()?.takeIf { it > 0uL }?.toString()
}
