package com.wa.beastclient.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.ui.screens.BrazilianDateButton
import com.wa.beastclient.ui.screens.BrazilianTimeButton
import com.wa.beastclient.ui.screens.agendaTimeLabel
import com.wa.beastclient.ui.screens.brazilianDateLabel
import com.wa.beastclient.ui.theme.WaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.contrastingContentColor
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

private const val QUICK_SCHEDULE_DAYS = 365

/**
 * Long-press Send: choose a date in the same Material calendar used by advanced scheduling,
 * then the 24-hour clock. Recurrences and recipients stay in the full schedule editor.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickScheduleSheet(
    colors: WaColors,
    onDismiss: () -> Unit,
    onSchedule: (epochMs: Long) -> Unit
) {
    val zone = remember { ZonedDateTime.now().zone }
    val start = remember {
        val rounded = ZonedDateTime.now(zone).plusHours(1).withMinute(0).withSecond(0).withNano(0)
        if (rounded.toInstant().toEpochMilli() <= System.currentTimeMillis() + 30_000L) rounded.plusHours(1) else rounded
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var day by remember { mutableStateOf(start.toLocalDate()) }
    var time by remember { mutableStateOf(start.toLocalTime()) }

    // Keep the future check fresh even if the sheet spans midnight.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }

    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val latest = today.plusDays(QUICK_SCHEDULE_DAYS.toLong() - 1)
    val chosenMs = day.atTime(time).atZone(zone).toInstant().toEpochMilli()
    val inFuture = day >= today && day <= latest && chosenMs > now + 30_000L
    val timeText = agendaTimeLabel(time)
    val buttonText = when {
        !inFuture -> stringResource(R.string.quick_schedule_pick_future)
        day == today -> stringResource(R.string.quick_schedule_send_today, timeText)
        else -> stringResource(R.string.quick_schedule_send_on, brazilianDateLabel(day.toString()), timeText)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.elevatedBar
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.quick_schedule_title), color = colors.textPrimary,
                fontSize = WuppTextSize.TitleLarge, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            BrazilianDateButton(day.toString(), R.string.carluz_picker_date, enabled = true,
                onDate = { day = LocalDate.parse(it) },
                modifier = Modifier.fillMaxWidth().testTag("quick-schedule-date"),
                minDate = today, maxDate = latest, pickerModifier = Modifier.testTag("quick-schedule-date-picker"))
            BrazilianTimeButton(time, R.string.carluz_picker_time, enabled = true, onTime = { time = it },
                modifier = Modifier.fillMaxWidth().testTag("quick-schedule-time"),
                pickerModifier = Modifier.testTag("quick-schedule-time-picker"))
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    val actual = System.currentTimeMillis()
                    if (chosenMs > actual + 30_000L) onSchedule(chosenMs)
                    else now = actual
                },
                enabled = inFuture,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.brightGreen,
                    contentColor = colors.brightGreen.contrastingContentColor(),
                    disabledContainerColor = colors.textPrimary.copy(alpha = 0.10f),
                    disabledContentColor = colors.textSecondary,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 48.dp)
                    .testTag("quick-schedule-confirm"),
            ) {
                Text(buttonText, fontSize = WuppTextSize.Body, fontWeight = FontWeight.Medium,
                    maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
