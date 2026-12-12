package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.domain.cfs.CfsConnection
import com.wa.beastclient.domain.cfs.CfsHttpResponse
import com.wa.beastclient.domain.cfs.CfsTasksClient
import com.wa.beastclient.domain.cfs.CfsTransport
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.wa.beastclient.domain.cfs.CfsError
import com.wa.beastclient.domain.cfs.CfsResult
import com.wa.beastclient.domain.cfs.CfsTask
import com.wa.beastclient.domain.cfs.CfsTaskDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzCfsTaskEditorTest {
    @get:Rule val ui = createComposeRule()

    @Test fun previewNamesSchoolAndNeverWritesUntilExplicitConfirmation() {
        val original = MessageEntity(id = "test-message", chatJid = "1@s.whatsapp.net", senderJid = "1@s.whatsapp.net",
            timestamp = 0, body = "Confirmar reserva\nRascunho privado")
        val calls = mutableListOf<Pair<String, String?>>()
        val connection = CfsConnection("https://fixture.example.invalid/wordpress/", "demo", "demo")
        val client = CfsTasksClient(connection, CfsTransport { url, _, body ->
            calls += url.encodedPath to body
            val result = if (body == null) """{"items":[]}"""
            else """{"item":{"id":2,"title":"Confirmar reserva","kind":"task","status":"planned"}}"""
            CfsResult.Ok(CfsHttpResponse(200, result))
        })
        val show = mutableStateOf(true)
        val created = mutableListOf<CfsTask>()
        ui.setContent {
            if (show.value) CajuzCfsTaskEditorContent(
                client::listPeople, client::createConfirmedTask, original.body,
                onDismiss = { show.value = false },
                onCreated = { created += it },
                displayInDialog = false,
                destinationHost = client.destinationHost,
            )
        }
        ui.onNodeWithText("Escola: fixture.example.invalid").assertIsDisplayed()
        ui.onNodeWithText("Cancelar").performClick()
        ui.runOnIdle {
            assertTrue(calls.all { it.second == null })
            show.value = true
        }
        ui.onNodeWithTag("cajuz-cfs-task-description").performTextReplacement("Apenas o trecho revisado")
        ui.onNodeWithText("Enviar ao CFS").performClick()
        ui.runOnIdle {
            val post = calls.single { it.second != null }
            assertEquals("/wordpress/wp-json/cfs/v1/agenda/records", post.first)
            val payload = Json.parseToJsonElement(requireNotNull(post.second)).jsonObject
            assertEquals("Confirmar reserva", payload.getValue("title").jsonPrimitive.content)
            assertEquals("Apenas o trecho revisado", payload.getValue("description").jsonPrimitive.content)
            assertEquals("task", payload.getValue("kind").jsonPrimitive.content)
            assertEquals(2L, created.single().id)
        }
    }

    @Test fun selectedTextIsReviewedAndRetryUsesTheSameCreationKey() {
        val submissions = mutableListOf<CfsTaskDraft>()
        val created = mutableListOf<CfsTask>()
        ui.setContent {
            CajuzCfsTaskEditorContent(
                listPeople = { CfsResult.Ok(emptyList()) },
                createTask = { draft ->
                    submissions += draft
                    if (submissions.size == 1) CfsResult.Error(CfsError.NETWORK)
                    else CfsResult.Ok(CfsTask(1L, draft.title, "open", null, null))
                },
                initialBody = "Confira as fotos da feira",
                onDismiss = {},
                onCreated = { created += it },
                displayInDialog = false,
            )
        }
        ui.onNodeWithText("Nova tarefa").assertIsDisplayed()
        ui.runOnIdle { assertTrue(submissions.isEmpty()) }
        ui.onNodeWithTag("cajuz-cfs-task-description").performTextReplacement("Enviar só esta parte")
        ui.onNodeWithText("Enviar ao CFS").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("Tentar novamente").performClick()
        ui.runOnIdle {
            assertEquals(2, submissions.size)
            assertEquals("Enviar só esta parte", submissions.first().description)
            assertEquals(submissions.first().clientKey, submissions.last().clientKey)
            assertEquals(1L, created.single().id)
        }
    }
}
