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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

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

    private constructor(parent: File, alias: String) : this(
        File(parent, alias), alias, { create -> androidKey(alias, create) }, { store().deleteEntry(alias) },
    )

    private var retired = false

    fun inbox(): MailInbox? = synchronized(lock) {
        if (retired) return@synchronized null
        load("inbox")?.let { runCatching { Json.decodeFromString<MailInbox>(it) }.getOrNull() }
    }

    fun replaceInbox(inbox: MailInbox) = synchronized(lock) {
        if (retired) return@synchronized
        val snapshot = MailInbox(inbox.binding, inbox.address, inbox.items.filterNot { it.outgoing }.take(40) + inbox.items.filter { it.outgoing }.take(40))
        save("inbox", Json.encodeToString(snapshot))
        val keep = snapshot.items.mapNotNull { item -> bodyKey(snapshot.binding, item.id) }.toSet()
        directory.listFiles()?.filter {
            val name = it.name.substringBefore('.')
            name.startsWith("msg_") && name !in keep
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
        val current = inbox() ?: return@synchronized
        if (current.binding == binding && current.items.any { it.id == uid }) {
            save("$name.fmt3", body.take(MAX_FORMATTED_MAIL_WIRE))
            AtomicFile(File(directory, "$name.fmt2")).delete()
            AtomicFile(File(directory, name)).delete()
        }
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
        if (binding.matches(Regex("[0-9]{1,20}")) && (uid.matches(Regex("[0-9]{1,20}")) || parseSentMailId(uid) != null)) "msg_${binding}_$uid" else null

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

internal class CachedImapMailSource(
    val online: ImapMailSource,
    private val cache: OfflineMailCache,
) : MailSource {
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
