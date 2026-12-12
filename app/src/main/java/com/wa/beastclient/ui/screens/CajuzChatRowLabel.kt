package com.wa.beastclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.domain.lists.LabelColor

internal fun canonicalChatLabelJid(jid: String, aliases: Map<String, String>): String =
    jid.trim().let { clean ->
        val localPart = clean.substringBefore('@')
        val domain = clean.substringAfter('@', "")
        // WhatsApp may return an AD-JID (name:device@domain) in membership events.
        val bareJid = if (':' in localPart && (domain == "lid" || domain == "s.whatsapp.net")) {
            "${localPart.substringBefore(':')}@$domain"
        } else clean
        aliases[bareJid]?.takeIf(String::isNotBlank) ?: bareJid
    }

/** Preserve saved order; inside a label, prioritize that label over the general first match. */
internal fun chatPreviewLabels(
    lists: List<ChatList>,
    aliases: Map<String, String>,
    selectedLabelId: String? = null
): Map<String, ChatList> = buildMap {
    val priority = lists.firstOrNull { it.id == selectedLabelId }
    for (list in listOfNotNull(priority) + lists) {
        if (list.name.isBlank()) continue
        for (jid in list.chatJids) {
            val key = canonicalChatLabelJid(jid, aliases)
            if (key !in this) put(key, list)
        }
    }
}

@Composable
internal fun ChatPreviewLabel(list: ChatList, accent: Color, textColor: Color, fontSize: TextUnit) {
    val tint = if (list.color == LabelColor.DEFAULT) accent else Color(list.color.argb)
    Text(
        text = list.name,
        fontSize = fontSize * 0.82f,
        lineHeight = fontSize,
        fontWeight = FontWeight.SemiBold,
        color = textColor,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag("cajuz-chat-preview-label")
            .padding(end = 5.dp)
            .widthIn(max = 92.dp)
            .background(tint.copy(alpha = 0.23f), CircleShape)
            .padding(horizontal = 6.dp)
    )
}
