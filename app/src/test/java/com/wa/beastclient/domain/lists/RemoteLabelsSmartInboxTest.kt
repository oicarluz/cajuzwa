package com.wa.beastclient.domain.lists

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RemoteLabelsSmartInboxTest {
    @Test fun verifiedEmptyIsDifferentFromPartialAndFailure() {
        assertEquals(RemoteLabelState.SYNCED, decodeRemoteLabels("""{"state":"synced","version":0,"labels":[],"memberships":[]}""").state)
        assertEquals(RemoteLabelState.PARTIAL, decodeRemoteLabels("""{"state":"partial"}""").state)
        assertEquals(RemoteLabelState.UNINITIALIZED, decodeRemoteLabels("""{"state":"uninitialized"}""").state)
        assertEquals(RemoteLabelState.ERROR, decodeRemoteLabels("""{"state":"synced","labels":[],"memberships":[]}""").state)
        assertEquals(RemoteLabelState.ERROR, decodeRemoteLabels("").state)
    }
    @Test fun membershipUsesRemoteIdAndDeduplicates() {
        val snap = decodeRemoteLabels("""{"state":"synced","version":12,"labels":[{"id":"7","name":"Work","custom":true},{"id":"8","name":"Work","custom":true},{"id":"9","name":"System","custom":false}],"memberships":[{"labelId":"7","jid":"111@s.whatsapp.net"},{"labelId":"7","jid":"111@s.whatsapp.net"},{"labelId":"8","jid":"222@s.whatsapp.net"}]}""")
        assertEquals(RemoteLabelState.SYNCED, snap.state)
        assertEquals(listOf("7","8"), snap.labels.map { it.id })
        assertEquals(listOf("111@s.whatsapp.net"), snap.labels[0].chatJids)
        assertEquals(listOf("222@s.whatsapp.net"), snap.labels[1].chatJids)
    }
    @Test fun partialDoesNotExposeUnverifiedMemberships() {
        assertEquals(emptyList<RemoteLabel>(), decodeRemoteLabels("""{"state":"partial","labels":[{"id":"7","name":"Work"}]}""").labels)
    }
}
