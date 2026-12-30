package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.AppStrings
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.domain.scheduling.ScheduledMessage
import com.wa.beastclient.domain.scheduling.ScheduledRepeatType
import com.wa.beastclient.ui.screens.CajuzMaterialDateDialog
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import com.wa.beastclient.domain.scheduling.formatScheduledDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class SchedulingDateControlsTest {
    @get:Rule val ui = createComposeRule()

    private fun configure() {
        RuntimeEnvironment.setQualifiers("en-w411dp-h860dp-xxhdpi")
        AppStrings.init(RuntimeEnvironment.getApplication())
    }

    @Composable
    private fun Theme(content: @Composable () -> Unit) {
        WuppTheme(themeMode = WuppThemeMode.LIGHT, assetManager = LocalContext.current.assets) {
            Box(Modifier.fillMaxSize()) { content() }
        }
    }

    @Test fun fullSchedulerOpensBothPickersAndPreservesMessageRecurrenceAndActualEpoch() {
        configure()
        val day = LocalDate.now().plusDays(2)
        val epoch = day.atTime(LocalTime.of(14, 35)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val original = ScheduledMessage(chatJid = "test@s.whatsapp.net", chatTitle = "Contato fictício",
            text = "Mensagem fictícia", scheduledEpochMs = epoch, repeatType = ScheduledRepeatType.WEEKLY)
        var saved: ScheduledMessage? = null
        ui.setContent { Theme { ScheduleMessageDialog(original.chatJid, original.chatTitle, original,
            colors = LocalWaColors.current, onDismiss = {}, onSave = { saved = it }) } }
        ui.onNodeWithTag("schedule-message-date").performClick()
        ui.onNodeWithTag("schedule-message-date-picker").assertExists()
        captureScreenRoboImage("build/outputs/roborazzi/cajuz_schedule_message_picker.png")
        ui.onNodeWithTag("cajuz-date-picker-cancel").performClick()
        assertNull(saved)
        ui.onNodeWithTag("schedule-message-date").performClick()
        ui.onNodeWithTag("cajuz-date-picker-confirm").performClick()
        ui.onNodeWithTag("schedule-message-time").performClick()
        ui.onNodeWithTag("schedule-message-time-picker").assertExists()
        ui.onNodeWithTag("cajuz-time-picker-confirm").performClick()
        ui.onNodeWithText(appString(R.string.schedule_message_update)).performClick()
        ui.runOnIdle {
            assertEquals(original.id, saved?.id)
            assertEquals(epoch, saved?.scheduledEpochMs)
            assertEquals(original.repeatType, saved?.repeatType)
            assertEquals(original.text, saved?.text)
        }
    }

    @Test fun chatReminderMovesFromSharedDateToTimeAndCancelDoesNotCreateReminder() {
        configure()
        var scheduled: Long? = null
        ui.setContent { Theme { ChatReminderDialog(false, { scheduled = it }, {}) } }
        ui.onNodeWithText(appString(R.string.cajuz_reminder_choose)).performClick()
        ui.onNodeWithTag("reminder-date-picker").assertExists()
        ui.onNodeWithTag("cajuz-date-picker-confirm").performClick()
        ui.onNodeWithTag("reminder-time-picker").assertExists()
        ui.onNodeWithTag("cajuz-time-picker-cancel").performClick()
        ui.runOnIdle { assertNull(scheduled) }
        ui.onNodeWithText(appString(R.string.cajuz_reminder_choose)).assertExists()
    }

    @Test fun scheduledSummaryUsesDayFirstAnd24HourClockInBrazil() {
        val epoch = LocalDate.of(2027, 1, 2).atTime(16, 35).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("02/01/2027 · 16:35", formatScheduledDateTime(epoch, is24Hour = false, locale = Locale.forLanguageTag("pt-BR")))
    }

    @Test fun sharedDatePickerClampsOutOfRangeInitialDayAndReturnsDateNotTimestamp() {
        configure()
        val lower = LocalDate.of(2031, 2, 3)
        var chosen: LocalDate? = null
        ui.setContent { Theme { CajuzMaterialDateDialog(initial = lower.minusDays(40), title = "Select date",
            minDate = lower, maxDate = lower.plusDays(10), pickerModifier = Modifier.testTag("bounds-picker"),
            onDismiss = {}, onDate = { chosen = it }) } }
        ui.onNodeWithTag("bounds-picker").assertExists()
        ui.onNodeWithTag("cajuz-date-picker-confirm").assertIsEnabled().performClick()
        ui.runOnIdle { assertEquals(lower, chosen) }
    }
}
