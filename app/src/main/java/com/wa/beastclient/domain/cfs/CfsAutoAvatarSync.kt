package com.wa.beastclient.domain.cfs

import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Only the verified Cajuz Schools deployment receives a photo without a button press. */
internal fun isCajuzAutoAvatarDestination(connection: CfsConnection): Boolean {
    val url = validCfsBaseUrl(connection.baseUrl) ?: return false
    return url.host == "schools.cajuz.tech" && url.port == 443 && url.encodedPath == "/"
}

/** One upload at a time; skips an unchanged photo already accepted in this app session. */
internal class CfsAutoAvatarSync {
    private val lock = Mutex()
    private var confirmed: String? = null

    suspend fun syncWhenChanged(
        account: String,
        jid: String,
        connection: CfsConnection,
        isCurrent: () -> Boolean,
        loadPhoto: suspend () -> String?,
        verifyConnection: suspend () -> Boolean,
        upload: suspend (String) -> CfsResult<Boolean>,
    ): CfsResult<Boolean>? = lock.withLock {
        if (account.isBlank() || jid.isBlank() || !isCurrent() ||
            !isCajuzAutoAvatarDestination(connection)) return@withLock null
        val photo = loadPhoto() ?: return@withLock null
        currentCoroutineContext().ensureActive()
        // Neither the image nor the connection credentials are retained by the coordinator.
        val fingerprint = MessageDigest.getInstance("SHA-256")
            .digest(listOf(account, jid, connection.baseUrl, connection.username, connection.applicationPassword, photo)
                .joinToString("\u0000").encodeToByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
        if (!isCurrent() || fingerprint == confirmed || !verifyConnection() || !isCurrent()) return@withLock null
        currentCoroutineContext().ensureActive()
        val result = upload(photo)
        if (result is CfsResult.Ok && isCurrent()) confirmed = fingerprint
        result
    }
}
