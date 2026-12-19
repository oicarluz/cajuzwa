package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzStatusSearchUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun conversationsAndCallsUseTheSameSearchButton() {
        var opened = 0
        ui.setContent {
            var conversations by remember { mutableStateOf(true) }
            CajuzHomeSearchFab(Color(0xFF12825C), conversations) {
                opened++
                conversations = false
            }
        }
        val chatFab = ui.onNodeWithTag("cajuz-conversations-search-fab")
        val bounds = chatFab.getBoundsInRoot()
        chatFab.performClick()
        chatFab.assertDoesNotExist()
        val callsFab = ui.onNodeWithTag("cajuz-calls-search-fab")
        assertEquals(bounds, callsFab.getBoundsInRoot())
        callsFab.performClick()
        ui.runOnIdle { assertEquals(2, opened) }
    }

    @Test fun unifiedSearchFindsRecentCallsAndMasksLockedAliases() {
        val context = RuntimeEnvironment.getApplication()
        val peer = "101@s.whatsapp.net"
        var dialed: String? = null
        var closed = false
        ui.setContent {
            var query by remember { mutableStateOf("") }
            UpdatesStatusTab(
                statuses = emptyList(), channels = emptyList(), allChats = emptyList(),
                hiddenLockedJids = setOf("202@s.whatsapp.net"),
                searchLockedIds = mapOf("702@lid" to "202@s.whatsapp.net"),
                searchQuery = query, searchResults = CajuzSearchResults(),
                recentCalls = listOf(
                    MessageEntity(id = "public-call", chatJid = peer, senderName = "Pessoa teste",
                        timestamp = 1000L, body = "", senderJid = peer, isFromMe = false, msgType = "call"),
                    MessageEntity(id = "locked-call", chatJid = "702@lid", senderName = "Privado teste",
                        timestamp = 1001L, body = "", senderJid = "702@lid", isFromMe = false, msgType = "call"),
                ),
                searchOnly = true, onCloseSearch = { closed = true }, onSearchCall = { jid, _, _ -> dialed = jid },
                listState = rememberLazyListState(), onSearchChange = { query = it },
                onOpenStatus = {}, onAddStatus = {}, onOpenChannel = {},
            )
        }
        ui.onNodeWithText(context.getString(R.string.status_my_status)).assertDoesNotExist()
        ui.onNode(hasSetTextAction()).performTextReplacement("teste")
        ui.onNodeWithText("Pessoa teste").assertExists()
        ui.onNodeWithText("Privado teste").assertDoesNotExist()
        ui.onNodeWithContentDescription(context.getString(R.string.call_log_new_call)).performClick()
        ui.runOnIdle { assertEquals(peer, dialed) }
        ui.onNodeWithTag("cajuz-calls-search-close").performClick()
        ui.runOnIdle { assertTrue(closed) }
    }

    @Test fun searchInStatusDisplaysSafeChatAndContactThenClearRestoresStatusCards() {
        val context = RuntimeEnvironment.getApplication()
        var opened: String? = null
        val chat = ChatEntity("101@s.whatsapp.net", "Projeto escola", lastMessagePreview = "Apresentação")
        val contact = ContactEntity("102@s.whatsapp.net", "Contato escola")
        val alias = ContactEntity("718@lid", "Trancada escola")
        ui.setContent {
            var query by remember { mutableStateOf("") }
            UpdatesStatusTab(
                statuses = emptyList(),
                channels = emptyList(),
                allChats = emptyList(),
                hiddenLockedJids = setOf("201@s.whatsapp.net"),
                searchQuery = query,
                searchResults = if (query.isNotBlank()) CajuzSearchResults(chats = listOf(chat), contacts = listOf(contact, alias)) else null,
                searchLockedIds = mapOf("718@lid" to "201@s.whatsapp.net"),
                onOpenSearchChat = { opened = it },
                listState = rememberLazyListState(),
                verticalStatusLayout = true,
                onSearchChange = { query = it },
                onOpenStatus = {},
                onAddStatus = {},
                onOpenChannel = {}
            )
        }
        val myStatus = context.getString(R.string.status_my_status)
        ui.onNodeWithText(myStatus).assertExists()
        ui.onNode(hasSetTextAction()).performTextInput("escola")
        ui.onNodeWithText(chat.name).assertExists()
        ui.onNodeWithText(contact.name).assertExists()
        ui.onNodeWithText(alias.name).assertDoesNotExist()
        ui.onNodeWithText(myStatus).assertDoesNotExist()
        ui.onNodeWithText(chat.name).performClick()
        ui.runOnIdle { assertEquals(chat.jid, opened) }
        ui.onNodeWithTag("cajuz-inline-search-clear").performClick()
        ui.onNodeWithText(chat.name).assertDoesNotExist()
        ui.onNodeWithText(myStatus).assertExists()
    }

    @Test fun exactStatusQueriesRevealBothArcadeEntriesWithoutChangingOtherSearches() {
        ui.setContent {
            var query by remember { mutableStateOf("") }
            UpdatesStatusTab(
                statuses = emptyList(), channels = emptyList(), allChats = emptyList(),
                searchQuery = query, searchResults = CajuzSearchResults(),
                arcadeEnabled = true, listState = rememberLazyListState(), verticalStatusLayout = true,
                onSearchChange = { query = it }, onOpenStatus = {}, onAddStatus = {}, onOpenChannel = {},
            )
        }
        val field = ui.onNode(hasSetTextAction())
        field.performTextReplacement("snack bar")
        ui.onNodeWithTag("cajuz-retrogame-entry").assertDoesNotExist()
        field.performTextReplacement("snack")
        ui.onNodeWithText("Jogar Cobrinha").assertExists()
        field.performTextReplacement("BLOCK")
        ui.onNodeWithText("Jogar Empilha Caixas").assertExists()
        ui.onNodeWithTag("cajuz-retrogame-entry").performClick()
        ui.onNodeWithTag("cajuz-retrogame-entry").assertDoesNotExist()
        ui.onNode(hasSetTextAction()).assertDoesNotExist()
        ui.onNodeWithTag("cajuz-retro-arcade").assertExists()
        ui.onNodeWithText("Empilha Caixas").assertExists()
        ui.onNodeWithText("Pontos: 0 · Linhas: 0").assertExists()
        ui.onNodeWithContentDescription("Pular").assertExists()
        ui.onNodeWithText("Reiniciar").performClick()
        ui.onNodeWithText("Pontos: 0 · Linhas: 0").assertExists()
        ui.onNodeWithContentDescription("Fechar jogo").performClick()
        ui.onNodeWithText("Jogar Empilha Caixas").assertExists()
    }

    @Test fun sharedHeaderPlacesTitleAndActionOnOneLineWith48dpTarget() {
        ui.setContent {
            Box(Modifier.width(360.dp)) {
                CajuzHomeHeaderRow {
                    Text("Conversas", modifier = Modifier.weight(1f).testTag("title"))
                    CajuzHomeHeaderAction(Color.Black, onClick = {}) { Text("Nova") }
                }
            }
        }
        val title = ui.onNodeWithTag("title").getBoundsInRoot()
        val action = ui.onNodeWithText("Nova").getBoundsInRoot()
        assertTrue((action.bottom - action.top) >= 47.5.dp)
        assertTrue(title.right <= action.left)
        assertTrue(kotlin.math.abs(((title.top + title.bottom - action.top - action.bottom) / 2f).value) < 1.5f)
    }
}
