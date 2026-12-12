package com.wa.beastclient.domain.security

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

internal fun validLockedChatsPin(pin: String) = pin.length == 4 && pin.all { it in '0'..'9' }
internal fun lockedPinDelay(failures: Int): Long = when {
    failures < 5 -> 0
    failures < 10 -> 30_000
    else -> 300_000
}

internal object LockedChatsPin {
    enum class Result { ACCEPTED, REJECTED, WAIT, UNAVAILABLE }
    private const val ALIAS = "cajuz_locked_chats_v1"
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALG = "HmacSHA256"
    private var elapsedRetryAt = 0L

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences("cajuz_locked_chats_pin", Context.MODE_PRIVATE)

    private fun prefix(account: String) = Base64.encodeToString(
        MessageDigest.getInstance("SHA-256").digest(account.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP
    )

    @Synchronized
    fun isConfigured(context: Context, account: String): Boolean =
        prefs(context).contains(prefix(account) + "_verifier")

    @Synchronized
    fun submit(
        context: Context, account: String, pin: String, confirmation: String?,
        legacyCode: String, deviceEnrollmentConfirmed: Boolean = false
    ): Result {
        if (account.isBlank() || !validLockedChatsPin(pin)) return Result.REJECTED
        return runCatching {
            val storage = prefs(context)
            val prefix = prefix(account)
            val keyName = prefix + "_verifier"
            val attemptName = prefix + "_failures"
            val waitName = prefix + "_retry_at"
            val saved = storage.getString(keyName, null)
            val now = System.currentTimeMillis()
            if (now < storage.getLong(waitName, 0) || SystemClock.elapsedRealtime() < elapsedRetryAt) {
                return Result.WAIT
            }
            val enrolling = !storage.contains(keyName)
            if (enrolling && pin != confirmation) return Result.REJECTED
            val allowEnrollment = !enrolling || if (AppLockManager.config.value.hasSecretCode) {
                AppLockManager.verifySecretCode(legacyCode)
            } else {
                if (!deviceEnrollmentConfirmed) return Result.UNAVAILABLE
                true
            }
            val bytes = if (!allowEnrollment) null else {
                val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
                val key = ks.getKey(ALIAS, null) as? SecretKey ?: if (enrolling) {
                    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, PROVIDER).run {
                        init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN).build())
                        generateKey()
                    }
                } else return Result.UNAVAILABLE
                Mac.getInstance(ALG).run {
                    init(key)
                    doFinal(("cajuz-locked:" + prefix + ":" + pin).toByteArray(Charsets.UTF_8))
                }
            }
            val expected = saved?.let { Base64.decode(it, Base64.NO_WRAP) }
            if (bytes != null && (enrolling || (expected != null && MessageDigest.isEqual(expected, bytes)))) {
                val editor = storage.edit().remove(attemptName).remove(waitName)
                if (enrolling) editor.putString(keyName, Base64.encodeToString(bytes, Base64.NO_WRAP))
                if (editor.commit()) Result.ACCEPTED else Result.UNAVAILABLE
            } else {
                val failures = (storage.getInt(attemptName, 0).coerceIn(0, 99)) + 1
                val delay = lockedPinDelay(failures)
                if (delay > 0) elapsedRetryAt = SystemClock.elapsedRealtime() + delay
                if (!storage.edit().putInt(attemptName, failures).putLong(waitName, now + delay).commit()) Result.UNAVAILABLE
                else if (delay > 0) Result.WAIT else Result.REJECTED
            }
        }.getOrDefault(Result.UNAVAILABLE)
    }
}
