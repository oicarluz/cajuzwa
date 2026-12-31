package com.wa.beastclient.domain.google

import android.app.Application
import android.util.AtomicFile
import java.io.File
import java.time.YearMonth
import java.time.ZoneOffset
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GoogleAgendaCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    private val a = GoogleCalendarSource("a", "A", true, true)
    private val b = GoogleCalendarSource("b", "B", true, false)
    private val month = YearMonth.of(2026, 12)
    private val zone = ZoneOffset.UTC
    private fun row(id: String, day: String = "2026-12-31") =
        JSONObject().put("id", id).put("summary", "private secret $id")
            .put("etag", "remote-revision").put("start", JSONObject().put("date", day))
    private fun store(file: File, owner: String = "owner", profile: String = "profile") =
        GoogleAgendaCache(AtomicFile(file), agendaCacheNamespace(profile, owner)) { key }
    private fun ready(source: GoogleCalendarSource, vararg rows: JSONObject) =
        GoogleCalendarRead(source, rows.toList(), false)

    @Test fun persistenceIsEncryptedReadOnlyAndScoped() = runTest {
        val file = File(folder.root, "snap")
        store(file).merge(month, zone, listOf(ready(a,row("event"))))
        assertFalse(file.readBytes().decodeToString().contains("private secret"))
        val restored = store(file).month(month, zone).single()
        assertTrue(restored.stale)
        assertFalse(restored.source.owned)
        assertEquals("event", restored.rows!!.single().getString("id"))
        assertFalse(restored.rows.single().has("etag"))
        assertTrue(store(file, owner = "different").month(month, zone).isEmpty())
        assertTrue(store(file, profile = "different").month(month, zone).isEmpty())
        file.writeBytes(byteArrayOf(1,2,3))
        assertTrue(store(file).month(month, zone).isEmpty())
    }

    @Test fun partialFailureKeepsOnlyFailedSourceWhileEmptyAndDeniedRemove() = runTest {
        val cache = store(File(folder.root,"snap"))
        cache.merge(month, zone, listOf(ready(a,row("event")),ready(b,row("other"))))
        cache.merge(month.plusMonths(1), zone, listOf(ready(a,row("future","2027-01-01")),ready(b,row("next","2027-01-01"))))
        val partial = cache.merge(month, zone, listOf(ready(a), GoogleCalendarRead(b,null,true)))
        assertTrue(partial[0].rows!!.isEmpty())
        assertFalse(partial[0].stale)
        assertTrue(partial[1].stale)
        assertEquals("other",partial[1].rows!!.single().getString("id"))
        assertFalse(partial[1].source.owned)
        cache.merge(month, zone, listOf(ready(a),GoogleCalendarRead(b,null,true,denied=true)))
        assertFalse(cache.all(zone).any { it.source.id == b.id })
        cache.restrict(emptyList())
        assertTrue(cache.all(zone).isEmpty())
    }

    @Test fun bufferedReadsUseExactMonthForSearchAndConfirmedMutationInvalidatesOldRow() = runTest {
        val cache = store(File(folder.root,"snap"))
        cache.merge(month, zone, listOf(ready(a,row("dec"),row("jan","2027-01-01"))))
        assertEquals(2,cache.month(month, zone).single().rows!!.size)
        assertEquals(listOf("dec"),cache.all(zone).single().rows!!.map{it.getString("id")})
        cache.merge(month.plusMonths(1), zone, listOf(ready(a,row("jan","2027-01-01"))))
        assertEquals(setOf("dec","jan"),cache.all(zone).flatMap{it.rows.orEmpty()}.map{it.getString("id")}.toSet())
        cache.removeEvent("a","jan")
        assertEquals(listOf("dec"),cache.all(zone).flatMap{it.rows.orEmpty()}.map{it.getString("id")})
    }

    @Test fun onlyRecoverableServiceFailureMayFallback() {
        assertFalse(agendaCacheFallback(GoogleIdentityException("mismatch")))
        assertFalse(agendaCacheFallback(GoogleApiError(403)))
        assertTrue(agendaCacheFallback(GoogleApiError(503)))
        assertTrue(agendaCacheFallback(java.io.IOException("offline")))
    }
}
