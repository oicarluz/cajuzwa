package com.wa.beastclient.ui.screens

import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.StatusEntity
import com.wa.beastclient.domain.appearance.CAJUZ_FEED_TAB_ID
import com.wa.beastclient.domain.appearance.CAJUZ_SEARCH_ACTION_ID
import com.wa.beastclient.domain.appearance.sanitizeNavTabOrder
import org.junit.Assert.*
import org.junit.Test

class CajuzUpdatesFeedTest {
    private val now = 200_000_000L
    private val sender = "111@s.whatsapp.net"
    private val channel = ChatEntity("456@newsletter", "News")
    private fun status(id: String, delta: Long = 0, jid: String = sender) =
        StatusEntity(id = id, senderJid = jid, timestamp = now - delta)
    private fun post(id: String, delta: Long = 0, jid: String = channel.jid) =
        MessageEntity(id, jid, jid, timestamp = now - delta, body = id)
    private fun snapshot(statuses: List<StatusEntity> = emptyList(), messages: List<MessageEntity> = emptyList(),
        chats: List<ChatEntity> = listOf(channel)) = UpdatesFeedSnapshot(4, statuses, messages, chats, ready = true)
    private fun rows(s: UpdatesFeedSnapshot, gen: Long = 4, hidden: Set<String> = emptySet(),
        aliases: Map<String, String> = emptyMap(), hideChannels: Boolean = false) =
        updatesFeedPosts(s, gen, now, hidden, aliases, hideChannels)

    @Test fun individualPostsFromSameSourceInterleaveAndDeduplicate() {
        val s1 = status("s1", 100); val s2 = status("s2", 300)
        val p1 = post("p1", 200); val p2 = post("p2", 400)
        val r = rows(snapshot(listOf(s1, s2, s1), listOf(p1, p2, p1)))
        assertEquals(listOf("status:s1", "channel:456@newsletter:p1", "status:s2", "channel:456@newsletter:p2"), r.map { it.key })
        assertEquals(listOf("s2","s1"), feedViewerStories(r, listOf("s2","s1")).map { it.status.id })
    }
    @Test fun expiresAndProtectsStatusAndRejectsOtherAccount() {
        val s = snapshot(listOf(status("valid"), status("expired",86_400_001), status("revoked").copy(isRevoked=true),
            status("locked", jid = "999@lid")), listOf(post("one")))
        assertEquals(listOf("channel:456@newsletter:one","status:valid"), rows(s, hidden=setOf("777@s.whatsapp.net"),
            aliases=mapOf("999@lid" to "777@s.whatsapp.net")).map { it.key })
        assertTrue(rows(s, gen=5).isEmpty())
        assertTrue(rows(s.copy(ready=false)).isEmpty())
    }
    @Test fun respectsChannelVisibilityAndDoesNotExposeDeletedOrPrivateMedia() {
        val m = listOf(post("visible"), post("deleted").copy(isDeletedBySender=true),
            post("once").copy(isViewOnce=true), post("ephemeral").copy(isEphemeral=true),
            post("dm", jid=sender))
        val s = snapshot(listOf(status("story")), m, listOf(channel, ChatEntity(sender,"Person")))
        assertEquals(listOf("channel:456@newsletter:visible","status:story"), rows(s).map { it.key })
        assertEquals(listOf("status:story"), rows(s,hideChannels=true).map { it.key })
        assertEquals(listOf("status:story"), rows(s.copy(chats=listOf(channel.copy(isArchived=true)))).map { it.key })
        assertEquals(listOf("status:story"), rows(s.copy(chats=listOf(channel.copy(isLocked=true)))).map { it.key })
    }
    @Test fun autoplayChoosesSingleMostCentralSignificantlyVisibleVideo() {
        val visible = listOf(
            FeedMediaSlot("first", -180f, 500f),
            FeedMediaSlot("next", 340f, 420f),
            FeedMediaSlot("hidden", 760f, 500f),
            FeedMediaSlot("photo", 220f, 300f)
        )
        assertEquals("next", feedAutoplayCandidate(visible, 0f, 760f, setOf("first","next","hidden")))
        assertEquals("first", feedAutoplayCandidate(visible, 0f, 500f, setOf("first","next","hidden")))
        assertNull(feedAutoplayCandidate(visible, 0f, 100f, setOf("next")))
        // Giant portrait media can still play if it fills the usable viewport.
        assertEquals("tall", feedAutoplayCandidate(listOf(FeedMediaSlot("tall", -50f, 2000f)), 0f, 700f, setOf("tall")))
        assertNull(feedAutoplayCandidate(visible, 400f, 400f, setOf("next")))
        assertNull(feedAutoplayCandidate(listOf(FeedMediaSlot("bad", Float.NaN, 400f)), 0f, 700f, setOf("bad")))
    }

    @Test fun feedMediaPositionsFollowLazyScrollOffsets() {
        val media = mapOf("one" to FeedMediaSlot("one", 50f, 500f), "two" to FeedMediaSlot("two", 50f, 500f))
        val first = feedVisibleMediaSlots(media, mapOf("one" to 0, "two" to 550))
        assertEquals("one", feedAutoplayCandidate(first, 0f, 700f, media.keys, 0.50f))
        val scrolled = feedVisibleMediaSlots(media, mapOf("one" to -500, "two" to 50))
        assertEquals("two", feedAutoplayCandidate(scrolled, 0f, 700f, media.keys, 0.50f))
        assertEquals(1, feedVisibleMediaSlots(media, mapOf("two" to 50)).size)
    }

    @Test fun feedPolicyIndependentOfConversationPolicy() {
        val prefs = com.wa.beastclient.domain.appearance.FeedMediaPreferences()
        val policy = com.wa.beastclient.domain.appearance.FeedMediaSettings
        assertTrue(policy.permitsDownload(prefs, true, true))
        assertTrue(policy.permitsDownload(prefs.copy(autoplay = false), true, false))
        assertFalse(policy.permitsDownload(prefs.copy(autoDownload = false), true, false))
        assertFalse(policy.permitsDownload(prefs.copy(allowMetered = false), true, true))
        assertFalse(policy.permitsDownload(prefs, false, false))
        assertTrue(policy.isVisualMedia("IMAGE", ""))
        assertTrue(policy.isVisualMedia("VIDEO", ""))
        assertFalse(policy.isVisualMedia("AUDIO", "audio/aac"))
    }

    @Test fun mediaUsesFullWidthWithBoundedFeedAspectRatio() {
        assertEquals(0.8f, feedFrameRatio(9f / 16f, true), 0.001f)
        assertEquals(1.91f, feedFrameRatio(3f, false), 0.001f)
        assertEquals(1.2f, feedFrameRatio(1.2f, false), 0.001f)
        assertEquals(0.8f, feedFrameRatio(null, true), 0.001f)
        assertEquals(1f, feedFrameRatio(Float.NaN, false), 0.001f)
    }

    @Test fun newTabDoesNotReplaceCallsOrExistingSavedOrder() {
        val old = listOf(5,3,0,4,1,6,2,9,10,11)
        assertEquals(old.filterNot { it == 9 } + CAJUZ_FEED_TAB_ID + CAJUZ_SEARCH_ACTION_ID, sanitizeNavTabOrder(old))
        val default = resolveHomeTabOrder(false, mergeStatus=true)
        assertTrue(5 in default); assertTrue(CAJUZ_FEED_TAB_ID in default)
        assertFalse(CAJUZ_FEED_TAB_ID in resolveHomeTabOrder(false, hiddenNavTabs=setOf(CAJUZ_FEED_TAB_ID), mergeStatus=true))
    }
}
