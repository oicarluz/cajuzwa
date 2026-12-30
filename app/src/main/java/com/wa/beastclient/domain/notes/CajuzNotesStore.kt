package com.wa.beastclient.domain.notes

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
internal data class CajuzNote(val id: String, val title: String, val body: String, val pinned: Boolean, val updated: Long,
    val driveOwner: String? = null, val tone: String = "plain") {
    override fun toString(): String = "CajuzNote(redacted)"
}

internal interface LegacyNoteStore {
    fun load(account: String): Result<List<CajuzNote>>
    fun update(account: String, edit: (List<CajuzNote>) -> List<CajuzNote>): Result<List<CajuzNote>>
}

/** Personal to this app account and this device, encrypted local notes. */
internal class CajuzNotesStore(context: Context) : LegacyNoteStore {
    private val dir = context.applicationContext.noBackupFilesDir

    private fun alias(account: String): String {
        require(account.isNotBlank() && account.length <= 256)
        return "cajuz.notes.v1." + MessageDigest.getInstance("SHA-256").digest(account.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private fun key(name: String, create: Boolean): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(name, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    override fun load(account: String): Result<List<CajuzNote>> = synchronized(lock) { runCatching {
        val name = alias(account)
        val file = AtomicFile(File(dir, name))
        val sealed = try {
            file.openRead().use { stream ->
                val buffer = ByteArray(maxBytes + 1)
                var n = 0
                while (n < buffer.size) {
                    val step = stream.read(buffer, n, buffer.size - n)
                    if (step < 0) break
                    check(step > 0)
                    n += step
                }
                buffer.copyOf(n)
            }
        } catch (e: FileNotFoundException) {
            if (file.baseFile.exists()) throw e
            return@runCatching emptyList()
        }
        require(sealed.size in 29..maxBytes)
        val plain = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key(name, false), GCMParameterSpec(128, sealed, 0, 12))
            updateAAD(name.encodeToByteArray())
            doFinal(sealed, 12, sealed.size - 12)
        }
        try {
            Json.decodeFromString<List<CajuzNote>>(plain.decodeToString(throwOnInvalidSequence = true))
                .also { require(it.size <= maxNotes && it.distinctBy(CajuzNote::id).size == it.size) }
        } finally { plain.fill(0) }
    } }

    override fun update(account: String, edit: (List<CajuzNote>) -> List<CajuzNote>): Result<List<CajuzNote>> = synchronized(lock) { runCatching {
        val data = edit(load(account).getOrThrow())
        require(data.size <= maxNotes)
        val name = alias(account)
        val file = AtomicFile(File(dir, name))
        val plain = Json.encodeToString(data).encodeToByteArray()
        val sealed = try {
            require(plain.size <= maxBytes - 28)
            Cipher.getInstance("AES/GCM/NoPadding").run {
                init(Cipher.ENCRYPT_MODE, key(name, true))
                updateAAD(name.encodeToByteArray())
                require(iv.size == 12)
                iv + doFinal(plain)
            }
        } finally { plain.fill(0) }
        val stream = file.startWrite()
        try {
            stream.write(sealed)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        data
    } }

    private companion object {
        val lock = Any()
        const val maxNotes = 200
        const val maxBytes = 1024 * 1024
    }
}

/** Legacy notes belong only to their original Android profile and the first Drive owner that adopts them. */
internal fun eligibleLegacyNotes(notes: List<CajuzNote>, owner: String): List<CajuzNote> =
    notes.filter { note ->
        (note.driveOwner == null || note.driveOwner == owner) &&
            runCatching { java.util.UUID.fromString(note.id).toString() == note.id }.getOrDefault(false) &&
            (note.title.isNotBlank() || note.body.isNotBlank())
    }

internal fun legacyNotesNotInDrive(notes: List<CajuzNote>, known: Set<String>): List<CajuzNote> =
    notes.filterNot { it.id in known }
