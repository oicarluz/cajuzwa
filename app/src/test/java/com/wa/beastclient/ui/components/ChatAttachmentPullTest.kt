package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class AttachmentPullTrackerTest {
    @Test fun acceptsOnlyDeliberateUpwardsPullAtEnd() {
        val tracker = AttachmentPullTracker(true, 8f, 104f)
        assertEquals(0f, tracker.update(0f, -4f, 1, true), 0f)
        val first = tracker.update(0f, -50f, 1, true)
        val second = tracker.update(0f, -150f, 1, true)
        assertTrue(second > first && second < 1f)
        assertFalse(tracker.shouldOpen(100, true))
        assertTrue(tracker.shouldOpen(300, true))
        tracker.update(0f, -40f, 1, true)
        assertFalse(tracker.shouldOpen(300, true))
    }
    @Test fun rejectsEarlierHistoryHorizontalDownwardsMultitouchAndLeavingEnd() {
        listOf(
            AttachmentPullTracker(false, 8f, 104f).apply { update(0f, -180f, 1, true) },
            AttachmentPullTracker(true, 8f, 104f).apply { update(100f, -12f, 1, true); update(0f, -180f, 1, true) },
            AttachmentPullTracker(true, 8f, 104f).apply { update(0f, 30f, 1, true); update(0f, -180f, 1, true) },
            AttachmentPullTracker(true, 8f, 104f).apply { update(0f, -180f, 2, true) },
            AttachmentPullTracker(true, 8f, 104f).apply { update(0f, -180f, 1, false) }
        ).forEach { assertFalse(it.shouldOpen(500, true)) }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h760dp-mdpi")
class ChatAttachmentPullTest {
    @get:Rule val compose = createComposeRule()

    private fun viewport(index: Int, enabled: Boolean, open: () -> Unit): LazyListState {
        val state = LazyListState(firstVisibleItemIndex = index)
        compose.setContent {
            LazyColumn(state = state, reverseLayout = true,
                modifier = Modifier.fillMaxWidth().height(400.dp).testTag("conversation")
                    .cajuzAttachmentPull(enabled, state, open)) {
                items(20) { Box(Modifier.fillMaxWidth().height(64.dp)) }
            }
        }
        compose.waitForIdle()
        return state
    }

    @Test fun shortPullAndHorizontalSwipeDoNotOpenThenDeliberatePullDoes() {
        var opens = 0
        val state = viewport(0, true) { opens++ }
        assertFalse(state.canScrollBackward)
        compose.onNodeWithTag("conversation").performTouchInput {
            swipe(Offset(center.x, center.y), Offset(center.x, center.y - 36f), 500L)
        }
        compose.runOnIdle { assertEquals(0, opens) }
        compose.onNodeWithTag("conversation").performTouchInput {
            swipe(Offset(center.x - 90f, center.y), Offset(center.x + 90f, center.y), 500L)
        }
        compose.runOnIdle { assertEquals(0, opens) }
        compose.onNodeWithTag("conversation").performTouchInput {
            swipe(Offset(center.x, bottom - 30f), Offset(center.x, top + 30f), 600L)
        }
        compose.runOnIdle { assertEquals(1, opens) }
    }

    @Test fun reachingEndFromHistoryDoesNotOpenOnSameSwipe() {
        var opens = 0
        viewport(3, true) { opens++ }
        compose.onNodeWithTag("conversation").performTouchInput {
            swipe(Offset(center.x, bottom - 30f), Offset(center.x, top + 30f), 650L)
        }
        compose.runOnIdle { assertEquals(0, opens) }
    }

    @Test fun disabledGestureNeverOpens() {
        var opens = 0
        viewport(0, false) { opens++ }
        compose.onNodeWithTag("conversation").performTouchInput {
            swipe(Offset(center.x, bottom - 30f), Offset(center.x, top + 30f), 650L)
        }
        compose.runOnIdle { assertEquals(0, opens) }
    }
}
