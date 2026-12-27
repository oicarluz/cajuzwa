package com.wa.beastclient.data.db

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FeedChannelDaoTest {
    @Test fun authoritativeSubscriptionSnapshotRemovesPostsWithoutDeletingHistory() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val d = db.waDao()
            val a = ChatEntity("1@newsletter", "A")
            val b = ChatEntity("2@newsletter", "B")
            d.upsertChats(listOf(a,b))
            d.upsertMessage(MessageEntity("a",a.jid,a.jid,timestamp=1))
            d.upsertMessage(MessageEntity("b",b.jid,b.jid,timestamp=2))
            d.replaceNewsletterSubscriptions(listOf(a,b))
            assertEquals(listOf("b","a"), d.observeFeedChannelPosts().first().map { it.id })
            d.replaceNewsletterSubscriptions(listOf(b))
            assertEquals(listOf("b"), d.observeFeedChannelPosts().first().map { it.id })
            assertEquals(listOf(b.jid), d.observeFeedEligibleChats().first().filter { it.jid.endsWith("@newsletter") }.map { it.jid })
            assertEquals("a", d.getMessage("a")?.id)
            d.upsertChat(a.copy(name="Stale event"))
            d.upsertMessage(MessageEntity("new-a",a.jid,a.jid,timestamp=3))
            assertEquals(listOf("b"), d.observeFeedChannelPosts().first().map { it.id })
            d.replaceNewsletterSubscriptions(emptyList())
            assertEquals(emptyList<String>(), d.observeFeedChannelPosts().first().map { it.id })
            d.replaceNewsletterSubscriptions(listOf(a))
            assertEquals(listOf("new-a","a"), d.observeFeedChannelPosts().first().map { it.id })
        } finally { db.close() }
    }
    @Test fun newlyFollowedChannelBecomesVisibleWhenHistoryArrivesWithoutReopeningFeed() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val dao = db.waDao()
            val previous = ChatEntity("1@newsletter", "Já seguido")
            val fresh = ChatEntity("2@newsletter", "Novo canal")
            dao.replaceNewsletterSubscriptions(listOf(previous))
            dao.upsertMessage(MessageEntity("old", previous.jid, previous.jid, timestamp = 1))
            // A confirmed subscription can arrive before the recent-history batch.
            dao.replaceNewsletterSubscriptions(listOf(previous, fresh))
            assertTrue(dao.isNewsletterFollowed(fresh.jid))
            assertEquals(listOf("old"), dao.observeFeedChannelPosts().first().map { it.id })
            val post = MessageEntity("new", fresh.jid, fresh.jid, timestamp = 3, newsletterServerId = "123")
            dao.upsertMessage(post)
            dao.upsertMessage(post)
            assertEquals(listOf("new", "old"), dao.observeFeedChannelPosts().first().map { it.id })
            dao.replaceNewsletterSubscriptions(listOf(previous))
            dao.upsertMessage(post.copy(id = "late", timestamp = 4))
            assertEquals(listOf("old"), dao.observeFeedChannelPosts().first().map { it.id })
            assertEquals("123", dao.getMessage("new")?.newsletterServerId)
        } finally { db.close() }
    }

    @Test fun queryReturnsIndividualChannelPostsInOrderAndRespectsArchiveAndMediaPrivacy() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val d = db.waDao()
            val chan = ChatEntity("1@newsletter", "Canal")
            val dm = ChatEntity("2@s.whatsapp.net", "Contato")
            d.upsertChats(listOf(chan, dm))
            fun m(id: String, ts: Long, jid: String = chan.jid) = MessageEntity(id, jid, jid, timestamp=ts)
            d.upsertMessage(m("b", 2))
            d.upsertMessage(m("a", 1))
            d.upsertMessage(m("dm", 9, dm.jid))
            d.upsertMessage(m("deleted", 8).copy(isDeletedBySender=true))
            d.upsertMessage(m("once", 7).copy(isViewOnce=true))
            assertEquals(listOf("b","a"), d.observeFeedChannelPosts().first().map { it.id })
            assertEquals(listOf("b"), d.observeFeedChannelPosts(1).first().map { it.id })
            d.upsertChat(chan.copy(isArchived=true))
            assertEquals(emptyList<String>(), d.observeFeedChannelPosts().first().map { it.id })
            d.upsertChat(chan.copy(isLocked=true))
            assertEquals(emptyList<String>(), d.observeFeedChannelPosts().first().map { it.id })
        } finally { db.close() }
    }
}
