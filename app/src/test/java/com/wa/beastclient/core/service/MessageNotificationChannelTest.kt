package com.wa.beastclient.core.service

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import com.wa.beastclient.core.i18n.AppStrings
import com.wa.beastclient.core.service.WaRealtimeService.Companion.MessageNotificationAccess
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class MessageNotificationChannelTest {
    @Test fun testAlertPostsOnActualMessageChannelAndHonorsDisabledAppNotifications() {
        val app = RuntimeEnvironment.getApplication()
        AppStrings.init(app)
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        shadowOf(manager).setNotificationsEnabled(true)
        assertEquals(MessageNotificationAccess.READY, WaRealtimeService.readMessageNotificationAccess(app))
        assertEquals(NotificationManager.IMPORTANCE_HIGH,
            manager.getNotificationChannel(WaRealtimeService.MESSAGES_CHANNEL_ID).importance)
        assertTrue(WaRealtimeService.postMessageNotificationTest(app))
        val posted = manager.activeNotifications.single { it.id == 19_998 }
        assertEquals(WaRealtimeService.MESSAGES_CHANNEL_ID, posted.notification.channelId)
        manager.cancel(19_998)
        shadowOf(manager).setNotificationsEnabled(false)
        assertEquals(MessageNotificationAccess.APP_BLOCKED, WaRealtimeService.readMessageNotificationAccess(app))
        assertFalse(WaRealtimeService.postMessageNotificationTest(app))
        assertFalse(manager.activeNotifications.any { it.id == 19_998 })
    }
}
