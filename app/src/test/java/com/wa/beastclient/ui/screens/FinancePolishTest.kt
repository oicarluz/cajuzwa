package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Fictitious local records; no account, network or real transaction. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],application=Application::class)
class FinancePolishTest(private val dark:Boolean) {
    @get:Rule val ui=createComposeRule()
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name="dark={0}")
        fun modes():List<Array<Any>> = listOf(arrayOf<Any>(false),arrayOf<Any>(true))
    }
    private val modeName get()=if(dark)"dark" else "light"
    private fun configure(){
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
    }
    @Composable
    private fun Theme(content:@Composable ()->Unit){
        WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
            accentColor=WuppAccentColor.EMERALD,useSystemFont=true,
            assetManager=LocalContext.current.assets,content=content)
    }
    @Test fun editorCapturesCompactSelectorsAndPreservesPayload(){
        configure()
        val bank=DriveRecord(DriveOp.create("financeBank",data=mapOf("wallet" to "personal","title" to "Nubank","color" to "#820AD1","opening" to "10000")),false)
        val card=DriveRecord(DriveOp.create("financeCard",data=mapOf("wallet" to "personal","bankId" to bank.op.entityId,"title" to "Cartão Visa","color" to "#820AD1","closing" to "20","due" to "10","limit" to "100000")),false)
        val records=listOf(bank,card)
        val view=projectFinanceLedger(records,emptyList())
        var payload:Map<String,Any>?=null
        var savedMode:FinanceLaunchMode?=null
        var savedKind:String?=null
        ui.setContent { Theme {
            FinanceLaunchDialog(FinanceLaunchRequest(FinanceLaunchMode.PIX,bank.op.entityId,card.op.entityId,"Moradia"),
                view,records,emptyList(),false,false,dismiss={},save={mode,kind,data->
                    savedMode=mode;savedKind=kind;payload=data
                })
        } }
        ui.onNodeWithTag("finance-fullscreen-editor").assertIsDisplayed()
        ui.onNodeWithTag("finance-launch-amount").assertIsFocused().performTextReplacement("149,90")
        ui.onNodeWithTag("finance-launch-title").performTextReplacement("Conta de energia")
        ui.onNodeWithText("Nubank",useUnmergedTree=true).assertExists()
        ui.onNodeWithText("Moradia",useUnmergedTree=true).assertExists()
        ui.onNodeWithTag("finance-fullscreen-editor").captureRoboImage("build/outputs/roborazzi/cajuz_finance_editor_$modeName.png")
        val ctx=RuntimeEnvironment.getApplication()
        ui.onNodeWithText(ctx.getString(R.string.common_save)).assertIsEnabled().performClick()
        ui.runOnIdle {
            assertEquals(FinanceLaunchMode.PIX,savedMode)
            assertEquals("financeWalletEntry",savedKind)
            assertEquals("14990",payload?.get("cents"))
            assertEquals("Moradia",payload?.get("__category"))
            assertEquals(bank.op.entityId,payload?.get("target"))
            assertEquals("expense",payload?.get("direction"))
        }
        ui.onNodeWithText(ctx.getString(R.string.carluz_fin_launch_credit)).performClick()
        ui.onNodeWithText("Cartão Visa",useUnmergedTree=true).assertExists()
        ui.onNodeWithTag("finance-launch-installment").assertExists()
        ui.onNodeWithTag("finance-fullscreen-editor").captureRoboImage("build/outputs/roborazzi/cajuz_finance_credit_editor_$modeName.png")
    }
    @Test fun donutAndLegendShareSpaceWithoutLosingAmounts(){
        configure()
        val values=listOf("Moradia" to 28779L,"Alimentação fora de casa" to 6500L,"Lazer" to 400L)
        ui.setContent { Theme {
            Box(Modifier.fillMaxSize().padding(16.dp)){
                val sweep=remember { mutableStateOf(1f) }
                FinanceCategoryBars(values,{value->
                    java.text.NumberFormat.getCurrencyInstance(java.util.Locale.forLanguageTag("pt-BR"))
                        .format(java.math.BigDecimal.valueOf(value,2))
                },sweep)
            }
        } }
        ui.onNodeWithText("Moradia").assertIsDisplayed()
        ui.onNodeWithText("Alimentação fora de casa").assertIsDisplayed()
        ui.onNodeWithText("Lazer").assertIsDisplayed()
        ui.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_finance_chart_$modeName.png")
        assertEquals(144.dp,financeListBottomInset(64.dp,true))
        assertEquals(64.dp,financeListBottomInset(64.dp,false))
    }
}
