package com.wa.beastclient.domain.lists

import android.content.Context
import android.content.SharedPreferences
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Local visibility in the smart inbox. Older lists retain their original behavior. */
enum class InboxVisibility { ALWAYS, UNREAD, NEVER }

enum class LabelColor(val argb: Long) {
    DEFAULT(0L), RED(0xFFD64D4DL), GREEN(0xFF25965CL), BLUE(0xFF427BCDL), PURPLE(0xFF9769C9L), AMBER(0xFFD08B32L), TEAL(0xFF209F9FL)
}


/** A list of chats you made yourself, shown as a filter chip on Home (#279). */
data class ChatList(
    val id: String,
    val name: String,
    val chatJids: List<String>,
    val inboxVisibility: InboxVisibility = InboxVisibility.ALWAYS,
    val color: LabelColor = LabelColor.DEFAULT
)

/**
 * Your own chat lists (#279): make one, rename it, change which chats are in it, or delete it.
 *
 * Kept per account on this phone only. Nothing is sent to WhatsApp, so lists don't show up in
 * the official app and making one never talks to the server.
 */
object ChatListStore {
    private const val PREFS_BASE = "wupp_chat_lists"
    private const val KEY_LISTS = "lists_v1"
    const val MAX_LISTS = 20
    const val MAX_NAME_LENGTH = 30
    const val MAX_CHATS_PER_LIST = 500

    private val lists = MutableStateFlow<List<ChatList>>(emptyList())
    @Volatile private var loadedFor: String? = null

    private fun prefs(context: Context): SharedPreferences =
        AccountManager.getScopedPreferences(context.applicationContext, PREFS_BASE)

    internal fun cleanName(raw: String): String =
        raw.trim().filter { !it.isISOControl() }.take(MAX_NAME_LENGTH)

    internal fun encode(items: List<ChatList>): String {
        val arr = JSONArray()
        items.forEach { list ->
            arr.put(
                JSONObject()
                    .put("id", list.id)
                    .put("name", list.name)
                    .put("chats", JSONArray(list.chatJids))
                    .put("inboxVisibility", list.inboxVisibility.name)
                    .put("color", list.color.name)
            )
        }
        return arr.toString()
    }

    /** Bad or partly written data drops only the broken entries, never the whole set. */
    internal fun decode(raw: String?): List<ChatList> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<ChatList>(arr.length())
        val seenIds = HashSet<String>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = cleanName(obj.optString("name"))
            if (id.isEmpty() || name.isEmpty() || !seenIds.add(id)) continue
            val chatsArr = obj.optJSONArray("chats")
            val jids = LinkedHashSet<String>()
            if (chatsArr != null) {
                for (j in 0 until chatsArr.length()) {
                    chatsArr.optString(j).trim().takeIf { it.isNotEmpty() }?.let { jids.add(it) }
                }
            }
            val visibility = runCatching {
                InboxVisibility.valueOf(obj.optString("inboxVisibility"))
            }.getOrDefault(InboxVisibility.ALWAYS)
            val color = runCatching { LabelColor.valueOf(obj.optString("color")) }.getOrDefault(LabelColor.DEFAULT)
            out.add(ChatList(id, name, jids.take(MAX_CHATS_PER_LIST), visibility, color))
            if (out.size >= MAX_LISTS) break
        }
        return out
    }

    private fun ensureLoaded(context: Context) {
        AccountManager.init(context.applicationContext)
        val account = AccountManager.activeAccountId.value
        if (loadedFor == account) return
        synchronized(this) {
            if (loadedFor == account) return
            lists.value = decode(prefs(context).getString(KEY_LISTS, null))
            loadedFor = account
        }
    }

    private fun save(context: Context, next: List<ChatList>) {
        synchronized(this) {
            lists.value = next
            prefs(context).edit().putString(KEY_LISTS, encode(next)).apply()
        }
    }

    /** The lists for whichever account is active, updated live. */
    fun observe(context: Context): Flow<List<ChatList>> =
        combine(AccountManager.activeAccountId, lists) { _, _ ->
            ensureLoaded(context)
            lists.value
        }

    fun current(context: Context): List<ChatList> {
        ensureLoaded(context)
        return lists.value
    }

    /** Returns the new list, or null when the name is blank or the list limit is reached. */
    fun create(context: Context, name: String, chatJids: Collection<String>, visibility: InboxVisibility = InboxVisibility.UNREAD): ChatList? {
        ensureLoaded(context)
        val clean = cleanName(name)
        if (clean.isEmpty() || lists.value.size >= MAX_LISTS) return null
        val created = ChatList(
            id = UUID.randomUUID().toString(),
            name = clean,
            chatJids = chatJids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_CHATS_PER_LIST),
            inboxVisibility = visibility
        )
        save(context, lists.value + created)
        return created
    }

    /** Renames and/or replaces the chats of one list. A blank name keeps the old one. */
    fun update(context: Context, id: String, name: String, chatJids: Collection<String>, visibility: InboxVisibility? = null) {
        ensureLoaded(context)
        val clean = cleanName(name)
        val next = lists.value.map { list ->
            if (list.id != id) list
            else list.copy(
                name = clean.ifEmpty { list.name },
                chatJids = chatJids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_CHATS_PER_LIST),
                inboxVisibility = visibility ?: list.inboxVisibility
            )
        }
        save(context, next)
    }

    @Synchronized
    fun move(context: Context, id: String, delta: Int) {
        ensureLoaded(context)
        save(context, moveChatList(lists.value, id, delta))
    }

    @Synchronized
    fun setColor(context: Context, id: String, color: LabelColor) {
        ensureLoaded(context)
        save(context, lists.value.map { if (it.id == id) it.copy(color = color) else it })
    }

    fun delete(context: Context, id: String) {
        ensureLoaded(context)
        save(context, lists.value.filterNot { it.id == id })
    }

    /** Adds or removes one chat from one list (used by the chat menu). */
    fun setMembership(context: Context, id: String, chatJid: String, member: Boolean) {
        ensureLoaded(context)
        val jid = chatJid.trim()
        if (jid.isEmpty()) return
        val next = lists.value.map { list ->
            if (list.id != id) list
            else if (member) list.copy(chatJids = (list.chatJids + jid).distinct().take(MAX_CHATS_PER_LIST))
            else list.copy(chatJids = list.chatJids - jid)
        }
        save(context, next)
    }
}

/** Restrictive labels override ordinary labels; NEVER wins over UNREAD. */
internal fun inboxVisibilityByJid(lists: List<ChatList>, lidToPn: Map<String, String> = emptyMap()): Map<String, InboxVisibility> {
    val result = HashMap<String, InboxVisibility>()
    lists.forEach { list ->
        list.chatJids.forEach { jid ->
            val key = lidToPn[jid]?.takeIf { it.isNotBlank() } ?: jid
            val old = result[key] ?: InboxVisibility.ALWAYS
            if (list.inboxVisibility.ordinal > old.ordinal) result[key] = list.inboxVisibility
        }
    }
    return result
}

internal fun moveChatList(lists: List<ChatList>, id: String, delta: Int): List<ChatList> {
    val index = lists.indexOfFirst { it.id == id }
    if (index < 0 || delta !in listOf(-1, 1) || index + delta !in lists.indices) return lists
    return lists.toMutableList().apply { add(index + delta, removeAt(index)) }
}

/** Count only the caller's visible rows and deduplicate alternate WhatsApp identities. */
internal fun countLabelChats(list: ChatList, chats: List<com.wa.beastclient.data.db.ChatEntity>, aliases: Map<String, String>): Pair<Int, Int> {
    fun canonical(jid: String) = aliases[jid]?.takeIf { it.isNotBlank() } ?: jid
    val members = list.chatJids.mapTo(HashSet()) { canonical(it) }
    val matched = chats.asSequence().filter { canonical(it.jid) in members }.groupBy { canonical(it.jid) }
    return matched.size to matched.values.count { rows -> rows.any { it.unreadCount > 0 } }
}
