package com.wa.beastclient.domain.lists

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxLifecycleSmartInboxTest {
    private val jid = "111@s.whatsapp.net"
    private val label = ChatList("wa:7", "Work", listOf(jid), InboxVisibility.UNREAD)
    private val members = inboxMemberships(listOf(label), emptyMap())
    private fun initial() = reconcileInboxAttention(emptyMap(), members, true, 1000).getValue(jid)

    @Test fun assignmentNewMessageReadReplyAndReturn() {
        val assigned = initial()
        assertFalse(isInboxAttentionVisible(label.inboxVisibility, assigned))
        val incoming = reduceInboxAttention(assigned, InboxAttentionEvent.INCOMING, 1001, "m1")
        assertTrue(isInboxAttentionVisible(label.inboxVisibility, incoming))
        // Reading changes no lifecycle event.
        assertEquals(incoming, reconcileInboxAttention(mapOf(jid to incoming), members, true, 1002).getValue(jid))
        val sent = reduceInboxAttention(incoming, InboxAttentionEvent.SENT, 1003, "s1")
        assertFalse(isInboxAttentionVisible(label.inboxVisibility, sent))
        val reopened = reduceInboxAttention(sent, InboxAttentionEvent.INCOMING, 1004, "m2")
        assertTrue(isInboxAttentionVisible(label.inboxVisibility, reopened))
        assertFalse(isInboxAttentionVisible(label.inboxVisibility,
            reduceInboxAttention(reopened, InboxAttentionEvent.RESOLVED, 1005, "resolve")))
    }

    @Test fun oldAndDuplicateEventsCannotReopen() {
        val assigned = initial()
        assertEquals(assigned, reduceInboxAttention(assigned, InboxAttentionEvent.INCOMING, 999, "old"))
        assertTrue(reduceInboxAttention(assigned, InboxAttentionEvent.INCOMING, 1000, "same-second-live").pending)
        val incoming = reduceInboxAttention(assigned, InboxAttentionEvent.INCOMING, 1001, "m1")
        val sent = reduceInboxAttention(incoming, InboxAttentionEvent.SENT, 1001, "s1")
        assertEquals(sent, reduceInboxAttention(sent, InboxAttentionEvent.INCOMING, 1001, "m1"))
    }

    @Test fun incompleteSnapshotPreservesAndVerifiedRemovalReleases() {
        val previous = mapOf(jid to initial())
        assertEquals(previous, reconcileInboxAttention(previous, emptyMap(), false, 2000))
        assertTrue(reconcileInboxAttention(previous, emptyMap(), true, 2000).isEmpty())
        assertTrue(isInboxAttentionVisible(null, null))
    }

    @Test fun neverWinsAcrossAliasesAndNewAssignmentResets() {
        val incoming = reduceInboxAttention(initial(), InboxAttentionEvent.INCOMING, 1001, "m1")
        val never = ChatList("wa:8", "Other", listOf("7@lid"), InboxVisibility.NEVER)
        val both = inboxMemberships(listOf(label, never), mapOf("7@lid" to jid))
        assertEquals(InboxVisibility.NEVER, both.getValue(jid).mode)
        val changed = reconcileInboxAttention(mapOf(jid to incoming), both, true, 1002).getValue(jid)
        assertFalse(isInboxAttentionVisible(changed.mode, changed))
        assertEquals(changed, reduceInboxAttention(changed, InboxAttentionEvent.INCOMING, 1003, "m2"))
    }
}
