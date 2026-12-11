package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnreadDividerPolicyTest {

    @Test
    fun formatUnreadDividerLabelHandlesSingularAndPluralCounts() {
        assertEquals("1 unread message", WaRealtimeService.formatUnreadDividerLabel(1))
        assertEquals("2 unread messages", WaRealtimeService.formatUnreadDividerLabel(2))
        assertEquals("12 unread messages", WaRealtimeService.formatUnreadDividerLabel(12))
        assertEquals("1 unread message", WaRealtimeService.formatUnreadDividerLabel(0))
    }

    @Test
    fun resolveUnreadDividerStateAnchorsToOldestUnreadIncomingMessage() {
        val recentDesc = listOf("m_newest", "m_mid", "m_oldest")

        val single = WaRealtimeService.resolveUnreadDividerState(
            chatJid = "15551234567@s.whatsapp.net",
            unreadCount = 1,
            recentVisibleIncomingIdsDesc = recentDesc
        )
        assertEquals(
            UnreadDividerState(
                chatJid = "15551234567@s.whatsapp.net",
                unreadCount = 1,
                firstUnreadMessageId = "m_newest"
            ),
            single
        )

        val three = WaRealtimeService.resolveUnreadDividerState(
            chatJid = "120363011122233344@g.us",
            unreadCount = 3,
            recentVisibleIncomingIdsDesc = recentDesc
        )
        assertEquals(
            UnreadDividerState(
                chatJid = "120363011122233344@g.us",
                unreadCount = 3,
                firstUnreadMessageId = "m_oldest"
            ),
            three
        )
    }

    @Test
    fun resolveUnreadDividerStateClampsWhenUnreadExceedsLoadedMessagesAndHandlesEmptyCases() {
        val recentDesc = listOf("m_2", "m_1")

        val clamped = WaRealtimeService.resolveUnreadDividerState(
            chatJid = "15551234567@s.whatsapp.net",
            unreadCount = 12,
            recentVisibleIncomingIdsDesc = recentDesc
        )
        assertEquals(
            UnreadDividerState(
                chatJid = "15551234567@s.whatsapp.net",
                unreadCount = 2,
                firstUnreadMessageId = "m_1"
            ),
            clamped
        )

        assertNull(
            WaRealtimeService.resolveUnreadDividerState(
                chatJid = "15551234567@s.whatsapp.net",
                unreadCount = 0,
                recentVisibleIncomingIdsDesc = recentDesc
            )
        )
        assertNull(
            WaRealtimeService.resolveUnreadDividerState(
                chatJid = "15551234567@s.whatsapp.net",
                unreadCount = 5,
                recentVisibleIncomingIdsDesc = emptyList()
            )
        )
        assertNull(
            WaRealtimeService.resolveUnreadDividerState(
                chatJid = "   ",
                unreadCount = 2,
                recentVisibleIncomingIdsDesc = recentDesc
            )
        )
    }
}
