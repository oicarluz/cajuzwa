package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
        ui.onNode(isToggleable()).performClick()
        ui.onNodeWithTag("finance-launch-count-minus").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithTag("finance-launch-count-plus").performClick()
        ui.onNodeWithTag("finance-launch-count-value").assertTextEquals("3")
        ui.onNodeWithTag("finance-launch-split-preview").assertExists()
        ui.onNodeWithTag("finance-fullscreen-editor").captureRoboImage("build/outputs/roborazzi/cajuz_finance_installment_$modeName.png")
        ui.onNodeWithContentDescription(ctx.getString(R.string.carluz_finance_day)).performScrollTo().performClick()
        ui.onNodeWithText(ctx.getString(R.string.carluz_google_event_cancel)).performClick()
        ui.onNodeWithText(ctx.getString(R.string.common_save)).assertIsEnabled().performClick()
        ui.runOnIdle {
            assertEquals(FinanceLaunchMode.CREDIT,savedMode)
            assertEquals("financeInstallment",savedKind)
            assertEquals("3",payload?.get("count"))
            assertEquals("14990",payload?.get("cents"))
            assertEquals(card.op.entityId,payload?.get("cardId"))
            assertEquals(java.time.LocalDate.now().toString(),payload?.get("day"))
        }
    }
    @Test fun existingInstallmentCanEditCountAndSaveExactLedgerPayload(){
        configure()
        val bank=DriveRecord(DriveOp.create("financeBank",data=mapOf("wallet" to "personal","title" to "Banco teste","color" to "#820AD1","opening" to "10000")),false)
        val card=DriveRecord(DriveOp.create("financeCard",data=mapOf("wallet" to "personal","bankId" to bank.op.entityId,"title" to "Cartão teste","color" to "#820AD1","closing" to "20","due" to "10","limit" to "100000")),false)
        val records=listOf(bank,card)
        val day=java.time.LocalDate.now().minusDays(1)
        val cycle=financeInvoiceMonth(day,20)
        val installment=DriveOp.create("financeInstallment",data=mapOf("cardId" to card.op.entityId,
            "day" to day.toString(),"firstCycle" to cycle.toString(),"count" to "4","cents" to "1001",
            "title" to "Compra fictícia","category" to "Moradia"))
        val ledger=listOf(DriveRecord(installment,false))
        val view=projectFinanceLedger(records,ledger)
        var payload:Map<String,Any>?=null
        ui.setContent { Theme {
            FinanceLedgerDialog(LedgerEditor("financeInstallment",installment),view,records,records+ledger,emptyList(),
                false,false,dismiss={},save={payload=it})
        } }
        ui.onNodeWithTag("finance-ledger-count-value").performScrollTo().assertTextEquals("4")
        ui.onNodeWithTag("finance-ledger-count-minus").performClick()
        ui.onNodeWithTag("finance-ledger-count-value").assertTextEquals("3")
        ui.onNodeWithTag("finance-ledger-split-preview").assertExists()
        ui.onNodeWithTag("finance-fullscreen-editor").captureRoboImage("build/outputs/roborazzi/cajuz_finance_ledger_installment_$modeName.png")
        ui.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.common_save)).assertIsEnabled().performClick()
        ui.runOnIdle {
            assertEquals("3",payload?.get("count"))
            assertEquals("1001",payload?.get("cents"))
            assertEquals(day.toString(),payload?.get("day"))
            assertEquals(cycle.toString(),payload?.get("firstCycle"))
            assertEquals(card.op.entityId,payload?.get("cardId"))
        }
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
    @Test fun overviewUsesCompactSelectorAndPreservesBankNavigation(){
        configure()
        val records=listOf(
            DriveRecord(DriveOp.create("financeBank",data=mapOf("wallet" to "personal","title" to "Nubank","color" to "#820AD1","opening" to "152340")),false),
            DriveRecord(DriveOp.create("financeBank",data=mapOf("wallet" to "personal","title" to "Banco do Brasil","color" to "#123456","opening" to "82350")),false)
        )
        val banks=financeItems(records)
        val cash=FinanceCashBook(234690L,460000L,225310L)
        val amount={value:Long->java.text.NumberFormat.getCurrencyInstance(java.util.Locale.forLanguageTag("pt-BR"))
            .format(java.math.BigDecimal.valueOf(value,2))}
        val ctx=RuntimeEnvironment.getApplication()
        val labels=listOf(R.string.carluz_fin_ledger_summary,R.string.carluz_fin_ledger_goals,R.string.carluz_fin_ledger_recurring).map{ctx.getString(it)}
        var chosen=0
        var opened:String?=null
        ui.setContent { Theme {
            var selected by remember { mutableIntStateOf(0) }
            Column(Modifier.fillMaxSize()){
                FinanceSectionStrip(listOf(stringResource(R.string.carluz_finance_overview),
                    stringResource(R.string.carluz_fin_ledger_current),stringResource(R.string.carluz_finance_cards)),0,true){}
                Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),
                    verticalArrangement=Arrangement.spacedBy(8.dp)){
                    FinanceOverviewToolbar(selected,true){selected=it;chosen=it}
                    when(selected){
                        0->{
                            FinanceCashOverview(cash,amount)
                            FinanceCategoryBars(listOf("Moradia" to 183400L,"Alimentação" to 41910L),amount,remember{mutableStateOf(1f)})
                            androidx.compose.material3.Text(stringResource(R.string.carluz_finance_banks),
                                style=androidx.compose.material3.MaterialTheme.typography.titleMedium)
                            banks.forEach{bank->FinanceBankRow(bank,amount(bank.number("opening")),records){opened=bank.id}}
                        }
                        else->androidx.compose.material3.Text("body-$selected")
                    }
                }
            }
        } }
        val summary=ui.onNodeWithContentDescription(labels[0])
        summary.assertIsDisplayed().assertIsSelected()
        ui.onNodeWithText(amount(cash.currentBankBalance)).assertIsDisplayed()
        ui.onNodeWithText(amount(cash.income)).assertIsDisplayed()
        // The same total appears in the cash summary and category chart by design.
        val expenseTotals=ui.onAllNodesWithText(amount(cash.expense))
        expenseTotals.assertCountEquals(2)
        expenseTotals[0].assertIsDisplayed()
        expenseTotals[1].assertIsDisplayed()
        val active=ui.onNodeWithTag("finance-overview-segment-0").fetchSemanticsNode().boundsInRoot
        val inactive=ui.onNodeWithTag("finance-overview-segment-1").fetchSemanticsNode().boundsInRoot
        assertTrue(active.width>inactive.width)
        assertTrue(active.right<=inactive.left)
        ui.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_finance_overview_$modeName.png")
        ui.onNodeWithText("Banco do Brasil").assertIsDisplayed().assertHasClickAction().performClick()
        ui.runOnIdle{assertEquals(banks.first{it.title=="Banco do Brasil"}.id,opened)}
        for(index in listOf(1,2,0)){
            ui.onNodeWithContentDescription(labels[index]).assertIsDisplayed().performClick().assertIsSelected()
            ui.runOnIdle{assertEquals(index,chosen)}
            labels.filterIndexed{i,_->i!=index}.forEach{other->
                ui.onNodeWithContentDescription(other).assertIsNotSelected()
            }
            if(index!=0)ui.onNodeWithText("body-$index").assertIsDisplayed()
        }
    }
}
