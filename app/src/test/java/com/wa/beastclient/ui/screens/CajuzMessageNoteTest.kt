package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.wa.beastclient.domain.google.DriveNoteStyle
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

    @Test fun selectedMessageOpensTheSharedEditorAndSavesWithNoteStyle() {
        val opened = mutableStateOf(true)
        var captured: Triple<String, String, DriveNoteStyle>? = null
        ui.setContent {
            if (opened.value) CapturedMessageNoteEditor("Primeira linha\nSegunda linha", onClose = { opened.value = false },
                save = { _, title, body, style -> captured = Triple(title, body, style); true })
        }
        ui.onNodeWithContentDescription("Título").assertTextContains("Primeira linha")
        ui.onNodeWithContentDescription("Nota").assertTextContains("Segunda linha", substring = true)
        ui.onNodeWithText("Salvar no aparelho").assertDoesNotExist()
        ui.onNodeWithText("Esta anotação será salva apenas neste aparelho.").assertDoesNotExist()
        ui.onNodeWithContentDescription("Salvar e voltar").assertIsDisplayed()
        ui.onNodeWithContentDescription("Título").performTextReplacement("Projeto")
        ui.onNodeWithContentDescription("Salvar e voltar").performClick()
        ui.waitUntil { captured != null }
        assertEquals(Triple("Projeto", "Primeira linha\nSegunda linha", DriveNoteStyle()), captured)
        ui.waitUntil { !opened.value }
    }

    @Test fun failedSaveStaysInSharedEditorWithOriginalBodyForRetry() {
        val opened = mutableStateOf(true)
        var attempts = 0
        val ids = mutableListOf<String>()
        ui.setContent {
            if (opened.value) CapturedMessageNoteEditor("Rascunho", onClose = { opened.value = false },
                save = { id, _, _, _ -> ids += id; ++attempts > 1 })
        }
        ui.onNodeWithContentDescription("Salvar e voltar").performClick()
        ui.waitUntil { attempts == 1 }
        ui.onNodeWithContentDescription("Nota").assertTextContains("Rascunho")
        assertTrue(opened.value)
        ui.onNodeWithContentDescription("Salvar e voltar").performClick()
        ui.waitUntil { !opened.value }
        assertEquals(2, attempts)
        assertEquals(ids[0], ids[1])
    }

    @Test fun discardingCapturedMessageDoesNotSave() {
        var saves = 0
        val opened = mutableStateOf(true)
        ui.setContent {
            if (opened.value) CapturedMessageNoteEditor("Rascunho", onClose = { opened.value = false },
                save = { _, _, _, _ -> saves++; true })
        }
        ui.onNodeWithContentDescription("Excluir nota").performClick()
        ui.waitForIdle()
        assertFalse(opened.value)
        assertEquals(0, saves)
    }
}
