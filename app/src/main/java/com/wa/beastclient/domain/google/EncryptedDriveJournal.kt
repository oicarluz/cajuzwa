package com.wa.beastclient.domain.google

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONObject
import kotlinx.coroutines.sync.Mutex
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** No token is persisted. Each record commits its local/remote state atomically and fails closed. */
internal class EncryptedDriveJournal internal constructor(
    private val directory: File,
    private val namespace: String,
    private val key: (Boolean) -> SecretKey,
) : DriveJournal {
    override val synchronizationMutex: Mutex = synchronized(lockRegistry) {
        synchronizationLocks.getOrPut(namespace) { Mutex() }
    }
    // All handles for this namespace share storage serialization; unrelated journals do not block.
    private val storageLock = synchronized(lockRegistry) { storageLocks.getOrPut(namespace) { Any() } }
    constructor(context: Context, localProfile: String, googleSubject: String) : this(
        context.applicationContext.noBackupFilesDir, namespace(localProfile, googleSubject))
    constructor(context: Context, localProfile: String, googleSubject: String, finance: Boolean) : this(
        context.applicationContext.noBackupFilesDir,
        namespace(localProfile, googleSubject) + if (finance) "_finance" else "")
    constructor(context: Context, localProfile: String, googleSubject: String, store: DriveNamespace) : this(
        context.applicationContext.noBackupFilesDir, namespace(localProfile, googleSubject) + store.journalSuffix)
    private constructor(parent: File, namespace: String) : this(
        File(parent, namespace), namespace, { create -> androidKey(namespace, create) })

    internal fun hasSyncedSnapshot(): Boolean = synchronized(storageLock) {
        File(directory, ".synced").isFile
    }

    internal fun markSyncedSnapshot() = synchronized(storageLock) {
        if (!directory.isDirectory && !directory.mkdirs()) throw DriveIntegrityException()
        File(directory, ".synced").createNewFile()
        Unit
    }

    override fun records(): List<DriveRecord> = synchronized(storageLock) {
        if (!directory.exists()) return@synchronized emptyList()
        val ids = (directory.list() ?: throw DriveIntegrityException())
            .map { it.removeSuffix(".bak").removeSuffix(".new") }.filter(recordName::matches).distinct()
        if (ids.isEmpty()) return@synchronized emptyList()
        // Resolve the existing key once per batch, without storing plaintext or key beyond this read.
        val batchKey = key(false)
        ids.sorted().map { name ->
            val encrypted = AtomicFile(File(directory, name)).openRead().use {
                if (it.channel.size() !in 28L..maxBytes.toLong()) throw DriveIntegrityException()
                it.readBytes()
            }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, batchKey, GCMParameterSpec(128, encrypted, 0, 12))
            cipher.updateAAD("$namespace:$name".encodeToByteArray())
            val clear = cipher.doFinal(encrypted, 12, encrypted.size - 12)
            try {
                val value = JSONObject(clear.decodeToString())
                val op = DriveOp.read(value.getJSONObject("op"))
                if (op.opId != name) throw DriveIntegrityException()
                DriveRecord(op, value.getBoolean("pending"), value.opt("fileId") as? String)
            } finally { clear.fill(0) }
        }
    }

    override fun put(record: DriveRecord) = synchronized(storageLock) {
        val name = record.op.opId
        if (!recordName.matches(name) || (!directory.isDirectory && !directory.mkdirs())) throw DriveIntegrityException()
        val clear = JSONObject().put("op", record.op.json()).put("pending", record.pending)
            .put("fileId", record.fileId ?: JSONObject.NULL).toString().encodeToByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val sealed = try {
            cipher.init(Cipher.ENCRYPT_MODE, key(true))
            if (cipher.iv.size != 12) throw DriveIntegrityException()
            cipher.updateAAD("$namespace:$name".encodeToByteArray())
            cipher.iv + cipher.doFinal(clear)
        } finally { clear.fill(0) }
        if (sealed.size > maxBytes) throw DriveIntegrityException()
        val file = AtomicFile(File(directory, name))
        val output = file.startWrite()
        try { output.write(sealed); file.finishWrite(output) }
        catch (error: Exception) { file.failWrite(output); throw error }
        // Signal only a newly journaled pending operation; reservation and confirmation do not loop the queue.
        if (record.pending && record.fileId == null) NotesPendingSync.changed()
        Unit
    }

    companion object {
        private val lockRegistry = Any()
        private val storageLocks = mutableMapOf<String, Any>()
        private val synchronizationLocks = mutableMapOf<String, Mutex>()
        private val recordName = Regex("[a-f0-9-]{36}")
        private const val maxBytes = 1_048_576
        private fun namespace(localProfile: String, googleSubject: String): String {
            require(localProfile.isNotBlank() && googleSubject.isNotBlank())
            val source = "$localProfile\u0000$googleSubject".encodeToByteArray()
            return "carluz_drive_v1_" + MessageDigest.getInstance("SHA-256").digest(source)
                .joinToString("") { "%02x".format(it.toInt() and 255) }
        }
        private fun androidKey(alias: String, create: Boolean): SecretKey {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            return (store.getKey(alias, null) as? SecretKey) ?: run {
                check(create)
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                    init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256).build())
                }.generateKey()
            }
        }
    }
}
