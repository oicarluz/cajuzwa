package com.wa.beastclient.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    val destinations = conversationDestinations(labelIds, includeInstagram)
    val index = destinations.indexOf(current)
    // A deleted label must recover to a real view, never a phantom chip.
    return if (index < 0) ConversationDestination.Inbox else destinations.getOrNull(index + step)
}

private fun conversationDestinations(labelIds: List<String>, includeInstagram: Boolean) = listOf(
        ConversationDestination.Inbox,
        ConversationDestination.All,
        ConversationDestination.Communities,
        ConversationDestination.Groups
    ) + (if (includeInstagram) listOf(ConversationDestination.Instagram) else emptyList()) +
        labelIds.distinct().map { ConversationDestination.Label(it) }
internal fun conversationNavigationStep(
    current: ConversationDestination?,
    target: ConversationDestination,
    labelIds: List<String>,
    includeInstagram: Boolean,
): Int? {
    val destinations = conversationDestinations(labelIds, includeInstagram)
    return homeNavigationStep(destinations.indexOf(current), destinations.indexOf(target))
}

internal fun homeNavigationStep(current: Int, target: Int): Int? =
    if (current < 0 || target < 0 || current == target) null
    else if (target > current) 1 else -1

// Same spatial spring for bottom-tab taps and an incoming conversation list.
internal fun homeNavigationSpring() = spring<Float>()

internal fun conversationSlideSign(step: Int, leftToRight: Boolean): Float {
    require(step == -1 || step == 1)
    return if (leftToRight) step.toFloat() else -step.toFloat()
}

/** A request contains navigation state only, never an outgoing chat list or screenshot. */
internal class ConversationSwipe(val destination: ConversationDestination, val direction: Float)

@Composable
internal fun <T : Any> homeSectionSlideModifier(
    request: T?,
    direction: (T) -> Float,
    ready: Boolean,
    enabled: Boolean,
    onFinished: (T) -> Unit
): Modifier {
    if (request == null || !enabled) return Modifier
    val slide = remember(request) { Animatable(direction(request)) }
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

@Composable
internal fun conversationSlideModifier(
    request: ConversationSwipe?,
    ready: Boolean,
    enabled: Boolean,
    onFinished: (ConversationSwipe) -> Unit,
): Modifier = homeSectionSlideModifier(request, ConversationSwipe::direction, ready, enabled, onFinished)

/** Animates only the chip chrome: unchanged padding, text size, and touch bounds. */
@Composable
internal fun compactTabHighlight(
    selected: Boolean,
    accent: Color,
    outline: Color,
    reducedMotion: Boolean,
    squareSelected: Boolean = true,
): Modifier {
    val radius by animateDpAsState(
        if (selected && squareSelected) 12.dp else 20.dp,
        animationSpec = if (reducedMotion) snap() else spring(),
        label = "section.tab.radius",
    )
    val fill by animateColorAsState(
        if (selected) accent.copy(alpha = 0.18f) else accent.copy(alpha = 0f),
        animationSpec = if (reducedMotion) snap() else spring(),
        label = "section.tab.fill",
    )
    val border by animateColorAsState(
        if (selected) accent.copy(alpha = 0.55f) else outline,
        animationSpec = if (reducedMotion) snap() else spring(),
        label = "section.tab.border",
    )
    val shape = RoundedCornerShape(radius)
    return Modifier.clip(shape).background(fill).border(1.dp, border, shape)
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
