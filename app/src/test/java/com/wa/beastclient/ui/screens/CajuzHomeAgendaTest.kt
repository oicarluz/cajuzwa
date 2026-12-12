package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.domain.lists.ChatList
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzHomeAgendaTest {
    @get:Rule val ui = createComposeRule()

    @Test fun swipeMovesOneSubviewAndRecoversFromMissingLabel() {
        val ids = listOf("a", "b", "b", "c")
        val expected = listOf(
            ConversationDestination.Inbox, ConversationDestination.All,
            ConversationDestination.Communities, ConversationDestination.Groups, ConversationDestination.Label("a"),
            ConversationDestination.Label("b"), ConversationDestination.Label("c")
        )
        assertNull(conversationSwipeTarget(expected.first(), ids, -1))
        assertNull(conversationSwipeTarget(expected.last(), ids, 1))
        expected.zipWithNext().forEach { (a, b) ->
            assertEquals(b, conversationSwipeTarget(a, ids, 1))
            assertEquals(a, conversationSwipeTarget(b, ids, -1))
        }
        assertEquals(ConversationDestination.Inbox, conversationSwipeTarget(ConversationDestination.Label("deleted"), ids, 1))
        assertEquals(ConversationDestination.Inbox, conversationSwipeTarget(null, ids, -1))
    }

    @Test fun protectedCommunityRowsAndInferredParentsStayHidden() {
        val privateParent = ChatEntity(jid = "priv@g.us", name = "Synthetic", isGroup = true, isCommunityParent = true, isLocked = true)
        val privateChild = ChatEntity(jid = "child@g.us", name = "Synthetic", isGroup = true, parentGroupJid = privateParent.jid)
        val aliasRow = ChatEntity(jid = "alias@g.us", name = "Synthetic", isGroup = true)
        val standalone = ChatEntity(jid = "public@g.us", name = "Synthetic", isGroup = true)
        val publicParent = ChatEntity(jid = "comm@g.us", name = "Community", isGroup = true, isCommunityParent = true)
        val publicChild = ChatEntity(jid = "linked@g.us", name = "Linked", isGroup = true, parentGroupJid = publicParent.jid)
        val archived = ChatEntity(jid = "archived@g.us", name = "Archived", isGroup = true, isArchived = true)
        val dm = ChatEntity(jid = "dm@s.whatsapp.net", name = "Contact")
        val chats = listOf(privateParent, privateChild, aliasRow, standalone, publicParent, publicChild, archived, dm)
        assertEquals(listOf(publicParent, publicChild), visibleCajuzCommunityChats(chats, setOf("alias")))
        assertEquals(listOf(standalone), visibleCajuzStandaloneGroups(chats, setOf("alias")))
        assertEquals(ConversationDestination.Groups, conversationDestination(false, null, false, false, groupsSelected = true))
    }

    @Test fun demoTodayUpcomingAndMineDoNotMix() {
        val today = LocalDate.of(2026, 12, 12)
        val data = cajuzAgendaDemo(today)
        assertEquals(listOf("demo-team", "demo-calendar"), filterDemoAppointments(data, today, CajuzAgendaRange.TODAY, false).map { it.id })
        assertEquals(listOf("demo-team"), filterDemoAppointments(data, today, CajuzAgendaRange.TODAY, true).map { it.id })
        assertEquals(listOf("demo-planning", "demo-review"), filterDemoAppointments(data, today, CajuzAgendaRange.UPCOMING, false).map { it.id })
        assertEquals(listOf("demo-planning"), filterDemoAppointments(data, today, CajuzAgendaRange.UPCOMING, true).map { it.id })
        assertFalse(filterDemoAppointments(data, today.plusDays(3), CajuzAgendaRange.UPCOMING, true).any())
    }

    @Test fun fixedChipsAndAllLabelsCanBeReachedWithoutSwipingBottomBar() {
        val labels = (1..18).map { ChatList("label-$it", "Etiqueta $it", emptyList()) }
        ui.setContent {
            var active by remember { mutableStateOf<ConversationDestination>(ConversationDestination.Inbox) }
            Column(Modifier.fillMaxSize()) {
                CajuzConversationTabs(active, labels, emptyMap(), Color.Green, true, onSelect = { active = it }, onEditLabel = {})
                Box(Modifier.fillMaxWidth().height(260.dp).testTag("chat-body").swipeHomeSections(true) { step ->
                    conversationSwipeTarget(active, labels.map { it.id }, step)?.let { active = it }
                })
            }
        }
        ui.onNodeWithText("Entrada").assertIsSelected()
        val strip = ui.onNodeWithTag("cajuz-label-strip")
        val entrada = ui.onNodeWithText("Entrada").getBoundsInRoot()
        val todas = ui.onNodeWithText("Todas").getBoundsInRoot()
        val comunidades = ui.onNodeWithText("Comunidades").getBoundsInRoot()
        val grupos = ui.onNodeWithText("Grupos").getBoundsInRoot()
        assertEquals(entrada.top, todas.top)
        assertEquals(entrada.top, comunidades.top)
        assertEquals(entrada.top, grupos.top)
        assertTrue(strip.getBoundsInRoot().let { it.bottom - it.top } < 42.dp)
        assertTrue(entrada.right - entrada.left < 95.dp)
        ui.onNodeWithTag("chat-body").performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.2f) }
        ui.onNodeWithText("Todas").assertIsSelected()
        ui.onNodeWithTag("chat-body").performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.2f) }
        ui.onNodeWithText("Comunidades").assertIsSelected()
        ui.onNodeWithTag("chat-body").performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.2f) }
        ui.onNodeWithText("Grupos").assertIsSelected()
        ui.onNodeWithText("Comunidades").performClick().assertIsSelected()
        ui.onNodeWithText("Grupos").performClick().assertIsSelected()
        ui.onNodeWithTag("cajuz-label-strip").performScrollToNode(hasText("Etiqueta 18"))
        ui.onNodeWithText("Etiqueta 18").performClick().assertIsSelected()
        ui.onNodeWithTag("chat-body").performTouchInput { swipeRight(startX = width * 0.2f, endX = width * 0.8f) }
        ui.onNodeWithText("Etiqueta 17").assertIsSelected()
        strip.performScrollToNode(hasText("Entrada"))
        ui.onNodeWithText("Entrada").performClick().assertIsSelected()
    }

    @Test fun agendaOpenDetailTapFiltersAndSwipe() {
        ui.setContent { CajuzAgendaScreen(bottomPadding = 8.dp, isActive = true) }
        ui.onNodeWithText("Demonstração · dados fictícios · nenhuma escola conectada").assertIsDisplayed()
        ui.onNodeWithText("Reunião de equipe").performClick()
        ui.onNodeWithText("Exemplo de uma conversa breve com a equipe. Nenhum convite foi enviado.").assertIsDisplayed()
        ui.onNodeWithText("Fechar").performClick()
        ui.onNodeWithText("Minhas").performClick()
        ui.onNodeWithText("Calendário escolar").assertDoesNotExist()
        ui.onNodeWithTag("cajuz-agenda-body").performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.2f) }
        ui.onNodeWithText("Planejamento semanal").assertIsDisplayed()
        ui.onNodeWithText("Revisão de atividades").assertDoesNotExist()
    }
}
