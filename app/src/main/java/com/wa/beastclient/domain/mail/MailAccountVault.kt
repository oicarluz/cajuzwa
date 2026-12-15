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
import kotlinx.serialization.json.Json

/** Each active CajuzWA account has a separate encrypted mailbox list. No message cache. */
internal class MailAccountVault(context: Context, accountScope: String) {
    private val scope = MessageDigest.getInstance("SHA-256").digest(accountScope.encodeToByteArray())
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    private val alias = "cajuz_mail_v1_$scope"
    private val file = AtomicFile(File(context.applicationContext.noBackupFilesDir, "$alias.bin"))
    private val aad = alias.encodeToByteArray()

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun key(create: Boolean): SecretKey {
        (store().getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }

    fun load(): List<ImapAccount> = synchronized(lock) {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return@synchronized emptyList()
        val bytes = file.readFully()
        require(bytes.size in 29..32_768)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(aad)
        val decoded = cipher.doFinal(bytes, 12, bytes.size - 12)
        try { Json.decodeFromString<List<ImapAccount>>(decoded.decodeToString()) }
        finally { decoded.fill(0) }
    }

    fun save(accounts: List<ImapAccount>) = synchronized(lock) {
        if (accounts.isEmpty()) {
            file.delete()
            store().deleteEntry(alias)
            return@synchronized
        }
        require(accounts.size <= 16)
        val clear = Json.encodeToString(accounts).encodeToByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val sealed = try {
            cipher.init(Cipher.ENCRYPT_MODE, key(true))
            check(cipher.iv.size == 12)
            cipher.updateAAD(aad)
            cipher.iv + cipher.doFinal(clear)
        } finally { clear.fill(0) }
        check(sealed.size <= 32_768)
        val out = file.startWrite()
        try { out.write(sealed); file.finishWrite(out) }
        catch (e: Exception) { file.failWrite(out); throw e }
    }

    private companion object { val lock = Any() }
}
