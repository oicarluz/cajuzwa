package com.wa.beastclient.ui.screens

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class)
class CajuzToastTest {
    @Test fun nonBlockingFeedbackUsesPlatformToast() {
        val app=RuntimeEnvironment.getApplication()
        ShadowToast.reset()
        cajuzToast(app," ")
        assertNull(ShadowToast.getTextOfLatestToast())
        cajuzToast(app,"Alteração salva")
        assertEquals("Alteração salva",ShadowToast.getTextOfLatestToast())
        assertEquals(1,ShadowToast.shownToastCount())
    }
}
