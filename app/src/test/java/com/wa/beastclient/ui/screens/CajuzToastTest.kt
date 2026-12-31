package com.wa.beastclient.ui.screens

import android.app.Application
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import com.wa.beastclient.R
import com.wa.beastclient.ui.theme.WuppThemeMode
import com.wa.beastclient.ui.theme.paletteContrast
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class)
class CajuzToastTest {
    @Test fun backgroundFeedbackStillUsesPlatformToast() {
        val app=RuntimeEnvironment.getApplication()
        ShadowToast.reset()
        cajuzToast(app," ")
        assertNull(ShadowToast.getTextOfLatestToast())
        cajuzToast(app,"Alteração salva")
        assertEquals("Alteração salva",ShadowToast.getTextOfLatestToast())
        assertEquals(1,ShadowToast.shownToastCount())
    }

    @Suppress("DEPRECATION")
    @Test fun foregroundFeedbackUsesInverseCapsuleWithoutLogoAndPreservesDuration() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val toast = CajuzActionToast.makeText(activity, R.string.carluz_toast_saved, Toast.LENGTH_LONG)
        val view = toast.view as android.widget.LinearLayout
        assertEquals(2, view.childCount)
        assertEquals(activity.getString(R.string.carluz_toast_saved), (view.getChildAt(1) as TextView).text.toString())
        assertEquals(Toast.LENGTH_LONG, toast.duration)
        assertFalse(view.isClickable)
        controller.pause().stop().destroy()
    }

    @Test fun inversePaletteIsReadableInBothModes() {
        val context = RuntimeEnvironment.getApplication()
        val light = cajuzToastPalette(context, WuppThemeMode.LIGHT)
        val dark = cajuzToastPalette(context, WuppThemeMode.AMOLED)
        assertTrue(Color(light.surface).red < Color(dark.surface).red)
        assertTrue(paletteContrast(Color(light.surface), Color(light.ink)) >= 4.5f)
        assertTrue(paletteContrast(Color(dark.surface), Color(dark.ink)) >= 4.5f)
    }

    @Test fun successPendingAndErrorsNeverShareMisleadingCheckmark() {
        val context = RuntimeEnvironment.getApplication()
        assertEquals(CajuzToastTone.SUCCESS, cajuzToastTone(context, context.getString(R.string.carluz_toast_saved)))
        assertEquals(CajuzToastTone.PENDING, cajuzToastTone(context, context.getString(R.string.carluz_toast_saved_pending)))
        assertEquals(CajuzToastTone.WARNING, cajuzToastTone(context, context.getString(R.string.carluz_toast_save_failed)))
        assertEquals(CajuzToastTone.INFO, cajuzToastTone(context, "mensagem genérica"))
    }
}
