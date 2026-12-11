package com.wa.beastclient.domain.lists

import android.content.Context
import com.wa.beastclient.domain.accounts.AccountManager
import org.json.JSONObject

internal const val REMOTE_LABEL_PREFIX = "wa:"
internal fun isRemoteChatListId(id: String) = id.startsWith(REMOTE_LABEL_PREFIX)

/** CAJUZ policies are independent of WhatsApp data. Never persist remote memberships here. */
internal object RemoteLabelPolicyStore {
    private const val PREFS = "cajuz_remote_label_policies"

    fun isEnabled(context: Context, accountId: String, identity: String): Boolean =
        identity.isNotBlank() && AccountManager.getScopedPreferences(context, PREFS, accountId)
            .getString("enabled_identity", null) == identity

    fun disable(context: Context, accountId: String, generation: Long, identity: String): Boolean {
        if (AccountManager.activeAccountId.value != accountId ||
            AccountManager.accountGeneration.value != generation ||
            AccountManager.getActiveAccount().ownJid != identity) return false
        return AccountManager.getScopedPreferences(context, PREFS, accountId)
            .edit().remove("enabled_identity").commit()
    }

    fun read(context: Context, accountId: String, identity: String): Map<String, InboxVisibility> {
        if (identity.isBlank()) return emptyMap()
        val raw = AccountManager.getScopedPreferences(context, PREFS, accountId).getString("policies_v1", null)
        return decode(raw, identity)
    }

    fun save(context: Context, accountId: String, generation: Long, identity: String, policies: Map<String, InboxVisibility>): Boolean {
        if (identity.isBlank() || AccountManager.activeAccountId.value != accountId ||
            AccountManager.accountGeneration.value != generation ||
            AccountManager.getActiveAccount().ownJid != identity) return false
        val prefs = AccountManager.getScopedPreferences(context, PREFS, accountId)
        return prefs.edit().putString("policies_v1", encode(identity, policies))
            .putString("enabled_identity", identity).commit()
    }

    internal fun encode(identity: String, policies: Map<String, InboxVisibility>): String {
        val values = JSONObject()
        policies.forEach { (id, mode) -> if (id.isNotBlank()) values.put(id, mode.name) }
        return JSONObject().put("identity", identity).put("policies", values).toString()
    }

    internal fun decode(raw: String?, identity: String): Map<String, InboxVisibility> = runCatching {
        if (raw.isNullOrBlank() || identity.isBlank()) return@runCatching emptyMap()
        val root = JSONObject(raw)
        if (root.getString("identity") != identity) return@runCatching emptyMap()
        val values = root.getJSONObject("policies")
        buildMap {
            val keys = values.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val mode = runCatching { InboxVisibility.valueOf(values.getString(id)) }.getOrNull()
                if (mode != null && id.isNotBlank()) put(id, mode)
            }
        }
    }.getOrDefault(emptyMap())
}

internal fun remoteChatLists(snapshot: RemoteLabelSnapshot, policies: Map<String, InboxVisibility>): List<ChatList> =
    if (snapshot.state != RemoteLabelState.SYNCED) emptyList() else snapshot.labels.map {
        ChatList(REMOTE_LABEL_PREFIX + it.id, it.name, it.chatJids, policies[it.id] ?: InboxVisibility.ALWAYS)
    }

internal data class ActiveRemoteLabels(val accountId: String, val generation: Long, val identity: String, val lists: List<ChatList>)

/** The refresh key deliberately excludes changing sync counters and message events. */
internal data class RemoteLabelRefreshKey(val accountId: String, val generation: Long, val identity: String, val connected: Boolean, val revision: Long)

internal fun canAcceptRemoteRefresh(request: RemoteLabelRefreshKey, current: RemoteLabelRefreshKey): Boolean =
    request.connected && request.identity.isNotBlank() && request == current
