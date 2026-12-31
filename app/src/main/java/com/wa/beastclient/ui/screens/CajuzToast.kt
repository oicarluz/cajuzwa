package com.wa.beastclient.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.wa.beastclient.R
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.theme.WuppThemeMode
import com.wa.beastclient.ui.theme.buildWuppMaterialColorScheme
import com.wa.beastclient.ui.theme.colorsForTheme
import com.wa.beastclient.ui.theme.resolvePlatformDynamicColorScheme
import kotlin.math.roundToInt

internal enum class CajuzToastTone { SUCCESS, PENDING, WARNING, INFO }

internal data class CajuzToastPalette(val surface: Int, val ink: Int)

internal fun cajuzToastPalette(context: Context, mode: WuppThemeMode): CajuzToastPalette {
    val config = StealthMatrixManager.config.value
    val dark = mode == WuppThemeMode.AMOLED
    val dynamic = if (config.dynamicMaterialYou) resolvePlatformDynamicColorScheme(context, dark) else null
    val colors = colorsForTheme(mode, config.accentColor, dynamicScheme = dynamic)
    val scheme = buildWuppMaterialColorScheme(colors, mode, false, dynamic)
    return CajuzToastPalette(scheme.inverseSurface.toArgb(), scheme.inverseOnSurface.toArgb())
}

private val toastSuccess = setOf(
    R.string.carluz_toast_saved, R.string.carluz_toast_event_saved, R.string.carluz_toast_event_deleted,
    R.string.chat_message_copied, R.string.chat_one_message_copied,
    R.string.contact_info_phone_number_copied, R.string.contact_qr_code_copied_contact_link,
    R.string.link_device_linking_code_copied, R.string.message_info_message_id_copied,
    R.string.contact_info_chat_cleared, R.string.diagnostics_logs_logs_cleared,
    R.string.git_hub_copied_report_to_clipboard, R.string.cajuz_reminder_saved,
)
private val toastPending = setOf(R.string.carluz_toast_saved_pending)
private val toastWarning = setOf(
    R.string.carluz_toast_save_failed, R.string.carluz_toast_event_failed,
    R.string.carluz_finance_save_error, R.string.carluz_search_not_available,
    R.string.carluz_workspace_move_tasks_first, R.string.carluz_kanban_refresh_stages,
)

internal fun cajuzToastTone(context: Context, message: CharSequence): CajuzToastTone = when {
    toastSuccess.any { context.getText(it).toString() == message.toString() } -> CajuzToastTone.SUCCESS
    toastPending.any { context.getText(it).toString() == message.toString() } -> CajuzToastTone.PENDING
    toastWarning.any { context.getText(it).toString() == message.toString() } -> CajuzToastTone.WARNING
    else -> CajuzToastTone.INFO
}

private fun Context.toastActivity(): Activity? {
    var current = this
    // Dialogs and Compose surfaces often wrap the Activity. Never retain a global reference.
    repeat(16) {
        if (current is Activity) return current as Activity
        val base = (current as? ContextWrapper)?.baseContext ?: return null
        if (base === current) return null
        current = base
    }
    return null
}

private fun Activity.canShowCajuzActionToast(): Boolean =
    !isFinishing && !isDestroyed &&
        ((this as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED)
            ?: hasWindowFocus())

/** Foreground action feedback in the chosen inverse-surface style. Background uses OS text toast. */
internal object CajuzActionToast {
    fun makeText(context: Context, @StringRes message: Int, duration: Int): Toast =
        makeText(context, context.getText(message), duration)

    @Suppress("DEPRECATION")
    fun makeText(context: Context, message: CharSequence, duration: Int): Toast {
        val activity = context.toastActivity()
        // A custom toast is only supported in the foreground. Using the native Toast window
        // places the capsule above a currently open editor/dialog without intercepting touch.
        // Keep OS-default positioning and fall back to a text toast outside a resumed Activity.
        if (Looper.myLooper() != Looper.getMainLooper() || activity?.canShowCajuzActionToast() != true) {
            return Toast.makeText(context.applicationContext, message, duration)
        }
        return runCatching {
            val systemDark = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val mode = StealthMatrixManager.config.value.appearanceMode.resolve(systemDark)
            val palette = cajuzToastPalette(activity, mode)
            Toast(activity.applicationContext).apply {
                this.duration = duration
                view = createCajuzToastView(activity, message, palette, cajuzToastTone(context, message))
            }
        }.getOrElse { Toast.makeText(context.applicationContext, message, duration) }
    }
}

internal fun createCajuzToastView(context: Context, message: CharSequence,
                                  palette: CajuzToastPalette, tone: CajuzToastTone): LinearLayout {
    fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
    val widthDp = context.resources.configuration.screenWidthDp.takeIf { it > 0 } ?: 360
    return LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LOCALE
        minimumHeight = dp(44)
        setPaddingRelative(dp(16), dp(11), dp(18), dp(11))
        background = GradientDrawable().apply {
            setColor(palette.surface)
            cornerRadius = dp(100).toFloat()
        }
        addView(CajuzToastIcon(context, palette.ink, tone), LinearLayout.LayoutParams(dp(20), dp(20)))
        addView(TextView(context).apply {
            text = message
            setTextColor(palette.ink)
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            includeFontPadding = false
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp((widthDp - 96).coerceIn(90, 280))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(9)
        })
    }
}

private class CajuzToastIcon(context: Context, ink: Int, private val tone: CajuzToastTone) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ink
        style = Paint.Style.STROKE
        strokeWidth = 2.1f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.save()
        canvas.scale(width / 24f, height / 24f)
        when (tone) {
            CajuzToastTone.SUCCESS -> {
                canvas.drawLine(5f, 12f, 10f, 17f, paint)
                canvas.drawLine(10f, 17f, 19f, 7f, paint)
            }
            CajuzToastTone.PENDING -> {
                canvas.drawCircle(12f, 12f, 8.5f, paint)
                canvas.drawLine(12f, 7f, 12f, 12f, paint)
                canvas.drawLine(12f, 12f, 16f, 14f, paint)
            }
            CajuzToastTone.WARNING -> {
                canvas.drawLine(12f, 3.5f, 21f, 20f, paint)
                canvas.drawLine(21f, 20f, 3f, 20f, paint)
                canvas.drawLine(3f, 20f, 12f, 3.5f, paint)
                canvas.drawLine(12f, 10f, 12f, 14f, paint)
                canvas.drawPoint(12f, 17f, paint)
            }
            CajuzToastTone.INFO -> {
                canvas.drawCircle(12f, 12f, 8.5f, paint)
                canvas.drawPoint(12f, 7.8f, paint)
                canvas.drawLine(12f, 11f, 12f, 16.5f, paint)
            }
        }
        canvas.restore()
    }
}

/** Brief feedback only; forms, destructive choices and recovery remain interactive. */
internal fun cajuzToast(context: Context, message: String, long: Boolean = false) {
    if (message.isBlank()) return
    CajuzActionToast.makeText(context, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}
