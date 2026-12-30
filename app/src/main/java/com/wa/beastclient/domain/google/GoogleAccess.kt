package com.wa.beastclient.domain.google

import android.accounts.Account
import android.app.Activity
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal enum class GoogleModule(val scopes: List<String>) {
    CALENDAR(listOf("https://www.googleapis.com/auth/calendar.calendarlist.readonly", "https://www.googleapis.com/auth/calendar.events.owned", "https://www.googleapis.com/auth/calendar.events.readonly")),
    GMAIL(listOf("https://www.googleapis.com/auth/gmail.modify")),
    DRIVE(listOf("https://www.googleapis.com/auth/drive.appdata")),
    CONTACTS(listOf("https://www.googleapis.com/auth/contacts.readonly", "https://www.googleapis.com/auth/contacts.other.readonly")),
}

/** Mail-related scopes are kept readable for old data, but are no longer offered in Settings. */
internal val visibleCarluzGoogleModules = listOf(GoogleModule.CALENDAR, GoogleModule.DRIVE)

internal data class GoogleOwner(val subject: String, val email: String)

internal class GoogleIdentityException(message: String) : IOException(message)

internal class GoogleAccess(private val activity: Activity) {
    private val client get() = Identity.getAuthorizationClient(activity)
    suspend fun request(module: GoogleModule, owner: GoogleOwner? = null): AuthorizationResult = requestScopes(module.scopes, owner)

    /** Social consent is separate from the existing private app data integration. */
    suspend fun requestSocial(owner: GoogleOwner?): AuthorizationResult = requestScopes(listOf(SocialDriveContract.SCOPE), owner)

    private suspend fun requestScopes(requested: List<String>, owner: GoogleOwner?): AuthorizationResult {
        val scopes = requested + "openid" + "https://www.googleapis.com/auth/userinfo.email"
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(scopes.map(::Scope))
            .setOptOutIncludingGrantedScopes(true)
        if (owner != null) builder.setAccount(Account(owner.email, "com.google"))
        return client.authorize(builder.build()).awaitResult()
    }

    fun resolve(data: Intent): AuthorizationResult = client.getAuthorizationResultFromIntent(data)

    suspend fun verified(result: AuthorizationResult, expected: GoogleOwner?): VerifiedGoogleAccess {
        val token = result.accessToken?.takeIf(String::isNotBlank) ?: throw GoogleIdentityException("Google authorization unavailable")
        val body = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url("https://openidconnect.googleapis.com/v1/userinfo")
                .header("Authorization", "Bearer $token").build()).execute().use { response ->
                if (!response.isSuccessful) {
                    if (response.code in 500..599 || response.code == 429) throw IOException("Google identity service unavailable")
                    throw GoogleIdentityException("Google identity verification failed")
                }
                JSONObject(response.peekBody(16_384).string())
            }
        }
        val sub = body.optString("sub").takeIf(String::isNotBlank) ?: throw GoogleIdentityException("Google account ID absent")
        val email = body.optString("email").takeIf(String::isNotBlank) ?: throw GoogleIdentityException("Google account email absent")
        if (!body.optBoolean("email_verified") || expected != null && expected.subject != sub) {
            throw GoogleIdentityException("Google account mismatch")
        }
        return VerifiedGoogleAccess(GoogleOwner(sub, email), token)
    }

    private companion object {
        val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    }
}

internal class VerifiedGoogleAccess(val owner: GoogleOwner, val token: String) {
    override fun toString(): String = "VerifiedGoogleAccess(redacted)"
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}
