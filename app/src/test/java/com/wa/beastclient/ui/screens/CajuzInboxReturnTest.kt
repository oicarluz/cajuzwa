package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.wa.beastclient.core.service.BridgeStatus
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.ui.HomeFilterChip
import com.wa.beastclient.ui.filterHomeThreads
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzInboxReturnTest {
    @get:Rule val ui = createComposeRule()

    private val connected = BridgeStatus(engineReady = true, isLoggedIn = true, connectionState = "CONNECTED")

    @Test fun emptyInboxShowsCaughtUpOnlyAfterCurrentSnapshotAndSync() {
        assertEquals(CajuzInboxEmpty.LOADING, resolveCajuzInboxEmpty(connected, loaded = false, failed = false, hasCachedThreads = true))
        assertEquals(CajuzInboxEmpty.LOADING, resolveCajuzInboxEmpty(connected, loaded = true, failed = false, hasCachedThreads = false))
        assertEquals(CajuzInboxEmpty.LOADING, resolveCajuzInboxEmpty(connected.copy(isSyncing = true), loaded = true, failed = false, hasCachedThreads = true))
        assertEquals(CajuzInboxEmpty.WAITING, resolveCajuzInboxEmpty(connected.copy(connectionState = "OFFLINE_PAUSED"), loaded = true, failed = false, hasCachedThreads = true))
        assertEquals(CajuzInboxEmpty.FAILED, resolveCajuzInboxEmpty(connected.copy(historySyncFailed = true), loaded = true, failed = false, hasCachedThreads = true))
        assertEquals(CajuzInboxEmpty.FAILED, resolveCajuzInboxEmpty(connected, loaded = false, failed = true, hasCachedThreads = false))
        assertEquals(CajuzInboxEmpty.CAUGHT_UP, resolveCajuzInboxEmpty(connected.copy(historySyncCommitted = true), loaded = true, failed = false, hasCachedThreads = false))
        assertEquals(CajuzInboxEmpty.CAUGHT_UP, resolveCajuzInboxEmpty(connected, loaded = true, failed = false, hasCachedThreads = true))
    }

    @Test fun compactInboxStateOffersVerTodasWithoutTreatingLoadingOrErrorAsEmpty() {
        val stage = mutableStateOf(CajuzInboxEmpty.LOADING)
        var navigated = false
        ui.setContent { CajuzInboxEmptyContent(stage.value, onShowAll = { navigated = true }) }
        ui.onNodeWithText("Tudo em dia").assertDoesNotExist()
        ui.onNodeWithText("Ver todas").assertDoesNotExist()
        ui.runOnIdle { stage.value = CajuzInboxEmpty.FAILED }
        ui.onNodeWithText("Não foi possível sincronizar a Entrada.").assertExists()
        ui.onNodeWithText("Ver todas").assertDoesNotExist()
        ui.runOnIdle { stage.value = CajuzInboxEmpty.CAUGHT_UP }
        ui.onNodeWithText("Tudo em dia").assertExists()
        ui.onNodeWithText("Ver todas").performClick()
        ui.runOnIdle { assertEquals(true, navigated) }
    }

    @Test fun unreadWithoutLabelsAppearsButLockedAliasesNeverDo() {
        val unread = ChatEntity("101@s.whatsapp.net", "Sem etiqueta", unreadCount = 1, lastMessageId = "msg-unread", lastMessageTimestamp = 1000L, lastMessagePreview = "Mensagem")
        val locked = ChatEntity("102@s.whatsapp.net", "Trancada", unreadCount = 1, isLocked = true, lastMessageId = "msg-locked", lastMessageTimestamp = 1000L, lastMessagePreview = "Mensagem")
        val alias = ChatEntity("718@lid", "Alias", unreadCount = 2, lastMessageId = "msg-alias", lastMessageTimestamp = 1000L, lastMessagePreview = "Mensagem")
        val read = ChatEntity("103@s.whatsapp.net", "Lida", unreadCount = 0, lastMessageId = "msg-read", lastMessageTimestamp = 1000L, lastMessagePreview = "Mensagem")
        val actual = filterHomeThreads(
            listOf(unread, locked, alias, read), HomeFilterChip.INBOX, "", hideLocked = false,
            lidToPn = mapOf("718@lid" to locked.jid)
        )
        assertEquals(listOf(unread), actual)
    }
}
