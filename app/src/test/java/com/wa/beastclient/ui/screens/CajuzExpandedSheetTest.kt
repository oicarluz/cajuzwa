package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.AppStrings
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.ui.components.CajuzExpandedDialog
import com.wa.beastclient.ui.components.CajuzExpandedSheet
import com.wa.beastclient.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],application=Application::class,qualifiers="pt-rBR-w411dp-h860dp-xxhdpi")
class CajuzExpandedSheetTest(private val dark:Boolean,private val largeFont:Boolean) {
    @get:Rule val ui=createComposeRule()
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name="dark={0}_large={1}")
        fun modes():List<Array<Any>> = listOf(arrayOf<Any>(false,false),arrayOf<Any>(true,false),arrayOf<Any>(false,true))
    }
    private val mode get()=if(largeFont)"large_font" else if(dark)"dark" else "light"
    private fun setup() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        if(largeFont) RuntimeEnvironment.setFontScale(1.3f)
    }
    @Composable private fun Theme(content:@Composable ()->Unit) {
        WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
            accentColor=WuppAccentColor.EMERALD,useSystemFont=true,assetManager=LocalContext.current.assets,content=content)
    }
    @Test fun longEditorScrollsAndSavesOnlyExplicitly() {
        setup()
        var saves=0
        var open by mutableStateOf(true)
        var draft by mutableStateOf("")
        ui.setContent {
            Theme {
                Surface(Modifier.fillMaxSize()) {
                    Column { Text("Perfil"); if(open) CajuzExpandedDialog(
                        onDismissRequest={open=false},
                        title={Text("Editar configuração")},
                        text={Column {
                            OutlinedTextField(draft,{draft=it},label={Text("Nome")},modifier=Modifier.testTag("expanded-name"))
                            repeat(24){ Text("Opção ${it+1}",Modifier.height(48.dp)) }
                        }},
                        confirmButton={Button(onClick={saves++;open=false}){Text("Salvar")}}
                    )}
                }
            }
        }
        ui.onNodeWithTag("expanded-name").performClick().performTextInput("Teste")
        ui.onNodeWithText("Opção 24").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Salvar").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-expanded-sheet").captureRoboImage("build/outputs/roborazzi/cajuz_expanded_editor_${mode}.png")
        ui.onNodeWithText("Salvar").performClick()
        ui.runOnIdle { assertEquals(1,saves);assertEquals("Teste",draft);assertFalse(open) }
        ui.onNodeWithText("Perfil").assertIsDisplayed()
    }
    @Test fun expandedViewerKeepsListBoundedAndClosesToParent() {
        setup()
        var open by mutableStateOf(true)
        ui.setContent {
            Theme {
                Surface(Modifier.fillMaxSize()) {
                    Column { Text("Menu principal")
                        if(open) CajuzExpandedDialog(onDismissRequest={open=false},scrollBody=false,
                            title={Text("Histórico fictício")},
                            text={LazyColumn(Modifier.fillMaxSize()){items((1..60).toList()){Text("Registro $it",Modifier.height(48.dp))}}},
                            confirmButton={TextButton(onClick={open=false}){Text("Fechar painel")}}
                        )
                    }
                }
            }
        }
        ui.onNodeWithText("Histórico fictício").assertIsDisplayed()
        ui.onNodeWithTag("cajuz-expanded-sheet").captureRoboImage("build/outputs/roborazzi/cajuz_expanded_viewer_${mode}.png")
        ui.onNodeWithText("Fechar painel").assertIsDisplayed().performClick()
        ui.runOnIdle{assertFalse(open)}
        ui.onNodeWithText("Menu principal").assertIsDisplayed()
    }
}
