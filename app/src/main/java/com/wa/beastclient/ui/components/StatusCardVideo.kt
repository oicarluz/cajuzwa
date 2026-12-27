package com.wa.beastclient.ui.components

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import java.io.File

/**
 * A downloaded status video playing on its Updates card: muted, looping, cropped to the card.
 *
 * It fades in over the still preview once its first frame is drawn, so there's no black flash.
 * [running] false pauses it on the current frame (while the list scrolls). Sound is off by default,
 * so the preview never takes audio focus unless explicitly unmuted. If the phone can't start one more
 * video decoder, the card simply keeps its still preview. Plays a file already on the phone.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun StatusCardVideo(
    file: File, running: Boolean, modifier: Modifier = Modifier,
    muted: Boolean = true,
    onPlaybackFailed: () -> Unit = {}
) {
    val context = LocalContext.current
    val path = file.absolutePath
    var firstFrameShown by remember(path) { mutableStateOf(false) }
    var failed by remember(path) { mutableStateOf(false) }
    val latestFailure by rememberUpdatedState(onPlaybackFailed)
    val player = remember(path) {
        var created: ExoPlayer? = null
        runCatching {
            ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
                .build().also { created = it }
                .apply {
                    volume = if (muted) 0f else 1f
                    setAudioAttributes(AudioAttributes.DEFAULT, !muted)
                    repeatMode = Player.REPEAT_MODE_ONE
                    trackSelectionParameters = trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, muted)
                        .build()
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                    prepare()
                }
        }.getOrElse { created?.release(); null }
    }
    if (player == null) {
        LaunchedEffect(path) { latestFailure() }
        return
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameShown = true
            }

            override fun onPlayerError(error: PlaybackException) {
                failed = true
                latestFailure()
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, running, failed, muted) {
        player.volume = if (muted) 0f else 1f
        player.setAudioAttributes(AudioAttributes.DEFAULT, !muted)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, muted).build()
        player.playWhenReady = running && !failed
    }
    if (failed) return
    val alpha by animateFloatAsState(
        targetValue = if (firstFrameShown) 1f else 0f,
        animationSpec = tween(220),
        label = "status_card_video_fade"
    )
    // Empty shutter: the still preview underneath shows until the first frame.
    ContentFrame(
        player,
        modifier.graphicsLayer { this.alpha = alpha },
        SURFACE_TYPE_TEXTURE_VIEW,
        ContentScale.Crop,
        false
    ) {}
}
