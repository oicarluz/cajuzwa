package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Surface
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.scheduling.ScheduledMessage
import com.wa.beastclient.domain.scheduling.ScheduledRepeatType
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WaColors
import java.util.Calendar
import com.wa.beastclient.ui.theme.WuppTextSize
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import com.wa.beastclient.ui.screens.BrazilianDateButton
import com.wa.beastclient.ui.screens.BrazilianTimeButton
import com.wa.beastclient.ui.screens.NotePlainField
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import com.wa.beastclient.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleMessageDialog(
    chatJid: String,
    chatTitle: String,
    initialMessage: ScheduledMessage? = null,
    initialText: String = "",
    colors: WaColors,
    onDismiss: () -> Unit,
    onSave: (ScheduledMessage) -> Unit
) {
    var text by remember { mutableStateOf(initialMessage?.text ?: initialText) }
    var targetRecipient by remember { mutableStateOf(initialMessage?.chatJid ?: chatJid) }
    var repeatType by remember { mutableStateOf(initialMessage?.repeatType ?: ScheduledRepeatType.ONCE) }
    var selectedDays by remember { mutableStateOf(initialMessage?.customDaysOfWeek?.toSet() ?: emptySet()) }

    val initialCalendar = remember {
        Calendar.getInstance().apply {
            if (initialMessage != null && initialMessage.scheduledEpochMs > System.currentTimeMillis()) {
                timeInMillis = initialMessage.scheduledEpochMs
            } else {
                // Default to 1 hour from now, rounded to next 5 minutes
                add(Calendar.HOUR_OF_DAY, 1)
                set(Calendar.MINUTE, (get(Calendar.MINUTE) / 5) * 5)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        }
    }

    var scheduledDate by remember { mutableStateOf(LocalDate.of(
        initialCalendar.get(Calendar.YEAR), initialCalendar.get(Calendar.MONTH) + 1,
        initialCalendar.get(Calendar.DAY_OF_MONTH))) }
    var scheduledTime by remember { mutableStateOf(LocalTime.of(
        initialCalendar.get(Calendar.HOUR_OF_DAY), initialCalendar.get(Calendar.MINUTE))) }
    val zone = remember { ZoneId.systemDefault() }

    val daysOfWeek = remember {
        listOf(
            Calendar.SUNDAY to appString(R.string.schedule_message_sun),
            Calendar.MONDAY to appString(R.string.schedule_message_mon),
            Calendar.TUESDAY to appString(R.string.schedule_message_tue),
            Calendar.WEDNESDAY to appString(R.string.schedule_message_wed),
            Calendar.THURSDAY to appString(R.string.schedule_message_thu),
            Calendar.FRIDAY to appString(R.string.schedule_message_fri),
            Calendar.SATURDAY to appString(R.string.schedule_message_sat)
        )
    }

    // Scheduling is an editable form, not a confirmation alert. Give it a bounded scrolling
    // body so dialog height does not depend on a multiline TextField's changing measurements.
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize().testTag("schedule-message-editor"), color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = colors.accentGreen,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (initialMessage != null) appString(R.string.schedule_message_edit_scheduled_message) else appString(R.string.schedule_message_schedule_message),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.TitleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                modifier = Modifier
                    .fillMaxWidth().weight(1f)
                    .verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (chatTitle.isNotBlank()) {
                    Text(
                        text = appString(R.string.schedule_message_to, chatTitle),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.Medium
                    )
                } else if (chatJid.isBlank()) {
                    val recipientLabel = stringResource(R.string.ui_schedule_message_recipient_phone_number_or_jid)
                    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(recipientLabel, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium)
                            NotePlainField(targetRecipient, { targetRecipient = it }, "+1234567890",
                                Modifier.fillMaxWidth(), singleLine = true)
                        }
                    }
                }

                // Message uses the same stable plain editable field as Notes/Agenda.
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        val messageLabel = stringResource(R.string.ui_schedule_message_message_text)
                        Text(messageLabel, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium)
                        NotePlainField(text, { text = it }, stringResource(R.string.ui_schedule_message_type_a_message_to_send),
                            Modifier.fillMaxWidth().heightIn(min = 84.dp).testTag("schedule-message-body"))
                    }
                }

                // Date & Time Selectors
                Text(
                    text = stringResource(R.string.ui_schedule_message_date_time),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.BodySmall,
                    fontWeight = FontWeight.SemiBold
                )

                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BrazilianDateButton(scheduledDate.toString(), R.string.carluz_picker_date, enabled = true,
                        onDate = { scheduledDate = LocalDate.parse(it) },
                        modifier = Modifier.fillMaxWidth().testTag("schedule-message-date"),
                        minDate = LocalDate.now(zone),
                        pickerModifier = Modifier.testTag("schedule-message-date-picker"))
                    BrazilianTimeButton(scheduledTime, R.string.carluz_picker_time, enabled = true,
                        onTime = { scheduledTime = it },
                        modifier = Modifier.fillMaxWidth().testTag("schedule-message-time"),
                        pickerModifier = Modifier.testTag("schedule-message-time-picker"))
                }

                // Repeat Type
                Text(
                    text = stringResource(R.string.ui_schedule_message_repeat),
                    color = colors.textPrimary,
                    fontSize = WuppTextSize.BodySmall,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScheduledRepeatType.values().forEach { type ->
                        val selected = repeatType == type
                        FilterChip(
                            selected = selected,
                            onClick = { repeatType = type },
                            label = { Text(type.label, fontSize = WuppTextSize.Label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.accentGreen,
                                selectedLabelColor = colors.accentGreen.contrastingContentColor()
                            )
                        )
                    }
                }

                // Custom Days Selector if CUSTOM_DAYS
                if (repeatType == ScheduledRepeatType.CUSTOM_DAYS) {
                    Text(
                        text = stringResource(R.string.ui_schedule_message_repeat_on_days),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Label
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        daysOfWeek.forEach { (calDay, label) ->
                            val isDaySelected = selectedDays.contains(calDay)
                            FilterChip(
                                selected = isDaySelected,
                                onClick = {
                                    selectedDays = if (isDaySelected) {
                                        selectedDays - calDay
                                    } else {
                                        selectedDays + calDay
                                    }
                                },
                                label = { Text(label, fontSize = WuppTextSize.Caption) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.accentGreen,
                                    selectedLabelColor = colors.accentGreen.contrastingContentColor()
                                )
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            TextButton(
                onClick = {
                    if (text.isBlank()) return@TextButton
                    val cleanRecipient = targetRecipient.trim()
                    val resolvedJid = if (cleanRecipient.contains("@")) {
                        cleanRecipient
                    } else {
                        val digits = cleanRecipient.filter { it.isDigit() }
                        if (digits.isNotBlank()) "$digits@s.whatsapp.net" else ""
                    }
                    if (resolvedJid.isBlank()) return@TextButton

                    val scheduledMs = scheduledDate.atTime(scheduledTime).atZone(zone).toInstant().toEpochMilli()
                    val item = (initialMessage ?: ScheduledMessage(
                        chatJid = resolvedJid,
                        chatTitle = if (chatTitle.isNotBlank()) chatTitle else resolvedJid.substringBefore("@"),
                        text = text.trim(),
                        scheduledEpochMs = scheduledMs
                    )).copy(
                        chatJid = resolvedJid,
                        chatTitle = if (chatTitle.isNotBlank()) chatTitle else resolvedJid.substringBefore("@"),
                        text = text.trim(),
                        scheduledEpochMs = scheduledMs,
                        repeatType = repeatType,
                        customDaysOfWeek = if (repeatType == ScheduledRepeatType.CUSTOM_DAYS) selectedDays.toList() else emptyList(),
                        status = com.wa.beastclient.domain.scheduling.ScheduledStatus.PENDING,
                        failureReason = null
                    )
                    onSave(item)
                    onDismiss()
                },
                enabled = text.isNotBlank() && targetRecipient.isNotBlank() && (repeatType != ScheduledRepeatType.CUSTOM_DAYS || selectedDays.isNotEmpty())
            ) {
                Text(
                    text = if (initialMessage != null) appString(R.string.schedule_message_update) else appString(R.string.ui_scheduled_messages_schedule),
                    color = colors.accentGreen,
                    fontWeight = FontWeight.Bold
                )
            }
            }
        }
        }
    }
}
