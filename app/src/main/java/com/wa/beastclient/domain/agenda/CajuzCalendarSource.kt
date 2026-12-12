package com.wa.beastclient.domain.agenda

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal interface CajuzCalendarSource {
    suspend fun configuredAddress(): String?
    suspend fun saveAddress(address: String)
    suspend fun disconnect()
    suspend fun download(address: String, zone: ZoneId): CajuzCalendarFeed
}

internal fun validCajuzCalendarUrl(input: String): HttpUrl? {
    val value = input.trim()
    if (value.length > 4096 || !value.startsWith("https://", ignoreCase = true) ||
        value.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
    val authority = value.substring(8).takeWhile { it !in "/?#" }
    if ('@' in authority) return null
    return value.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null
    }
}

internal class DeviceCajuzCalendarSource(context: Context, account: String) : CajuzCalendarSource {
    private val accountKey = MessageDigest.getInstance("SHA-256")
        .digest(account.encodeToByteArray()).joinToString("") { "%02x".format(it) }
    private val keyAlias = "cajuz.agenda.ical.v1.$accountKey"
    private val secret = AtomicFile(File(context.applicationContext.noBackupFilesDir, "cajuz-agenda-ical.v1.$accountKey"))

    override suspend fun configuredAddress(): String? = withContext(Dispatchers.IO) {
        if (!secret.baseFile.exists()) return@withContext null
        require(secret.baseFile.length() in 29L..8191L)
        val sealed = secret.readFully()
        require(sealed.size in 29..8191)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val key = keyStore().getKey(keyAlias, null) as? SecretKey ?: error("Calendar key unavailable")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12))
        val address = cipher.doFinal(sealed, 12, sealed.size - 12).decodeToString()
        validCajuzCalendarUrl(address)?.toString() ?: error("Calendar URL unavailable")
    }

    override suspend fun saveAddress(address: String): Unit = withContext(Dispatchers.IO) {
        val value = requireNotNull(validCajuzCalendarUrl(address)).toString()
        require(value.encodeToByteArray().size <= 4096)
        val key = keyStore().getKey(keyAlias, null) as? SecretKey ?: KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        ).run {
            init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
            generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        require(cipher.iv.size == 12)
        val stream = secret.startWrite()
        try {
            stream.write(cipher.iv + cipher.doFinal(value.encodeToByteArray()))
            secret.finishWrite(stream)
        } catch (e: Exception) {
            secret.failWrite(stream)
            throw e
        }
    }

    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        secret.delete()
        check(!secret.baseFile.exists())
        keyStore().deleteEntry(keyAlias)
    }

    override suspend fun download(address: String, zone: ZoneId): CajuzCalendarFeed = suspendCancellableCoroutine { waiter ->
        val url = requireNotNull(validCajuzCalendarUrl(address))
        val call = client.newCall(Request.Builder().url(url).header("Accept", "text/calendar, application/ics").build())
        waiter.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                // Don't propagate raw network exceptions: they can embed the secret URL.
                waiter.resumeWithException(IOException("Calendar unavailable"))
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val feed = response.use {
                        check(it.isSuccessful)
                        val body = it.body
                        check(body.contentLength() <= CajuzCalendarParser.MAX_BYTES)
                        val content = body.byteStream().use { stream ->
                            // API 26 safe and bounded even for compressed/chunked responses.
                            val bytes = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while (true) {
                                val n = stream.read(buffer)
                                if (n < 0) break
                                check(bytes.size() + n <= CajuzCalendarParser.MAX_BYTES)
                                bytes.write(buffer, 0, n)
                            }
                            bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
                        }
                        CajuzCalendarParser.parse(content, zone)
                    }
                    waiter.resume(feed)
                } catch (_: Exception) {
                    waiter.resumeWithException(IOException("Calendar unavailable"))
                }
            }
        })
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private companion object {
        // Separate from messaging clients: no cookies, logging, redirects, credential forwarding, or cache.
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(18, TimeUnit.SECONDS)
            .build()
    }
}
