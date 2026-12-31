package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.ui.icons.WuppGlyphs
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ComposerAttachmentGridScreenshotTest(private val dark: Boolean) {
    @get:Rule val compose = createComposeRule()
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun params(): List<Array<Any>> = listOf(arrayOf<Any>(true), arrayOf<Any>(false))
    }

    @Test fun compactMenuAllActions() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h760dp-xxhdpi")
        var pressed = ""
        val labels = listOf("Galeria", "Câmera", "Localização", "Contato", "Documento", "Enquete",
            "Áudios", "Figurinhas", "Papel de parede", "Privacidade", "Agendar mensagem", "Qualidade HD", "Fila de agendamentos")
        val icons = listOf(Icons.Rounded.Collections, Icons.Rounded.PhotoCamera, Icons.Rounded.LocationOn,
            Icons.Rounded.Person, Icons.Rounded.Description, WuppGlyphs.AttachPoll, WuppGlyphs.AttachAudio,
            WuppGlyphs.AttachSticker, WuppGlyphs.AttachWallpaper, WuppGlyphs.AttachPrivacy, Icons.Rounded.Schedule,
            Icons.Rounded.HighQuality, Icons.Rounded.EventNote)
        val tints = listOf(0xff0a84ff, 0xfff43f5e, 0xff10b981, 0xff0ea5e9, 0xff8b5cf6, 0xfff59e0b, 0xfff97316,
            0xffec4899, 0xff06b6d4, 0xff6366f1, 0xff6366f1, 0xff22c55e, 0xff0ea5e9)
        compose.setContent {
            WuppTheme(themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                assetManager = LocalContext.current.assets) {
                val colors = LocalWaColors.current
                Column(Modifier.fillMaxWidth().background(colors.chatCanvas)) {
                    ComposerAttachmentGrid(labels.mapIndexed { index, label ->
                        ComposerAttachItem(icons[index], label, Color(tints[index]), active = index == 11) { pressed = label }
                    }, colors, onDismiss = {})
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_attachment_grid_${if (dark) "dark" else "light"}.png")
        for (label in listOf("Galeria", "Documento", "Privacidade", "Qualidade HD")) {
            compose.onNodeWithText(label).performClick()
            compose.runOnIdle { assertEquals(label, pressed) }
        }
    }
}
