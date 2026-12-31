package com.wa.beastclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.components.expressivePressScale
import com.wa.beastclient.ui.components.scrollEdgeFade

internal enum class CajuzActionPosition { First, Last, Single }

/** Geometry shared by the real call and composer controls; logical corners also work in RTL. */
internal fun cajuzActionShape(position: CajuzActionPosition) = when (position) {
    CajuzActionPosition.First -> RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 5.dp, bottomEnd = 5.dp)
    CajuzActionPosition.Last -> RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp, topEnd = 22.dp, bottomEnd = 22.dp)
    CajuzActionPosition.Single -> RoundedCornerShape(22.dp)
}

@Composable
internal fun cajuzActionSurface(position: CajuzActionPosition, tinted: Boolean = true): Modifier {
    val shape = cajuzActionShape(position)
    return Modifier.clip(shape).then(if (tinted) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
}

@Composable
internal fun CajuzCallActionGroup(onVideo: () -> Unit, onVoice: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        val scheme = MaterialTheme.colorScheme
        listOf(
            Triple(Icons.Rounded.Videocam, R.string.chat_video_call, onVideo),
            Triple(Icons.Rounded.Call, R.string.chat_voice_call, onVoice)
        ).forEachIndexed { index, (icon, label, action) ->
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier.size(42.dp, 44.dp)
                    .expressivePressScale(interaction, pressedScale = 0.88f)
                    .then(cajuzActionSurface(if (index == 0) CajuzActionPosition.First else CajuzActionPosition.Last))
                    .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = action),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, stringResource(label), tint = scheme.onPrimaryContainer, modifier = Modifier.size(23.dp))
            }
        }
    }
}

@Composable
internal fun CajuzComposerLeadingActions(
    attachInsideField: Boolean,
    swap: Boolean,
    attach: @Composable (CajuzActionPosition) -> Unit,
    camera: @Composable (CajuzActionPosition) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            attachInsideField -> camera(CajuzActionPosition.Single)
            swap -> { camera(CajuzActionPosition.First); attach(CajuzActionPosition.Last) }
            else -> { attach(CajuzActionPosition.First); camera(CajuzActionPosition.Last) }
        }
    }
}

/** The wallpaper and scrolling list own the full chat viewport. Only individual controls paint. */
@Composable
internal fun CajuzFloatingComposer(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth()) { content() }
}

/** Clip/fade the header as before, but allow messages to travel beneath the floating composer. */
internal fun Modifier.cajuzChatMessageViewport(
    topEdge: () -> Dp,
    softEdges: Boolean
): Modifier = scrollEdgeFade(topEdge = topEdge, bottomEdge = { 0.dp }, softEdges = softEdges, fadeBottom = false)

/**
 * Keep the list edge-to-edge behind the bottom system navigation bar. The IME and
 * landscape side bars remain actual viewport insets; touch controls use safe insets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Modifier.cajuzChatMessageInsets(
    ime: WindowInsets = WindowInsets.ime,
    navigation: WindowInsets = WindowInsets.navigationBars,
    imeVisible: Boolean = WindowInsets.isImeVisible
): Modifier {
    val density = LocalDensity.current
    val effective = cajuzEffectiveImeBottomPx(ime.getBottom(density), navigation.getBottom(density), imeVisible)
    // A hidden keyboard can report the navigation height on OEM builds; this must
    // not turn into viewport padding. Keep real keyboard animation insets.
    return windowInsetsPadding(WindowInsets(bottom = effective))
        .windowInsetsPadding(navigation.only(WindowInsetsSides.Horizontal))
}

internal fun cajuzEffectiveImeBottomPx(imeBottom: Int, navigationBottom: Int, imeVisible: Boolean): Int =
    if (imeVisible || imeBottom > navigationBottom) imeBottom.coerceAtLeast(0) else 0

/** Only the navigation inset not already covered by the IME belongs in scroll padding. */
internal fun cajuzChatNavigationReserve(navigationBottom: Dp, imeBottom: Dp): Dp =
    (navigationBottom - imeBottom).coerceAtLeast(0.dp)

/** Keep the newest message above the measured controls at rest without clipping while scrolling. */
internal fun cajuzChatMessagePadding(top: Dp, overlay: Dp, navigationReserve: Dp = 0.dp): PaddingValues = PaddingValues(
    start = 12.dp, end = 12.dp, top = top + 18.dp, bottom = overlay + navigationReserve + 8.dp
)

@Composable
internal fun CajuzComposerRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

@Composable
internal fun cajuzComposerInputSurface(quoted: Boolean = false): Modifier {
    val colors = com.wa.beastclient.ui.theme.LocalWaColors.current
    return Modifier.clip(RoundedCornerShape(if (quoted) 24.dp else 28.dp))
        .background(if (colors.isDark) colors.elevatedBar else colors.incomingBubble)
}

/** Group labels keep their identity without the neon-on-light contrast loss. */
internal fun cajuzGroupSenderColor(
    key: String,
    dark: Boolean,
    ink: androidx.compose.ui.graphics.Color,
    surface: androidx.compose.ui.graphics.Color
): androidx.compose.ui.graphics.Color {
    val palette = if (dark) listOf(0xFF4FB3E8, 0xFFFFB74D, 0xFF7CE8A5, 0xFFF48FB1)
        else listOf(0xFF176083, 0xFF805016, 0xFF176448, 0xFF933456)
    val base = androidx.compose.ui.graphics.Color(palette[Math.floorMod(key.hashCode(), palette.size)])
    for (step in 0..20) {
        val candidate = androidx.compose.ui.graphics.lerp(base, ink, step / 20f)
        if (com.wa.beastclient.ui.theme.paletteContrast(candidate, surface) >= 4.5f) return candidate
    }
    return ink
}

internal fun cajuzMessageClusterSpacing(first: Boolean) = if (first) 8.dp else 2.dp
