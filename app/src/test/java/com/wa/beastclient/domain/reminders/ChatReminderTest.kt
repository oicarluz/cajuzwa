package com.wa.beastclient.domain.reminders

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import com.wa.beastclient.R
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.screens.SelectionBarAction
import com.wa.beastclient.ui.screens.resolveFloatingContextActions
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR")
class ChatReminderTest {
    @Test fun longPressOnlyOffersReminderOnEligibleConversation() {
        val message = MessageEntity(id = "test", chatJid = "1@s.whatsapp.net", senderJid = "1@s.whatsapp.net",
            timestamp = 0L, body = "Never in the reminder")
        fun menu(public: Boolean, channel: Boolean, msg: MessageEntity = message) =
            resolveFloatingContextActions(msg, channel, false, false,
                allowReminder = canRemindChat(public, channel)).first
        assertTrue(SelectionBarAction.REMIND_CHAT in menu(true, false))
        assertFalse(SelectionBarAction.REMIND_CHAT in menu(false, false))
        assertFalse(SelectionBarAction.REMIND_CHAT in menu(true, true))
        assertFalse(SelectionBarAction.REMIND_CHAT in menu(true, false, message.copy(isDeletedBySender = true)))
    }

    @Test fun presetsRespectLocalDayAcrossMidnight() {
        val zone = ZoneId.of("America/Maceio")
        val local = ZonedDateTime.of(2026, 12, 31, 23, 45, 0, 0, zone)
        assertEquals(local.plusHours(1).toInstant().toEpochMilli(), ChatReminderTimes.later(local))
        assertEquals(LocalDate.of(2027, 1, 1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
            ChatReminderTimes.tomorrow(local))
        val custom = ChatReminderTimes.custom(LocalDate.of(2027, 1, 5), LocalTime.of(16, 5), zone)
        assertEquals(ZonedDateTime.of(2027, 1, 5, 16, 5, 0, 0, zone).toInstant().toEpochMilli(), custom)
        assertTrue(ChatReminderTimes.valid(local.toInstant().toEpochMilli(), custom))
        assertFalse(ChatReminderTimes.valid(custom, custom))
        assertFalse(ChatReminderTimes.valid(custom, custom + 367L * 86_400_000L))
    }

    @Test fun upcomingReminderUsesOpaqueAlarmAndPrivateNotification() {
        val app = RuntimeEnvironment.getApplication()
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java))
        notifications.setNotificationsEnabled(true)
        val time = System.currentTimeMillis() + 60_000L
        val contact = "123-test-private@s.whatsapp.net"
        val account = "account-private"
        assertTrue(ChatReminderStore.schedule(app, account, contact, time))
        val alarm = alarms.scheduledAlarms.single()
        assertEquals(time, alarm.triggerAtTime)
        val broadcast = shadowOf(alarm.operation).savedIntent
        val token = broadcast.getStringExtra(ChatReminderStore.EXTRA_TOKEN)!!
        assertEquals(setOf(ChatReminderStore.EXTRA_TOKEN), broadcast.extras!!.keySet())
        assertFalse(broadcast.toUri(0).contains(contact))
        assertFalse(broadcast.toUri(0).contains(account))
        assertNull(ChatReminderStore.lookup(app, token))

        ChatReminderStore.handle(app, broadcast, now = time + 1)
        val notification = notifications.allNotifications.single()
        assertEquals(Notification.VISIBILITY_SECRET, notification.visibility)
        assertEquals(app.getString(R.string.cajuz_reminder_notification_title),
            notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(app.getString(R.string.cajuz_reminder_notification_body),
            notification.extras.getString(Notification.EXTRA_TEXT))
        val open = shadowOf(notification.contentIntent).savedIntent
        assertEquals(setOf(ChatReminderStore.EXTRA_TOKEN), open.extras!!.keySet())
        assertEquals(token, open.getStringExtra(ChatReminderStore.EXTRA_TOKEN))
        assertEquals(ChatReminderLink(account, contact), ChatReminderStore.lookup(app, token))
        assertEquals(ChatReminderLink(account, contact), ChatReminderStore.consume(app, token))
        assertNull(ChatReminderStore.consume(app, token))
        assertTrue(notifications.allNotifications.isEmpty())
    }

    @Test fun replacingOneConversationDoesNotReplaceOtherAccounts() {
        val app = RuntimeEnvironment.getApplication()
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(true)
        val time = System.currentTimeMillis() + 60_000L
        assertTrue(ChatReminderStore.schedule(app, "a", "same@server", time))
        assertTrue(ChatReminderStore.schedule(app, "b", "same@server", time + 5_000L))
        assertTrue(ChatReminderStore.schedule(app, "a", "same@server", time + 10_000L))
        assertEquals(listOf(time + 5_000L, time + 10_000L), alarms.scheduledAlarms.map { it.triggerAtTime }.sorted())
    }

    @Test fun doesNotClaimSuccessWithNotificationsDisabled() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        assertFalse(ChatReminderStore.schedule(app, "a", "b", System.currentTimeMillis() + 60_000L))
    }
}
