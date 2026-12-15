package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.wa.beastclient.domain.appearance.HomeBadgeStyle
import com.wa.beastclient.domain.appearance.HomeSurfaceTone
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

    Text(stringResource(R.string.ui_home_appearance_unread_badge), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    ChoiceChipRow(
        options = HomeBadgeStyle.entries.map { it to it.label },
        selected = cfg.unreadBadgeStyle,
        accent = activeAccent,
        onSelect = { style -> HomeAppearanceManager.update { it.copy(unreadBadgeStyle = style) } }
    )

    Text(stringResource(R.string.ui_home_appearance_surface_tone), color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.SemiBold)
    ChoiceChipRow(
        options = HomeSurfaceTone.entries.map { it to it.label },
        selected = cfg.surfaceTone,
        accent = activeAccent,
        onSelect = { tone -> HomeAppearanceManager.update { it.copy(surfaceTone = tone) } }
    )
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

    ToggleRow(
        title = appString(R.string.home_appearance_bold_unread_chat_names),
        subtitle = appString(R.string.home_appearance_makes_unread_chats_stand_out_faster),
        checked = cfg.boldUnreadTitles,
        accent = accent,
        onCheckedChange = { checked -> HomeAppearanceManager.update { it.copy(boldUnreadTitles = checked) } }
    )
}

@Composable
private fun <T> ChoiceChipRow(
    options: List<Pair<T, String>>,
    selected: T,
    accent: Color,
    onSelect: (T) -> Unit
) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(WuppRadius.Large))
                    .background(if (isSelected) accent.copy(alpha = 0.18f) else colors.elevatedBar)
                    .border(
                        1.dp,
                        if (isSelected) accent else colors.divider,
                        RoundedCornerShape(WuppRadius.Large)
                    )
                    .clickable { onSelect(value) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = label,
                    color = if (isSelected) accent else colors.textSecondary,
                    fontSize = WuppTextSize.Label,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalWaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, color = colors.textPrimary, fontSize = WuppTextSize.Body, fontWeight = FontWeight.Medium)
            Text(text = subtitle, color = colors.textSecondary, fontSize = WuppTextSize.Label)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = accent.contrastingContentColor(), checkedTrackColor = accent)
        )
    }
}
