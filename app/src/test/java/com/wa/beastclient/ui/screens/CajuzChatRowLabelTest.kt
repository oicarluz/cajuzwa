package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.domain.appearance.HomeAppearanceConfig
import com.wa.beastclient.domain.appearance.withCajuzDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzChatRowLabelTest {
    @get:Rule val ui = createComposeRule()

    @Test fun membershipFollowsAliasAndPrefersCurrentLabel() {
        val alias = "42@lid"
        val canonical = "123@s.whatsapp.net"
        val first = ChatList("a", "Ciclo", listOf(alias))
        val second = ChatList("b", "Escola", listOf(canonical))
        val aliases = mapOf(alias to canonical)
        assertEquals(first, chatPreviewLabels(listOf(first, second), aliases)[canonical])
        assertEquals(second, chatPreviewLabels(listOf(first, second), aliases, "b")[canonical])
        assertFalse(chatPreviewLabels(listOf(first, second), aliases).containsKey("other"))
        assertEquals("Ciclo", chatPreviewLabels(listOf(first.copy(chatJids = listOf("42:7@lid"))), aliases)[canonical]?.name)
    }

    @Test fun badgePrecedesPreviewWithoutAddingARowAndIsNotShownForLockedChat() {
        val label = ChatList("a", "Ciclo", emptyList())
        ui.setContent {
            Column(Modifier.width(330.dp)) {
                ChatListRow(ChatEntity(jid = "1@s.whatsapp.net", name = "Pessoa", lastMessagePreview = "Olá, tudo bem?"),
                    reducedMotion = true, previewLabel = label, onAvatarClick = {}, onRowClick = {})
                ChatListRow(ChatEntity(jid = "2@s.whatsapp.net", name = "Outra", lastMessagePreview = "Protegida", isLocked = true),
                    reducedMotion = true, previewLabel = label, onAvatarClick = {}, onRowClick = {})
            }
        }
        val badge = ui.onNodeWithTag("cajuz-chat-preview-label", useUnmergedTree = true)
        badge.assertIsDisplayed()
        val chip = badge.getBoundsInRoot()
        val message = ui.onNodeWithText("Olá, tudo bem?", useUnmergedTree = true).getBoundsInRoot()
        val name = ui.onNodeWithText("Pessoa", useUnmergedTree = true).getBoundsInRoot()
        assertTrue(chip.right <= message.left)
        assertTrue(name.bottom <= chip.bottom && chip.top <= message.bottom && message.top <= chip.bottom)
        assertTrue((chip.bottom - chip.top) <= (message.bottom - message.top) + 2.dp)
    }

    @Test fun comfortableRowsDoNotReserveHeightForAnUnusedPreviewLine() {
        val appearance = HomeAppearanceConfig().withCajuzDefaults()
        ui.setContent {
            Column(Modifier.width(330.dp)) {
                Column(Modifier.testTag("short-chat-row")) {
                    ChatListRow(ChatEntity(jid = "1555@s.whatsapp.net", name = "Ana", lastMessagePreview = "Oi"),
                        homeAppearance = appearance, reducedMotion = true, onAvatarClick = {}, onRowClick = {})
                }
                Column(Modifier.testTag("long-chat-row")) {
                    ChatListRow(ChatEntity(jid = "1556@s.whatsapp.net", name = "Bia",
                        lastMessagePreview = "Uma mensagem longa para verificar a quebra de linha sem reservar espaço quando a prévia é curta.".repeat(2)),
                        homeAppearance = appearance, reducedMotion = true, onAvatarClick = {}, onRowClick = {})
                }
            }
        }
        val small = ui.onNodeWithTag("short-chat-row").getBoundsInRoot().let { it.bottom - it.top }
        val large = ui.onNodeWithTag("long-chat-row").getBoundsInRoot().let { it.bottom - it.top }
        assertTrue("Short row: $small", small >= 48.dp && small <= 72.dp)
        assertTrue("Two-line row: $large", large >= small && large <= 84.dp)
    }

    @Test fun visibleRowGetsItsRemoteLabelAfterTheLidMappingArrives() {
        val label = ChatList("wa-label", "CICLO", listOf("8300341@lid"))
        val chat = ChatEntity(jid = "8410689@s.whatsapp.net", name = "Contato", lastMessagePreview = "Mensagem")
        val context = ApplicationProvider.getApplicationContext<Application>()
        ui.setContent {
            val aliases by WaRealtimeService.chatLabelAliases.collectAsStateWithLifecycle()
            val badge = chatPreviewLabels(listOf(label), aliases)[canonicalChatLabelJid(chat.jid, aliases)]
            ChatListRow(
                chat, reducedMotion = true, previewLabel = badge,
                onAvatarClick = {}, onRowClick = {},
            )
        }
        ui.onNodeWithTag("cajuz-chat-preview-label", useUnmergedTree = true).assertDoesNotExist()
        ui.runOnIdle { WaRealtimeService.rememberAndPersistAlias(context, "8300341@lid", chat.jid) }
        ui.onNodeWithText("CICLO", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun protectedChipRequestsPinWithoutChangingPublicTab() {
        var pinRequests = 0
        var selectionRequests = 0
        ui.setContent {
            CajuzConversationTabs(ConversationDestination.Inbox, emptyList(), emptyMap(), Color.Green, true,
                onSelect = { selectionRequests++ }, onEditLabel = {}, onOpenLocked = { pinRequests++ })
        }
        ui.onNodeWithTag("cajuz-label-strip").performScrollToNode(hasTestTag("cajuz-locked-folder"))
        ui.onNodeWithTag("cajuz-locked-folder").performClick()
        ui.runOnIdle {
            assertEquals(1, pinRequests)
            assertEquals(0, selectionRequests)
        }
    }
}
