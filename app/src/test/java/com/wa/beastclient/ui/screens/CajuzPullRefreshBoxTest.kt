package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class CajuzPullRefreshBoxTest {
    @get:Rule val ui = createComposeRule()

    @Test fun pullsOnAnEmptyColumnWithoutARefreshButton() = checkPull(true)

    @Test fun canBlockARefreshWhileSaving() = checkPull(false)

    private fun checkPull(allowed: Boolean) {
        var calls = 0
        ui.setContent {
            CajuzPullRefreshBox(false, allowed, { calls++ }, Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize().testTag("pull-list")) {
                    item { Text("Nenhuma tarefa nesta coluna.") }
                }
            }
        }
        ui.onNodeWithTag("pull-list").performTouchInput { swipeDown() }
        ui.runOnIdle { assertEquals(if (allowed) 1 else 0, calls) }
    }
}
