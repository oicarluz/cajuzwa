package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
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

    @Test fun disconnectedDraftIsExplicitlyLocal() {
        ui.setContent {
            CajuzNoteSaveDialog("Rascunho", "Assunto", save = { _, _, _ -> true },
                onClose = {}, onSaved = {}, localOnly = true, displayInDialog = false)
        }
        ui.onNodeWithText("Salvar no aparelho").assertIsDisplayed()
        ui.onNodeWithText("Salvar no Cajuz").assertDoesNotExist()
    }
}
