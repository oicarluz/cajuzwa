package com.wa.beastclient.domain.drafts

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.wa.beastclient.domain.accounts.AccountManager
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

internal fun normalizeDraftText(raw: String): String = if (raw.isBlank()) "" else raw

internal fun sealChatDrafts(key: SecretKey, account: String, plaintext: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key)
    cipher.updateAAD("cajuz-chat-drafts-v1:$account".encodeToByteArray())
    check(cipher.iv.size == 12)
    return cipher.iv + cipher.doFinal(plaintext)
}

internal fun openChatDrafts(key: SecretKey, account: String, sealed: ByteArray): ByteArray {
    require(sealed.size > 28)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12))
    cipher.updateAAD("cajuz-chat-drafts-v1:$account".encodeToByteArray())
    return cipher.doFinal(sealed, 12, sealed.size - 12)
}

/** Local per-account drafts; staged on a serial worker and stored in a Keystore-encrypted,
 * backup-excluded file. No plaintext fallback. Only the active account is published to the UI. */
object ChatDraftManager {
    private const val LEGACY_PREFS = "wupp_chat_drafts"
    private const val KEYSTORE = "AndroidKeyStore"
    private val worker = Executors.newSingleThreadExecutor()
    private val diskLock = Any()
    private var context: Context? = null
    private var loadedAccount: String? = null
    private val pending = linkedMapOf<String, Map<String, String>>()
    private var flushQueued = false

    private val _drafts = MutableStateFlow<Map<String, String>>(emptyMap())
    val drafts: StateFlow<Map<String, String>> = _drafts.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        this.context = context.applicationContext
        reloadForActiveAccount()
    }

    @Synchronized
    fun reloadForActiveAccount() {
        val account = AccountManager.activeAccountId.value
        if (loadedAccount != account) _drafts.value = emptyMap()
        worker.execute {
            synchronized(this) {
                if (AccountManager.activeAccountId.value == account) ensureLoaded(account)
            }
        }
    }

    @Synchronized
    fun getDraft(chatJid: String, account: String = AccountManager.activeAccountId.value): String {
        if (account != AccountManager.activeAccountId.value) return ""
        ensureLoaded(account)
        return _drafts.value[chatJid.trim()].orEmpty()
    }

    @Synchronized
    fun saveDraft(
        chatJid: String,
        rawText: String,
        account: String = AccountManager.activeAccountId.value,
        generation: Long = AccountManager.accountGeneration.value,
    ) {
        val cleanJid = chatJid.trim()
        if (cleanJid.isEmpty() || account != AccountManager.activeAccountId.value ||
            generation != AccountManager.accountGeneration.value
        ) return
        ensureLoaded(account)
        val text = normalizeDraftText(rawText)
        if (_drafts.value[cleanJid].orEmpty() == text) return
        val next = _drafts.value.toMutableMap()
        if (text.isEmpty()) next.remove(cleanJid) else next[cleanJid] = text
        _drafts.value = next
        queueWrite(account, next)
    }

    /** Account slots can be reused; remove both encrypted and legacy data for a deleted slot. */
    @Synchronized
    fun forgetAccount(context: Context, account: String) {
        pending.remove(account)
        if (loadedAccount == account) {
            loadedAccount = null
            _drafts.value = emptyMap()
        }
        worker.execute {
            val actualContext = context.applicationContext
            val legacy = actualContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
            val editor = legacy.edit()
            legacy.all.keys.filter { it.startsWith("$account::") }.forEach { editor.remove(it) }
            editor.commit()
            synchronized(diskLock) {
                runCatching { file(actualContext, account).delete() }
                runCatching {
                    KeyStore.getInstance(KEYSTORE).apply { load(null) }
                        .deleteEntry("cajuz.drafts.v1.${storageId(account)}")
                }
            }
        }
    }

    private fun ensureLoaded(account: String) {
        if (loadedAccount == account) return
        val actualContext = context ?: return
        val legacy = actualContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val legacyPrefix = "$account::"
        val old = legacy.all.mapNotNull { (key, value) ->
            val jid = key.removePrefix(legacyPrefix)
            if (key.startsWith(legacyPrefix) && jid.isNotBlank() && value is String && value.isNotBlank()) {
                jid to value
            } else null
        }.toMap()
        val encrypted = read(actualContext, account)
        val current = pending[account] ?: encrypted ?: old
        loadedAccount = account
        _drafts.value = current
        if (old.isNotEmpty()) queueWrite(account, current)
    }

    private fun queueWrite(account: String, snapshot: Map<String, String>) {
        pending[account] = snapshot
        if (flushQueued) return
        flushQueued = true
        worker.execute {
            while (true) {
                val (id, drafts) = synchronized(this) {
                    val first = pending.entries.firstOrNull()
                    if (first == null) {
                        flushQueued = false
                        return@execute
                    }
                    first.key to first.value
                }
                val actualContext = synchronized(this) { context }
                if (actualContext != null && write(actualContext, id, drafts)) {
                    val legacy = actualContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
                    val prefix = "$id::"
                    val editor = legacy.edit()
                    legacy.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
                    editor.commit()
                }
                synchronized(this) {
                    if (pending[id] === drafts) pending.remove(id)
                }
            }
        }
    }

    private fun storageId(account: String): String = MessageDigest.getInstance("SHA-256")
        .digest(account.encodeToByteArray()).joinToString("") { "%02x".format(it) }

    private fun file(context: Context, account: String): AtomicFile =
        AtomicFile(File(context.noBackupFilesDir, "cajuz-draft-${storageId(account)}"))

    private fun encryptionKey(account: String, create: Boolean): SecretKey? {
        val alias = "cajuz.drafts.v1.${storageId(account)}"
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
            generateKey()
        }
    }

    // Null means the new format has never been saved. An unreadable new-format record
    // must not resurrect an older pre-migration plaintext draft, even if removal was interrupted.
    private fun read(context: Context, account: String): Map<String, String>? = synchronized(diskLock) {
        val source = file(context, account)
        if (!source.baseFile.exists() && !File(source.baseFile.path + ".bak").exists()) return null
        runCatching {
            val sealed = source.readFully()
            val key = requireNotNull(encryptionKey(account, create = false))
            val payload = openChatDrafts(key, account, sealed)
            try {
                val entries = JSONObject(payload.decodeToString(throwOnInvalidSequence = true))
                entries.keys().asSequence().mapNotNull { jid ->
                    entries.optString(jid).takeIf { it.isNotBlank() }?.let { jid to it }
                }.toMap()
            } finally {
                payload.fill(0)
            }
        }.getOrDefault(emptyMap())
    }

    private fun write(context: Context, account: String, drafts: Map<String, String>): Boolean = synchronized(diskLock) {
        runCatching {
            val target = file(context, account)
            val key = requireNotNull(encryptionKey(account, create = true))
            val payload = JSONObject(drafts).toString().encodeToByteArray()
            val sealed = try { sealChatDrafts(key, account, payload) } finally { payload.fill(0) }
            val stream = target.startWrite()
            try {
                stream.write(sealed)
                target.finishWrite(stream)
            } catch (e: Exception) {
                target.failWrite(stream)
                throw e
            }
            true
        }.getOrDefault(false)
    }
}
