package com.wa.beastclient.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class NewsletterMigrationTest {
    @Test fun migration17To18PreservesExistingMessageAndRoomValidatesMembershipSchema() {
        val context = RuntimeEnvironment.getApplication()
        val dbFile = context.getDatabasePath("migration_17_18.db")
        dbFile.parentFile?.mkdirs()
        dbFile.delete()
        val old = JSONObject(File("schemas/com.wa.beastclient.data.db.WaUiDatabase/17.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            createFromSchema(db, old)
            db.execSQL("INSERT INTO messages (id, chat_jid, sender_jid, sender_name, is_from_me, timestamp, body, msg_type, " +
                "mime_type, file_size, duration_sec, waveform_csv, delivery_status, is_deleted_by_sender, deleted_at, " +
                "is_edited, edited_at, is_view_once, view_once_state, is_ephemeral, ephemeral_duration, ephemeral_start, " +
                "mentions_csv, reaction_summary) VALUES ('m1','123@newsletter','123@newsletter','Canal',0,1,'old','TEXT'," +
                "'',0,0,'','DELIVERED',0,0,0,0,0,'NONE',0,0,0,'','')")
            db.version = 17
        }
        val room = Room.databaseBuilder(context, WaUiDatabase::class.java, dbFile.absolutePath)
            .addMigrations(WaUiDatabase.MIGRATION_17_18).allowMainThreadQueries().build()
        try {
            runBlocking {
                val dao = room.waDao()
                assertEquals("old", dao.getMessage("m1")?.body)
                assertEquals("", dao.getMessage("m1")?.newsletterServerId)
                dao.replaceNewsletterSubscriptions(listOf(ChatEntity("123@newsletter","Canal")))
                assertEquals(true, dao.isNewsletterFollowed("123@newsletter"))
                dao.upsertMessage(requireNotNull(dao.getMessage("m1")).copy(newsletterServerId="123"))
                assertEquals("123",dao.getMessage("m1")?.newsletterServerId)
                dao.replaceNewsletterSubscriptions(emptyList())
                assertEquals(false,dao.isNewsletterFollowed("123@newsletter"))
                assertEquals("old",dao.getMessage("m1")?.body)
            }
        } finally { room.close(); dbFile.delete() }
    }

    private fun createFromSchema(db: SQLiteDatabase, schema: JSONObject) {
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i)
            val name = e.getString("tableName")
            db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", name))
            val indices = e.optJSONArray("indices") ?: JSONArray()
            for (j in 0 until indices.length()) {
                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", name))
            }
            val triggers = e.optJSONArray("contentSyncTriggers") ?: JSONArray()
            for (j in 0 until triggers.length()) db.execSQL(triggers.getString(j))
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
    }
}
