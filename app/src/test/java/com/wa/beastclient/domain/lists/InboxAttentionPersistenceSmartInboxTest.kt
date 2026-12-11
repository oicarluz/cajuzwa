package com.wa.beastclient.domain.lists

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InboxAttentionPersistenceSmartInboxTest {
    @Test fun pendingAndDeduplicationSurviveSerialization() {
        val jid = "123@g.us"
        val state = InboxAttention(setOf("wa:7", "wa:8"), InboxVisibility.UNREAD,
            pending = true, eventTimestamp = 2000, eventIds = setOf("m1", "m2"))
        val raw = InboxAttentionStore.encode("111@s.whatsapp.net", mapOf(jid to state))
        val restored = InboxAttentionStore.decode(raw, "111@s.whatsapp.net")
        assertEquals(mapOf(jid to state), restored)
        assertEquals(state, reduceInboxAttention(restored.getValue(jid), InboxAttentionEvent.INCOMING, 2000, "m1"))
        assertEquals(emptyMap<String, InboxAttention>(), InboxAttentionStore.decode(raw, "222@s.whatsapp.net"))
        assertEquals(emptyMap<String, InboxAttention>(), InboxAttentionStore.decode(raw, ""))
        assertEquals(emptyMap<String, InboxAttention>(), InboxAttentionStore.decode("broken", "111@s.whatsapp.net"))
    }
}
