package com.wa.beastclient.domain.appearance
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Feed-only device preferences; do not change conversation download policy. */
internal data class FeedMediaPreferences(
    val autoDownload: Boolean = true,
    val autoplay: Boolean = true,
    val allowMetered: Boolean = true,
)
internal object FeedMediaSettings {
    private const val FILE = "carluz_feed_media"
    fun read(context: Context): FeedMediaPreferences {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return FeedMediaPreferences(prefs.getBoolean("download", true),
            prefs.getBoolean("play", true), prefs.getBoolean("metered", true))
    }
    /** Observe the same persisted settings from Feed and the general settings screen. */
    fun observe(context: Context): Flow<FeedMediaPreferences> = callbackFlow {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            trySend(read(context))
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(read(context))
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()

    fun write(context: Context, value: FeedMediaPreferences) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("download", value.autoDownload)
            .putBoolean("play", value.autoplay)
            .putBoolean("metered", value.allowMetered).apply()
    }
    fun permitsDownload(value: FeedMediaPreferences, connected: Boolean, metered: Boolean): Boolean =
        value.autoDownload && connected && (!metered || value.allowMetered)
    fun networkPermitsDownload(context: Context, value: FeedMediaPreferences = read(context)): Boolean =
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
                ?: return@runCatching false
            val net = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(net) ?: return@runCatching false
            permitsDownload(value, caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
        }.getOrDefault(false)
    fun isVisualMedia(type: String, mime: String): Boolean =
        type.uppercase() in setOf("IMAGE", "VIDEO", "GIF") ||
            mime.startsWith("image/", true) || mime.startsWith("video/", true)
}
