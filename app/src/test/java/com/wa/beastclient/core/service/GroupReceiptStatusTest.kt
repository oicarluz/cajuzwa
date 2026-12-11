package com.wa.beastclient.core.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Your group message turns blue only when every other member has read it, like the official app. */
class GroupReceiptStatusTest {

    private val me = "100@s.whatsapp.net"
    private val a = "111@s.whatsapp.net"
    private val b = "222@s.whatsapp.net"
    private val c = "333@s.whatsapp.net"
    private val members = listOf(me, a, b, c)

    private fun status(receipts: Map<String, String>, own: Set<String> = setOf(me)) =
        WaRealtimeService.aggregateGroupReceiptStatus(members, own, receipts)

    @Test
    fun `one member reading does not make it read`() {
        assertEquals("SENT", status(mapOf(a to "READ")))
    }

    @Test
    fun `delivered once every other member got it`() {
        assertEquals("DELIVERED", status(mapOf(a to "READ", b to "DELIVERED", c to "DELIVERED")))
    }

    @Test
    fun `read once every other member read it`() {
        assertEquals("READ", status(mapOf(a to "READ", b to "READ", c to "PLAYED")))
    }

    @Test
    fun `receipts from your own devices are ignored`() {
        assertEquals("SENT", status(mapOf(me to "READ", a to "READ", b to "READ")))
    }

    @Test
    fun `still leaves one out for you when your jid does not match`() {
        assertEquals("READ", status(mapOf(a to "READ", b to "READ", c to "READ"), own = emptySet()))
        assertEquals("DELIVERED", status(mapOf(a to "READ", b to "READ", c to "DELIVERED"), own = emptySet()))
    }

    @Test
    fun `unknown members fall back to the caller`() {
        assertNull(WaRealtimeService.aggregateGroupReceiptStatus(emptyList(), setOf(me), mapOf(a to "READ")))
    }
}
