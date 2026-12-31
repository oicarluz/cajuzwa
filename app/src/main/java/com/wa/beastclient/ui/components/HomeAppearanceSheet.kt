package com.wa.beastclient.ui.components


import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.wa.beastclient.domain.appearance.HomeAppearanceConfig
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R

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
