package com.wa.beastclient.core.service

import android.app.Application
import androidx.room.Room
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ChatLockSyncTest {
    private val jid = "123@s.whatsapp.net"
    private val alias = "456@lid"

    @Test fun pendingDecryptionAppearsUnreadAndResolutionDoesNotDuplicate() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), WaUiDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val dao = db.waDao()
            val placeholder = MessageEntity(id = "pending-1", chatJid = jid, senderJid = jid,
                senderName = "Test", isFromMe = false, body = "Waiting", timestamp = 1500L,
                msgType = "UNDECRYPTABLE", deliveryStatus = "DELIVERED")
            assertTrue(dao.upsertIncomingMessageAndRefreshChat(placeholder, "Test", false, true, lockOverride = false))
            assertEquals(1, dao.getChat(jid)?.unreadCount)
            assertFalse(dao.upsertIncomingMessageAndRefreshChat(placeholder, "Test", false, true))
            val decrypted = placeholder.copy(body = "Resolved", msgType = "TEXT")
            assertFalse(dao.upsertIncomingMessageAndRefreshChat(decrypted, "Test", false, true))
            assertEquals("Resolved", dao.getMessage(placeholder.id)?.body)
            assertEquals(1, dao.getChat(jid)?.unreadCount)
            assertEquals("Resolved", dao.getChat(jid)?.lastMessagePreview)
        } finally {
            db.close()
        }
        Unit
    }

    @Test fun explicitLockAndUnlockAreVersionedAndSnapshotsCannotUndoThem() {
        val locked = ChatLockRules.acceptRemote(null, true, 1000L, false, false, 1001L)!!
        assertTrue(locked.locked)
        val unlocked = ChatLockRules.acceptRemote(locked, false, 2000L, false, true, 2001L)!!
        assertFalse(unlocked.locked)
        assertNull(ChatLockRules.acceptRemote(unlocked, true, 1000L, true, false, 3000L))
        assertNull(ChatLockRules.acceptRemote(locked, false, 1000L, false, true, 3000L))
        assertNull(ChatLockRules.acceptRemote(null, false, 1000L, true, true, 3000L))
        assertNull(ChatLockRules.acceptRemote(null, false, null, true, false, 3000L))
        assertFalse(ChatLockRules.historyLocked(true, true, unlocked))
        assertTrue(ChatLockRules.historyLocked(true, false, null))
        assertEquals(locked, ChatLockRecord.decode(locked.encode()))
    }

    @Test fun lockPendingBeforeHistoryOrMessageStaysProtectedAndIsAccountScoped() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val first = "lock_test_first"
        val second = "lock_test_second"
        AccountManager.getScopedPreferences(app, ChatLockSync.PREFS_BASE, first).edit().clear().commit()
        AccountManager.getScopedPreferences(app, ChatLockSync.PREFS_BASE, second).edit().clear().commit()
        val lock = ChatLockRecord(true, 1000L)
        ChatLockSync.remember(app, first, listOf(jid, alias), lock)
        assertEquals(lock, ChatLockSync.latest(app, first, listOf(alias)))
        assertNull(ChatLockSync.latest(app, second, listOf(jid, alias)))
        val db = Room.inMemoryDatabaseBuilder(app, WaUiDatabase::class.java).allowMainThreadQueries().build()
        try {
            val dao = db.waDao()
            val message = MessageEntity(id = "first", chatJid = jid, senderJid = jid,
                senderName = "Test", isFromMe = false, body = "first", timestamp = 1500L)
            dao.upsertIncomingMessageAndRefreshChat(message, "Test", false, true, lockOverride = lock.locked)
            assertTrue(dao.getChat(jid)?.isLocked == true)
            val unlocked = ChatLockRecord(false, 2000)
            ChatLockSync.remember(app, first, listOf(jid, alias), unlocked)
            dao.updateChatLock(jid, false)
            dao.insertHistorySyncBatch(listOf(ChatEntity(jid, "Test", isLocked = true)),
                emptyList(), mapOf(jid to unlocked.locked))
            assertFalse(dao.getChat(jid)?.isLocked == true)
            val group = "123@g.us"
            dao.upsertSyncedGroups(listOf(ChatEntity(group, "Group", isGroup = true)), mapOf(group to true))
            assertTrue(dao.getChat(group)?.isLocked == true)
            dao.insertHistorySyncBatch(listOf(ChatEntity(group, "Group", isGroup = true, isLocked = false)), emptyList())
            assertTrue(dao.getChat(group)?.isLocked == true)
        } finally {
            db.close()
        }
        Unit
    }
}
