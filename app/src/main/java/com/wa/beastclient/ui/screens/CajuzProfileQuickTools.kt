package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.ui.components.ExpressiveSegmentPosition
import com.wa.beastclient.ui.components.ExpressiveSegmentedActionRow
import com.wa.beastclient.ui.icons.WuppGlyphs

internal data class CajuzProfileQuickTool(
    val icon: ImageVector, val label: String, val keywords: List<String>, val action: () -> Unit
)

internal fun cajuzProfileQuickTools(
    savedHistoryCount: Int, customStickerCount: Int,
    onHistory: () -> Unit, onScheduled: () -> Unit, onStickers: () -> Unit
) = listOf(
    CajuzProfileQuickTool(WuppGlyphs.QuickHistory,
        if (savedHistoryCount > 0) appString(R.string.home_message_history, savedHistoryCount) else appString(R.string.ui_home_message_history),
        listOf("deleted", "edited", "history", "histórico", "mensagens"), onHistory),
    CajuzProfileQuickTool(Icons.Rounded.Schedule, appString(R.string.ui_chat_scheduled_messages),
        listOf("schedule", "agendadas", "mensagens"), onScheduled),
    CajuzProfileQuickTool(WuppGlyphs.QuickStickers,
        if (customStickerCount > 0) appString(R.string.home_sticker_studio, customStickerCount) else appString(R.string.ui_home_sticker_studio),
        listOf("sticker studio", "figurinhas"), onStickers)
)

@Composable
internal fun CajuzProfileQuickToolRows(rows: List<CajuzProfileQuickTool>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { index, row ->
            ExpressiveSegmentedActionRow(
                icon = row.icon, title = row.label,
                position = when {
                    rows.size == 1 -> ExpressiveSegmentPosition.SINGLE
                    index == 0 -> ExpressiveSegmentPosition.TOP
                    index == rows.lastIndex -> ExpressiveSegmentPosition.BOTTOM
                    else -> ExpressiveSegmentPosition.MIDDLE
                },
                onClick = row.action
            )
        }
    }
}
