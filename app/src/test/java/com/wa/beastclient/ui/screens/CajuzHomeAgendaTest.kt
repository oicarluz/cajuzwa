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
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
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
import org.junit.Assert.assertEquals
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
    @Test fun instagramNativeParserRejectsWrongThreadAndFiltersMalformedIds() {
        fun obj(value: String) = kotlinx.serialization.json.Json.parseToJsonElement(value)
            as kotlinx.serialization.json.JsonObject
        val inbox = parseCajuzIgInbox(obj("""
            {"viewer":{"pk":"9"},"inbox":{"threads":[
              {"thread_id":"not-an-id","thread_title":"Invalid"},
              {"thread_id":"123","thread_title":"Teste","last_activity_at":101,"read_state":1,
               "items":[{"item_id":"101","timestamp":101,"text":"Olá"}]}
            ]}}
        """.trimIndent()))
        assertEquals("9", inbox?.viewer)
        assertEquals(listOf("123"), inbox?.threads?.map { it.id })
        assertEquals("Olá", inbox?.threads?.single()?.preview)
        val thread = obj("""{"thread":{"thread_id":"123","items":[
          {"item_id":"2","timestamp":102,"text":"Segundo"},
          {"item_id":"1","timestamp":101,"text":"Primeiro"}
        ]}}""")
        assertNull(parseCajuzIgThread(thread, "999"))
        assertEquals(listOf("Primeiro", "Segundo"), parseCajuzIgThread(thread, "123")?.map { it.text })
    }

    @Test fun instagramIsSeparateFromWhatsappLabelsAndUsesOnlyHttpsInstagramOrigins() {
        val ig = ConversationDestination.Instagram
        val ids = listOf("123")
        assertEquals(ig, conversationSwipeTarget(ConversationDestination.Groups, ids, 1, includeInstagram = true))
        assertEquals(ConversationDestination.Label("123"), conversationSwipeTarget(ig, ids, 1, includeInstagram = true))
        assertEquals(ConversationDestination.Label("123"), conversationSwipeTarget(ConversationDestination.Groups, ids, 1))
        org.junit.Assert.assertTrue(isCajuzInstagramPage("https://www.instagram.com/direct/inbox/"))
        for (bad in listOf("http://www.instagram.com", "https://www.instagram.com.evil.example", "https://www.instagram.com@evil.example", "javascript:void(0)", "https://www.instagram.com:444")) {
            org.junit.Assert.assertFalse(bad, isCajuzInstagramPage(bad))
        }
    }

    @get:Rule val ui = createComposeRule()

    @Test fun chipTapDirectionMatchesSwipeOrderIncludingOptionalTabs() {
        val group = ConversationDestination.Groups
        val instagram = ConversationDestination.Instagram
        val firstLabel = ConversationDestination.Label("a")
        val ids = listOf("a", "b")
        assertEquals(1, conversationNavigationStep(group, firstLabel, ids, true))
        assertEquals(-1, conversationNavigationStep(firstLabel, instagram, ids, true))
        assertNull(conversationNavigationStep(firstLabel, instagram, ids, false))
        assertNull(conversationNavigationStep(firstLabel, firstLabel, ids, true))
        assertNull(conversationNavigationStep(null, firstLabel, ids, true))
        assertEquals(1, homeNavigationStep(0, 3))
        assertEquals(-1, homeNavigationStep(3, 1))
    }

    @Test fun conversationSwipeSlideUsesReadingDirection() {
        assertEquals(1f, conversationSlideSign(1, leftToRight = true))
        assertEquals(-1f, conversationSlideSign(-1, leftToRight = true))
        assertEquals(-1f, conversationSlideSign(1, leftToRight = false))
        assertEquals(1f, conversationSlideSign(-1, leftToRight = false))
    }

    @Test fun disabledSlideKeepsIncomingListAndChromeInPlace() {
        ui.setContent {
            val request = remember { ConversationSwipe(ConversationDestination.All, 1f) }
            val motion = conversationSlideModifier(request, ready = true, enabled = false) {
                error("Reduced motion should not start an animation")
            }
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(42.dp).testTag("chip-header"))
                Box(Modifier.fillMaxWidth().height(180.dp).then(motion).testTag("incoming-list"))
            }
        }
        val header = ui.onNodeWithTag("chip-header").getBoundsInRoot()
        val rows = ui.onNodeWithTag("incoming-list").getBoundsInRoot()
        assertEquals(header.left, rows.left)
        assertEquals(header.right, rows.right)
        assertEquals(header.bottom, rows.top)
    }

    @Test fun readyConversationSlideFinishesWithoutMovingChipHeader() {
        var finished = false
        ui.setContent {
            val request = remember { ConversationSwipe(ConversationDestination.All, -1f) }
            val motion = conversationSlideModifier(request, ready = true, enabled = true) { finished = true }
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(42.dp).testTag("stable-header"))
                Box(Modifier.fillMaxWidth().height(180.dp).then(motion).testTag("sliding-list"))
            }
        }
        ui.mainClock.advanceTimeBy(1000)
        ui.runOnIdle { assertTrue(finished) }
        assertEquals(ui.onNodeWithTag("stable-header").getBoundsInRoot().left,
            ui.onNodeWithTag("sliding-list").getBoundsInRoot().left)
    }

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


    @Test fun newConversationIsInOverflowNotBesideLabels() {
        var opened = false
        ui.setContent {
            CajuzConversationHeader(actions = listOf(CajuzConversationAction("Nova conversa") { opened = true })) { modifier ->
                Box(modifier)
            }
        }
        ui.onNodeWithTag("cajuz-new-conversation").assertDoesNotExist()
        ui.onNodeWithText("Nova conversa").assertDoesNotExist()
        ui.onNodeWithTag("cajuz-conversation-overflow").performClick()
        ui.onNodeWithText("Nova conversa").performClick()
        assertTrue(opened)
    }

    @Test fun oneFixedMenuAndAllLabelsCanBeReachedWithoutSwipingBottomBar() {
        val labels = (1..18).map { ChatList("label-$it", "Etiqueta $it", emptyList()) }
        var invoked = ""
        ui.setContent {
            var active by remember { mutableStateOf<ConversationDestination>(ConversationDestination.Inbox) }
            Column(Modifier.fillMaxSize()) {
                CajuzConversationHeader(listOf(
                    CajuzConversationAction("Arquivadas") { invoked = "arquivadas" },
                    CajuzConversationAction("Gerenciar etiquetas") { invoked = "etiquetas" },
                )) { modifier ->
                    CajuzConversationTabs(active, labels, emptyMap(), Color.Green, true,
                        onSelect = { active = it }, onEditLabel = {}, modifier = modifier)
                }
                Box(Modifier.fillMaxWidth().height(260.dp).testTag("chat-body").swipeHomeSections(true) { step ->
                    conversationSwipeTarget(active, labels.map { it.id }, step)?.let { active = it }
                })
            }
        }
        ui.onNodeWithText("Entrada").assertIsSelected()
        val strip = ui.onNodeWithTag("cajuz-label-strip")
        val entrada = ui.onNodeWithText("Entrada").getBoundsInRoot()
        val todas = ui.onNodeWithText("Todas").getBoundsInRoot()
        val menu = ui.onNodeWithTag("cajuz-conversation-overflow")
        val menuBefore = menu.getBoundsInRoot()
        assertEquals(entrada.top, todas.top)
        assertTrue(strip.getBoundsInRoot().let { it.bottom - it.top } <= 52.dp)
        assertTrue(entrada.right - entrada.left < 118.dp)
        ui.onNodeWithTag("chat-body").performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.2f) }
        ui.onNodeWithText("Todas").assertIsSelected()
        ui.onNodeWithTag("chat-body").performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.2f) }
        ui.onNodeWithText("Comunidades").assertIsSelected()
        ui.onNodeWithTag("chat-body").performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.2f) }
        ui.onNodeWithText("Grupos").assertIsSelected()
        strip.performScrollToNode(hasText("Comunidades"))
        ui.onNodeWithText("Comunidades").performClick().assertIsSelected()
        strip.performScrollToNode(hasText("Grupos"))
        ui.onNodeWithText("Grupos").performClick().assertIsSelected()
        ui.onNodeWithTag("cajuz-label-strip").performScrollToNode(hasText("Etiqueta 18"))
        ui.onNodeWithText("Etiqueta 18").performClick().assertIsSelected()
        assertEquals(menuBefore, menu.getBoundsInRoot())
        menu.performClick()
        ui.onNodeWithText("Arquivadas").assertIsDisplayed()
        ui.onNodeWithText("Gerenciar etiquetas").performClick()
        ui.runOnIdle { assertEquals("etiquetas", invoked) }
        ui.onNodeWithTag("chat-body").performTouchInput { swipeRight(startX = width * 0.2f, endX = width * 0.8f) }
        ui.onNodeWithText("Etiqueta 17").assertIsSelected()
        strip.performScrollToNode(hasText("Entrada"))
        ui.onNodeWithText("Entrada").performClick().assertIsSelected()
    }


}
