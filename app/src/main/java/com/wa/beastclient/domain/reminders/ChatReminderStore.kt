package com.wa.beastclient.domain.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.wa.beastclient.MainActivity
import com.wa.beastclient.R
import java.util.UUID
import org.json.JSONObject

internal data class ChatReminderLink(val accountId: String, val chatJid: String)

/**
 * Personal, local-only reminders. Neither the alarm nor the notification contains a JID,
 * account, contact name or message. The opaque link is resolved from private app storage.
 * Chat text is never stored. Android backup is disabled by the CAJUZ WA manifest.
 */
internal object ChatReminderStore {
    const val ACTION_OPEN = "com.wa.beastclient.reminders.OPEN"
    private const val ACTION_DUE = "com.wa.beastclient.reminders.DUE"
    private const val ACTION_DISMISS = "com.wa.beastclient.reminders.DISMISS"
    const val EXTRA_TOKEN = "cajuz_local_reminder"
    internal const val CHANNEL = "cajuz_local_chat_reminders"
    private const val PREFS = "cajuz_local_chat_reminders_v1"
    private const val NOTIFICATION = 7719
    private const val EXPIRE_MS = 7L * 86_400_000L
    private val uuidRegex = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")

    private data class Record(val token: String, val link: ChatReminderLink, val time: Long, val shown: Boolean = false)
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun read(c: Context, token: String?): Record? {
        if (token == null || !uuidRegex.matches(token)) return null
        val data = prefs(c).getString(token, null) ?: return null
        return runCatching {
            val value = JSONObject(data)
            Record(token, ChatReminderLink(value.getString("account"), value.getString("jid")),
                value.getLong("at"), value.optBoolean("shown"))
        }.getOrNull()
    }
    private fun records(c: Context) = prefs(c).all.keys.mapNotNull { read(c, it) }

    private fun save(c: Context, r: Record): Boolean = prefs(c).edit().putString(
        r.token, JSONObject().put("account", r.link.accountId).put("jid", r.link.chatJid)
            .put("at", r.time).put("shown", r.shown).toString()
    ).commit()

    private fun receiverIntent(c: Context, action: String, token: String): Intent =
        Intent(c, ChatReminderReceiver::class.java).setAction(action)
            .setData(android.net.Uri.parse("cajuz-reminder://local/$token")).putExtra(EXTRA_TOKEN, token)

    private fun event(c: Context, action: String, token: String, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(c, 0, receiverIntent(c, action, token), flags or PendingIntent.FLAG_IMMUTABLE)

    private fun notifyManager(c: Context) = c.getSystemService(NotificationManager::class.java)
    private fun alarms(c: Context) = c.getSystemService(AlarmManager::class.java)

    fun notificationsAllowed(c: Context): Boolean = runCatching {
        val nm = notifyManager(c)
        nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }.getOrDefault(false)

    private fun installAlarm(c: Context, r: Record) {
        val op = checkNotNull(event(c, ACTION_DUE, r.token, PendingIntent.FLAG_UPDATE_CURRENT))
        val mgr = alarms(c)
        if (Build.VERSION.SDK_INT < 31 || mgr.canScheduleExactAlarms()) {
            try {
                mgr.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.time, op)
                return
            } catch (_: SecurityException) {
                // Permission may be revoked between the check and scheduling.
            }
        }
        mgr.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.time, op)
    }

    private fun remove(c: Context, token: String) {
        prefs(c).edit().remove(token).commit()
        event(c, ACTION_DUE, token, PendingIntent.FLAG_NO_CREATE)?.let { alarms(c).cancel(it); it.cancel() }
        notifyManager(c).cancel(token, NOTIFICATION)
    }

    /** Use on IO. Replaces the earlier reminder only after the new one was scheduled. */
    @Synchronized
    fun schedule(c: Context, accountId: String, chatJid: String, dueAt: Long): Boolean {
        val now = System.currentTimeMillis()
        if (accountId.isBlank() || chatJid.isBlank() || accountId.length > 256 || chatJid.length > 256 ||
            !ChatReminderTimes.valid(now, dueAt) || !notificationsAllowed(c)) return false
        val link = ChatReminderLink(accountId, chatJid)
        val new = Record(UUID.randomUUID().toString(), link, dueAt)
        return runCatching {
            if (!save(c, new)) return false
            try {
                installAlarm(c, new)
            } catch (_: Exception) {
                remove(c, new.token)
                return false
            }
            records(c).filter { it.token != new.token && (it.link == link || it.time + EXPIRE_MS < now) }
                .forEach { remove(c, it.token) }
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun lookup(c: Context, token: String): ChatReminderLink? = read(c, token)
        ?.takeIf { it.shown && it.time + EXPIRE_MS >= System.currentTimeMillis() }?.link

    /** Called only by MainActivity; locked/foreign chats are checked again before navigation. */
    @Synchronized
    fun consume(c: Context, token: String?): ChatReminderLink? {
        val record = read(c, token) ?: return null
        if (!record.shown || record.time + EXPIRE_MS < System.currentTimeMillis()) return null
        remove(c, record.token)
        return record.link
    }

    @Synchronized
    fun handle(c: Context, intent: Intent, now: Long = System.currentTimeMillis()) {
        when (intent.action) {
            ACTION_DUE -> {
                val r = read(c, intent.getStringExtra(EXTRA_TOKEN)) ?: return
                deliver(c, r, now)
            }
            ACTION_DISMISS -> read(c, intent.getStringExtra(EXTRA_TOKEN))?.let { remove(c, it.token) }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                records(c).forEach { r ->
                    runCatching {
                        when {
                            r.time + EXPIRE_MS < now -> remove(c, r.token)
                            !r.shown && r.time <= now -> deliver(c, r, now)
                            !r.shown -> installAlarm(c, r)
                        }
                    }
                }
            }
        }
    }

    private fun deliver(c: Context, r: Record, now: Long) {
        if (r.shown || r.time > now) return
        if (r.time + EXPIRE_MS < now || !notificationsAllowed(c)) {
            remove(c, r.token)
            return
        }
        val nm = notifyManager(c)
        nm.createNotificationChannel(NotificationChannel(
            CHANNEL, c.getString(R.string.cajuz_reminder_channel), NotificationManager.IMPORTANCE_DEFAULT
        ).apply { lockscreenVisibility = Notification.VISIBILITY_SECRET })
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java)
            .setAction(ACTION_OPEN)
            .setData(android.net.Uri.parse("cajuz-reminder://local/${r.token}"))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_TOKEN, r.token),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_wupp)
            .setContentTitle(c.getString(R.string.cajuz_reminder_notification_title))
            .setContentText(c.getString(R.string.cajuz_reminder_notification_body))
            .setContentIntent(open)
            .setDeleteIntent(event(c, ACTION_DISMISS, r.token, PendingIntent.FLAG_UPDATE_CURRENT))
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setAutoCancel(true)
            .build()
        if (save(c, r.copy(shown = true))) nm.notify(r.token, NOTIFICATION, notification)
    }
}

class ChatReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { ChatReminderStore.handle(context.applicationContext, intent) }
    }
}
