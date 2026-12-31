package com.wa.beastclient.domain.google

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EncryptedDriveJournalTest {
    @get:Rule val temp = TemporaryFolder()
    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    private fun record(title: String, pending: Boolean = false) = DriveRecord(
        DriveOp.create("note", data = mapOf("title" to title, "body" to "Teste")),
        pending, if (pending) null else "remote-$title"
    )

    @Test fun emptyJournalDoesNotResolveKeyAnd150RecordsResolveItOncePerRead() {
        val dir = temp.newFolder()
        val reads = AtomicInteger()
        val writes = AtomicInteger()
        val ns = UUID.randomUUID().toString()
        val journal = EncryptedDriveJournal(dir, ns) { create ->
            if (create) writes.incrementAndGet() else reads.incrementAndGet()
            key
        }
        assertTrue(journal.records().isEmpty())
        assertEquals(0, reads.get())
        val rows = (1..150).map { record("note-$it", it % 2 == 0) }
        rows.forEach(journal::put)
        assertEquals(150, writes.get())
        val first = journal.records().associateBy { it.op.opId }
        assertEquals(1, reads.get())
        assertEquals(150, first.size)
        rows.forEach { row ->
            val restored = first.getValue(row.op.opId)
            assertTrue(restored.op.sameContent(row.op))
            assertEquals(row.pending, restored.pending)
            assertEquals(row.fileId, restored.fileId)
        }
        assertEquals(150, journal.records().size)
        assertEquals(2, reads.get())
    }

    @Test fun tamperingAndWrongNamespaceStillFailClosed() {
        val dir = temp.newFolder()
        val ns = UUID.randomUUID().toString()
        val journal = EncryptedDriveJournal(dir, ns) { key }
        val row = record("secret")
        journal.put(row)
        assertTrue(runCatching {
            EncryptedDriveJournal(dir, ns + "-wrong") { key }.records()
        }.isFailure)
        val file = File(dir, row.op.opId)
        val old = file.readBytes()
        old[old.lastIndex] = (old.last().toInt() xor 1).toByte()
        file.writeBytes(old)
        assertTrue(runCatching { journal.records() }.isFailure)
    }

    @Test fun sameNamespaceSerializesStorageWhileOtherNamespaceCanRead() {
        val dir = temp.newFolder()
        val otherDir = temp.newFolder()
        val ns = UUID.randomUUID().toString()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val sameStarted = CountDownLatch(1)
        val sameEntered = CountDownLatch(1)
        val writer = EncryptedDriveJournal(dir, ns) { key }
        writer.put(record("first"))
        val holding = EncryptedDriveJournal(dir, ns) { create ->
            if (!create) {
                entered.countDown()
                check(release.await(10, TimeUnit.SECONDS))
            }
            key
        }
        val same = EncryptedDriveJournal(dir, ns) { sameEntered.countDown(); key }
        val other = EncryptedDriveJournal(otherDir, ns + "-different") { key }
        other.put(record("other"))
        assertSame(writer.synchronizationMutex, same.synchronizationMutex)
        assertNotSame(writer.synchronizationMutex, other.synchronizationMutex)
        val pool = Executors.newFixedThreadPool(3)
        try {
            val first = pool.submit<List<DriveRecord>> { holding.records() }
            assertTrue(entered.await(10, TimeUnit.SECONDS))
            val second = pool.submit<List<DriveRecord>> { sameStarted.countDown(); same.records() }
            assertTrue(sameStarted.await(10, TimeUnit.SECONDS))
            val independent = pool.submit<List<DriveRecord>> { other.records() }
            assertEquals(1, independent.get(5, TimeUnit.SECONDS).size)
            assertFalse(sameEntered.await(200, TimeUnit.MILLISECONDS))
            release.countDown()
            assertEquals(1, first.get(5, TimeUnit.SECONDS).size)
            assertEquals(1, second.get(5, TimeUnit.SECONDS).size)
            assertEquals(0L, sameEntered.count)
        } finally {
            release.countDown()
            pool.shutdownNow()
        }
    }
}
