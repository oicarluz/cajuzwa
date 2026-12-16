package com.wa.beastclient.ui.components


import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.sp
import com.wa.beastclient.domain.appearance.HomeAccentStyle
import com.wa.beastclient.domain.appearance.HomeAppearanceConfig
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.WuppRadius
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeListColorControls(cfg: HomeAppearanceConfig) {
    val colors = LocalWaColors.current
    val activeAccent = cfg.accentStyle.resolve(colors.isDark)
    Text(stringResource(R.string.ui_home_appearance_accent_tint), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HomeAccentStyle.entries.forEach { style ->
            val swatch = style.resolve(colors.isDark)
            val selected = cfg.accentStyle == style
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(
                        if (selected) 2.5.dp else 1.dp,
                        if (selected) colors.textPrimary else Color.Transparent,
                        CircleShape
                    )
                    .clickable { HomeAppearanceManager.update { it.copy(accentStyle = style) } },
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = style.label,
                        tint = swatch.contrastingContentColor(),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun HomeListTextControls(cfg: HomeAppearanceConfig) {
    val colors = LocalWaColors.current
    val accent = cfg.accentStyle.resolve(colors.isDark)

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
