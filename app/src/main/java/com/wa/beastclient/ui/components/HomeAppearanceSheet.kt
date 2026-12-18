package com.wa.beastclient.ui.components


import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.appearance.HomeAppearanceConfig
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

/**
 * Original geometric Wupp rounded emblem (squircle + twin rounded wave stroke).
 */
@Composable
fun WuppBrandMark(
    accent: Color,
    size: Dp = 26.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val corner = w * 0.30f
        drawRoundRect(
            color = accent.copy(alpha = 0.16f),
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(corner, corner)
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.50f),
            topLeft = Offset(0.75f, 0.75f),
            size = Size(w - 1.5f, h - 1.5f),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = w * 0.06f)
        )
        val path = Path().apply {
            moveTo(w * 0.24f, h * 0.36f)
            lineTo(w * 0.37f, h * 0.66f)
            lineTo(w * 0.50f, h * 0.42f)
            lineTo(w * 0.63f, h * 0.66f)
            lineTo(w * 0.76f, h * 0.36f)
        }
        drawPath(
            path = path,
            color = accent,
            style = Stroke(
                width = w * 0.105f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

@Composable
internal fun HomeListTextControls(cfg: HomeAppearanceConfig) {
    val colors = LocalWaColors.current
    val accent = colors.accentGreen

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(stringResource(R.string.ui_home_appearance_chat_title_size), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
        Text("${(cfg.titleScale * 100).toInt()}%", color = accent, fontSize = WuppTextSize.BodySmall, fontWeight = FontWeight.Bold)
    }
    Slider(
        value = cfg.titleScale,
        onValueChange = { v -> HomeAppearanceManager.update { it.copy(titleScale = v) } },
        valueRange = 0.85f..1.20f,
        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(stringResource(R.string.ui_home_appearance_message_preview_size), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
        Text("${(cfg.subtitleScale * 100).toInt()}%", color = accent, fontSize = WuppTextSize.BodySmall, fontWeight = FontWeight.Bold)
    }
    Slider(
        value = cfg.subtitleScale,
        onValueChange = { v -> HomeAppearanceManager.update { it.copy(subtitleScale = v) } },
        valueRange = 0.85f..1.15f,
        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
    )
}
