package com.wa.beastclient.core.service

import android.content.Context
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.sync.Mutex

/** The latest explicit lock choice, separate from an old history snapshot. */
internal data class ChatLockRecord(val locked: Boolean, val at: Long) {
    fun encode() = "${if (locked) 1 else 0}|$at"
    companion object {
        fun decode(raw: String?): ChatLockRecord? {
            val parts = raw?.split("|") ?: return null
            if (parts.size != 2 || parts[0] !in listOf("0", "1")) return null
            val at = parts[1].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            return ChatLockRecord(parts[0] == "1", at)
        }
    }
}

internal object ChatLockRules {
    fun latest(records: Iterable<ChatLockRecord>): ChatLockRecord? =
        records.maxWithOrNull(compareBy<ChatLockRecord> { it.at }.thenBy { it.locked })

    /** Full snapshots without a timestamp must never unlock a locally protected chat. */
    fun acceptRemote(
        existing: ChatLockRecord?,
        locked: Boolean,
        actionAt: Long?,
        fromFullSync: Boolean,
        locallyLocked: Boolean,
        now: Long
    ): ChatLockRecord? {
        val stamped = actionAt?.takeIf { it > 0L }
        if (fromFullSync && !locked && (stamped == null || (existing == null && locallyLocked))) return null
        val candidate = ChatLockRecord(locked, stamped ?: if (fromFullSync) 0L else now.coerceAtLeast(1L))
        if (existing == null) return candidate
        // Ties are conservative: a delayed unlock at an identical timestamp cannot expose a chat.
        return candidate.takeIf { latest(listOf(existing, candidate)) == candidate }
    }

    fun historyLocked(existing: Boolean, snapshot: Boolean, record: ChatLockRecord?): Boolean =
        record?.locked ?: (existing || snapshot)
}

/**
 * Store explicit choices per account, including events received before the chat row exists.
 * Callers share [mutex] while reading/writing records and their Room rows, so a history batch
 * cannot race with an unlock. Nothing is uploaded or written to the official account.
 */
internal object ChatLockSync {
    const val PREFS_BASE = "wupp_chat_lock_sync"
    val mutex = Mutex()

    private fun prefs(context: Context, accountId: String) =
        AccountManager.getScopedPreferences(context, PREFS_BASE, accountId)

    fun all(context: Context, accountId: String): Map<String, ChatLockRecord> =
        prefs(context, accountId).all.mapNotNull { (jid, value) ->
            ChatLockRecord.decode(value as? String)?.let { jid to it }
        }.toMap()

    fun latest(context: Context, accountId: String, jids: Collection<String>): ChatLockRecord? {
        val prefs = prefs(context, accountId)
        return ChatLockRules.latest(jids.distinct().mapNotNull { ChatLockRecord.decode(prefs.getString(it, null)) })
    }

    fun remember(context: Context, accountId: String, jids: Collection<String>, record: ChatLockRecord) {
        val prefs = prefs(context, accountId)
        val encoded = record.encode()
        val changed = jids.filter { it.isNotBlank() }.distinct().filter { prefs.getString(it, null) != encoded }
        if (changed.isEmpty()) return
        val editor = prefs.edit()
        for (jid in changed) editor.putString(jid, encoded)
        editor.commit()
    }
}
