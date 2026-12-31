package com.wa.beastclient.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Track only a new deliberate drag that starts at the newest, reverse-layout edge. */
internal class AttachmentPullTracker(
    private val startedAtEnd: Boolean,
    private val touchSlop: Float,
    private val threshold: Float
) {
    private var rejected = !startedAtEnd
    private var vertical = false
    private var pull = 0f

    fun update(dx: Float, dy: Float, pointers: Int, stillAtEnd: Boolean): Float {
        if (rejected) return 0f
        if (pointers > 1 || !stillAtEnd) {
            rejected = true
            return 0f
        }
        if (!vertical) {
            if (abs(dx) < touchSlop && abs(dy) < touchSlop) return 0f
            if (dy >= 0f || -dy < abs(dx) * 1.4f) {
                rejected = true
                return 0f
            }
            vertical = true
        }
        if (abs(dx) > (-dy).coerceAtLeast(0f) * 0.8f + touchSlop || dy > touchSlop) {
            rejected = true
            return 0f
        }
        pull = (-dy - touchSlop).coerceAtLeast(0f)
        // Resistance increases with distance; never shift the viewport very far.
        return pull / (threshold + pull)
    }

    fun shouldOpen(elapsedMs: Long, atEnd: Boolean): Boolean =
        !rejected && vertical && atEnd && elapsedMs >= 180L && pull >= threshold
}

/**
 * Passive observation of the message viewport. No drag consumption: normal scrolling, tap,
 * reply swipes and native accessibility actions stay with the LazyColumn and its children.
 * A swipe that reaches the end mid-gesture cannot open the tray; start a fresh pull there.
 */
internal fun Modifier.cajuzAttachmentPull(
    enabled: Boolean,
    listState: LazyListState,
    onOpen: () -> Unit
): Modifier = composed {
    val open by rememberUpdatedState(onOpen)
    val density = LocalDensity.current
    val maxShift = with(density) { 38.dp.toPx() }
    val threshold = with(density) { 104.dp.toPx() }
    var shift by remember(listState) { mutableFloatStateOf(0f) }
    var pulling by remember(listState) { mutableStateOf(false) }
    val animatedShift by animateFloatAsState(
        targetValue = shift,
        animationSpec = if (pulling) snap() else spring(dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow),
        label = "attachment_edge_pull"
    )
    val gestures = if (enabled) Modifier.pointerInput(listState, threshold) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val tracker = AttachmentPullTracker(!listState.canScrollBackward && !listState.isScrollInProgress,
                viewConfiguration.touchSlop, threshold)
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val delta = change.position - down.position
                    val atEnd = !listState.canScrollBackward
                    val progress = tracker.update(delta.x, delta.y, event.changes.count { it.pressed }, atEnd)
                    pulling = progress > 0f
                    shift = -maxShift * progress
                    if (!change.pressed) {
                        if (tracker.shouldOpen(change.uptimeMillis - down.uptimeMillis, atEnd)) open()
                        break
                    }
                }
            } finally {
                pulling = false
                shift = 0f
            }
        }
    } else Modifier
    // Apply the visual offset before the rest of the message viewport, never to the composer.
    this.then(gestures).graphicsLayer { translationY = if (enabled) animatedShift else 0f }
}


/** Downwards reversal of the attachment-edge gesture. If the tray itself is scrollable,
 * let users scroll to its top first; only a fresh downward pull may dismiss it.
 * Ancestor observation leaves clicks, long presses and vertical scrolling intact. */
internal fun Modifier.cajuzAttachmentDismiss(
    scrollState: ScrollState,
    onDismiss: () -> Unit
): Modifier = composed {
    val dismiss by rememberUpdatedState(onDismiss)
    val density = LocalDensity.current
    val threshold = with(density) { 72.dp.toPx() }
    val maxShift = with(density) { 38.dp.toPx() }
    var shift by remember(scrollState) { mutableFloatStateOf(0f) }
    var pulling by remember(scrollState) { mutableStateOf(false) }
    val animatedShift by animateFloatAsState(
        targetValue = shift,
        animationSpec = if (pulling) snap() else spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "attachment_dismiss_pull"
    )
    this.pointerInput(scrollState, threshold) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // The tracker measures upward movement; invert dy for this downward-only gesture.
            val tracker = AttachmentPullTracker(
                scrollState.value == 0 && !scrollState.isScrollInProgress,
                viewConfiguration.touchSlop, threshold
            )
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val delta = change.position - down.position
                    val atTop = scrollState.value == 0
                    val progress = tracker.update(delta.x, -delta.y, event.changes.count { it.pressed }, atTop)
                    pulling = progress > 0f
                    shift = maxShift * progress
                    if (!change.pressed) {
                        if (tracker.shouldOpen(change.uptimeMillis - down.uptimeMillis, atTop)) dismiss()
                        break
                    }
                }
            } finally {
                pulling = false
                shift = 0f
            }
        }
    }.graphicsLayer { translationY = animatedShift }
}
