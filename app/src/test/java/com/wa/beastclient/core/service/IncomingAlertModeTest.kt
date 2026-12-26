package com.wa.beastclient.core.service

import android.app.NotificationManager
import com.wa.beastclient.core.service.WaRealtimeService.Companion.MessageNotificationAccess
import org.junit.Assert.*
import org.junit.Test

class IncomingAlertModeTest {
    private val jid = "111@s.whatsapp.net"

    @Test fun liveNewMessageAlertsFromListOtherModulesAndBackground() {
        assertTrue(WaRealtimeService.shouldConsiderIncomingNotification(true, false, false, false, jid))
        assertFalse(WaRealtimeService.shouldAutoMarkChatRead(null, jid, true, false))
        assertFalse(WaRealtimeService.shouldAutoMarkChatRead(jid, jid, false, false))
        assertFalse(WaRealtimeService.shouldAutoMarkChatRead("222@s.whatsapp.net", jid, true, false))
        assertTrue(WaRealtimeService.shouldAutoMarkChatRead(jid, jid, true, false))
        assertFalse(WaRealtimeService.shouldAutoMarkChatRead(jid, jid, true, true))
    }

    @Test fun historyDuplicateOwnReadAndBroadcastDoNotAlert() {
        assertFalse(WaRealtimeService.shouldConsiderIncomingNotification(false, false, false, false, jid))
        assertFalse(WaRealtimeService.shouldConsiderIncomingNotification(true, true, false, false, jid))
        assertFalse(WaRealtimeService.shouldConsiderIncomingNotification(true, false, true, false, jid))
        assertFalse(WaRealtimeService.shouldConsiderIncomingNotification(true, false, false, true, jid))
        for (target in listOf("", "status@broadcast", "123@newsletter")) {
            assertFalse(WaRealtimeService.shouldConsiderIncomingNotification(true, false, false, false, target))
        }
        assertTrue(WaRealtimeService.shouldConsiderIncomingNotification(true, false, false, false, "123@g.us"))
    }

    @Test fun permissionAndChannelStatesRemainDistinct() {
        assertEquals(MessageNotificationAccess.APP_BLOCKED, WaRealtimeService.resolveMessageNotificationAccess(false, NotificationManager.IMPORTANCE_HIGH))
        assertEquals(MessageNotificationAccess.CHANNEL_BLOCKED, WaRealtimeService.resolveMessageNotificationAccess(true, NotificationManager.IMPORTANCE_NONE))
        assertEquals(MessageNotificationAccess.QUIET, WaRealtimeService.resolveMessageNotificationAccess(true, NotificationManager.IMPORTANCE_LOW))
        assertEquals(MessageNotificationAccess.READY, WaRealtimeService.resolveMessageNotificationAccess(true, NotificationManager.IMPORTANCE_HIGH))
    }

    @Test fun groupingRespectsUserSettingAndPrivateChats() {
        assertNotNull(WaRealtimeService.messageNotificationGroup(true, false))
        assertNull(WaRealtimeService.messageNotificationGroup(false, false))
        assertNull(WaRealtimeService.messageNotificationGroup(true, true))
    }
}
