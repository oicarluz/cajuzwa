package com.wa.beastclient.ui.components

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.domain.reminders.ChatReminderStore
import com.wa.beastclient.domain.reminders.ChatReminderTimes
import com.wa.beastclient.ui.screens.CajuzMaterialDateDialog
import com.wa.beastclient.ui.screens.CajuzMaterialTimeDialog
import java.time.ZonedDateTime

@Composable
internal fun ChatReminderDialog(
    busy: Boolean,
    onSchedule: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var error by remember { mutableStateOf<Int?>(null) }
    var dateOpen by remember { mutableStateOf(false) }
    var timeOpen by remember { mutableStateOf(false) }
    var customNow by remember { mutableStateOf(ZonedDateTime.now()) }
    var customDay by remember { mutableStateOf(customNow.toLocalDate()) }

    fun submit(time: Long) {
        if (!ChatReminderTimes.valid(System.currentTimeMillis(), time)) {
            error = null
            com.wa.beastclient.ui.screens.CajuzActionToast.makeText(context, appString(R.string.cajuz_reminder_future), Toast.LENGTH_SHORT).show()
            return
        }
        error = if (!ChatReminderStore.notificationsAllowed(context)) R.string.cajuz_reminder_notifications_off else null
        if (error == null) onSchedule(time)
    }

    fun showCustom() {
        customNow = ZonedDateTime.now()
        customDay = customNow.plusHours(1).toLocalDate()
        dateOpen = true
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
    if (dateOpen) {
        val earliest = customNow.toLocalDate()
        CajuzMaterialDateDialog(initial = customDay, title = stringResource(R.string.carluz_picker_date),
            minDate = earliest, maxDate = earliest.plusDays(365), enabled = !busy,
            pickerModifier = Modifier.testTag("reminder-date-picker"),
            onDismiss = { dateOpen = false }, onDate = { day ->
                customDay = day
                timeOpen = true
            })
    }
    if (timeOpen) {
        CajuzMaterialTimeDialog(initial = customNow.plusHours(1).toLocalTime(),
            title = stringResource(R.string.carluz_picker_time), enabled = !busy,
            pickerModifier = Modifier.testTag("reminder-time-picker"),
            onDismiss = { timeOpen = false }, onTime = { time ->
                submit(ChatReminderTimes.custom(customDay, time, customNow.zone))
            })
    }
}

@Composable
private fun ReminderOption(label: Int, busy: Boolean, action: () -> Unit) {
    TextButton(
        enabled = !busy,
        onClick = action,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(appString(label), modifier = Modifier.fillMaxWidth()) }
}
