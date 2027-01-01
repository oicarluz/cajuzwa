package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.media.VoiceNotePlaybackState
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Voice notes with a sender's 64-value waveform (drawn as sent), and one with an old made-up
 * waveform and no file (an even row of dots until the real one is known).
 * Screenshots go to app/build/outputs/roborazzi when run with -Proborazzi.record=true.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class VoiceNoteWaveformScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** Speech-like: words with short pauses between them, peak-scaled to 100 like a phone sends. */
    private fun speech(seed: Int): String = List(64) { i ->
        val word = abs(sin((i + seed) * 0.55)) * abs(sin((i + seed) * 0.13 + 1.0))
        val pause = (i + seed) % 11 == 0
        if (pause) 0 else (20 + word * 80).toInt().coerceIn(0, 100)
    }.joinToString(",")

    private fun voice(id: String, fromMe: Boolean, waveform: String, seconds: Int) = MessageEntity(
        id = id,
        chatJid = "1@g.us",
        senderJid = "2@s.whatsapp.net",
        isFromMe = fromMe,
        timestamp = 0L,
        msgType = "PTT",
        durationSec = seconds,
        waveformCsv = waveform
    )

    @Test
    fun waveforms() = captureWaveforms(WuppThemeMode.AMOLED, "voice_note_waveforms.png")

    @Test
    fun waveformsLight() = captureWaveforms(WuppThemeMode.LIGHT, "voice_note_waveforms_light.png")

    @Test
    fun scrubCoordinatesMatchThePaddedWaveform() {
        assertEquals(0f, voiceWaveformProgressAt(-8f, 200f, 6f), 0.0001f)
        assertEquals(0f, voiceWaveformProgressAt(6f, 200f, 6f), 0.0001f)
        assertEquals(0.25f, voiceWaveformProgressAt(53f, 200f, 6f), 0.0001f)
        assertEquals(0.5f, voiceWaveformProgressAt(100f, 200f, 6f), 0.0001f)
        assertEquals(1f, voiceWaveformProgressAt(194f, 200f, 6f), 0.0001f)
        assertEquals(1f, voiceWaveformProgressAt(210f, 200f, 6f), 0.0001f)
    }

    @Test
    fun movingEmphasisUsesPlaybackClockAndNeverAnimatesSilentOrReducedMotionBars() {
        val count = 10
        assertEquals(1.18f, voiceWaveformWidthAt(2, count, 0.25f, true, true), 0.0001f)
        assertEquals(1f, voiceWaveformWidthAt(2, count, 0.55f, true, true), 0.0001f)
        assertEquals(1.18f, voiceWaveformWidthAt(5, count, 0.55f, true, true), 0.0001f)
        assertEquals(1f, voiceWaveformWidthAt(2, count, 0.25f, false, true), 0.0001f)
        assertEquals(1f, voiceWaveformWidthAt(2, count, 0.25f, true, false), 0.0001f)
        assertEquals(0.5f, voiceWaveformFillAt(2, count, 0.25f), 0.0001f)
        assertEquals(1f, voiceWaveformFillAt(1, count, 0.25f), 0.0001f)
        assertEquals(0f, voiceWaveformFillAt(3, count, 0.25f), 0.0001f)
        assertEquals(1f, voiceWaveformFillAt(9, count, 1f), 0.0001f)
    }

    @Test
    fun inactiveNotesDoNotRedrawForAnotherPlayersTicker() {
        val first = VoiceNotePlaybackState(
            activeMessageId = "playing", isPlaying = true, currentPositionMs = 200,
            durationMs = 1500, speedIndex = 1
        )
        val later = first.copy(currentPositionMs = 240)
        assertEquals(voiceStateForBubble(first, "idle"), voiceStateForBubble(later, "idle"))
        assertEquals(first, voiceStateForBubble(first, "playing"))
        assertEquals(later, voiceStateForBubble(later, "playing"))
        assertEquals(2, voiceStateForBubble(later.copy(speedIndex = 2), "idle").speedIndex)
    }

    private fun captureWaveforms(theme: WuppThemeMode, filename: String) {
        RuntimeEnvironment.setQualifiers("en-w411dp-h600dp-xxhdpi")
        val rows = listOf(
            voice("a", false, speech(0), 11),
            voice("b", false, speech(5), 6),
            voice("c", true, speech(9), 12),
            voice("legacy", false, List(40) { 55 + it % 4 }.joinToString(","), 4)
        )
        composeRule.setContent {
            WuppTheme(themeMode = theme, assetManager = LocalContext.current.assets) {
                val colors = LocalWaColors.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.chatCanvas)
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rows.forEach { msg ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = if (msg.isFromMe) Alignment.CenterEnd else Alignment.CenterStart
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(if (msg.isFromMe) colors.outgoingBubble else colors.incomingBubble)
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                    .widthIn(max = 300.dp)
                            ) {
                                VoiceNoteBubble(
                                    msg = msg,
                                    ghostPlayedActive = false,
                                    onManualSendPlayedReceipt = {}
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        // Seek a note before downloading: the original behavior is preserved and the
        // integrated thumb, speed pill and elapsed/total duration must become visible.
        val progress = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        val outgoingWave = composeRule.onAllNodes(progress, useUnmergedTree = true)[2]
        outgoingWave.performTouchInput { click(center) }
        composeRule.waitForIdle()
        outgoingWave.assert(SemanticsMatcher("waveform position near midpoint") { node ->
            node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
                ?.current?.let { it in 0.48f..0.52f } == true
        })
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/$filename")
    }
}
