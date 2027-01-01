package com.wa.beastclient.domain.lists

import android.content.Context
import android.content.SharedPreferences
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import java.security.MessageDigest

/**
 * Local-only references, not copies of messages. Real messages remain in the account database.
 * There is no protocol operation or synthetic chat. Ignore view-once, ephemeral, deleted and
 * unstable (outbox-local) messages even if a previously starred item later becomes protected.
 */
internal object LocalStarredMessages {
    // AccountManager already clears this scoped preference file when an account is removed.
    private const val BASE = "cajuz_productivity"
    private const val KEY_PREFIX = "local_starred_ids_v1_"
    const val MAX_IDS = 500

    fun canStar(message: MessageEntity): Boolean =
        message.id.isNotBlank() && !message.id.startsWith("LOCAL_") &&
            !message.isDeletedBySender && !message.isViewOnce && !message.isEphemeral &&
            message.ephemeralDuration == 0 &&
            message.deliveryStatus != "PENDING" &&
            !message.chatJid.endsWith("@broadcast") && !message.chatJid.endsWith("@newsletter") &&
            !message.msgType.startsWith("VIEW_ONCE", ignoreCase = true) &&
            message.msgType.uppercase() in setOf("TEXT", "IMAGE", "VIDEO", "DOCUMENT", "AUDIO", "PTT", "STICKER", "LOCATION")

    private fun prefs(context: Context, account: String) =
        AccountManager.getScopedPreferences(context, BASE, account)

    /** Same account slot must not reveal references from a different paired identity. */
    internal fun ownerKey(ownJid: String): String? {
        val trimmed = ownJid.trim()
        val user = trimmed.substringBefore('@').substringBefore(':')
        val server = trimmed.substringAfter('@', "").lowercase()
        if (user.isBlank() || server.isBlank()) return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$user@$server".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return KEY_PREFIX + digest
    }

    private fun currentKey(account: String): String? =
        AccountManager.accounts.value.firstOrNull { it.id == account }?.let { ownerKey(it.ownJid) }

    private fun read(prefs: SharedPreferences, key: String): Set<String> =
        prefs.getStringSet(key, emptySet()).orEmpty().filter { it.isNotBlank() }.take(MAX_IDS).toSet()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(context: Context, account: String): Flow<Set<String>> {
        if (account.isBlank()) return flowOf(emptySet())
        return combine(AccountManager.accounts, AccountManager.activeAccountId) { accounts, active ->
            if (active != account) null else accounts.firstOrNull { it.id == account }?.let { ownerKey(it.ownJid) }
        }.distinctUntilChanged().flatMapLatest { owner ->
            if (owner == null) flowOf(emptySet())
            else callbackFlow {
                val preferences = prefs(context, account)
                val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == owner || key == null) trySend(read(preferences, owner))
                }
                preferences.registerOnSharedPreferenceChangeListener(listener)
                trySend(read(preferences, owner))
                awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
            }
        }.distinctUntilChanged()
    }

    @Synchronized
    fun toggle(context: Context, account: String, generation: Long, id: String, isCurrent: () -> Boolean): Boolean =
        mutate(context, account, generation, id, isCurrent, removeOnly = false)

    @Synchronized
    fun remove(context: Context, account: String, generation: Long, id: String, isCurrent: () -> Boolean): Boolean =
        mutate(context, account, generation, id, isCurrent, removeOnly = true)

    private fun mutate(context: Context, account: String, generation: Long, id: String,
        isCurrent: () -> Boolean, removeOnly: Boolean): Boolean {
        if (account.isBlank() || id.isBlank() || account != AccountManager.activeAccountId.value ||
            generation != AccountManager.accountGeneration.value || !isCurrent()) return false
        val key = currentKey(account) ?: return false
        val preferences = prefs(context, account)
        val before = read(preferences, key)
        val after = if (removeOnly) before - id else toggled(before, id) ?: return false
        if (!isCurrent() || account != AccountManager.activeAccountId.value ||
            generation != AccountManager.accountGeneration.value ||
            currentKey(account) != key) return false
        return preferences.edit().putStringSet(key, after).commit()
    }

    internal fun toggled(current: Set<String>, id: String): Set<String>? = when {
        id.isBlank() -> null
        id in current -> current - id
        current.size >= MAX_IDS -> null
        else -> current + id
    }
}
