package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.wa.beastclient.domain.cfs.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzMessageNoteTest {
    @get:Rule val ui = createComposeRule()

    @Test fun savedMessageUsesTheCajuzNotesCollectionAndRetryDoesNotDuplicate() {
        val config = CfsConnection("https://fixture.example.test", "demo", "example")
        val ids = mutableListOf<String>()
        var writes = 0
        var persistedId = ""
        var persistedTitle = ""
        var persistedBody = ""
        fun note(id: String, revision: Int, title: String, body: String?): String = buildJsonObject {
            put("id", id); put("revision", revision); put("title", title); put("archived", false)
            put("modified", "2026-12-16T12:00:00Z")
            if (body != null) put("body", body)
        }.toString()
        val client = CfsNotesClient(config, CfsNotesTransport { url, _, method, body, _ ->
            val route = url.queryParameter("rest_route").orEmpty()
            when {
                method == CfsNotesMethod.POST && route == "/cfs/v1/notes" -> {
                    val id = Json.parseToJsonElement(requireNotNull(body)).jsonObject.getValue("id").jsonPrimitive.content
                    ids += id
                    val value = if (id == persistedId) note(id, 2, persistedTitle, persistedBody) else note(id, 1, "", "")
                    CfsResult.Ok(CfsHttpResponse(200, value))
                }
                method == CfsNotesMethod.PUT && route == "/cfs/v1/notes/${ids.first()}" -> {
                    val data = Json.parseToJsonElement(requireNotNull(body)).jsonObject
                    writes++
                    persistedId = ids.first()
                    persistedTitle = data.getValue("title").jsonPrimitive.content
                    persistedBody = data.getValue("body").jsonPrimitive.content
                    CfsResult.Error(CfsError.NETWORK) // Persisted, response lost.
                }
                method == CfsNotesMethod.GET && route == "/cfs/v1/notes" -> CfsResult.Ok(CfsHttpResponse(
                    200, """{"more":false,"setup":false,"items":[${note(persistedId, 2, persistedTitle, null)}]}"""))
                method == CfsNotesMethod.GET && route == "/cfs/v1/notes/$persistedId" ->
                    CfsResult.Ok(CfsHttpResponse(200, note(persistedId, 2, persistedTitle, persistedBody)))
                else -> error("Unexpected request")
            }
        })
        val open = mutableStateOf(true)
        var confirmed = false
        ui.setContent {
            if (open.value) CajuzNoteSaveDialog("Mensagem inicial", "Assunto da mensagem", save = { id, title, body ->
                when (val result = client.createTextNote(id, title, body)) {
                    is CfsResult.Ok -> null
                    is CfsResult.Error -> result.reason
                }
            }, onClose = { open.value = false }, onSaved = { confirmed = true }, destinationHost = client.destinationHost, displayInDialog = false)
        }
        ui.onNodeWithText("fixture.example.test").assertIsDisplayed()
        ui.runOnIdle { assertTrue(ids.isEmpty()) }
        ui.onNodeWithTag("cajuz-message-note-body").performTextReplacement("Revisado & pronto\nAmanhã")
        ui.onNodeWithText("Salvar no Cajuz").performClick()
        ui.onNodeWithText("Não foi possível confirmar o salvamento no site. Seu texto continua aqui.").assertIsDisplayed()
        ui.runOnIdle { assertFalse(confirmed) }
        ui.onNodeWithText("Salvar no Cajuz").performClick()
        ui.runOnIdle {
            assertTrue(confirmed)
            assertFalse(open.value)
            assertEquals(2, ids.size)
            assertEquals(1, ids.distinct().size)
            assertEquals(1, writes)
        }
        runBlocking {
            val listed = (client.listNotes() as CfsResult.Ok).value.items.single()
            assertEquals(ids.first(), listed.id)
            assertEquals("Assunto da mensagem", listed.title)
            val restored = (client.getNote(listed.id) as CfsResult.Ok).value
            assertEquals("<p>Revisado &amp; pronto<br>Amanhã</p>", restored.body)
        }
    }

    @Test fun disconnectedDraftIsExplicitlyLocal() {
        ui.setContent {
            CajuzNoteSaveDialog("Rascunho", "Assunto", save = { _, _, _ -> null },
                onClose = {}, onSaved = {}, localOnly = true, displayInDialog = false)
        }
        ui.onNodeWithText("Salvar no aparelho").assertIsDisplayed()
        ui.onNodeWithText("Salvar no Cajuz").assertDoesNotExist()
    }
}
