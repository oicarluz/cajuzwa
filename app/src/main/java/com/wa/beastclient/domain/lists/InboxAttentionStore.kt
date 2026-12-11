package com.wa.beastclient.domain.lists

import android.content.Context
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import org.json.JSONArray
import org.json.JSONObject

internal data class InboxAttentionScope(val account: String, val generation: Long, val identity: String) {
    fun isCurrent(): Boolean = identity.isNotBlank() &&
        AccountManager.activeAccountId.value == account &&
        AccountManager.accountGeneration.value == generation &&
        AccountManager.getActiveAccount().ownJid == identity

    companion object {
        fun capture() = InboxAttentionScope(AccountManager.activeAccountId.value,
            AccountManager.accountGeneration.value, AccountManager.getActiveAccount().ownJid)
    }
}

internal data class ScopedInboxAttention(val scope: InboxAttentionScope, val states: Map<String, InboxAttention>)

internal object InboxAttentionStore {
    private const val BASE = "cajuz_inbox_attention"
    private const val KEY = "state_v1"
    private val changes = MutableStateFlow(0L)

    internal fun encode(identity: String, states: Map<String, InboxAttention>): String {
        val rows = JSONObject()
        states.forEach { (jid, state) ->
            rows.put(jid, JSONObject().put("labels", JSONArray(state.restrictiveIds))
                .put("mode", state.mode.name).put("pending", state.pending)
                .put("timestamp", state.eventTimestamp).put("events", JSONArray(state.eventIds)))
        }
        return JSONObject().put("identity", identity).put("rows", rows).toString()
    }

    internal fun decode(raw: String?, identity: String): Map<String, InboxAttention> = runCatching {
        val root = JSONObject(raw ?: "{}")
        if (identity.isBlank() || root.optString("identity") != identity) return@runCatching emptyMap()
        val rows = root.getJSONObject("rows")
        fun strings(a: JSONArray): Set<String> = (0 until a.length()).map { a.getString(it) }.toSet()
        rows.keys().asSequence().mapNotNull { jid ->
            runCatching {
                val row = rows.getJSONObject(jid)
                jid to InboxAttention(strings(row.getJSONArray("labels")), InboxVisibility.valueOf(row.getString("mode")),
                    row.getBoolean("pending"), row.getLong("timestamp"), strings(row.getJSONArray("events")))
            }.getOrNull()
        }.toMap()
    }.getOrDefault(emptyMap())

    private fun read(context: Context, scope: InboxAttentionScope) =
        decode(AccountManager.getScopedPreferences(context, BASE, scope.account).getString(KEY, null), scope.identity)

    private fun write(context: Context, scope: InboxAttentionScope, next: Map<String, InboxAttention>): Boolean {
        if (!scope.isCurrent()) return false
        val ok = AccountManager.getScopedPreferences(context, BASE, scope.account).edit()
            .putString(KEY, encode(scope.identity, next)).commit()
        if (ok) changes.value += 1
        return ok
    }

    fun observe(context: Context) = combine(AccountManager.activeAccountId, AccountManager.accountGeneration,
        AccountManager.accounts, changes) { account, generation, accounts, _ ->
        val scope = InboxAttentionScope(account, generation, accounts.firstOrNull { it.id == account }?.ownJid.orEmpty())
        ScopedInboxAttention(scope, read(context, scope))
    }

    @Synchronized
    fun reconcile(context: Context, scope: InboxAttentionScope, lists: List<ChatList>,
                  aliases: Map<String, String>, now: Long = System.currentTimeMillis()): Boolean {
        if (!scope.isCurrent()) return false
        val raw = read(context, scope)
        val previous = raw.entries.groupBy { canonicalFollowUpJid(it.key, aliases) }
            .mapValues { (_, rows) -> rows.maxByOrNull { it.value.eventTimestamp }!!.value }
        val next = reconcileInboxAttention(previous, inboxMemberships(lists, aliases), true, now / 1000L * 1000L)
        return next == raw || write(context, scope, next)
    }

    @Synchronized
    fun event(context: Context, scope: InboxAttentionScope, jid: String, aliases: Map<String, String>,
              event: InboxAttentionEvent, timestamp: Long, eventId: String) {
        if (!scope.isCurrent() || !RemoteLabelPolicyStore.isEnabled(context, scope.account, scope.identity)) return
        val previous = read(context, scope)
        val canonical = canonicalFollowUpJid(jid, aliases)
        val matching = previous.filterKeys { canonicalFollowUpJid(it, aliases) == canonical }
        val current = matching.values.maxByOrNull { it.eventTimestamp } ?: return
        val next = reduceInboxAttention(current, event, timestamp / 1000L * 1000L, eventId)
        if (next != current) write(context, scope, (previous - matching.keys) + (canonical to next))
    }
}
