package com.wa.beastclient.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** The fixed views come first, followed by existing labels in their saved order. */
internal sealed interface ConversationDestination {
    data object Inbox : ConversationDestination
    data object All : ConversationDestination
    data object Communities : ConversationDestination
    data object Groups : ConversationDestination
    data object Instagram : ConversationDestination
    data class Label(val id: String) : ConversationDestination
}

internal fun conversationDestination(
    communitiesOpen: Boolean,
    selectedLabelId: String?,
    allSelected: Boolean,
    inboxSelected: Boolean,
    groupsSelected: Boolean = false
): ConversationDestination? = when {
    communitiesOpen -> ConversationDestination.Communities
    selectedLabelId != null -> ConversationDestination.Label(selectedLabelId)
    groupsSelected -> ConversationDestination.Groups
    allSelected -> ConversationDestination.All
    inboxSelected -> ConversationDestination.Inbox
    else -> null // The overflow filters remain separate from swipe destinations.
}

internal fun conversationSwipeTarget(
    current: ConversationDestination?,
    labelIds: List<String>,
    step: Int,
    includeInstagram: Boolean = false
): ConversationDestination? {
    if (step != -1 && step != 1) return null
    val destinations = listOf(
        ConversationDestination.Inbox,
        ConversationDestination.All,
        ConversationDestination.Communities,
        ConversationDestination.Groups
    ) + (if (includeInstagram) listOf(ConversationDestination.Instagram) else emptyList()) +
        labelIds.distinct().map { ConversationDestination.Label(it) }
    val index = destinations.indexOf(current)
    // If a label disappears during sync, recover to a real view, never a phantom chip.
    return if (index < 0) ConversationDestination.Inbox else destinations.getOrNull(index + step)
}

// Same spatial spring for bottom-tab taps and an incoming conversation list.
internal fun homeNavigationSpring() = spring<Float>()

internal fun conversationSlideSign(step: Int, leftToRight: Boolean): Float {
    require(step == -1 || step == 1)
    return if (leftToRight) step.toFloat() else -step.toFloat()
}

/** A request contains navigation state only, never an outgoing chat list or screenshot. */
internal class ConversationSwipe(val destination: ConversationDestination, val direction: Float)

@Composable
internal fun conversationSlideModifier(
    request: ConversationSwipe?,
    ready: Boolean,
    enabled: Boolean,
    onFinished: (ConversationSwipe) -> Unit
): Modifier {
    if (request == null || !enabled) return Modifier
    val slide = remember(request) { Animatable(request.direction) }
    val latestOnFinished by rememberUpdatedState(onFinished)
    LaunchedEffect(request, ready) {
        if (ready) {
            slide.animateTo(0f, homeNavigationSpring())
            latestOnFinished(request)
        }
    }
    return if (ready) Modifier.graphicsLayer {
        translationX = size.width * slide.value
    } else Modifier
}

/** Scoped to the list body so a drag of the label strip only scrolls that strip. */
@Composable
internal fun Modifier.swipeHomeSections(enabled: Boolean, onStep: (Int) -> Unit): Modifier {
    val latestOnStep by rememberUpdatedState(onStep)
    val leftToRight = LocalLayoutDirection.current == LayoutDirection.Ltr
    if (!enabled) return this
    return pointerInput(leftToRight) {
        val edge = 24.dp.toPx()
        val threshold = 52.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // Do not consume an edge gesture; Android Back gets the entire edge.
            if (down.position.x !in edge..(size.width - edge)) return@awaitEachGesture
            var distance = 0f
            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
                distance = overSlop
                change.consume()
            } ?: return@awaitEachGesture
            val completed = horizontalDrag(drag.id) { change ->
                distance += change.positionChange().x
                change.consume()
            }
            if (completed && kotlin.math.abs(distance) >= threshold) {
                latestOnStep(if ((distance < 0f) == leftToRight) 1 else -1)
            }
        }
    }
}
