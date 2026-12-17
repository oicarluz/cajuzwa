package com.wa.beastclient.domain.google

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal class GoogleOwnerBinding(context: Context, profile: String) {
    init { require(profile.isNotBlank()) }
    private val keyName = "carluz.google.owner.v1." + MessageDigest.getInstance("SHA-256").digest(profile.toByteArray())
        .joinToString("") { "%02x".format(it) }
    private val file = AtomicFile(File(context.applicationContext.noBackupFilesDir, keyName))

    suspend fun load(): GoogleOwner? = withContext(Dispatchers.IO) { lock.withLock { read() } }

    suspend fun bind(verified: VerifiedGoogleAccess): GoogleOwner = withContext(Dispatchers.IO) {
        lock.withLock {
            val candidate = verified.owner
            val prior = read()
            if (prior != null && prior.subject != candidate.subject) throw IOException("Google account mismatch")
            if (prior != candidate) write(candidate)
            candidate
        }
    }

    private fun read(): GoogleOwner? {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        val bytes = file.openRead().use { require(it.channel.size() in 29L..4096L); it.readBytes() }
        require(bytes.size in 29..4096)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key() ?: throw IOException("Google identity storage unavailable"),
            GCMParameterSpec(128, bytes, 0, 12))
        val decoded = JSONObject(cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString())
        return GoogleOwner(decoded.getString("sub"), decoded.getString("email"))
    }

    private fun key(): SecretKey? = KeyStore.getInstance("AndroidKeyStore").run {
        load(null)
        getKey(keyName, null) as? SecretKey
    }

    private fun write(owner: GoogleOwner) {
        val secret = key() ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(keyName, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret)
        check(cipher.iv.size == 12)
        val payload = JSONObject().put("sub", owner.subject).put("email", owner.email).toString().toByteArray()
        val output = file.startWrite()
        try {
            output.write(cipher.iv + cipher.doFinal(payload))
            file.finishWrite(output)
        } catch (e: Exception) {
            file.failWrite(output)
            throw e
        }
    }

    private companion object { val lock = Mutex() }
}
