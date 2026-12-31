package com.wa.beastclient.domain.mail

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.json.Json

/** Each active CajuzWA account has a separate encrypted list of mailbox credentials. */
internal class MailAccountVault(context: Context, accountScope: String) {
    private val scope = MessageDigest.getInstance("SHA-256").digest(accountScope.encodeToByteArray())
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    private val alias = "cajuz_mail_v1_$scope"
    private val file = AtomicFile(File(context.applicationContext.noBackupFilesDir, "$alias.bin"))
    private val aad = alias.encodeToByteArray()

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun key(): SecretKey = store().getKey(alias, null) as? SecretKey
        ?: error("Legacy mail key unavailable")

    fun load(): List<ImapAccount> = synchronized(lock) {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return@synchronized emptyList()
        val bytes = file.readFully()
        require(bytes.size in 29..32_768)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(aad)
        val decoded = cipher.doFinal(bytes, 12, bytes.size - 12)
        try { Json.decodeFromString<List<ImapAccount>>(decoded.decodeToString()) }
        finally { decoded.fill(0) }
    }

    private companion object { val lock = Any() }
}
