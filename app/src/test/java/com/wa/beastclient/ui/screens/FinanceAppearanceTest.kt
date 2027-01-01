package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.paletteContrast
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h640dp")
class FinanceAppearanceTest {
    @get:Rule val ui = createComposeRule()

    @Test fun compactSyncSignalsKeepStateAccessibleWithoutAutomaticPopup(){
        val context=RuntimeEnvironment.getApplication()
        ui.setContent{
            WuppTheme(themeMode=WuppThemeMode.LIGHT,useSystemFont=true,assetManager=LocalContext.current.assets){
                Column{
                    CajuzSyncInline(CajuzSyncTone.WORKING)
                    CajuzSyncInline(CajuzSyncTone.OFFLINE)
                    CajuzSyncNotice(0)
                }
            }
        }
        ui.onNodeWithContentDescription(context.getString(R.string.carluz_sync_working)).assertIsDisplayed()
        ui.onNodeWithContentDescription(context.getString(R.string.carluz_sync_offline)).assertIsDisplayed()
        ui.onNodeWithText(context.getString(R.string.carluz_sync_confirmed)).assertDoesNotExist()
    }

    @Test fun launchTargetsAreSeparatedAndArchivedAccountsExcluded(){
        val bank=DriveRecord(DriveOp.create("financeBank",data=mapOf("wallet" to "personal","title" to "Bank","color" to "#123456","opening" to "10000")),false)
        val card=DriveRecord(DriveOp.create("financeCard",data=mapOf("wallet" to "personal","bankId" to bank.op.entityId,"title" to "Credit","color" to "#123456","closing" to "20","due" to "10","limit" to "100000")),false)
        val pocket=DriveRecord(DriveOp.create("financePocket",data=mapOf("wallet" to "personal","bankId" to bank.op.entityId,"title" to "Pocket","opening" to "0")),false)
        val archived=DriveRecord(DriveOp.create("financeBank",data=bank.op.data!!+("title" to "Archived"),financeArchived=true),false)
        val records=listOf(bank,card,pocket,archived)
        val view=projectFinanceLedger(records,emptyList())
        assertEquals(listOf(bank.op.entityId),financeLaunchTargets(FinanceLaunchMode.PIX,view,records).map{it.id})
        assertEquals(listOf(card.op.entityId),financeLaunchTargets(FinanceLaunchMode.CREDIT,view,records).map{it.id})
        assertEquals(setOf(bank.op.entityId,pocket.op.entityId),financeLaunchTargets(FinanceLaunchMode.TRANSFER,view,records).map{it.id}.toSet())
        assertEquals(bank.op.entityId,financeInitialPaymentTarget("",financeLaunchTargets(FinanceLaunchMode.PIX,view,records)))
        assertEquals(card.op.entityId,financeInitialPaymentTarget("",financeLaunchTargets(FinanceLaunchMode.CREDIT,view,records)))
        assertEquals("",financeInitialPaymentTarget(archived.op.entityId,financeLaunchTargets(FinanceLaunchMode.PIX,view,records)))
        val cash=financeLaunchTargets(FinanceLaunchMode.TRANSFER,view,records)
        assertEquals("",financeInitialPaymentTarget("",cash))
        assertEquals(pocket.op.entityId,financeInitialPaymentTarget(pocket.op.entityId,cash))
        assertEquals(listOf(334L,333L,333L),financeLaunchInstallmentAmounts(1000L,3))
        assertEquals(1000L,financeLaunchInstallmentAmounts(1000L,3).sum())
        assertTrue(financeLaunchInstallmentAmounts(1L,2).isEmpty())
    }

    @Test fun unifiedLaunchOpensCreditAndShowsExactInstallmentPreview(){
        val bank=DriveRecord(DriveOp.create("financeBank",data=mapOf("wallet" to "personal","title" to "Bank","color" to "#123456","opening" to "10000")),false)
        val card=DriveRecord(DriveOp.create("financeCard",data=mapOf("wallet" to "personal","bankId" to bank.op.entityId,"title" to "Credit","color" to "#123456","closing" to "20","due" to "10","limit" to "100000")),false)
        val records=listOf(bank,card)
        val view=projectFinanceLedger(records,emptyList())
        ui.setContent{WuppTheme(themeMode=WuppThemeMode.LIGHT,useSystemFont=true,assetManager=LocalContext.current.assets){
            FinanceLaunchDialog(FinanceLaunchRequest(FinanceLaunchMode.CREDIT,bank.op.entityId,card.op.entityId),view,records,emptyList(),false,false,
                dismiss={},save={_,_,_->throw AssertionError("Incomplete draft must not save")})
        }}
        ui.onNodeWithTag("finance-fullscreen-editor").assertIsDisplayed()
        ui.onNodeWithTag("finance-launch-installment").assertExists()
        ui.onNodeWithTag("finance-launch-amount").assertIsFocused().performTextInput("10,00")
        ui.onNode(isToggleable()).performClick()
        ui.onNodeWithTag("finance-launch-count-minus").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithTag("finance-launch-count-plus").assertIsEnabled().performClick()
        ui.onNodeWithTag("finance-launch-count-value").assertTextEquals("3")
        ui.onNodeWithTag("finance-launch-split-preview").assertExists()
        ui.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.common_save)).assertIsNotEnabled()
        ui.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.carluz_fin_launch_pix)).performClick()
        ui.onNodeWithTag("finance-launch-installment").assertDoesNotExist()
        ui.onNodeWithTag("finance-launch-count").assertDoesNotExist()
        ui.onNodeWithTag("finance-launch-amount").assertExists()
    }

    @Test fun installmentStepperEnforcesBoundsAndBusyState(){
        var count by mutableIntStateOf(2)
        var enabled by mutableStateOf(true)
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.LIGHT,useSystemFont=true,assetManager=LocalContext.current.assets) {
            FinanceInstallmentStepper(count,enabled,{count=it})
        } }
        val minus=ui.onNodeWithTag("finance-installment-count-minus")
        val plus=ui.onNodeWithTag("finance-installment-count-plus")
        minus.assertIsNotEnabled()
        plus.assertIsEnabled().performClick()
        ui.onNodeWithTag("finance-installment-count-value").assertTextEquals("3")
        minus.performClick().assertIsNotEnabled()
        ui.runOnIdle{count=119}
        plus.performClick().assertIsNotEnabled()
        ui.onNodeWithTag("finance-installment-count-value").assertTextEquals("120")
        ui.runOnIdle {enabled=false}
        minus.assertIsNotEnabled()
        plus.assertIsNotEnabled()
    }

    @Test fun monthHeadingUsesMaterialDatePickerAndMonthlyDayRulesRemainNumeric(){
        val ctx=RuntimeEnvironment.getApplication()
        val initial=YearMonth.of(2026,12)
        var month by mutableStateOf(initial)
        var monthCalls=0
        var closing by mutableStateOf("")
        ui.setContent { WuppTheme(themeMode=WuppThemeMode.LIGHT,useSystemFont=true,assetManager=LocalContext.current.assets) {
            Column(Modifier.fillMaxSize()){
                FinanceMonth(month,Locale.forLanguageTag("pt-BR")){month=it;monthCalls++}
                FinanceMonthlyDayPicker(closing,R.string.carluz_finance_closing,true,{closing=it})
            }
        } }
        ui.onNodeWithTag("finance-month-picker").assertHasClickAction().performClick()
        ui.onNodeWithTag("finance-month-calendar").assertExists()
        ui.onNodeWithText(ctx.getString(R.string.carluz_google_event_cancel)).performClick()
        ui.runOnIdle{assertEquals(0,monthCalls)}
        ui.onNodeWithTag("finance-month-picker").performClick()
        ui.onNodeWithText(ctx.getString(R.string.carluz_google_event_save)).performClick()
        ui.runOnIdle{assertEquals(1,monthCalls);assertEquals(initial,month)}
        ui.onNodeWithContentDescription(ctx.getString(R.string.carluz_finance_closing)).performClick()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        ui.onNodeWithTag("finance-monthly-day-31").performClick()
        ui.runOnIdle{assertEquals("31",closing)}
        ui.onNodeWithContentDescription(ctx.getString(R.string.carluz_finance_closing)).performClick()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        ui.onNodeWithTag("finance-monthly-day-31").assertIsSelected()
        ui.onNodeWithText(ctx.getString(android.R.string.cancel)).performClick()
        ui.runOnIdle{assertEquals("31",closing)}
    }

    @Test fun launchFabStaysPresentDuringSync(){
        var enabled by mutableStateOf(true)
        var clicked=0
        ui.setContent{WuppTheme(themeMode=WuppThemeMode.LIGHT,useSystemFont=true,assetManager=LocalContext.current.assets){
            FinanceLaunchFab(enabled){clicked++}
        }}
        ui.onNodeWithTag("finance-launch-fab").assertIsDisplayed().performClick()
        ui.runOnIdle{assertEquals(1,clicked);enabled=false}
        ui.onNodeWithTag("finance-launch-fab").assertIsDisplayed().assertIsNotEnabled()
        ui.runOnIdle{enabled=true}
        ui.onNodeWithTag("finance-launch-fab").assertIsDisplayed().performClick()
        ui.runOnIdle{assertEquals(2,clicked)}
    }

    @Test fun overviewCardListUsesExpandableRowsInDarkMode() = checkExpandableCards(WuppThemeMode.AMOLED)
    @Test fun overviewCardListUsesExpandableRowsInLightMode() = checkExpandableCards(WuppThemeMode.LIGHT)

    private fun checkExpandableCards(mode:WuppThemeMode){
        val ctx=RuntimeEnvironment.getApplication()
        val first=FinanceOverviewCardSummary("bb","Banco do Brasil","R$ 6,50","R$ 9.893,50",
            "R$ 9.900,00","R$ 6,50","R$ 0,00","R$ 6,50","30/12","10/01",.0007f)
        val second=FinanceOverviewCardSummary("nu","Nu PJ","R$ 523,24","R$ 329,04",
            "R$ 2.800,00","R$ 2.470,96","R$ 100,00","R$ 623,24","04/01","11/01",.8825f)
        var opened:String?=null
        var bg=Color.Unspecified
        ui.setContent{
            WuppTheme(themeMode=mode,useSystemFont=true,assetManager=LocalContext.current.assets){
                var expanded by remember{mutableStateOf<String?>(null)}
                bg=MaterialTheme.colorScheme.surfaceContainer
                Column(Modifier.fillMaxSize().padding(horizontal=16.dp)){
                    FinanceOverviewCardList(listOf(first,second),expanded,true,
                        onExpand={expanded=if(expanded==it)null else it},
                        onStatement={opened=it},badge={Box(Modifier.size(39.dp,36.dp))})
                }
            }
        }
        ui.onNodeWithText(ctx.getString(R.string.carluz_fin_overview_invoice_column)).assertIsDisplayed()
        ui.onNodeWithText(ctx.getString(R.string.carluz_fin_overview_available_column)).assertIsDisplayed()
        ui.onNodeWithTag("finance-overview-details-bb").assertDoesNotExist()
        ui.onNodeWithTag("finance-overview-details-nu").assertDoesNotExist()
        for(value in listOf(first.invoice,first.available,second.invoice,second.available)){
            val layouts=mutableListOf<TextLayoutResult>()
            ui.onNodeWithText(value,useUnmergedTree=true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
            assertFalse(value,layouts.single().hasVisualOverflow)
        }
        val inks=mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(second.available,useUnmergedTree=true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(inks)}
        assertTrue(paletteContrast(inks.single().layoutInput.style.color,bg)>=4.5f)
        ui.onNodeWithTag("finance-overview-card-bb").assertHasClickAction().performClick()
        ui.onNodeWithTag("finance-overview-details-bb").assertIsDisplayed()
        ui.onNodeWithTag("finance-overview-card-nu").performClick()
        ui.onNodeWithTag("finance-overview-details-bb").assertDoesNotExist()
        ui.onNodeWithTag("finance-overview-details-nu").assertIsDisplayed()
        ui.onNodeWithText(second.paid,useUnmergedTree=true).assertIsDisplayed()
        ui.onNodeWithText(second.total,useUnmergedTree=true).assertIsDisplayed()
        ui.onNodeWithText(second.due,useUnmergedTree=true).assertIsDisplayed()
        ui.onNodeWithTag("finance-overview-statement-nu").performClick()
        ui.runOnIdle{assertEquals("nu",opened)}
        ui.onNodeWithTag("finance-overview-card-nu").performClick()
        ui.onNodeWithTag("finance-overview-details-nu").assertDoesNotExist()
    }

    @Test fun overviewCardNamesOmitDuplicateNetworkButKeepDistinctCards(){
        val titles=financeOverviewCardNames(listOf("bb" to "Banco do Brasil - Visa","nu" to "Nu PJ - MasterCard","p" to "Pierre MasterCard"))
        assertEquals("Banco do Brasil",titles["bb"])
        assertEquals("Nu PJ",titles["nu"])
        assertEquals("Pierre",titles["p"])
        val duplicate=financeOverviewCardNames(listOf("1" to "Nu Visa","2" to "Nu Mastercard"))
        assertEquals("Nu Visa",duplicate["1"])
        assertEquals("Nu Mastercard",duplicate["2"])
    }

    @Test fun statementTextAndMonthNavigationWorkInDarkMode() = checkStatement(WuppThemeMode.AMOLED)
    @Test fun statementTextAndMonthNavigationWorkInLightMode() = checkStatement(WuppThemeMode.LIGHT)

    private fun checkStatement(mode: WuppThemeMode) {
        var ink = Color.Unspecified
        var background = Color.Unspecified
        var cardBackground = Color.Unspecified
        val context = RuntimeEnvironment.getApplication()
        val locale = Locale.forLanguageTag("pt-BR")
        val initial = YearMonth.of(2026, 12)
        val monthFormat = DateTimeFormatter.ofPattern("MMM yyyy", locale)
        val netLabel = context.getString(R.string.carluz_finance_month_net)
        val totals = context.getString(R.string.carluz_finance_totals, "R$ 50,00", "R$ 8,00")
        ui.setContent {
            WuppTheme(themeMode = mode, useSystemFont = true, assetManager = LocalContext.current.assets) {
                var month by remember { mutableStateOf(initial) }
                ink = MaterialTheme.colorScheme.onSurface
                background = MaterialTheme.colorScheme.surface
                cardBackground = MaterialTheme.colorScheme.surfaceContainer
                assertEquals(ink, LocalContentColor.current)
                Column {
                    Text("Ambient text")
                    FinanceMonth(month, locale) { month = it }
                    FinanceMonthSummary("R$ 42,00", "R$ 50,00", "R$ 8,00")
                }
            }
        }
        fun actualColor(label: String): Color {
            val layouts = mutableListOf<TextLayoutResult>()
            ui.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            return layouts.single().layoutInput.style.color
        }
        assertEquals(ink, actualColor("Ambient text"))
        assertTrue(paletteContrast(actualColor(initial.format(monthFormat)), background) >= 4.5f)
        for (label in listOf("R$ 42,00", netLabel, totals)) {
            assertTrue(label, paletteContrast(actualColor(label), cardBackground) >= 4.5f)
        }
        val previous = context.getString(R.string.carluz_finance_previous)
        val next = context.getString(R.string.carluz_finance_next)
        ui.onNodeWithText(previous).assertDoesNotExist()
        ui.onNodeWithText(next).assertDoesNotExist()
        ui.onNodeWithContentDescription(previous).assertHasClickAction().performClick()
        ui.onNodeWithText(initial.minusMonths(1).format(monthFormat)).assertExists()
        ui.onNodeWithContentDescription(next).assertHasClickAction().performClick()
        ui.onNodeWithText(initial.format(monthFormat)).assertExists()
    }

    @Test fun compactMonthFitsBesideFinanceTitleAndAvatarAndUpdatesTheBody() {
        val ctx = RuntimeEnvironment.getApplication()
        val locale = Locale.forLanguageTag("pt-BR")
        val initial = YearMonth.of(2026, 12)
        val formatter = DateTimeFormatter.ofPattern("MMM yyyy", locale)
        ui.setContent {
            WuppTheme(themeMode = WuppThemeMode.AMOLED, useSystemFont = true, assetManager = LocalContext.current.assets) {
                val state = remember { mutableStateOf(initial) }
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().padding(start=16.dp, end=8.dp)) {
                        CajuzHomeHeaderRow {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Finanças", fontSize=32.sp, fontWeight=androidx.compose.ui.text.font.FontWeight.ExtraBold, modifier=Modifier.weight(1f, fill=false), maxLines=1, overflow=TextOverflow.Ellipsis)
                                FinanceMonth(state.value, locale, compact=true) { state.value = it }
                            }
                            Box(Modifier.size(48.dp).testTag("profile"))
                        }
                    }
                    Text("body-${state.value}")
                }
            }
        }
        val title = ui.onNodeWithText("Finanças").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val month = ui.onNodeWithText(initial.format(formatter)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val avatar = ui.onNodeWithTag("profile").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(title.right <= month.left && month.right <= avatar.left)
        assertTrue(month.center.y in title.top..title.bottom)
        val titleLayouts = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText("Finanças").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleLayouts) }
        assertFalse(titleLayouts.single().hasVisualOverflow)
        ui.onNodeWithContentDescription(ctx.getString(R.string.carluz_finance_previous)).performClick()
        ui.onNodeWithText(initial.minusMonths(1).format(formatter)).assertExists()
        ui.onNodeWithText("body-2026-11").assertExists()
        ui.onNodeWithContentDescription(ctx.getString(R.string.carluz_finance_next)).performClick()
        ui.onNodeWithText("body-2026-12").assertExists()
    }

    @Test fun prioritySummaryKeepsAllAmountsReadableOnNarrowDisplay() {
        val cash=FinanceCashBook(428000,240000,92000)
        val amount={value:Long->java.text.NumberFormat.getCurrencyInstance(java.util.Locale.forLanguageTag("pt-BR"))
            .format(java.math.BigDecimal.valueOf(value,2))}
        ui.setContent {
            WuppTheme(themeMode=WuppThemeMode.AMOLED,useSystemFont=true,assetManager=LocalContext.current.assets) {
                Column(Modifier.width(280.dp).padding(12.dp)) {
                    FinancePriorityCashOverview(cash,amount)
                }
            }
        }
        ui.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_finance_priority_narrow.png")
        listOf(cash.currentBankBalance,cash.income,cash.expense).forEach { value ->
            val node=ui.onNodeWithText(amount(value),useUnmergedTree=true).assertIsDisplayed()
            val layouts=mutableListOf<TextLayoutResult>()
            node.performSemanticsAction(SemanticsActions.GetTextLayoutResult){it(layouts)}
            val layout=layouts.single()
            assertFalse("Amount ${amount(value)} size=${layout.size} width=${layout.didOverflowWidth} height=${layout.didOverflowHeight} font=${layout.layoutInput.style.fontSize}",layout.hasVisualOverflow)
        }
        ui.onNodeWithTag("finance-overview-toolbar").assertDoesNotExist()
    }

    @Test fun cardToolbarSelectsCardsAcrossBanksWithoutBankFilter() {
        val ctx=RuntimeEnvironment.getApplication()
        val cardLabel=ctx.getString(R.string.carluz_finance_cards)
        val bankLabel=ctx.getString(R.string.carluz_finance_bank)
        val categoryLabel=ctx.getString(R.string.carluz_fin_ledger_category)
        val cards=listOf("nu" to "Nu · Visa", "bb" to "BB · Elo")
        ui.setContent{
            WuppTheme(themeMode=WuppThemeMode.AMOLED,useSystemFont=true,assetManager=LocalContext.current.assets){
                var card by remember{mutableStateOf("")}
                var category by remember{mutableStateOf("")}
                FinanceCardToolbar(cards.firstOrNull{it.first==card}?.second,card,cards,
                    category,listOf("food" to "Alimentação"),{card=it},{category=it})
            }
        }
        ui.onNodeWithContentDescription(bankLabel).assertDoesNotExist()
        ui.onNodeWithContentDescription(cardLabel).performClick()
        ui.onNodeWithText("Nu · Visa").assertExists()
        ui.onNodeWithText("BB · Elo").performClick()
        ui.onNodeWithText("BB · Elo").assertIsDisplayed()
        ui.onNodeWithContentDescription("$cardLabel: BB · Elo").performClick()
        ui.onNodeWithText("Nu · Visa").performClick()
        ui.onNodeWithContentDescription(categoryLabel).performClick()
        ui.onNodeWithText("Alimentação").performClick()
        ui.onNodeWithContentDescription("$categoryLabel: Alimentação").assertExists()
        ui.onNodeWithContentDescription("$cardLabel: Nu · Visa").performClick()
        ui.onNodeWithText(ctx.getString(R.string.carluz_fin_ledger_all)).performClick()
        ui.onNodeWithContentDescription(cardLabel).assertExists()
        ui.onNodeWithContentDescription(ctx.getString(R.string.carluz_finance_new_card)).assertDoesNotExist()
    }

    @Test fun cashToolbarHasOneCategoryAndTagFilterAndNoCreditCardFilter(){
        val ctx=RuntimeEnvironment.getApplication()
        val categoryLabel=ctx.getString(R.string.carluz_fin_ledger_category)
        val tagsLabel=ctx.getString(R.string.carluz_fin_tags)
        val cardLabel=ctx.getString(R.string.carluz_finance_cards)
        ui.setContent{
            WuppTheme(themeMode=WuppThemeMode.AMOLED,useSystemFont=true,assetManager=LocalContext.current.assets){
                var cat by remember{mutableStateOf("")};var tag by remember{mutableStateOf("")}
                FinanceCashToolbar(null,"",listOf("bank" to "Nu"),"",listOf("pocket" to "Reserva"),cat,listOf("food" to "Alimentação"),tag,listOf("travel" to "Viagem"),{},{},{cat=it},{tag=it})
            }
        }
        ui.onAllNodesWithContentDescription(categoryLabel).assertCountEquals(1)
        ui.onNodeWithContentDescription(tagsLabel).assertDoesNotExist()
        ui.onNodeWithContentDescription(cardLabel).assertDoesNotExist()
        ui.onNodeWithContentDescription(ctx.getString(R.string.carluz_finance_new_bank)).assertDoesNotExist()
        ui.onNodeWithContentDescription(categoryLabel).performClick()
        ui.onNodeWithText("Alimentação").performClick()
        ui.onNodeWithContentDescription("$categoryLabel: Alimentação").performClick()
        ui.onNodeWithText("Viagem").performClick()
        ui.onNodeWithContentDescription("$categoryLabel: Alimentação · $tagsLabel: Viagem").assertExists().performClick()
        ui.onNodeWithText(ctx.getString(R.string.carluz_fin_all_tags)).performClick()
        ui.onNodeWithContentDescription("$categoryLabel: Alimentação").assertExists()
    }

    @Test fun profileFinanceManagementHasAllSevenSections(){
        val ctx=RuntimeEnvironment.getApplication()
        val sections=FinanceManagementSection.entries
        assertEquals(7,sections.size)
        ui.setContent{
            WuppTheme(themeMode=WuppThemeMode.LIGHT,useSystemFont=true,assetManager=LocalContext.current.assets){
                var selected by remember{mutableStateOf(FinanceManagementSection.BANKS)}
                Column{
                    FinanceManagementToolbar(selected,true){selected=it}
                    Text("section-"+selected.name)
                }
            }
        }
        // Use the lazy list's indexed scrolling so off-screen labels are composed.
        for((index,section) in sections.withIndex()){
            val label=ctx.getString(section.label)
            ui.onNode(hasScrollToIndexAction()).performScrollToIndex(index)
            ui.onNodeWithText(label).performClick().assertIsSelected()
            ui.onNodeWithText("section-"+section.name).assertExists()
        }
    }

    @Test fun editorUsesHomeSurfaceInsteadOfMaterialDialogSurface(){
        val home=Color(0xFF101318)
        var actual=Color.Unspecified
        ui.setContent{
            WuppTheme(themeMode=WuppThemeMode.AMOLED,useSystemFont=true,assetManager=LocalContext.current.assets){
                CompositionLocalProvider(LocalFinanceEditorBackground provides home){
                    FinanceEditorFrame(true,false,{},title={Text("Editor")},text={
                        actual=financeEditorBackground()
                        Text("Field")
                    },confirmButton={},dismissButton={})
                }
            }
        }
        ui.onNodeWithText("Field").assertIsDisplayed()
        ui.runOnIdle{assertEquals(home,actual)}
    }

    @Test fun fullScreenEditorKeepsSaveAndBackVisibleWhileContentScrolls(){
        val ctx=RuntimeEnvironment.getApplication()
        var saved=false
        var dismissed=false
        ui.setContent{
            WuppTheme(themeMode=WuppThemeMode.AMOLED,useSystemFont=true,assetManager=LocalContext.current.assets){
                FinanceEditorFrame(true,false,{dismissed=true},
                    title={Text("Editor")},
                    text={Column(Modifier.verticalScroll(rememberScrollState())){
                        repeat(30){Text("Campo "+it,Modifier.height(56.dp))}
                    }},
                    confirmButton={Button(onClick={saved=true}){Text("Salvar teste")}},
                    dismissButton={})
            }
        }
        ui.onNodeWithTag("finance-fullscreen-editor").assertIsDisplayed()
        ui.onNodeWithText("Editor").assertIsDisplayed()
        ui.onNodeWithText("Campo 29").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Salvar teste").assertIsDisplayed().performClick()
        ui.onNodeWithContentDescription(ctx.getString(android.R.string.cancel)).assertIsDisplayed().performClick()
        ui.runOnIdle{assertTrue(saved);assertTrue(dismissed)}
    }

    @Test fun compactCategoryGoalAndRecurringActionsStayAvailable(){
        val ctx=RuntimeEnvironment.getApplication()
        var categoryOpened=false;var goalOpened=false;var stopped=false
        ui.setContent{
            WuppTheme(themeMode=WuppThemeMode.AMOLED,useSystemFont=true,assetManager=LocalContext.current.assets){
                Column{
                    FinanceCategoryRow("Alimentação",false,true){categoryOpened=true}
                    FinanceGoalCard("Reserva","Nu",5000,10000,{"R$ "+it/100}){goalOpened=true}
                    FinanceRecurringCard("Internet","R$ 75","Nu",R.string.carluz_fin_ledger_monthly,java.time.LocalDate.parse("2027-01-10"),false,false,true){stopped=true}
                    FinancePlannedRow("Futuro","R$ 40","Nu",java.time.LocalDate.parse("2027-01-12"),false,false){}
                }
            }
        }
        ui.onNodeWithText("Alimentação").assertHasClickAction().performClick()
        ui.onNodeWithText("Reserva").assertHasClickAction().performClick()
        ui.onNodeWithContentDescription(ctx.getString(R.string.carluz_fin_manage_recurring)).performClick()
        ui.onNodeWithText(ctx.getString(R.string.carluz_fin_ledger_stop)).performClick()
        ui.onNodeWithText(ctx.getString(R.string.carluz_fin_ledger_confirm)).assertDoesNotExist()
        ui.runOnIdle{assertTrue(categoryOpened);assertTrue(goalOpened);assertTrue(stopped)}
    }
    @Test fun interactiveCategoryLegendCanSelectAndClear(){
        var selected by mutableStateOf("")
        ui.setContent{
            WuppTheme(themeMode=WuppThemeMode.LIGHT,useSystemFont=true,assetManager=LocalContext.current.assets){
                FinanceCategoryBars(listOf("Saúde" to 1000L,"Compras" to 2000L),{"R$ "+it/100},remember{mutableStateOf(1f)},selected=selected,onSelect={selected=if(selected==it)"" else it})
            }
        }
        ui.onNodeWithText("Saúde").assertHasClickAction().performClick()
        ui.runOnIdle{assertEquals("Saúde",selected)}
        ui.onNodeWithText("Saúde").performClick()
        ui.runOnIdle{assertEquals("",selected)}
    }

    @Test fun compactFilterCanSelectAndClearWithoutShowingFullWidthField() {
        val context=RuntimeEnvironment.getApplication()
        val label=context.getString(R.string.carluz_fin_ledger_category)
        val all=context.getString(R.string.carluz_fin_ledger_all)
        ui.setContent {
            WuppTheme(themeMode=WuppThemeMode.AMOLED,useSystemFont=true,assetManager=LocalContext.current.assets){
                var selected by remember{mutableStateOf("")}
                FinanceFilterIcon(Icons.Rounded.FilterList,R.string.carluz_fin_ledger_category,selected,listOf("" to all,"housing" to "Moradia")){selected=it}
            }
        }
        ui.onNodeWithContentDescription(label).assertHasClickAction().performClick()
        ui.onNodeWithText("Moradia").performClick()
        ui.onNodeWithContentDescription("$label: Moradia").assertHasClickAction().performClick()
        ui.onNodeWithText(all).performClick()
        ui.onNodeWithContentDescription(label).assertExists()
    }

    @Test fun financeTabsUseSelectablePillsAndBodySwipe() {
        ui.setContent {
            WuppTheme(themeMode=WuppThemeMode.AMOLED,useSystemFont=true,assetManager=LocalContext.current.assets) {
                var selected by remember{mutableIntStateOf(0)}
                Column(Modifier.fillMaxSize()) {
                    FinanceSectionStrip(listOf("Resumo", "Conta", "Cartões"),selected,true){selected=it}
                    Box(Modifier.weight(1f).fillMaxSize().testTag("finance-body")
                        .swipeHomeSections(true){step->selected=(selected+step).coerceIn(0,2)}){
                        Text("page-$selected")
                    }
                }
            }
        }
        ui.onNodeWithText("Resumo").assertIsSelected()
        ui.onNodeWithTag("finance-body").performTouchInput{swipeLeft(startX=width*.8f,endX=width*.2f)}
        ui.onNodeWithText("Conta").assertIsSelected()
        ui.onNodeWithText("page-1").assertExists()
        ui.onNodeWithText("Cartões").performClick().assertIsSelected()
        ui.onNodeWithTag("finance-body").performTouchInput{swipeRight(startX=width*.2f,endX=width*.8f)}
        ui.onNodeWithText("Conta").assertIsSelected()
    }

    @Test fun chartDoesNotRestartWhenListItemLeavesOrSyncReturnsIdenticalValues() {
        var visible by mutableStateOf(true)
        var values by mutableStateOf(listOf("Moradia" to 100L),neverEqualPolicy())
        var month by mutableStateOf(YearMonth.of(2026,12))
        var progress:State<Float>?=null
        val starts=java.util.concurrent.atomic.AtomicInteger()
        ui.setContent {
            val sweep=rememberFinanceCategorySweep(month,values,false){starts.incrementAndGet()}
            SideEffect{progress=sweep}
            if(visible)Text("Gráfico ${sweep.value}")
        }
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(600)
        ui.runOnIdle{
            assertEquals(1f,progress!!.value,0.001f)
            assertEquals(1,starts.get())
            visible=false;values=listOf("Moradia" to 100L)
        }
        ui.waitForIdle()
        ui.runOnIdle{visible=true}
        ui.waitForIdle()
        ui.runOnIdle{
            assertEquals(1f,progress!!.value,0.001f)
            assertEquals("equal refreshed data must not trigger a new animation",1,starts.get())
            month=month.plusMonths(1)
        }
        ui.waitForIdle()
        ui.runOnIdle{assertEquals(2,starts.get());values=listOf("Moradia" to 200L)}
        ui.waitForIdle()
        ui.runOnIdle{assertEquals(3,starts.get());assertEquals(1f,progress!!.value,0.001f)}
    }

    @Test fun customColorsChooseVisibleIconsAndWeakAccentFallsBackToInk() {
        for (color in listOf(Color.White, Color.Black, Color(0xFFFFD700), Color(0xFF22272B), Color(0xFF5865D8))) {
            assertTrue(paletteContrast(color, color.contrastingContentColor()) >= 3f)
        }
        assertEquals(Color.White, financeReadableInk(Color(0xFF222222), Color.Black, Color.White))
        assertEquals(Color.Black, financeReadableInk(Color(0xFFFFEEEE), Color.White, Color.Black))
    }
}
