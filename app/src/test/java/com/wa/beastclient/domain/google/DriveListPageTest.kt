package com.wa.beastclient.domain.google

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DriveListPageTest {
    @Test fun fullListingFewerRequestsWithLargerPages() = runBlocking {
        val ids = (1..1200).map { "file-$it" }
        var cursor: String? = null
        val seen = mutableListOf<String>()
        var requests = 0
        do {
            val page = readDriveListPage(DriveNamespace.NOTES, cursor) { q ->
                requests++
                assertEquals("appDataFolder", q["spaces"])
                assertTrue(q.getValue("q").contains("carluzSchema"))
                assertTrue(q.getValue("q").contains("trashed = false"))
                val start = q["pageToken"]?.toInt() ?: 0
                val end = (start + q.getValue("pageSize").toInt()).coerceAtMost(ids.size)
                JSONObject().put("files", JSONArray(ids.subList(start, end).map {
                    JSONObject().put("id", it)
                })).apply { if (end < ids.size) put("nextPageToken", end.toString()) }
            }
            seen.addAll(page.files.map { it.id })
            cursor = page.next
        } while (cursor != null)
        assertEquals(ids, seen)
        assertEquals(3, requests)
    }
    @Test fun oversizedPageFallsBackAndPreservesCursorAndNamespace() = runBlocking {
        val queries = mutableListOf<Map<String, String>>()
        val page = readDriveListPage(DriveNamespace.FINANCE_LEDGER, "cursor") { q ->
            queries.add(q)
            if (q["pageSize"] == "500") throw DriveListPageTooLarge()
            JSONObject().put("files", JSONArray()).put("nextPageToken", "next")
        }
        assertEquals(listOf("500", "100"), queries.map { it["pageSize"] })
        assertEquals(queries.first().filterKeys { it != "pageSize" }, queries.last().filterKeys { it != "pageSize" })
        assertEquals("cursor", queries.last()["pageToken"])
        assertTrue(page.files.isEmpty())
        assertEquals("next", page.next)
    }
    @Test fun incompleteResultsAndAccountErrorsAreNotSuccessfulOrRetried() = runBlocking {
        assertTrue(runCatching { readDriveListPage(DriveNamespace.NOTES, null) {
            JSONObject().put("incompleteSearch", true).put("files", JSONArray())
        } }.exceptionOrNull() is DriveIntegrityException)
        var calls = 0
        val expired = runCatching { readDriveListPage(DriveNamespace.NOTES, "expired") {
            calls++
            throw DriveHttpException(401)
        } }.exceptionOrNull()
        assertTrue(expired is DriveHttpException && expired.status == 401)
        assertEquals(1, calls)
    }
    @Test fun rejectedPageTokenCannotPublishPendingAndNextSyncRestartsAtFirstPage() = runBlocking {
        val op = DriveOp.create("note", data = mapOf("title" to "Pendente", "body" to "Teste"))
        var row = DriveRecord(op, true)
        val journal = object : DriveJournal {
            override fun records() = listOf(row)
            override fun put(record: DriveRecord) { row = record }
        }
        var reject = true
        val cursors = mutableListOf<String?>()
        var creates = 0
        val remote = object : DriveRemote {
            override suspend fun list(page: String?): DrivePage {
                cursors += page
                return readDriveListPage(DriveNamespace.NOTES, page) {
                    if (page != null && reject) throw DriveHttpException(410)
                    JSONObject().put("files", JSONArray()).apply {
                        if (page == null) put("nextPageToken", "cursor")
                    }
                }
            }
            override suspend fun fetch(fileId: String) = error("Unexpected fetch")
            override suspend fun reserve() = "reserved"
            override suspend fun create(fileId: String, op: DriveOp): Boolean {
                creates++
                return true
            }
        }
        val sync = DriveSync(journal)
        val failure = runCatching { sync.sync(remote) {} }.exceptionOrNull()
        assertTrue(failure is DriveHttpException && failure.status == 410)
        assertTrue(row.pending)
        assertEquals(0, creates)
        reject = false
        sync.sync(remote) {}
        assertEquals(listOf(null, "cursor", null, "cursor"), cursors)
        assertEquals(1, creates)
        assertFalse(row.pending)
    }
    @Test fun missingClaimIsStillFetchedAndClaimPreserved() = runBlocking {
        val page = readDriveListPage(DriveNamespace.NOTES, null) {
            JSONObject().put("files", JSONArray(listOf(JSONObject().put("id", "one"),
                JSONObject().put("id", "two").put("appProperties", JSONObject().put("carluzOpId", "op")))))
        }
        assertEquals(listOf(DriveRemoteFile("one", null), DriveRemoteFile("two", "op")), page.files)
    }
}
