package com.wa.beastclient.domain.mail

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

internal class LegacyMailReplyDraft(val address: String, val subject: String, val text: String) {
    override fun toString(): String = "LegacyMailReplyDraft(redacted)"
}

/** A bounded cache of recent inbox headers and readable bodies, not mailbox credentials or attachments. */
internal class OfflineMailCache private constructor(
    private val directory: File,
    private val keyAlias: String,
    private val resolveKey: (Boolean) -> SecretKey,
    private val deleteKey: () -> Unit,
) {
    constructor(context: Context, scope: String, account: ImapAccount) : this(
        context.applicationContext.noBackupFilesDir, "cajuz_mail_offline_v1_" + digest("$scope\u0000${account.id}"),
    )

    constructor(context: Context, scope: String, subject: String, folder: MailFolder) : this(
        context.applicationContext.noBackupFilesDir, "cajuz_gmail_offline_v1_" + digest("$scope\u0000$subject\u0000${folder.name}"),
    )

    private constructor(parent: File, alias: String) : this(
        File(parent, alias), alias, { create -> androidKey(alias, create) }, { store().deleteEntry(alias) },
    )

    private var retired = false

    fun inbox(): MailInbox? = synchronized(lock) {
        if (retired) return@synchronized null
        load("inbox")?.let { runCatching { Json.decodeFromString<MailInbox>(it) }.getOrNull() }
    }

    fun gmailSnapshot(): Pair<String, MailInbox>? = synchronized(lock) {
        if (retired) return@synchronized null
        load("gmail_snapshot")?.let { raw -> runCatching {
            val json = org.json.JSONObject(raw)
            json.getString("cursor") to Json.decodeFromString<MailInbox>(json.getString("inbox"))
        }.getOrNull() }
    }

    fun saveGmailSnapshot(cursor: String, inbox: MailInbox) = synchronized(lock) {
        if (retired) return@synchronized
        save("gmail_snapshot", org.json.JSONObject().put("cursor", cursor)
            .put("inbox", Json.encodeToString(inbox)).toString())
        val keep = inbox.items.mapNotNull { bodyKey(inbox.binding, it.id) }.toSet()
        directory.listFiles()?.filter { it.name.startsWith("msg_") && it.name.substringBefore('.') !in keep }
            ?.forEach { it.delete() }
    }

    fun replaceInbox(inbox: MailInbox) = synchronized(lock) {
        if (retired) return@synchronized
        val snapshot = MailInbox(inbox.binding, inbox.address, inbox.items.filterNot { it.outgoing }.take(40) + inbox.items.filter { it.outgoing }.take(40))
        save("inbox", Json.encodeToString(snapshot))
        val keep = snapshot.items.mapNotNull { item -> bodyKey(snapshot.binding, item.id) }.toSet()
        directory.listFiles()?.filter {
            val name = it.name.substringBefore('.')
            (name.startsWith("msg_") || name.startsWith("draft_")) && name.replaceFirst("draft_", "msg_") !in keep
        }?.forEach { it.delete() }
    }

    fun body(binding: String, uid: String): String? = synchronized(lock) {
        if (retired) null else bodyKey(binding, uid)?.let { load("$it.fmt3") ?: load("$it.fmt2") ?: load(it) }
    }

    fun hasCurrentBody(binding: String, uid: String): Boolean = synchronized(lock) {
        !retired && bodyKey(binding, uid)?.let { load("$it.fmt3") != null } == true
    }

    fun saveBody(binding: String, uid: String, body: String) = synchronized(lock) {
        if (retired) return@synchronized
        val name = bodyKey(binding, uid) ?: return@synchronized
        // Do not revive rows from an old UIDVALIDITY or a concurrently replaced inbox.
        val current = (if (binding.startsWith("google:")) gmailSnapshot()?.second else inbox()) ?: return@synchronized
        if (current.binding == binding && current.items.any { it.id == uid }) {
            save("$name.fmt3", body.take(MAX_FORMATTED_MAIL_WIRE))
            AtomicFile(File(directory, "$name.fmt2")).delete()
            AtomicFile(File(directory, name)).delete()
        }
    }

    fun replyDraft(binding: String, uid: String): String? = synchronized(lock) {
        draftKey(binding, uid)?.let(::load)
    }

    /** Lists only the encrypted replies for this IMAP account's verified snapshot, without writing. */
    fun legacyReplyDrafts(): List<LegacyMailReplyDraft> = synchronized(lock) {
        if (retired) return@synchronized emptyList()
        val snapshot = inbox() ?: return@synchronized emptyList()
        snapshot.items.filterNot { it.outgoing }.distinctBy { it.id }.mapNotNull { item ->
            replyDraft(snapshot.binding, item.id)?.takeIf(String::isNotBlank)?.let {
                LegacyMailReplyDraft(snapshot.address, item.subject, it)
            }
        }
    }

    fun saveReplyDraft(binding: String, uid: String, text: String) = synchronized(lock) {
        val name = draftKey(binding, uid) ?: return@synchronized
        if (text.isBlank()) AtomicFile(File(directory, name)).delete()
        else save(name, text.take(MAX_MAIL_REPLY_TEXT))
    }

    private fun draftKey(binding: String, uid: String): String? {
        if (retired || !uid.matches(Regex("[0-9]{1,20}"))) return null
        val name = bodyKey(binding, uid) ?: return null
        val current = inbox() ?: return null
        if (current.binding != binding || current.items.none { !it.outgoing && it.id == uid }) return null
        return name.replaceFirst("msg_", "draft_")
    }

    fun retire() = synchronized(lock) {
        retired = true
        clear()
    }

    fun clear() = synchronized(lock) {
        deleteKey()
        directory.deleteRecursively()
        Unit
    }

    private fun bodyKey(binding: String, uid: String): String? =
        if (binding.startsWith("google:") && uid.matches(Regex("[A-Za-z0-9_-]{1,128}")))
            "msg_" + digest("$binding\u0000$uid")
        else if (binding.matches(Regex("[0-9]{1,20}")) && (uid.matches(Regex("[0-9]{1,20}")) || parseSentMailId(uid) != null)) "msg_${binding}_$uid" else null

    private fun aad(name: String) = "$keyAlias:$name".encodeToByteArray()

    private fun load(name: String): String? = runCatching {
        val file = AtomicFile(File(directory, name))
        val bytes = file.openRead().use { stream ->
            require(stream.channel.size() in 28L..MAX_RECORD.toLong())
            stream.readBytes()
        }
        require(bytes.size in 28..MAX_RECORD)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, resolveKey(false), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(aad(name))
        val decoded = cipher.doFinal(bytes, 12, bytes.size - 12)
        try { decoded.decodeToString() } finally { decoded.fill(0) }
    }.getOrNull()

    private fun save(name: String, value: String) {
        if (!directory.isDirectory) check(directory.mkdirs())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val clear = value.encodeToByteArray()
        val sealed = try {
            cipher.init(Cipher.ENCRYPT_MODE, resolveKey(true))
            check(cipher.iv.size == 12)
            cipher.updateAAD(aad(name))
            cipher.iv + cipher.doFinal(clear)
        } finally { clear.fill(0) }
        require(sealed.size <= MAX_RECORD)
        val file = AtomicFile(File(directory, name))
        val out = file.startWrite()
        try { out.write(sealed); file.finishWrite(out) }
        catch (e: Exception) { file.failWrite(out); throw e }
    }

    companion object {
        private const val MAX_RECORD = 1024 * 1024
        private val lock = Any()
        private fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
            .digest(value.encodeToByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
        private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        private fun androidKey(alias: String, create: Boolean): SecretKey {
            (store().getKey(alias, null) as? SecretKey)?.let { return it }
            check(create)
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build())
                generateKey()
            }
        }

        internal fun forTest(parent: File, alias: String, key: SecretKey): OfflineMailCache =
            OfflineMailCache(File(parent, alias), alias, { key }, {})
    }
}

internal suspend fun readCachedMailBody(
    cache: OfflineMailCache,
    binding: String,
    id: String,
    readOnline: suspend () -> String,
): String {
    withContext(Dispatchers.IO) { cache.body(binding, id) }?.let { return it }
    val body = try { readOnline() }
    catch (e: MailException) {
        if (e.problem != MailProblem.NETWORK) throw e
        // Prefetch may have finished while the manual request was in flight.
        return withContext(Dispatchers.IO) { cache.body(binding, id) }
            ?: throw MailException(MailProblem.BODY_NOT_DOWNLOADED)
    }
    withContext(Dispatchers.IO) { runCatching { cache.saveBody(binding, id, body) } }
    return body
}

internal const val MAX_MAIL_REPLY_TEXT = 24_000

/** Writes can finish after closing a conversation. One lane preserves order with the next reopen. */
internal class MailReplyDrafts(private val cache: OfflineMailCache) {
    suspend fun read(binding: String, uid: String): String? = withContext(io) {
        cache.replyDraft(binding, uid)
    }

    fun enqueue(binding: String, uid: String, text: String) {
        scope.launch { runCatching { cache.saveReplyDraft(binding, uid, text) } }
    }

    suspend fun persist(binding: String, uid: String, text: String) = withContext(io) {
        runCatching { cache.saveReplyDraft(binding, uid, text) }
        Unit
    }

    private companion object {
        val io = Dispatchers.IO.limitedParallelism(1)
        val scope = CoroutineScope(SupervisorJob() + io)
    }
}

internal class CachedImapMailSource(
    val online: ImapMailSource,
    private val cache: OfflineMailCache,
) : MailSource {
    val replyDrafts = MailReplyDrafts(cache)

    suspend fun localSearchBodies(binding: String, ids: List<String>): Map<String, String> = withContext(Dispatchers.IO) {
        buildMap {
            for (id in ids.take(80)) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                val wire = cache.body(binding, id) ?: continue
                put(id, normalizeMailSearch(plainMailForSearch(wire)))
            }
        }
    }

    suspend fun cachedInbox(): MailInbox? = withContext(Dispatchers.IO) { cache.inbox() }

    override suspend fun inbox(refresh: Boolean): MailInbox = try {
        online.inbox(refresh).also { fresh ->
            withContext(Dispatchers.IO) { runCatching { cache.replaceInbox(fresh) } }
        }
    } catch (e: MailException) {
        // Do not use a snapshot to sidestep an explicit authentication or access denial.
        if (e.problem == MailProblem.AUTH || e.problem == MailProblem.ACCESS)
            withContext(Dispatchers.IO) { runCatching { cache.clear() } }
        throw e
    }

    override suspend fun read(binding: String, id: String): String =
        readCachedMailBody(cache, binding, id) { online.read(binding, id) }

    suspend fun downloadRecent(inbox: MailInbox) {
        val missing = withContext(Dispatchers.IO) {
            inbox.items.map { it.id }.filterNot { cache.hasCurrentBody(inbox.binding, it) }
        }
        if (missing.isEmpty()) return
        try {
            online.downloadRecent(inbox.binding, missing) { id, body ->
                runCatching { cache.saveBody(inbox.binding, id, body) }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: MailException) { /* A missing body can still be opened and retried individually. */ }
    }
}
