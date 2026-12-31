package com.wa.beastclient.domain.google

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.time.YearMonth
import java.time.ZoneId
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Read-only snapshots: no credentials, mutation tokens or writable cached sources. */
internal class GoogleAgendaCache internal constructor(
    private val file: AtomicFile,
    private val namespace: String,
    private val key: (Boolean) -> SecretKey,
) {
    constructor(context: Context, profile: String, subject: String) : this(
        context.applicationContext.noBackupFilesDir, agendaCacheNamespace(profile, subject)
    )
    private constructor(parent: File, namespace: String) : this(
        AtomicFile(File(parent, namespace)), namespace, { create -> agendaCacheKey(namespace, create) }
    )

    private val sessionLock = synchronized(sessionLocks) { sessionLocks.getOrPut(namespace) { Mutex() } }
    /** Serialize authoritative reads/pruning for one identity; different accounts remain independent. */
    suspend fun <T> serialized(block: suspend () -> T): T = sessionLock.withLock { block() }

    suspend fun month(month: YearMonth, zone: ZoneId): List<GoogleCalendarRead> = withContext(Dispatchers.IO) {
        lock.withLock { decodeMonth(read(), monthKey(month, zone)) }
    }

    /** Most recently successfully fetched snapshots first; only the current timezone's months. */
    suspend fun all(zone: ZoneId): List<GoogleCalendarRead> = withContext(Dispatchers.IO) {
        lock.withLock {
            val state = read()
            state.keys().asSequence().filter { it.endsWith("|${zone.id}") }
                .sortedByDescending { state.getJSONObject(it).optLong("at") }
                .flatMap { k ->
                    val month = YearMonth.parse(k.substringBefore('|'))
                    decodeMonth(state, k).map { read -> read.copy(rows = read.rows.orEmpty().filter { row ->
                        val start = row.optJSONObject("start")
                        val day = runCatching {
                            if (start!!.has("date")) java.time.LocalDate.parse(start.getString("date"))
                            else java.time.OffsetDateTime.parse(start.getString("dateTime")).atZoneSameInstant(zone).toLocalDate()
                        }.getOrNull()
                        day != null && YearMonth.from(day) == month
                    }) }.asSequence()
                }.toList()
        }
    }

    /** A successful calendar list is authoritative even when the individual event reads fail. */
    suspend fun restrict(sources: List<GoogleCalendarSource>, denied: Set<String> = emptySet()) = withContext(Dispatchers.IO) {
        lock.withLock {
            val state = read()
            prune(state, sources.map { it.id }.toSet() - denied)
            writeBestEffort(state)
        }
    }

    suspend fun merge(month: YearMonth, zone: ZoneId, reads: List<GoogleCalendarRead>): List<GoogleCalendarRead> =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val state = read()
                val k = monthKey(month, zone)
                val old = decodeMonth(state, k)
                val allowed = reads.filterNot { it.denied }.map { it.source.id }.toSet()
                prune(state, allowed)
                val combined = mergeAgendaReads(old, reads)
                val data = JSONArray()
                combined.forEach { read ->
                    val rows = JSONArray()
                    read.rows.orEmpty().forEach { row -> rows.put(cacheEvent(row)) }
                    if (read.rows != null) data.put(JSONObject().put("id", read.source.id)
                        .put("name", read.source.name).put("primary", read.source.primary).put("rows", rows))
                }
                state.put(k, JSONObject().put("at", System.currentTimeMillis()).put("sources", data))
                while (state.length() > 6 || state.toString().encodeToByteArray().size > MAX_BYTES - 28) {
                    val oldest = state.keys().asSequence().minByOrNull { state.getJSONObject(it).optLong("at") } ?: break
                    state.remove(oldest)
                }
                writeBestEffort(state)
                combined
            }
        }

    suspend fun removeEvent(calendarId: String, eventId: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            val state = read()
            state.keys().asSequence().toList().forEach { k ->
                val sources = state.getJSONObject(k).getJSONArray("sources")
                repeat(sources.length()) { i ->
                    val source = sources.getJSONObject(i)
                    if (source.optString("id") == calendarId) {
                        val rows = source.getJSONArray("rows")
                        val retained = JSONArray()
                        repeat(rows.length()) { j ->
                            val row = rows.getJSONObject(j)
                            if (row.optString("id") != eventId) retained.put(row)
                        }
                        source.put("rows", retained)
                    }
                }
            }
            writeBestEffort(state)
        }
    }

    private fun prune(state: JSONObject, allowed: Set<String>) {
        state.keys().asSequence().toList().forEach { k ->
            val entry = state.getJSONObject(k)
            val sources = entry.getJSONArray("sources")
            val filtered = JSONArray()
            repeat(sources.length()) { i ->
                val source = sources.getJSONObject(i)
                if (source.getString("id") in allowed) filtered.put(source)
            }
            entry.put("sources", filtered)
        }
    }

    private fun decodeMonth(state: JSONObject, k: String): List<GoogleCalendarRead> {
        val sources = state.optJSONObject(k)?.optJSONArray("sources") ?: return emptyList()
        return (0 until sources.length()).map { i ->
            val v = sources.getJSONObject(i)
            val rows = v.getJSONArray("rows")
            GoogleCalendarRead(GoogleCalendarSource(v.getString("id"), v.getString("name"), false, v.optBoolean("primary")),
                (0 until rows.length()).map { rows.getJSONObject(it) }, true, stale = true)
        }
    }

    private fun read(): JSONObject = try {
        val bytes = file.openRead().use { require(it.channel.size() in 29L..MAX_BYTES.toLong()); it.readBytes() }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(namespace.encodeToByteArray())
        val clear = cipher.doFinal(bytes, 12, bytes.size - 12)
        try { JSONObject(clear.decodeToString()) } finally { clear.fill(0) }
    } catch (_: Exception) { JSONObject() }

    private fun writeBestEffort(state: JSONObject) {
        try {
            val clear = state.toString().encodeToByteArray()
            if (clear.size > MAX_BYTES - 28) return
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val encrypted = try {
                cipher.init(Cipher.ENCRYPT_MODE, key(true))
                require(cipher.iv.size == 12)
                cipher.updateAAD(namespace.encodeToByteArray())
                cipher.iv + cipher.doFinal(clear)
            } finally { clear.fill(0) }
            val output = file.startWrite()
            try { output.write(encrypted); file.finishWrite(output) }
            catch (e: Exception) { file.failWrite(output); throw e }
        } catch (_: Exception) {
            // A cache failure must not hide a fresh server result. Fail closed on stale storage.
            file.delete()
        }
    }

    companion object {
        private val lock = Mutex()
        private val sessionLocks = mutableMapOf<String, Mutex>()
        private const val MAX_BYTES = 8_388_608
        private fun monthKey(month: YearMonth, zone: ZoneId) = "$month|${zone.id}"
    }
}

/** A fresh empty list is authoritative, not a failed request. */
internal fun mergeAgendaReads(previous: List<GoogleCalendarRead>, fresh: List<GoogleCalendarRead>): List<GoogleCalendarRead> =
    fresh.map { read ->
        if (!read.failed || read.denied) read
        else previous.firstOrNull { it.source.id == read.source.id }?.let {
            read.copy(source = read.source.copy(owned = false), rows = it.rows, stale = true)
        } ?: read.copy(source = read.source.copy(owned = false))
    }

private fun cacheEvent(row: JSONObject): JSONObject = JSONObject().apply {
    listOf("id", "summary", "location", "description", "start", "end", "endTimeUnspecified", "recurringEventId")
        .forEach { field -> if (row.has(field)) put(field, row.get(field)) }
}

internal fun agendaCacheNamespace(profile: String, subject: String): String {
    require(profile.isNotBlank() && subject.isNotBlank())
    return "carluz_agenda_v1_" + MessageDigest.getInstance("SHA-256")
        .digest("$profile\u0000$subject".encodeToByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
}
private fun agendaCacheKey(alias: String, create: Boolean): SecretKey {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    return (store.getKey(alias, null) as? SecretKey) ?: run {
        check(create)
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
        }.generateKey()
    }
}

/** Both Agenda and Entrada use the same complete buffered month. */
internal suspend fun GoogleCalendarApi.readMonth(access: VerifiedGoogleAccess, month: YearMonth, zone: ZoneId): List<GoogleCalendarRead> =
    collection(access, month.atDay(1).minusDays(2).atStartOfDay(zone).toInstant(),
        month.plusMonths(1).atDay(1).plusDays(2).atStartOfDay(zone).toInstant())

internal fun agendaCacheFallback(error: Exception): Boolean =
    error !is GoogleIdentityException && (error !is GoogleApiError || error.status == 429 || error.status >= 500)
