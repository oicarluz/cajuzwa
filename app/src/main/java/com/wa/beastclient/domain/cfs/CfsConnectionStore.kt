package com.wa.beastclient.domain.cfs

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Optional WordPress login; an authorized UI keeps this separate from the WhatsApp session. */
internal class CfsConnectionStore(context: Context) {
    private val files = context.applicationContext.noBackupFilesDir

    /** Call on Dispatchers.IO. No plaintext files or fallback if the Keystore is unavailable. */
    fun save(accountId: String, connection: CfsConnection): Boolean {
        val scope = scope(accountId) ?: return false
        val safe = normalizedCfsConnection(connection) ?: return false
        return synchronized(storageLock) {
            runCatching {
                val payload = buildJsonObject {
                    put("url", safe.baseUrl)
                    put("login", safe.username)
                    put("password", safe.applicationPassword)
                }.toString().encodeToByteArray()
                require(payload.size in 1..MAX_PLAINTEXT_BYTES)
                val sealed = try {
                    val key = existingKey(scope) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
                        init(KeyGenParameterSpec.Builder(scope.alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                            .setKeySize(256)
                            .build())
                        generateKey()
                    }
                    val cipher = Cipher.getInstance(CIPHER).apply {
                        init(Cipher.ENCRYPT_MODE, key)
                        updateAAD(scope.aad)
                    }
                    require(cipher.iv.size == IV_BYTES)
                    cipher.iv + cipher.doFinal(payload)
                } finally {
                    payload.fill(0)
                }
                val stream = scope.secret.startWrite()
                try {
                    stream.write(sealed)
                    scope.secret.finishWrite(stream)
                    revisionFlow.update { it + 1 }
                } catch (e: Exception) {
                    scope.secret.failWrite(stream)
                    throw e
                }
                true
            }.getOrDefault(false)
        }
    }

    /** Null also means no readable/encrypted login. Fail closed, never auto-connect. */
    fun load(accountId: String): CfsConnection? {
        val scope = scope(accountId) ?: return null
        return synchronized(storageLock) {
            runCatching {
                val sealed = scope.secret.openRead().use { source ->
                    val buffer = ByteArray(MAX_PLAINTEXT_BYTES + IV_BYTES + TAG_BYTES + 1)
                    var used = 0
                    while (used < buffer.size) {
                        val n = source.read(buffer, used, buffer.size - used)
                        if (n < 0) break
                        if (n == 0) error("Empty read")
                        used += n
                    }
                    require(used in (IV_BYTES + TAG_BYTES + 1) until buffer.size)
                    buffer.copyOf(used)
                }
                val key = existingKey(scope) ?: error("Missing key")
                val cipher = Cipher.getInstance(CIPHER).apply {
                    init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, sealed, 0, IV_BYTES))
                    updateAAD(scope.aad)
                }
                val plaintext = cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
                try {
                    val value = Json.parseToJsonElement(plaintext.decodeToString(throwOnInvalidSequence = true)) as? JsonObject
                        ?: error("Invalid connection")
                    fun text(key: String): String =
                        (value[key] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: error("Invalid field")
                    normalizedCfsConnection(CfsConnection(text("url"), text("login"), text("password")))
                } finally {
                    plaintext.fill(0)
                }
            }.getOrNull()
        }
    }

    /** Call on IO. Forget the local profile and its key without changing the server credential. */
    fun clear(accountId: String): Boolean {
        val scope = scope(accountId) ?: return false
        return synchronized(storageLock) {
            val keyRemoved = runCatching {
                keyStore().run { if (containsAlias(scope.alias)) deleteEntry(scope.alias) }
                true
            }.getOrDefault(false)
            val fileRemoved = runCatching {
                scope.secret.delete()
                !scope.secret.baseFile.exists() &&
                    !File(scope.secret.baseFile.path + ".bak").exists() &&
                    !File(scope.secret.baseFile.path + ".new").exists()
            }.getOrDefault(false)
            if (keyRemoved || fileRemoved) revisionFlow.update { it + 1 }
            keyRemoved && fileRemoved
        }
    }

    private fun existingKey(scope: Scope): SecretKey? = keyStore().getKey(scope.alias, null) as? SecretKey
    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun scope(accountId: String): Scope? {
        if (accountId.isBlank() || accountId.length > 256) return null
        val hashed = MessageDigest.getInstance("SHA-256")
            .digest(accountId.encodeToByteArray()).joinToString("") { "%02x".format(it) }
        val alias = "cajuz.cfs.tasks.v1.$hashed"
        return Scope(alias, AtomicFile(File(files, alias)), alias.encodeToByteArray())
    }

    private class Scope(val alias: String, val secret: AtomicFile, val aad: ByteArray)

    companion object {
        private val revisionFlow = MutableStateFlow(0L)
        val revision: StateFlow<Long> = revisionFlow
        const val PROVIDER = "AndroidKeyStore"
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BYTES = 16
        const val MAX_PLAINTEXT_BYTES = 8_192
        val storageLock = Any()
    }
}
