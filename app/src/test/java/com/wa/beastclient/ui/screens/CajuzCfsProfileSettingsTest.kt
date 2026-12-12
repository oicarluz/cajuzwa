package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzCfsProfileSettingsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun embeddedDisconnectedPageOpensAndCancelsEmptyConnectionForm() {
        ui.setContent {
            CajuzCfsProfileSettings(
                accountScope = "profile-cfs-fixture",
                accountGeneration = 1,
                embedded = true,
            )
        }

        ui.onNodeWithTag("cajuz-cfs-profile-settings").assertIsDisplayed()
        ui.onNodeWithText("CAJUZ for Schools · Tarefas").assertDoesNotExist()
        ui.onNodeWithText("Desconectar CFS").assertDoesNotExist()
        ui.onNodeWithText("Conectar ao CAJUZ for Schools").performClick()

        ui.onNodeWithText("Endereço do site (HTTPS)").assertIsDisplayed()
        ui.onNodeWithText("Usuário do WordPress").assertIsDisplayed()
        ui.onNodeWithText("Senha de aplicativo").assertIsDisplayed()
        ui.onNodeWithText("Testar e salvar").assertIsNotEnabled()

        ui.onNodeWithText("Cancelar").performClick()
        ui.onNodeWithText("Endereço do site (HTTPS)").assertDoesNotExist()
        ui.onNodeWithText("Conectar ao CAJUZ for Schools").assertIsDisplayed()
    }
}
