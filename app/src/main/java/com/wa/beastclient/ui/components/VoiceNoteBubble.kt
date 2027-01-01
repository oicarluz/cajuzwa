package com.wa.beastclient.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import android.animation.ValueAnimator
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.media.VoiceNotePlaybackManager
import com.wa.beastclient.data.media.VoiceNotePlaybackState
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.LocalWuppShowSeconds
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.data.media.VoiceWaveform

// Coarser, rounded speech peaks make the waveform itself an expressive scrubber.
private const val VOICE_WAVEFORM_BARS = 28
private val VoiceWaveformInset = 6.dp

/** Matches pointer positions to the actual padded track, including both endpoints. */
internal fun voiceWaveformProgressAt(x: Float, width: Float, inset: Float): Float {
    val safeInset = inset.coerceIn(0f, (width / 2f).coerceAtLeast(0f))
    val track = (width - 2f * safeInset).coerceAtLeast(1f)
    return ((x - safeInset) / track).coerceIn(0f, 1f)
}

private fun voiceWaveformContrast(foreground: Color, background: Color): Float {
    val a = foreground.luminance()
    val b = background.luminance()
    return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
}

/**
 * Only the note being played needs position updates at the playback ticker cadence.
 * Inactive bubbles still receive global changes to the playback speed.
 */
internal fun voiceStateForBubble(state: VoiceNotePlaybackState, messageId: String): VoiceNotePlaybackState =
    if (state.activeMessageId == messageId) state else VoiceNotePlaybackState(speedIndex = state.speedIndex)

/** Continuous progress across one real waveform slot, including fractional progress. */
internal fun voiceWaveformFillAt(index: Int, count: Int, fraction: Float): Float {
    if (count <= 0 || index !in 0 until count) return 0f
    return (fraction.coerceIn(0f, 1f) * count - index).coerceIn(0f, 1f)
}

/**
 * A small horizontal emphasis moves along the real waveform with the player clock.
 * Heights never change, so the effect is not mistaken for additional audio amplitude.
 * No frame-driven loop: playback, pause and seeks all come from the real player.
 */
internal fun voiceWaveformWidthAt(
    index: Int,
    count: Int,
    fraction: Float,
    motionEnabled: Boolean,
    hasPeak: Boolean
): Float {
    if (!motionEnabled || !hasPeak || count <= 0 || index !in 0 until count) return 1f
    val distance = abs(fraction.coerceIn(0f, 1f) * count - (index + 0.5f))
    return 1f + 0.18f * (1f - distance / 1.4f).coerceIn(0f, 1f)
}

/** Shown until a real waveform is known: an even row of dots, never a made-up shape. */
private val FLAT_WAVEFORM = List(VOICE_WAVEFORM_BARS) { 0f }

/**
 * Expressive voice message: tonal rounded play control, real speech peaks as the only
 * progress track, and compact duration/speed/delivery metadata below.
 * Playback, download and Ghost Audio receipt behavior are intentionally unchanged.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VoiceNoteBubble(
    msg: MessageEntity,
    ghostPlayedActive: Boolean,
    onManualSendPlayedReceipt: () -> Unit,
    onRequestDownload: () -> Unit = {},
    isDownloadingMedia: Boolean = false,
    mediaDownloadError: String? = null,
    modifier: Modifier = Modifier,
    avatarPath: String? = null,
    onClickAvatar: (() -> Unit)? = null,
    resolvedSenderLabel: String? = null
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    val context = LocalContext.current

    // The sender's own waveform (from the message) when there is one. Otherwise build it once
    // from the downloaded audio, the same way WhatsApp does, and save it.
    val trustedWaveform = remember(msg.waveformCsv) {
        msg.waveformCsv.takeIf { VoiceWaveform.isTrusted(it) }?.let { VoiceWaveform.parse(it) }
    }

    val mediaFileExists = remember(msg.localMediaPath) {
        !msg.localMediaPath.isNullOrBlank() &&
            File(msg.localMediaPath).let { it.exists() && it.length() > 0L }
    }

    val peaks by produceState(
        initialValue = trustedWaveform?.let { VoiceWaveform.toBars(it, VOICE_WAVEFORM_BARS) }
            ?: FLAT_WAVEFORM,
        key1 = trustedWaveform,
        key2 = msg.localMediaPath,
        key3 = mediaFileExists
    ) {
        if (trustedWaveform != null) {
            value = VoiceWaveform.toBars(trustedWaveform, VOICE_WAVEFORM_BARS)
            return@produceState
        }
        val path = msg.localMediaPath
        if (!mediaFileExists || path.isNullOrBlank()) {
            value = FLAT_WAVEFORM
            return@produceState
        }
        val built = withContext(VoiceWaveform.decodeDispatcher) { VoiceWaveform.fromFile(File(path)) }
        if (built == null) {
            value = FLAT_WAVEFORM
            return@produceState
        }
        value = VoiceWaveform.toBars(built, VOICE_WAVEFORM_BARS)
        withContext(Dispatchers.IO) {
            runCatching {
                WaUiDatabase.getInstance(context).waDao().updateWaveform(msg.id, built.joinToString(","))
            }
        }
    }

    val bubblePlayback = remember(msg.id) {
        VoiceNotePlaybackManager.state
            .map { voiceStateForBubble(it, msg.id) }
            .distinctUntilChanged()
    }
    val playbackState by bubblePlayback.collectAsStateWithLifecycle(
        initialValue = voiceStateForBubble(VoiceNotePlaybackManager.state.value, msg.id)
    )
    val reducedMotionFlow = remember {
        HomeAppearanceManager.config.map { it.reducedMotion }.distinctUntilChanged()
    }
    val userReducedMotion by reducedMotionFlow.collectAsStateWithLifecycle(
        initialValue = HomeAppearanceManager.config.value.reducedMotion
    )
    val reducedMotion = userReducedMotion || !ValueAnimator.areAnimatorsEnabled()
    val motion = MaterialTheme.motionScheme
    val isThisActive = playbackState.activeMessageId == msg.id
    val isPlaying = isThisActive && playbackState.isPlaying

    var isScrubbing by remember(msg.id) { mutableStateOf(false) }
    var scrubFraction by remember(msg.id) { mutableFloatStateOf(0f) }
    var isDownloading by remember(msg.id) { mutableStateOf(false) }
    var autoPlayOnDownload by remember(msg.id) { mutableStateOf(false) }
    val speedIndex = playbackState.speedIndex

    val senderLabel = remember(msg.isFromMe, msg.senderName, msg.senderJid, resolvedSenderLabel) {
        if (msg.isFromMe) {
            com.wa.beastclient.core.i18n.appString(com.wa.beastclient.R.string.ui_call_you)
        } else {
            resolvedSenderLabel?.removePrefix("~ ")?.trim()?.takeIf { it.isNotBlank() }
                ?: com.wa.beastclient.domain.contacts.ParticipantDisplayResolver.resolve(
                    rawJidOrText = msg.senderJid,
                    explicitName = msg.senderName,
                    lidToPn = com.wa.beastclient.core.service.WaRealtimeService.persistedLidToPn,
                    prefixPushWithTilde = false
                ).primary
        }
    }

    LaunchedEffect(mediaFileExists, autoPlayOnDownload) {
        if (mediaFileExists) {
            isDownloading = false
            if (autoPlayOnDownload && !msg.localMediaPath.isNullOrBlank()) {
                autoPlayOnDownload = false
                VoiceNotePlaybackManager.play(
                    context = context,
                    messageId = msg.id,
                    chatJid = msg.chatJid,
                    senderLabel = senderLabel,
                    filePath = msg.localMediaPath,
                    durationHintSec = msg.durationSec,
                    initialSeekFraction = scrubFraction
                )
                if (!msg.isFromMe && msg.deliveryStatus != "PLAYED" && !ghostPlayedActive) {
                    onManualSendPlayedReceipt()
                }
            }
        }
    }

    val effectiveDownloading = !mediaFileExists && (isDownloading || isDownloadingMedia)

    LaunchedEffect(mediaDownloadError, isDownloadingMedia) {
        if (!mediaDownloadError.isNullOrBlank() && !isDownloadingMedia) {
            isDownloading = false
            autoPlayOnDownload = false
        }
    }

    LaunchedEffect(isDownloading, mediaFileExists) {
        if (isDownloading && !mediaFileExists) {
            delay(15_000L)
            isDownloading = false
            autoPlayOnDownload = false
        }
    }

    val totalDurationSec = remember(msg.durationSec, isThisActive, playbackState.durationMs) {
        val playerSec = if (isThisActive && playbackState.durationMs > 0L) {
            (playbackState.durationMs / 1000L).toInt()
        } else 0
        max(1, if (playerSec > 0) playerSec else msg.durationSec)
    }

    val playbackFraction = if (isScrubbing) {
        scrubFraction
    } else if (isThisActive) {
        val durMs = playbackState.durationMs.takeIf { it > 0L } ?: (totalDurationSec * 1000L)
        VoiceNotePlaybackManager.computePlaybackFraction(playbackState.currentPositionMs, durMs)
    } else {
        scrubFraction
    }

    val currentSec = if (isScrubbing) {
        (totalDurationSec * scrubFraction).toInt()
    } else if (isThisActive) {
        (playbackState.currentPositionMs / 1000L).toInt()
    } else {
        (totalDurationSec * scrubFraction).toInt()
    }

    LaunchedEffect(isThisActive, playbackState.isEnded) {
        if (isThisActive && playbackState.isEnded) {
            scrubFraction = 0f
        }
    }

    val showSeconds = LocalWuppShowSeconds.current
    val bubbleSurfaceColor = if (msg.isFromMe) colors.outgoingBubble else colors.incomingBubble
    val showSpeedPill = isPlaying || isScrubbing || playbackFraction > 0.005f

    val scheme = MaterialTheme.colorScheme
    val bubbleInk = if (msg.isFromMe && colors.isDark) Color.White else colors.textPrimary
    val activeBarColor = if (
        msg.isFromMe && voiceWaveformContrast(scheme.primary, bubbleSurfaceColor) >= 3f
    ) scheme.primary else bubbleInk
    val inactiveBarColor = bubbleInk.copy(alpha = if (colors.isDark) 0.54f else 0.45f)
    val buttonColor = if (msg.isFromMe) scheme.primary else bubbleInk.copy(alpha = 0.14f)
    val buttonInk = if (msg.isFromMe) scheme.onPrimary else bubbleInk
    val thumbColor = if (colors.isDark) scheme.onSurface else Color.White

    val speedSlot: @Composable () -> Unit = {
        val speedInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .widthIn(min = 48.dp)
                .heightIn(min = 36.dp)
                .then(if (reducedMotion) Modifier else Modifier.expressivePressScale(speedInteraction, pressedScale = 0.94f))
                .clip(CircleShape)
                .clickable(
                    interactionSource = speedInteraction,
                    indication = null
                ) {
                    VoiceNotePlaybackManager.cycleSpeed()
                }
                .semantics { contentDescription = appString(R.string.voice_note_bubble_playback_speed_tap_to_change) },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(bubbleInk.copy(alpha = 0.12f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when (speedIndex) {
                        1 -> "1.5×"
                        2 -> "2×"
                        else -> "1×"
                    },
                    fontSize = WuppTextSize.Label,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = mono,
                    color = bubbleInk,
                    maxLines = 1
                )
            }
        }
    }

    val playButtonSlot: @Composable () -> Unit = {
        val playInteraction = remember { MutableInteractionSource() }
        val pressed by playInteraction.collectIsPressedAsState()
        val playRadius by animateDpAsState(
            targetValue = when {
                pressed && !reducedMotion -> 12.dp
                isPlaying -> 10.dp
                else -> 18.dp
            },
            animationSpec = if (reducedMotion) snap() else motion.fastSpatialSpec(),
            label = "voice_play_corner"
        )
        Box(
            modifier = Modifier
                .size(48.dp)
                .then(if (reducedMotion) Modifier else Modifier.expressivePressScale(playInteraction, pressedScale = 0.94f))
                .clip(RoundedCornerShape(playRadius))
                .background(buttonColor)
                .clickable(
                    interactionSource = playInteraction,
                    indication = null,
                    role = Role.Button
                ) {
                    if (mediaFileExists && !msg.localMediaPath.isNullOrBlank()) {
                        VoiceNotePlaybackManager.togglePlayPause(
                            context = context,
                            messageId = msg.id,
                            chatJid = msg.chatJid,
                            senderLabel = senderLabel,
                            filePath = msg.localMediaPath,
                            durationHintSec = msg.durationSec,
                            initialSeekFraction = scrubFraction,
                            onStartedPlaying = {
                                if (!msg.isFromMe && msg.deliveryStatus != "PLAYED" && !ghostPlayedActive) {
                                    onManualSendPlayedReceipt()
                                }
                            }
                        )
                    } else {
                        isDownloading = true
                        autoPlayOnDownload = true
                        onRequestDownload()
                    }
                }
                .semantics {
                    contentDescription = when {
                        effectiveDownloading -> appString(R.string.voice_note_bubble_downloading_voice_message)
                        isPlaying -> appString(R.string.voice_note_bubble_pause_voice_message)
                        !mediaFileExists -> appString(R.string.voice_note_bubble_download_voice_message)
                        else -> appString(R.string.voice_note_bubble_play_voice_message)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (effectiveDownloading) {
                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                LoadingIndicator(
                    modifier = Modifier.size(22.dp),
                    color = buttonInk
                )
            } else if (!mediaFileExists) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = buttonInk,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                // The touch target and spoken action stay put during the glyph transition.
                Crossfade(
                    targetState = isPlaying,
                    animationSpec = if (reducedMotion) snap() else motion.fastEffectsSpec(),
                    label = "voice_play_pause"
                ) { playing ->
                    Icon(
                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = buttonInk,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .widthIn(min = 196.dp, max = 264.dp)
            .fillMaxWidth()
            .padding(vertical = 1.dp)
    ) {
        val narrowBubble = maxWidth < 236.dp
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                playButtonSlot()
                Spacer(modifier = Modifier.width(6.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .semantics {
                                contentDescription = appString(R.string.voice_note_bubble_voice_message_playback_position)
                                progressBarRangeInfo = ProgressBarRangeInfo(playbackFraction, 0f..1f)
                                setProgress { target ->
                                    if (mediaFileExists) {
                                        val fraction = target.coerceIn(0f, 1f)
                                        scrubFraction = fraction
                                        if (isThisActive) {
                                            VoiceNotePlaybackManager.seekToFraction(msg.id, fraction)
                                        }
                                        true
                                    } else false
                                }
                            }
                            .pointerInput(msg.id, isThisActive, peaks, totalDurationSec) {
                                detectTapGestures { offset ->
                                    val frac = voiceWaveformProgressAt(offset.x, size.width.toFloat(), VoiceWaveformInset.toPx())
                                    scrubFraction = frac
                                    if (isThisActive) {
                                        VoiceNotePlaybackManager.seekToFraction(msg.id, frac)
                                    }
                                }
                            }
                            .pointerInput(msg.id, isThisActive, peaks, totalDurationSec) {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        isScrubbing = true
                                        scrubFraction = voiceWaveformProgressAt(offset.x, size.width.toFloat(), VoiceWaveformInset.toPx())
                                    },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        scrubFraction = voiceWaveformProgressAt(change.position.x, size.width.toFloat(), VoiceWaveformInset.toPx())
                                    },
                                    onDragEnd = {
                                        if (isThisActive) {
                                            VoiceNotePlaybackManager.seekToFraction(msg.id, scrubFraction)
                                        }
                                        isScrubbing = false
                                    },
                                    onDragCancel = {
                                        isScrubbing = false
                                    }
                                )
                            }
                    ) {
                        val thumbRadius = (if (isScrubbing) 5.dp else 4.dp).toPx()
                        val padH = VoiceWaveformInset.toPx().coerceAtMost(size.width / 2f)
                        val trackW = (size.width - padH * 2f).coerceAtLeast(1f)
                        val barCount = peaks.size.coerceAtLeast(1)
                        val slotW = trackW / barCount
                        val barW = (slotW * 0.74f).coerceAtMost(6.dp.toPx())
                        val minBarH = barW
                        val maxBarH = (size.height * 0.76f).coerceAtLeast(minBarH)
                        val centerY = size.height / 2f

                        peaks.forEachIndexed { idx, normAmp ->
                            val ratio = (idx + 0.5f) / barCount.toFloat()
                            val clamped = normAmp.coerceIn(0f, 1f)
                            val barH = minBarH + clamped * (maxBarH - minBarH)
                            val widthScale = voiceWaveformWidthAt(
                                idx, barCount, playbackFraction,
                                motionEnabled = isPlaying && !isScrubbing && !reducedMotion,
                                hasPeak = clamped > 0f
                            )
                            val drawnW = (barW * widthScale).coerceAtMost(slotW)
                            val x = padH + idx * slotW + (slotW - drawnW) / 2f
                            val active = ratio <= playbackFraction && (playbackFraction > 0f || isPlaying || isScrubbing)
                            // A passing playhead gently widens / lights each real peak. Once
                            // paused or scrubbing, restore the static geometry immediately.
                            val fill = if (reducedMotion) {
                                if (active) 1f else 0f
                            } else {
                                voiceWaveformFillAt(idx, barCount, playbackFraction)
                            }
                            drawRoundRect(
                                color = lerp(inactiveBarColor, activeBarColor, fill),
                                topLeft = Offset(x, centerY - barH / 2f),
                                size = Size(drawnW, barH),
                                cornerRadius = CornerRadius(drawnW / 2f, drawnW / 2f)
                            )
                        }

                        // Integrated marker: no separate line or second progress indicator.
                        // Keep the untouched note's real waveform clear until playback/seek.
                        if (isThisActive || isScrubbing || playbackFraction > 0f) {
                            val thumbX = (padH + trackW * playbackFraction).coerceIn(padH, size.width - padH)
                            val thumbCenter = Offset(thumbX, centerY + size.height * 0.16f)
                            drawCircle(
                                color = activeBarColor,
                                radius = thumbRadius + 0.8.dp.toPx(),
                                center = thumbCenter
                            )
                            drawCircle(
                                color = thumbColor,
                                radius = thumbRadius,
                                center = thumbCenter
                            )
                        }
                    }
                }
            }

            val durationText = if (showSpeedPill || isThisActive) {
                "%d:%02d / %d:%02d".format(
                    currentSec / 60, currentSec % 60, totalDurationSec / 60, totalDurationSec % 60
                )
            } else {
                "%d:%02d".format(totalDurationSec / 60, totalDurationSec % 60)
            }
            val metaSlot: @Composable () -> Unit = {
                MessageMetaCluster(
                    timeText = formatMessageClock(
                        msg.timestamp,
                        includeSeconds = showSeconds,
                        use24Hour = LocalWuppUse24Hour.current
                    ),
                    isEdited = msg.isEdited,
                    isEphemeral = msg.isEphemeral,
                    isDeleted = msg.isDeletedBySender,
                    deletedAtMs = msg.deletedAt,
                    isFromMe = msg.isFromMe,
                    deliveryStatus = msg.deliveryStatus
                )
            }
            // Keep the full clock/receipt cluster visible in large-font or extra metadata states.
            val separateMeta = LocalDensity.current.fontScale >= 1.3f ||
                (narrowBubble && showSpeedPill) ||
                msg.isEdited || msg.isEphemeral || msg.isDeletedBySender || showSeconds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 54.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = durationText,
                    fontSize = WuppTextSize.BodySmall,
                    color = if (isScrubbing) bubbleInk else bubbleInk.copy(alpha = 0.78f),
                    fontWeight = if (isScrubbing) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = if (separateMeta) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (showSpeedPill) speedSlot()
                if (!separateMeta) metaSlot()
            }
            if (separateMeta) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    metaSlot()
                }
            }
        }
    }
}
