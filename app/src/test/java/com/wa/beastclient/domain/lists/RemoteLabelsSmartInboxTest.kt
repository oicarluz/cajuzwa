package com.wa.beastclient.domain.lists

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RemoteLabelsSmartInboxTest {
    @Test fun verifiedNativeLabelsTakePriorityWithoutAnOptInAndNeverCrossAccounts() {
        val local = listOf(ChatList("local", "Local", emptyList()))
        val labels = listOf(ChatList("wa:7", "CICLO", emptyList()))
        val native = ActiveRemoteLabels("a", 10, "111", labels)
        assertEquals(labels, preferredCajuzChatLists(local, native, "a", 10, "111", true))
        assertEquals(local, preferredCajuzChatLists(local, native, "a", 11, "111", true))
        assertEquals(local, preferredCajuzChatLists(local, native, "b", 10, "111", true))
        assertEquals(local, preferredCajuzChatLists(local, native, "a", 10, "222", true))
        assertEquals(local, preferredCajuzChatLists(local, native, "a", 10, "111", false))
        assertEquals(local, preferredCajuzChatLists(local, native.copy(lists = emptyList()), "a", 10, "111", true))
    }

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
        assertEquals(listOf("7","8","9"), snap.labels.map { it.id })
        assertEquals(listOf("111@s.whatsapp.net"), snap.labels[0].chatJids)
        assertEquals(listOf("222@s.whatsapp.net"), snap.labels[1].chatJids)
    }
    @Test fun partialDoesNotExposeUnverifiedMemberships() {
        assertEquals(emptyList<RemoteLabel>(), decodeRemoteLabels("""{"state":"partial","labels":[{"id":"7","name":"Work"}]}""").labels)
    }
    @Test fun remotePoliciesFollowIdAndIdentityNotName() {
        val policy = mapOf("7" to InboxVisibility.NEVER, "8" to InboxVisibility.UNREAD)
        val saved = RemoteLabelPolicyStore.encode("111@s.whatsapp.net", policy)
        assertEquals(policy, RemoteLabelPolicyStore.decode(saved, "111@s.whatsapp.net"))
        assertEquals(emptyMap<String, InboxVisibility>(), RemoteLabelPolicyStore.decode(saved, "222@s.whatsapp.net"))
        val snap = RemoteLabelSnapshot(RemoteLabelState.SYNCED, listOf(RemoteLabel("7","Renamed",null,listOf("a")), RemoteLabel("9","New",null,listOf("b"))))
        val projected = remoteChatLists(snap, policy)
        assertEquals(listOf("wa:7","wa:9"), projected.map { it.id })
        assertEquals(listOf(InboxVisibility.NEVER,InboxVisibility.ALWAYS), projected.map { it.inboxVisibility })
        assertEquals(emptyList<ChatList>(), remoteChatLists(snap.copy(state = RemoteLabelState.PARTIAL), policy))
    }
    @Test fun rejectStaleRefreshAfterAccountConnectionOrPolicyChange() {
        val request = RemoteLabelRefreshKey("a", 10, "111@s.whatsapp.net", true)
        assertEquals(true, canAcceptRemoteRefresh(request, request))
        assertEquals(false, canAcceptRemoteRefresh(request, request.copy(accountId = "b")))
        assertEquals(false, canAcceptRemoteRefresh(request, request.copy(generation = 11)))
        assertEquals(false, canAcceptRemoteRefresh(request, request.copy(identity = "222@s.whatsapp.net")))
        assertEquals(false, canAcceptRemoteRefresh(request, request.copy(connected = false)))
    }
    @Test fun refreshReplacesMembershipAndDropsRemovedLabelsWithoutChangingPolicy() {
        val policies = mapOf("7" to InboxVisibility.NEVER, "8" to InboxVisibility.UNREAD)
        val updated = RemoteLabelSnapshot(RemoteLabelState.SYNCED, listOf(RemoteLabel("7","New name",null,listOf("222@s.whatsapp.net"))))
        val labels = remoteChatLists(updated, policies)
        assertEquals(listOf("wa:7"), labels.map { it.id })
        assertEquals(listOf("222@s.whatsapp.net"), labels.first().chatJids)
        assertEquals(InboxVisibility.NEVER, labels.first().inboxVisibility)
        assertEquals(emptyList<ChatList>(), remoteChatLists(updated.copy(state = RemoteLabelState.ERROR), policies))
    }
    @Test fun displaysOnlyVerifiedOriginalLabelsFromTheCurrentIdentity() {
        val labels = listOf(ChatList("wa:7", "Cliente", emptyList(), InboxVisibility.ALWAYS))
        val verified = ActiveRemoteLabels("a", 10, "111", labels)
        assertEquals(labels, verifiedWhatsAppChatLists(verified, "a", 10, "111"))
        assertEquals(emptyList<ChatList>(), verifiedWhatsAppChatLists(verified, "b", 10, "111"))
        assertEquals(emptyList<ChatList>(), verifiedWhatsAppChatLists(verified, "a", 11, "111"))
        assertEquals(emptyList<ChatList>(), verifiedWhatsAppChatLists(verified, "a", 10, ""))
        assertEquals(emptyList<ChatList>(), verifiedWhatsAppChatLists(null, "a", 10, "111"))
    }
}
