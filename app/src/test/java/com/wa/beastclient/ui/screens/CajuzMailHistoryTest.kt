package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.mail.MailConversation
import com.wa.beastclient.domain.mail.MailHeader
import com.wa.beastclient.domain.mail.MailInbox
import com.wa.beastclient.domain.mail.MailSource
import com.wa.beastclient.domain.mail.encodeFormattedMail
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzMailHistoryTest {
    @get:Rule val ui = createComposeRule()

    @Test fun inboxUsesOneCardPerAddressAndSearchFiltersBySubject() {
        val source = object : MailSource {
            override suspend fun inbox(refresh: Boolean) = MailInbox("scope", "", listOf(
                MailHeader("1", "Memorando novo", "Secretaria <one@example.org>", "", false),
                MailHeader("2", "Memorando antigo", "Secretaria <one@example.org>", "", true),
                MailHeader("3", "Reunião", "Equipe <two@example.org>", "", true),
            ))
            override suspend fun read(binding: String, id: String) = error("Inbox must not download bodies")
        }
        ui.setContent {
            Box(Modifier.size(330.dp, 520.dp)) { InboxPane(source, 0.dp) }
        }
        ui.onAllNodesWithTag("cajuz-mail-conversation-card").assertCountEquals(2)
        ui.onNodeWithTag("cajuz-mail-search-fab").performClick()
        ui.onNodeWithTag("cajuz-mail-search-field").assertIsFocused().performTextInput("antigo")
        ui.onAllNodesWithTag("cajuz-mail-conversation-card").assertCountEquals(1)
        ui.onNodeWithText("one@example.org").assertIsDisplayed()
    }

    @Test fun serverSentMessageStaysCollapsedUntilSelected() {
        val outgoing = MailHeader("s_0123456789abcdef01234567_1_4", "Já mandei", "person@example.org", "", true, outgoing = true)
        val incoming = MailHeader("4", "Recebi", "person@example.org", "", false)
        val source = object : MailSource {
            override suspend fun inbox(refresh: Boolean) = error("Unexpected inbox")
            override suspend fun read(binding: String, id: String) = if (id == outgoing.id) "Texto enviado" else "Texto recebido"
        }
        ui.setContent {
            Box(Modifier.size(330.dp, 350.dp)) {
                MailHistory(MailConversation("sender", "Pessoa", "person@example.org", listOf(outgoing, incoming)),
                    "mailbox", source, 0.dp, onBack = {})
            }
        }
        ui.onNodeWithText("Texto enviado").assertDoesNotExist()
        ui.onNodeWithText("Já mandei").performClick()
        ui.onNodeWithTag("cajuz-mail-expanded-message").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-mail-outgoing-bubble").assertDoesNotExist()
        ui.onNodeWithText("Texto enviado").assertIsDisplayed()
    }

    @Test fun formattedEmailOpensInlineWithoutASecondTextVersion() {
        val header = MailHeader("1", "Boletim semanal", "Equipe <equipe@example.org>", "", false)
        val source = object : MailSource {
            override suspend fun inbox(refresh: Boolean) = error("Unexpected inbox")
            override suspend fun read(binding: String, id: String) =
                encodeFormattedMail("<h2>Programação</h2><p>Evento às 8h.</p>")
        }
        ui.setContent {
            Box(Modifier.size(330.dp, 400.dp)) {
                MailHistory(MailConversation("sender", "Equipe", "equipe@example.org", listOf(header)),
                    "mailbox", source, 0.dp, onBack = {})
            }
        }
        ui.onNodeWithTag("cajuz-mail-chat-header").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-mail-html-content").assertDoesNotExist()
        ui.onNodeWithText("Boletim semanal").performClick()
        ui.onNodeWithText("Programação", substring = true).assertDoesNotExist()
        ui.onNodeWithTag("cajuz-mail-open-formatting").assertDoesNotExist()
        ui.onNodeWithTag("cajuz-mail-html-content").assertIsDisplayed()
    }

    @Test fun senderOpensCollapsedAndExpandsOnlyTheSelectedMessage() {
        val messages = (1..10).reversed().map { number ->
            MailHeader(number.toString(), "Assunto $number", "Contato <school@example.org>", "", false)
        }
        val opened = mutableListOf<String>()
        val source = object : MailSource {
            override suspend fun inbox(refresh: Boolean) = error("History does not fetch any other mailbox")
            override suspend fun read(binding: String, id: String): String {
                assertEquals("mailbox", binding)
                opened += id
                return "Mensagem $id"
            }
        }
        ui.setContent {
            Box(Modifier.size(330.dp, 350.dp)) {
                MailHistory(MailConversation("sender", "Contato", "school@example.org", messages),
                    "mailbox", source, 0.dp, onBack = {})
            }
        }
        ui.onNodeWithTag("cajuz-mail-chat-header").assertIsDisplayed()
        ui.onNodeWithText("school@example.org").assertIsDisplayed()
        ui.onNodeWithText("Assunto 10").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-mail-expanded-message").assertDoesNotExist()
        ui.runOnIdle { assertEquals(emptyList<String>(), opened) }
        ui.onNodeWithText("Assunto 10").performClick()
        ui.onNodeWithText("Mensagem 10").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-mail-history").performScrollToIndex(9)
        ui.onNodeWithText("Assunto 1").performClick()
        ui.onNodeWithText("Mensagem 1").assertIsDisplayed()
        ui.onNodeWithText("Mensagem 10").assertDoesNotExist()
        ui.runOnIdle { assertEquals(listOf("10", "1"), opened) }
    }
}
