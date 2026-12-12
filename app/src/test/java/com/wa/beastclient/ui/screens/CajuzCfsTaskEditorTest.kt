package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.wa.beastclient.domain.cfs.CfsError
import com.wa.beastclient.domain.cfs.CfsResult
import com.wa.beastclient.domain.cfs.CfsTask
import com.wa.beastclient.domain.cfs.CfsTaskDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzCfsTaskEditorTest {
    @get:Rule val ui = createComposeRule()

    @Test fun selectedTextIsReviewedAndRetryUsesTheSameCreationKey() {
        val submissions = mutableListOf<CfsTaskDraft>()
        val created = mutableListOf<CfsTask>()
        ui.setContent {
            CajuzCfsTaskEditorContent(
                listPeople = { CfsResult.Ok(emptyList()) },
                createTask = { draft ->
                    submissions += draft
                    if (submissions.size == 1) CfsResult.Error(CfsError.NETWORK)
                    else CfsResult.Ok(CfsTask(1L, draft.title, "open", null, null))
                },
                initialBody = "Confira as fotos da feira",
                onDismiss = {},
                onCreated = { created += it },
                displayInDialog = false,
            )
        }
        ui.onNodeWithText("Nova tarefa").assertIsDisplayed()
        ui.runOnIdle { assertTrue(submissions.isEmpty()) }
        ui.onNodeWithTag("cajuz-cfs-task-description").performTextReplacement("Enviar só esta parte")
        ui.onNodeWithText("Enviar ao CFS").performClick()
        ui.waitForIdle()
        ui.onNodeWithText("Tentar novamente").performClick()
        ui.runOnIdle {
            assertEquals(2, submissions.size)
            assertEquals("Enviar só esta parte", submissions.first().description)
            assertEquals(submissions.first().clientKey, submissions.last().clientKey)
            assertEquals(1L, created.single().id)
        }
    }
}
