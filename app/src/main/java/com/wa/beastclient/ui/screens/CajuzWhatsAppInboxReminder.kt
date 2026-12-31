package com.wa.beastclient.ui.screens

import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wa.beastclient.R
import com.wa.beastclient.core.calling.OfficialWhatsAppHelper
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.accounts.OFFICIAL_WHATSAPP_REMINDER_PREFS
import com.wa.beastclient.domain.accounts.officialWhatsAppHandoffAccepted
import com.wa.beastclient.domain.accounts.officialWhatsAppReminderDue
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.delay

private const val REMINDER_ANCHOR = "reminder_anchor"

@Composable
internal fun rememberOfficialWhatsAppReminder(accountId: String, generation: Long, active: Boolean): (() -> Unit)? {
    if (!active || accountId.isBlank()) return null
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val prefs = remember(context, accountId) {
        AccountManager.getScopedPreferences(context, OFFICIAL_WHATSAPP_REMINDER_PREFS, accountId)
    }
    var anchor by remember(accountId, generation) { mutableLongStateOf(prefs.getLong(REMINDER_ANCHOR, 0L)) }
    var now by remember(accountId, generation) { mutableLongStateOf(System.currentTimeMillis()) }
    var acceptedAt by remember(accountId, generation) { mutableStateOf<Long?>(null) }
    fun sameAccount() = AccountManager.activeAccountId.value == accountId &&
        AccountManager.accountGeneration.value == generation

    // Existing installations start their ten-day window the first time this feature is used.
    LaunchedEffect(accountId, generation) {
        if (anchor <= 0 && sameAccount()) {
            anchor = System.currentTimeMillis()
            prefs.edit().putLong(REMINDER_ANCHOR, anchor).apply()
        }
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000)
        }
    }
    DisposableEffect(lifecycle, accountId, generation) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                val attemptedAt = acceptedAt
                acceptedAt = null
                if (officialWhatsAppHandoffAccepted(attemptedAt, SystemClock.elapsedRealtime(), sameAccount())) {
                    anchor = System.currentTimeMillis()
                    now = anchor
                    prefs.edit().putLong(REMINDER_ANCHOR, anchor).apply()
                }
            }
            if (event == Lifecycle.Event.ON_RESUME) now = System.currentTimeMillis()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (!officialWhatsAppReminderDue(anchor, now)) return null
    return open@{
        if (!sameAccount()) return@open
        acceptedAt = if (OfficialWhatsAppHelper.openStandardApp(context)) SystemClock.elapsedRealtime()
        else {
            com.wa.beastclient.ui.screens.CajuzActionToast.makeText(context, R.string.carluz_whatsapp_standard_unavailable, Toast.LENGTH_SHORT).show()
            null
        }
    }
}

@Composable
internal fun CajuzWhatsAppInboxReminderRow(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalWaColors.current
    Row(
        Modifier.fillMaxWidth().then(modifier).testTag("inbox-whatsapp-reminder")
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).background(colors.accentGreen.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Notifications, contentDescription = null, tint = colors.accentGreen)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.carluz_whatsapp_open_official),
                color = colors.textPrimary, fontSize = WuppTextSize.BodyLarge, fontWeight = FontWeight.Medium)
            Text(stringResource(R.string.carluz_whatsapp_reminder_detail),
                color = colors.textSecondary, fontSize = WuppTextSize.BodySmall)
        }
    }
}
