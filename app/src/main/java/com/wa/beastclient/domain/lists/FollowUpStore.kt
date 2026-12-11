package com.wa.beastclient.domain.lists

import android.content.Context
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import org.json.JSONObject

enum class FollowUpState { NONE, OPEN, WAITING, RESOLVED }

internal fun canonicalFollowUpJid(jid: String, aliases: Map<String, String>): String =
    aliases[jid]?.takeIf { it.isNotBlank() } ?: jid

internal fun followUpFor(jid: String, states: Map<String, FollowUpState>, aliases: Map<String, String>): FollowUpState {
    val key = canonicalFollowUpJid(jid, aliases)
    return states[key] ?: states.entries.firstOrNull { canonicalFollowUpJid(it.key, aliases) == key }?.value ?: FollowUpState.NONE
}

internal fun changeFollowUp(states: Map<String, FollowUpState>, jid: String, state: FollowUpState, aliases: Map<String, String>): Map<String, FollowUpState> {
    val key = canonicalFollowUpJid(jid, aliases)
    if (key.isBlank()) return states
    val next = states.filterKeys { canonicalFollowUpJid(it, aliases) != key }.toMutableMap()
    if (state != FollowUpState.NONE) next[key] = state
    return next
}

/** Local, per-account follow-up state. Never modifies WhatsApp read receipts or remote labels. */
object FollowUpStore {
    private const val BASE = "cajuz_follow_up"
    private const val KEY = "states_v1"
    private val changes = MutableStateFlow(0L)

    internal fun encode(states: Map<String, FollowUpState>): String = JSONObject().apply {
        states.forEach { (jid, state) -> if (state != FollowUpState.NONE) put(jid, state.name) }
    }.toString()

    internal fun decode(raw: String?): Map<String, FollowUpState> {
        val obj = runCatching { JSONObject(raw ?: "{}") }.getOrElse { JSONObject() }
        return obj.keys().asSequence().mapNotNull { jid ->
            val state = runCatching { FollowUpState.valueOf(obj.optString(jid)) }.getOrNull()
            if (jid.isBlank() || state == null || state == FollowUpState.NONE) null else jid to state
        }.toMap()
    }

    fun observe(context: Context) = combine(AccountManager.activeAccountId, changes, AccountManager.accountGeneration) { id, _, _ ->
        decode(AccountManager.getScopedPreferences(context, BASE, id).getString(KEY, null))
    }

    @Synchronized
    fun set(context: Context, accountId: String, jid: String, state: FollowUpState, aliases: Map<String, String>) {
        if (accountId != AccountManager.activeAccountId.value) return
        val prefs = AccountManager.getScopedPreferences(context, BASE, accountId)
        val previous = decode(prefs.getString(KEY, null))
        val next = changeFollowUp(previous, jid, state, aliases)
        if (next == previous) return
        prefs.edit().putString(KEY, encode(next)).apply()
        changes.value += 1
    }
}
