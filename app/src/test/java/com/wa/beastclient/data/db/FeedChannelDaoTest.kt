package com.wa.beastclient.data.db

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FeedChannelDaoTest {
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
