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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal interface CajuzCalendarSource {
    suspend fun configuredCalendars(): List<CajuzCalendarSubscription>
    suspend fun saveCalendar(calendar: CajuzCalendarSubscription)
    suspend fun removeCalendar(id: String)
    suspend fun download(address: String, zone: ZoneId): CajuzCalendarFeed
    suspend fun cacheCalendar(calendar: CajuzCalendarSubscription, zone: ZoneId, snapshot: CajuzCalendarSnapshot) = Unit
    suspend fun restoreCalendar(calendar: CajuzCalendarSubscription, zone: ZoneId): CajuzCalendarSnapshot? = null
}

internal enum class IcalProblem { ADDRESS, ACCESS, MISSING, FORMAT, REDIRECT, NETWORK, SERVER, SIZE, STORAGE, DUPLICATE, LIMIT, NAME }

internal class IcalReadFailure(val problem: IcalProblem) : IOException(problem.name)

internal fun icalProblem(error: Exception, fallback: IcalProblem = IcalProblem.STORAGE): IcalProblem =
    (error as? IcalReadFailure)?.problem ?: fallback

internal fun validCajuzCalendarUrl(input: String): HttpUrl? {
    val trimmed = input.trim()
    val value = if (trimmed.startsWith("webcal://", ignoreCase = true)) "https://" + trimmed.substring(9) else trimmed
    if (value.length > 4096 || !value.startsWith("https://", ignoreCase = true) ||
        value.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return null
    val authority = value.substring(8).takeWhile { it !in "/?#" }
    if ('@' in authority) return null
    return value.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null && it.toString().encodeToByteArray().size <= 4096
    }
}

internal class DeviceCajuzCalendarSource(context: Context, account: String) : CajuzCalendarSource {
    private val accountKey = MessageDigest.getInstance("SHA-256")
        .digest(account.encodeToByteArray()).joinToString("") { "%02x".format(it) }
    private val keyAlias = "cajuz.agenda.ical.v1.$accountKey"
    private val storage = context.applicationContext.noBackupFilesDir
    private val secret = AtomicFile(File(storage, "cajuz-agenda-ical.v1.$accountKey"))
    private fun cacheFile(id: String): AtomicFile {
        require(id == "legacy" || id.length == 36 && java.util.UUID.fromString(id).toString() == id)
        return AtomicFile(File(storage, "cajuz-agenda-cache.v1.$accountKey.$id"))
    }

    override suspend fun configuredCalendars(): List<CajuzCalendarSubscription> = withContext(Dispatchers.IO) {
        diskLock.withLock { readCalendars() }
    }

    private fun readCalendars(): List<CajuzCalendarSubscription> =
        readEncrypted(secret, MAX_STORE_BYTES)?.decodeToString()?.let(::decodeCalendarStore).orEmpty()

    private fun readEncrypted(file: AtomicFile, max: Int): ByteArray? {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        val sealed = file.openRead().use { stream ->
            require(stream.channel.size() in 29L..max.toLong())
            stream.readBytes().also { require(it.size in 29..max) }
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val key = keyStore().getKey(keyAlias, null) as? SecretKey ?: error("Calendar key unavailable")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12))
        return cipher.doFinal(sealed, 12, sealed.size - 12)
    }

    override suspend fun saveCalendar(calendar: CajuzCalendarSubscription): Unit = withContext(Dispatchers.IO) {
        diskLock.withLock {
            val previous = readCalendars()
            writeCalendars(upsertCalendar(previous, calendar))
            if (previous.none { it.id == calendar.id && it.address == calendar.address }) cacheFile(calendar.id).delete()
        }
    }

    override suspend fun removeCalendar(id: String): Unit = withContext(Dispatchers.IO) {
        diskLock.withLock {
            val previous = readCalendars()
            val next = previous.filterNot { it.id == id }
            if (next.size != previous.size) {
                writeCalendars(next)
                cacheFile(id).delete()
            }
        }
    }

    override suspend fun cacheCalendar(calendar: CajuzCalendarSubscription, zone: ZoneId, snapshot: CajuzCalendarSnapshot): Unit =
        withContext(Dispatchers.IO) {
            diskLock.withLock {
                if (readCalendars().none { it.id == calendar.id && it.address == calendar.address }) return@withLock
                val file = cacheFile(calendar.id)
                writeEncrypted(file, encodeCalendarSnapshot(calendar, zone, snapshot), MAX_ICAL_CACHE_BYTES)
            }
        }

    override suspend fun restoreCalendar(calendar: CajuzCalendarSubscription, zone: ZoneId): CajuzCalendarSnapshot? =
        withContext(Dispatchers.IO) {
            diskLock.withLock {
                if (readCalendars().none { it.id == calendar.id && it.address == calendar.address }) return@withLock null
                readEncrypted(cacheFile(calendar.id), MAX_ICAL_CACHE_BYTES)?.let { decodeCalendarSnapshot(it, calendar, zone) }
            }
        }

    private fun writeCalendars(calendars: List<CajuzCalendarSubscription>) {
        writeEncrypted(secret, encodeCalendarStore(calendars), MAX_STORE_BYTES)
    }

    private fun writeEncrypted(file: AtomicFile, value: ByteArray, max: Int) {
        require(value.size + 28 <= max)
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
        val stream = file.startWrite()
        try {
            stream.write(cipher.iv + cipher.doFinal(value))
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    override suspend fun download(address: String, zone: ZoneId): CajuzCalendarFeed = suspendCancellableCoroutine { waiter ->
        val initial = validCajuzCalendarUrl(address) ?: throw IcalReadFailure(IcalProblem.ADDRESS)
        val lock = Any()
        var active: Call? = null
        waiter.invokeOnCancellation { synchronized(lock) { active?.cancel() } }

        fun enqueue(url: HttpUrl, hops: Int) {
            val call = client.newCall(Request.Builder().url(url).header("Accept", "text/calendar, application/ics").build())
            synchronized(lock) {
                active = call
                if (!waiter.isActive) {
                    call.cancel()
                    return
                }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        // Never expose raw exceptions: they can include the secret URL.
                        waiter.resumeWithException(IcalReadFailure(IcalProblem.NETWORK))
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            response.use {
                                if (it.code in redirects) {
                                    if (hops >= 2) throw IcalReadFailure(IcalProblem.REDIRECT)
                                    val next = icalSameOriginRedirect(url, it.header("Location"))
                                    enqueue(next, hops + 1)
                                    return
                                }
                                httpIcalProblem(it.code)?.let { problem -> throw IcalReadFailure(problem) }
                                val body = it.body
                                if (body.contentLength() > CajuzCalendarParser.MAX_BYTES) {
                                    throw IcalReadFailure(IcalProblem.SIZE)
                                }
                                val content = body.byteStream().use { stream ->
                                    val bytes = java.io.ByteArrayOutputStream()
                                    val buffer = ByteArray(8192)
                                    while (true) {
                                        val n = stream.read(buffer)
                                        if (n < 0) break
                                        if (bytes.size() + n > CajuzCalendarParser.MAX_BYTES) {
                                            throw IcalReadFailure(IcalProblem.SIZE)
                                        }
                                        bytes.write(buffer, 0, n)
                                    }
                                    try {
                                        bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
                                    } catch (_: java.nio.charset.CharacterCodingException) {
                                        throw IcalReadFailure(IcalProblem.FORMAT)
                                    }
                                }
                                waiter.resume(parseIcalResponse(content, zone))
                            }
                        } catch (e: IcalReadFailure) {
                            waiter.resumeWithException(e)
                        } catch (_: IOException) {
                            waiter.resumeWithException(IcalReadFailure(IcalProblem.NETWORK))
                        } catch (_: IllegalArgumentException) {
                            waiter.resumeWithException(IcalReadFailure(IcalProblem.FORMAT))
                        } catch (_: IllegalStateException) {
                            waiter.resumeWithException(IcalReadFailure(IcalProblem.FORMAT))
                        }
                    }
                })
            }
        }

        enqueue(initial, 0)
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private companion object {
        const val MAX_STORE_BYTES = 65536
        val diskLock = Mutex()
        // Separate from messaging clients: no cookies, logging, redirects, credential forwarding, or cache.
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .callTimeout(18, TimeUnit.SECONDS)
            .build()
    }
}


private val redirects = setOf(301, 302, 303, 307, 308)

internal fun httpIcalProblem(status: Int): IcalProblem? = when (status) {
    in 200..299 -> null
    401, 403, 407 -> IcalProblem.ACCESS
    404, 410 -> IcalProblem.MISSING
    in 300..399 -> IcalProblem.REDIRECT
    else -> IcalProblem.SERVER
}

internal fun icalSameOriginRedirect(current: HttpUrl, location: String?): HttpUrl {
    val value = location?.takeIf { it.length <= 4096 && it.none { ch -> ch.isWhitespace() || ch.isISOControl() || ch == '\\' } }
        ?: throw IcalReadFailure(IcalProblem.REDIRECT)
    val next = current.resolve(value)
        ?.takeIf { it.isHttps && it.host == current.host && it.port == current.port &&
            it.username.isEmpty() && it.password.isEmpty() && it.fragment == null }
        ?: throw IcalReadFailure(IcalProblem.REDIRECT)
    val path = next.encodedPath.lowercase(java.util.Locale.ROOT)
    if (path.endsWith("/wp-login.php") || path.contains(Regex("/(?:login|signin|sign-in)(?:/|$)"))) {
        throw IcalReadFailure(IcalProblem.ACCESS)
    }
    // Skip self-redirects. Never append the previous URL's query or synthesize auth headers.
    if (next == current) throw IcalReadFailure(IcalProblem.REDIRECT)
    return next
}

internal fun parseIcalResponse(content: String, zone: ZoneId): CajuzCalendarFeed {
    val probe = content.removePrefix("\uFEFF").trimStart().take(8192).lowercase(java.util.Locale.ROOT)
    if (!probe.startsWith("begin:vcalendar")) {
        val html = '<' in probe.take(32)
        val login = html && ("wp-login" in probe || "type=\"password\"" in probe ||
            "type='password'" in probe || "loginform" in probe)
        throw IcalReadFailure(if (login) IcalProblem.ACCESS else IcalProblem.FORMAT)
    }
    return try {
        CajuzCalendarParser.parse(content, zone)
    } catch (_: IllegalArgumentException) {
        throw IcalReadFailure(IcalProblem.FORMAT)
    } catch (_: IllegalStateException) {
        throw IcalReadFailure(IcalProblem.FORMAT)
    }
}
