package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.wa.beastclient.data.db.ChatEntity
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzProfileIntegrationLinksTest {
    @get:Rule val ui = createComposeRule()

    @Test fun nativeProfileRowsOpenTheCorrectSettingsAndRespectSearchFiltering() {
        var selection = ""
        var showCalendar by mutableStateOf(true)
        ui.setContent {
            CajuzProfileIntegrationLinks(
                showAgenda = showCalendar,
                onAgenda = { selection = "agenda" },
                onTasks = { selection = "tasks" },
            )
        }
        ui.onNodeWithText("Integrações").assertExists()
        ui.onNodeWithText("Etiquetas do WhatsApp").assertDoesNotExist()
        ui.onNodeWithText("Gerenciar etiquetas").assertDoesNotExist()
        ui.onNodeWithText("Agenda").performClick()
        ui.runOnIdle { assertEquals("agenda", selection); showCalendar = false }
        ui.onNodeWithText("Agenda").assertDoesNotExist()
        ui.onNodeWithText("Tarefas").performClick()
        ui.runOnIdle { assertEquals("tasks", selection) }
    }

    @Test fun communityHeadersExpandByIdentityAndNeverListStandaloneGroups() {
        val parentA = ChatEntity("a@g.us", "Comunidade A", isGroup = true, isCommunityParent = true)
        val parentB = ChatEntity("b@g.us", "Comunidade B", isGroup = true, isCommunityParent = true)
        val childA = ChatEntity("a1@g.us", "Grupo A", isGroup = true, parentGroupJid = parentA.jid)
        val childB = ChatEntity("b1@g.us", "Grupo B", isGroup = true, parentGroupJid = parentB.jid)
        val locked = ChatEntity("b2@g.us", "Protegido", isGroup = true, parentGroupJid = parentB.jid, isLocked = true)
        val loose = ChatEntity("c@g.us", "Grupo avulso", isGroup = true)
        var rows by mutableStateOf(listOf(parentA, parentB, childA, childB, locked, loose))
        var expanded by mutableStateOf(emptyList<String>())
        var opened = ""
        ui.setContent {
            CommunitiesTab(
                allChats = visibleCajuzCommunityChats(rows, emptySet()),
                chatLists = emptyList(),
                listState = rememberLazyListState(),
                expandedCommunityJids = expanded,
                onToggleCommunity = { jid -> expanded = if (jid in expanded) expanded - jid else expanded + jid },
                onOpenGroup = { opened = it.jid },
            )
        }
        ui.onNodeWithText("Grupo A").assertDoesNotExist()
        ui.onNodeWithText("Comunidade A").performClick()
        ui.onNodeWithText("Grupo A").assertExists()
        ui.onNodeWithText("Grupo B").assertDoesNotExist()
        ui.onNodeWithText("Grupo avulso").assertDoesNotExist()
        ui.onNodeWithText("Grupo A").performClick()
        ui.runOnIdle {
            assertEquals(childA.jid, opened)
            rows = rows.map { if (it.jid == parentB.jid) it.copy(lastMessageTimestamp = 99) else it }
        }
        ui.onNodeWithText("Grupo A").assertExists()
        ui.onNodeWithText("Comunidade B").performClick()
        ui.onNodeWithText("Grupo B").assertExists()
        ui.onNodeWithText("Protegido").assertDoesNotExist()
        ui.onNodeWithText("Comunidade A").performClick()
        ui.onNodeWithText("Grupo A").assertDoesNotExist()
    }
}
