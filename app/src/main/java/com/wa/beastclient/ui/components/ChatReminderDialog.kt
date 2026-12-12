package com.wa.beastclient.ui.components

import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.domain.reminders.ChatReminderStore
import com.wa.beastclient.domain.reminders.ChatReminderTimes
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

@Composable
internal fun ChatReminderDialog(
    busy: Boolean,
    onSchedule: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val picker = remember { arrayOfNulls<Dialog>(1) }
    var error by remember { mutableStateOf<Int?>(null) }
    DisposableEffect(Unit) { onDispose { picker[0]?.dismiss() } }

    fun submit(time: Long) {
        error = when {
            !ChatReminderTimes.valid(System.currentTimeMillis(), time) -> R.string.cajuz_reminder_future
            !ChatReminderStore.notificationsAllowed(context) -> R.string.cajuz_reminder_notifications_off
            else -> null
        }
        if (error == null) onSchedule(time)
    }

    fun showCustom() {
        val now = ZonedDateTime.now()
        val day = now.toLocalDate()
        val hour = now.plusHours(1)
        picker[0] = DatePickerDialog(context, { _, year, month, dayOfMonth ->
            val pickedDay = LocalDate.of(year, month + 1, dayOfMonth)
            picker[0] = TimePickerDialog(context, { _, h, m ->
                submit(ChatReminderTimes.custom(pickedDay, LocalTime.of(h, m), now.zone))
            }, hour.hour, hour.minute, DateFormat.is24HourFormat(context)).also { it.show() }
        }, day.year, day.monthValue - 1, day.dayOfMonth).also {
            it.datePicker.minDate = day.atStartOfDay(now.zone).toInstant().toEpochMilli()
            it.datePicker.maxDate = day.plusDays(365).atStartOfDay(now.zone).toInstant().toEpochMilli()
            it.show()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(appString(R.string.cajuz_reminder_action)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.Start) {
                ReminderOption(R.string.cajuz_reminder_later, busy) { submit(ChatReminderTimes.later(ZonedDateTime.now())) }
                ReminderOption(R.string.cajuz_reminder_tomorrow, busy) { submit(ChatReminderTimes.tomorrow(ZonedDateTime.now())) }
                ReminderOption(R.string.cajuz_reminder_choose, busy, ::showCustom)
                error?.let { Text(appString(it), color = MaterialTheme.colorScheme.error) }
                if (error == R.string.cajuz_reminder_notifications_off) {
                    TextButton(onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                        }
                    }) { Text(appString(R.string.cajuz_reminder_notification_settings)) }
                }
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(appString(R.string.cajuz_reminder_cancel)) } },
    )
}

@Composable
private fun ReminderOption(label: Int, busy: Boolean, action: () -> Unit) {
    TextButton(
        enabled = !busy,
        onClick = action,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(appString(label), modifier = Modifier.fillMaxWidth()) }
}
