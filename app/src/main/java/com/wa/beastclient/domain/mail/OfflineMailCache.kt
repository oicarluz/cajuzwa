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

internal class LegacyMailReplyDraft(val address: String, val subject: String, val text: String) {
    override fun toString(): String = "LegacyMailReplyDraft(redacted)"
}

/** Local recovery only. Keep the old alias, AAD, file names and JSON format; never create keys or write drafts. */
internal class OfflineMailCache private constructor(
    private val directory: File,
    private val keyAlias: String,
    private val resolveKey: () -> SecretKey,
) {
    constructor(context: Context, scope: String, account: ImapAccount) : this(
        context.applicationContext.noBackupFilesDir,
        "cajuz_mail_offline_v1_" + digest("$scope\u0000${account.id}"),
    )

    private constructor(parent: File, alias: String) : this(
        File(parent, alias), alias, {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(alias, null) as? SecretKey
                ?: error("Legacy mail key unavailable")
        },
    )

    fun legacyReplyDrafts(): List<LegacyMailReplyDraft> = synchronized(lock) {
        val snapshot = load("inbox")?.let { runCatching { Json.decodeFromString<MailInbox>(it) }.getOrNull() }
            ?: return@synchronized emptyList()
        if (!snapshot.binding.matches(Regex("[0-9]{1,20}"))) return@synchronized emptyList()
        snapshot.items.filterNot { it.outgoing }.distinctBy { it.id }.mapNotNull { item ->
            if (!item.id.matches(Regex("[0-9]{1,20}"))) return@mapNotNull null
            load("draft_${snapshot.binding}_${item.id}")?.takeIf(String::isNotBlank)?.let {
                LegacyMailReplyDraft(snapshot.address, item.subject, it)
            }
        }
    }

    private fun load(name: String): String? = runCatching {
        val file = AtomicFile(File(directory, name))
        val bytes = file.openRead().use { stream ->
            require(stream.channel.size() in 28L..MAX_RECORD.toLong())
            stream.readBytes()
        }
        require(bytes.size in 28..MAX_RECORD)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, resolveKey(), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD("$keyAlias:$name".encodeToByteArray())
        val decoded = cipher.doFinal(bytes, 12, bytes.size - 12)
        try { decoded.decodeToString() } finally { decoded.fill(0) }
    }.getOrNull()

    companion object {
        private const val MAX_RECORD = 1024 * 1024
        private val lock = Any()
        private fun digest(value: String): String =
            MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }

        internal fun forTest(parent: File, alias: String, key: SecretKey): OfflineMailCache =
            OfflineMailCache(File(parent, alias), alias, { key })
    }
}
