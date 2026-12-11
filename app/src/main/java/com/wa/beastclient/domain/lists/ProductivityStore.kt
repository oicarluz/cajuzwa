package com.wa.beastclient.domain.lists

import android.content.Context
import com.wa.beastclient.domain.accounts.AccountManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class QuickReply(val id: String, val title: String, val body: String)

object ProductivityStore {
    private const val BASE = "cajuz_productivity"
    private const val NOTES = "notes_v1"
    private const val REPLIES = "replies_v1"
    const val MAX_NOTE = 4000
    const val MAX_TITLE = 60
    const val MAX_BODY = 2000
    const val MAX_REPLIES = 100

    private fun prefs(context: Context, accountId: String) =
        AccountManager.getScopedPreferences(context, BASE, accountId)

    internal fun decodeNotes(raw: String?): Map<String, String> {
        val obj = runCatching { JSONObject(raw ?: "{}") }.getOrElse { JSONObject() }
        return obj.keys().asSequence().mapNotNull { jid ->
            val text = obj.optString(jid).take(MAX_NOTE)
            if (jid.isBlank() || text.isBlank()) null else jid to text
        }.toMap()
    }

    internal fun encodeNotes(notes: Map<String, String>): String = JSONObject().apply {
        notes.forEach { (jid, text) -> if (text.isNotBlank()) put(jid, text.take(MAX_NOTE)) }
    }.toString()

    internal fun noteFor(jid: String, notes: Map<String, String>, aliases: Map<String, String>): String {
        val key = canonicalFollowUpJid(jid, aliases)
        return notes[key] ?: notes.entries.firstOrNull { canonicalFollowUpJid(it.key, aliases) == key }?.value.orEmpty()
    }

    internal fun updateNotes(notes: Map<String, String>, jid: String, text: String, aliases: Map<String, String>): Map<String, String> {
        val key = canonicalFollowUpJid(jid, aliases)
        if (key.isBlank()) return notes
        val next = notes.filterKeys { canonicalFollowUpJid(it, aliases) != key }.toMutableMap()
        if (text.isNotBlank()) next[key] = text.take(MAX_NOTE)
        return next
    }

    fun note(context: Context, accountId: String, jid: String, aliases: Map<String, String>): String =
        noteFor(jid, decodeNotes(prefs(context, accountId).getString(NOTES, null)), aliases)

    @Synchronized
    fun saveNote(context: Context, accountId: String, jid: String, text: String, aliases: Map<String, String>): Boolean {
        if (accountId != AccountManager.activeAccountId.value) return false
        val p = prefs(context, accountId)
        val next = updateNotes(decodeNotes(p.getString(NOTES, null)), jid, text, aliases)
        return p.edit().putString(NOTES, encodeNotes(next)).commit()
    }

    internal fun decodeReplies(raw: String?): List<QuickReply> {
        val arr = runCatching { JSONArray(raw ?: "[]") }.getOrElse { JSONArray() }
        val seen = HashSet<String>()
        return (0 until arr.length()).asSequence().mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = obj.optString("id").trim()
            val title = obj.optString("title").trim().take(MAX_TITLE)
            val body = obj.optString("body").take(MAX_BODY)
            if (id.isBlank() || title.isBlank() || body.isBlank() || !seen.add(id)) null else QuickReply(id, title, body)
        }.take(MAX_REPLIES).toList()
    }

    internal fun encodeReplies(replies: List<QuickReply>): String = JSONArray().apply {
        replies.take(MAX_REPLIES).forEach { reply ->
            put(JSONObject().put("id", reply.id).put("title", reply.title).put("body", reply.body))
        }
    }.toString()

    internal fun upsertReply(replies: List<QuickReply>, id: String?, title: String, body: String): List<QuickReply>? {
        val t = title.trim().take(MAX_TITLE)
        val content = body.take(MAX_BODY)
        if (t.isBlank() || content.isBlank()) return null
        if (id == null) {
            if (replies.size >= MAX_REPLIES) return null
            return replies + QuickReply(UUID.randomUUID().toString(), t, content)
        }
        if (replies.none { it.id == id }) return null
        return replies.map { if (it.id == id) QuickReply(id, t, content) else it }
    }

    fun replies(context: Context, accountId: String): List<QuickReply> =
        decodeReplies(prefs(context, accountId).getString(REPLIES, null))

    @Synchronized
    fun saveReply(context: Context, accountId: String, id: String?, title: String, body: String): Boolean {
        if (accountId != AccountManager.activeAccountId.value) return false
        val next = upsertReply(replies(context, accountId), id, title, body) ?: return false
        return prefs(context, accountId).edit().putString(REPLIES, encodeReplies(next)).commit()
    }

    @Synchronized
    fun deleteReply(context: Context, accountId: String, id: String): Boolean {
        if (accountId != AccountManager.activeAccountId.value) return false
        return prefs(context, accountId).edit().putString(REPLIES, encodeReplies(replies(context, accountId).filterNot { it.id == id })).commit()
    }
}
