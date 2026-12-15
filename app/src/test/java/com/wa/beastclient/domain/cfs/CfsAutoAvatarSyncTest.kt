package com.wa.beastclient.domain.cfs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class CfsAutoAvatarSyncTest {
    private val site = CfsConnection("https://schools.cajuz.tech", "me", "password")

    @Test fun uploadsFirstAndChangedPhotoButNotTheSamePhoto() = runBlocking {
        val sync = CfsAutoAvatarSync()
        val requests = mutableListOf<String>()
        suspend fun submit(photo: String, account: String = "one") =
            sync.syncWhenChanged(account, "123@s.whatsapp.net", site, { true }, { photo }, { true }) {
                requests += it
                CfsResult.Ok(false) // Already identical on the server still counts as confirmed.
            }
        submit("first")
        assertNull(submit("first"))
        submit("new")
        submit("new", account = "two")
        assertEquals(listOf("first", "new", "new"), requests)
    }

    @Test fun doesNotReadPhotoForAnUnapprovedDestination() = runBlocking {
        val sync = CfsAutoAvatarSync()
        val unapproved = CfsConnection("https://schools.cajuz.tech.example.org", "me", "password")
        var read = false
        assertNull(sync.syncWhenChanged("one", "123@s.whatsapp.net", unapproved, { true },
            { read = true; "photo" }, { true }) { error("unexpected upload") })
        assertFalse(read)
    }

    @Test fun switchLockOrConnectionChangeStopsTheUpload() = runBlocking {
        val sync = CfsAutoAvatarSync()
        var current = true
        assertNull(sync.syncWhenChanged("one", "123@s.whatsapp.net", site, { current },
            { current = false; "photo" }, { true }) { error("stale identity") })
        assertNull(sync.syncWhenChanged("one", "123@s.whatsapp.net", site, { true },
            { "photo" }, { false }) { error("stale CFS connection") })
    }

    @Test fun failedRequestIsNotMarkedAsSynced() = runBlocking {
        var attempts = 0
        val sync = CfsAutoAvatarSync()
        repeat(2) {
            sync.syncWhenChanged("one", "123@s.whatsapp.net", site, { true }, { "photo" }, { true }) {
                attempts++
                CfsResult.Error(CfsError.NETWORK)
            }
        }
        assertEquals(2, attempts)
    }
}
