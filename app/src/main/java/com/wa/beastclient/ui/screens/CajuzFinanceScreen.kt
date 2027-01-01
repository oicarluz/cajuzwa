package com.wa.beastclient.ui.screens

import com.wa.beastclient.ui.components.CajuzPinnedChrome
import com.wa.beastclient.ui.components.LocalCajuzScrollTop
import com.wa.beastclient.ui.components.CajuzImmersiveForm
import com.wa.beastclient.ui.components.cajuzFormScrollPadding
import com.wa.beastclient.ui.components.LocalCajuzFormBottom
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.components.CajuzFab
import com.wa.beastclient.ui.components.cajuzFabInset
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.paletteContrast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

internal val LocalFinanceEditorBackground = compositionLocalOf { Color.Unspecified }

@Composable
internal fun financeEditorBackground(): Color = LocalFinanceEditorBackground.current.takeUnless { it == Color.Unspecified } ?: LocalWaColors.current.appSurface

@Composable
internal fun CajuzFinanceScreen(account: String, generation: Long, bottom: Dp, monthState: MutableState<YearMonth>, managementOnly: Boolean = false, managementStart: FinanceManagementSection = FinanceManagementSection.BANKS, onManage: (FinanceManagementSection) -> Unit = {}, editorSurface: Color = LocalWaColors.current.appSurface, searchTarget:GlobalSearchTarget?=null,onSearchTargetConsumed:()->Unit={},onGoogle: () -> Unit) {
    CompositionLocalProvider(LocalFinanceEditorBackground provides editorSurface) {
    GoogleDriveEntry(account, generation, false, bottom, onGoogle, finance = true, financeMonth = monthState, financeManagement = managementOnly, financeManagementStart = managementStart, onFinanceManage = onManage,searchTarget=searchTarget,onSearchTargetConsumed=onSearchTargetConsumed) {
        Text(stringResource(R.string.carluz_finance_connect), Modifier.padding(top=LocalCajuzScrollTop.current).padding(16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    }
}

private enum class FinanceTab(val label: Int) {
    OVERVIEW(R.string.carluz_finance_overview), STATEMENT(R.string.carluz_finance_statement), BANKS(R.string.carluz_finance_banks), CARDS(R.string.carluz_finance_cards)
}
private val financeTabs = listOf(FinanceTab.OVERVIEW, FinanceTab.STATEMENT, FinanceTab.CARDS)
internal enum class FinanceManagementSection(val label: Int) {
    BANKS(R.string.carluz_finance_banks), CARDS(R.string.carluz_finance_cards),
    POCKETS(R.string.carluz_finance_pockets), CATEGORIES(R.string.carluz_fin_ledger_categories),
    RECURRING(R.string.carluz_fin_ledger_recurring), ARCHIVED(R.string.carluz_fin_manage_archived), PASSPORT(R.string.carluz_passport)
}
private class FinanceSectionSlide(val direction: Float)
private data class FinanceEditor(val kind: String, val existing: FinanceItem? = null, val bankId: String = "", val target: String = "")
private val financeColors = listOf("#5865D8", "#7947AA", "#287D69", "#2E6EB6", "#B76D2E", "#BA4D64", "#455466", "#22272B")
private fun financeColor(hex: String): Color = Color(android.graphics.Color.parseColor(hex))
private fun moneyInput(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()
private val financeDateMin = LocalDate.of(2000, 1, 1)
private val financeDateMax = LocalDate.of(2099, 12, 31)
private val financeLastCycle = YearMonth.from(financeDateMax)

internal data class LedgerEditor(val kind: String, val existing: DriveOp? = null, val target: String = "",
    val cycle: YearMonth? = null, val template: DriveOp? = null, val occurrence: LocalDate? = null)
private fun DriveOp.ledgerField(key: String) = data?.get(key)?.toString().orEmpty()
private data class FinanceLoaded(val base: List<DriveRecord>, val old: List<DriveRecord>, val ledger: List<DriveRecord>, val categories: List<DriveRecord>)
private enum class PassportImportPhase(val label:Int){
    WAITING(R.string.carluz_passport_waiting), OFFLINE(R.string.carluz_passport_offline),
    AUTH_ERROR(R.string.carluz_passport_authorize), READING(R.string.carluz_passport_reading),
    READ_ERROR(R.string.carluz_passport_error), STALE(R.string.carluz_passport_stale),
    FETCHING(R.string.carluz_passport_fetching), DRIVE_ERROR(R.string.carluz_passport_drive_error),
    CONFLICT(R.string.carluz_passport_conflict), IMPORTING(R.string.carluz_passport_importing),
    PLAN_ERROR(R.string.carluz_passport_plan_error), WRITE_ERROR(R.string.carluz_passport_write_error),
    READY(R.string.carluz_passport_ready)
}
private data class PassportImportSummary(val accounts:Int,val imported:Int,val matched:Int,val review:Int)
private class PassportImportConflict:IllegalStateException()
private class PassportImportPlanningError:IllegalStateException()


@Composable
internal fun FinancePersonalPane(
    account: String, owner: GoogleOwner, bottom: Dp, access: VerifiedGoogleAccess?,
    online: Boolean, onGoogle: () -> Unit, isCurrent: suspend (GoogleOwner) -> Boolean,
    monthState: MutableState<YearMonth>, managementOnly: Boolean = false, managementStart: FinanceManagementSection = FinanceManagementSection.BANKS, onManage: (FinanceManagementSection) -> Unit = {},
    searchTarget:GlobalSearchTarget?=null,onSearchTargetConsumed:()->Unit={},
    onRenewAuthorization: () -> Unit = {},
) {
    val context = LocalContext.current.applicationContext
    DisposableEffect(account, owner.subject) {
        val release = PersonalDriveForeground.presence.enter(account, owner.subject, PersonalDriveLane.FINANCE)
        onDispose { release() }
    }
    val legacy = remember(account, owner.subject) { EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.FINANCE) }
    val journal = remember(account, owner.subject) { EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.FINANCE_WALLETS) }
    val moneyJournal = remember(account, owner.subject) { EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.FINANCE_LEDGER) }
    val categoriesJournal = remember(account, owner.subject) { EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.FINANCE_CATEGORIES) }
    val legacySync = remember(legacy) { DriveSync(legacy) }
    val sync = remember(journal) { DriveSync(journal) }
    val moneySync = remember(moneyJournal) { DriveSync(moneyJournal) }
    val categoriesSync = remember(categoriesJournal) { DriveSync(categoriesJournal) }
    val scope = rememberCoroutineScope()
    val guard by rememberUpdatedState(isCurrent)
    var records by remember(journal) { mutableStateOf<FinanceLoaded?>(null) }
    var busy by remember(journal) { mutableStateOf(false) }
    var error by remember(journal) { mutableStateOf(false) }
    var saveError by remember(journal) { mutableStateOf(false) }
    var tab by rememberSaveable(account, owner.subject) { mutableStateOf(FinanceTab.OVERVIEW.name) }
    val activeTab = if (tab == FinanceTab.BANKS.name) FinanceTab.STATEMENT else runCatching { FinanceTab.valueOf(tab) }.getOrDefault(FinanceTab.OVERVIEW)
    var bankId by rememberSaveable(account, owner.subject) { mutableStateOf<String?>(null) }
    var cardId by rememberSaveable(account, owner.subject) { mutableStateOf<String?>(null) }
    var categoryFilter by remember(journal) { mutableStateOf("") }
    var targetFilter by remember(journal) { mutableStateOf("") }
    var management by rememberSaveable(account, owner.subject, managementStart) { mutableStateOf(managementStart) }
    var editor by remember(journal) { mutableStateOf<FinanceEditor?>(null) }
    var ledgerEditor by remember(journal) { mutableStateOf<LedgerEditor?>(null) }
    var financeReview by remember(journal){mutableStateOf<FinanceConflictReview?>(null)}
    var legacyDelete by remember(journal){mutableStateOf<FinanceItem?>(null)}
    var legacySearchPreview by remember(journal){mutableStateOf<FinanceItem?>(null)}
    var categoryEditor by remember(journal) { mutableStateOf<FinanceCategoryItem?>(null) }
    var syncNotice by remember(journal){mutableIntStateOf(0)}
    var launchEditor by remember(journal) { mutableStateOf<FinanceLaunchRequest?>(null) }
    var month by monthState
    var expandedOverviewCard by rememberSaveable(account,owner.subject,month.toString()){mutableStateOf<String?>(null)}
    val uiLocale = Locale.forLanguageTag("pt-BR")
    val currency = remember(uiLocale) { NumberFormat.getCurrencyInstance(uiLocale).apply { currency = java.util.Currency.getInstance("BRL") } }
    fun amount(value: Long) = currency.format(BigDecimal.valueOf(value, 2))
    suspend fun checkAccount() { check(guard(owner)) }
    suspend fun <T> financeIo(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        PersonalDriveForeground.finance(account, owner.subject) { checkAccount(); block() }
    }
    suspend fun reload() {
        val result = financeIo {
            checkAccount()
            FinanceLoaded(journal.records(),legacy.records(),moneyJournal.records(),categoriesJournal.records()).also { r ->
                if (r.base.any { !DriveNamespace.FINANCE_WALLETS.accepts(it.op.kind) } ||
                    r.old.any { !DriveNamespace.FINANCE.accepts(it.op.kind) } ||
                    r.ledger.any { !DriveNamespace.FINANCE_LEDGER.accepts(it.op.kind) } ||
                    r.categories.any { !DriveNamespace.FINANCE_CATEGORIES.accepts(it.op.kind) }) throw DriveIntegrityException()
            }
        }
        records = result
    }
    val remote = remember(access, online) { access?.takeIf { online && it.owner.subject == owner.subject }?.let { GoogleDriveTransport(it.token, financeWallets = true) } }
    val ledgerRemote = remember(access, online) { access?.takeIf { online && it.owner.subject == owner.subject }?.let { GoogleDriveTransport(it.token, financeLedger = true) } }
    val categoryRemote = remember(access, online) { access?.takeIf { online && it.owner.subject == owner.subject }?.let { GoogleDriveTransport(it.token, financeCategories = true) } }
    suspend fun push(notify:Boolean=false):Boolean {
        if (remote == null || access == null || ledgerRemote == null || categoryRemote == null || busy) return false
        busy = true
        try {
            financeIo {
                sync.sync(remote, ::checkAccount)
                legacySync.sync(GoogleDriveTransport(access.token, finance = true), ::checkAccount)
                moneySync.sync(ledgerRemote, ::checkAccount)
                categoriesSync.sync(categoryRemote, ::checkAccount)
            }
            reload()
            error = false
            val complete=runCatching{records?.let{loaded->(loaded.base+loaded.old+loaded.ledger+loaded.categories).none{it.pending}&&!projectFinanceLedger(loaded.base,loaded.ledger).blocked&&!financeHasConflicts(loaded.old)&&!financeHasConflicts(loaded.categories)}==true}.getOrDefault(false)
            if(notify&&complete)syncNotice++
            return complete
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = true; if(e is DriveHttpException && e.status==401) onRenewAuthorization(); return false }
        finally { busy = false }
    }
    // One notification per successful edit: confirmed sync uses the existing toast-style notice;
    // an offline or failed sync reports the saved local journal, never a remote success.
    suspend fun notifySaved() {
        if (!push(notify=true)) cajuzToast(context,context.getString(R.string.carluz_toast_saved_pending))
    }
    fun notifySaveFailed() {
        saveError=true
        cajuzToast(context,context.getString(R.string.carluz_finance_save_error),long=true)
    }
    val loaded = records
    val base = loaded?.base.orEmpty()
    val categoryRows = loaded?.categories.orEmpty()
    val view = remember(loaded) { runCatching { projectFinanceLedger(base, loaded?.ledger.orEmpty()) }.getOrElse { FinanceLedgerView(emptyList(),emptyList(),emptyList(),emptyList(),emptyList(),emptyList(),true) } }
    val banks = view.banks.sortedBy { it.title.lowercase(uiLocale) }
    val pockets = view.pockets.sortedBy { it.title.lowercase(uiLocale) }
    val cards = view.cards.sortedBy { it.title.lowercase(uiLocale) }
    val targets = banks + pockets + cards
    fun archived(t: FinanceItem) = archivedFinance(t,base,view.accounts)
    val activeBanks = banks.filterNot(::archived); val activeTargets = targets.filterNot(::archived)
    val activeCards=cards.filterNot(::archived);val activePockets=pockets.filterNot(::archived)
    LaunchedEffect(activeTargets.map{it.id}){if(bankId!=null&&activeBanks.none{it.id==bankId})bankId=null;if(cardId!=null&&activeCards.none{it.id==cardId})cardId=null;if(targetFilter.isNotEmpty()&&activeTargets.none{it.id==targetFilter})targetFilter=""}
    val allRecords=base+loaded?.ledger.orEmpty()
    fun tags(op:DriveOp)=inheritedFinanceTags(op,allRecords) ?: if(op.kind=="financeConfirmation")view.recurring.firstOrNull{it.entityId==op.ledgerField("templateId")}?.let{inheritedFinanceTags(it,allRecords)}.orEmpty() else emptyList()
    var tagFilter by remember(journal){mutableStateOf("")}
    val tagOptions=view.postings.flatMap{tags(it.source)}.distinctBy(::financeTagKey).sorted()
    fun matchesTag(op:DriveOp)=tagFilter.isEmpty()||tags(op).any{financeTagKey(it)==tagFilter}
    val bank = activeBanks.firstOrNull { activeTab == FinanceTab.STATEMENT && it.id == bankId }
    val card = activeCards.firstOrNull { activeTab == FinanceTab.CARDS && it.id == cardId }
    fun targetName(id: String): String? = targets.firstOrNull { it.id == id }?.let { t ->
        val parent = banks.firstOrNull { it.id == t.field("bankId") }
        if (parent == null) t.title else "${parent.title} · ${t.title}"
    }
    fun categoryLabel(name: String?, wallet: FinanceWallet?): String? =
        name?.let { financeCategories(categoryRows,view.postings,wallet?:FinanceWallet.PERSONAL).firstOrNull { c -> c.name==it }?.label ?: it }
    val today = LocalDate.now()
    val activeCashIds = activeLedgerCashIds(view,base)
    val cashBook = scopedLedgerCashBook(view,today,month,activeCashIds)
    val cardIds = cards.map { it.id }.toSet()
    val pending = loaded?.let { (it.base+it.old+it.ledger+it.categories).any { r -> r.pending } }==true
    val categoryConflict = runCatching { financeHasConflicts(categoryRows) }.getOrDefault(true)
    val revisionReviews=remember(loaded){listOf(base,categoryRows).flatMap{rs->rs.groupBy{it.op.kind to it.op.entityId}.values.mapNotNull{rows->val first=rows.first().op;val heads=runCatching{driveHeads(rows.map{it.op}).singleOrNull()}.getOrNull();if((heads?.size?:0)>1)reviewFinanceConflict(rs,first.kind,first.entityId)else null}}}
    val conflict = view.blocked || runCatching { financeHasConflicts(loaded?.old.orEmpty()) }.getOrDefault(true)
    val personalCategories=financeCategories(categoryRows,view.postings,FinanceWallet.PERSONAL)
    val companyCategories=financeCategories(categoryRows,view.postings,FinanceWallet.COMPANY)
    val categories = (personalCategories+companyCategories).distinctBy { it.name }
    val managementCategories=personalCategories+companyCategories.filter { it.source?.ledgerField("wallet")=="company" }
    fun start(kind: String, existing: FinanceItem? = null, parent: String = "", target: String = "") {
        if (conflict || busy) return
        saveError = false; editor = FinanceEditor(kind, existing, parent, target)
    }
    fun startLedger(edit: LedgerEditor) {
        if (busy || conflict && edit.kind!="financeConfirmation") return
        saveError=false;ledgerEditor=edit
    }
    LaunchedEffect(searchTarget,loaded,busy,owner.subject,managementOnly) {
        val target=searchTarget?:return@LaunchedEffect
        if(target.module!=GlobalSearchModule.FINANCE||managementOnly||loaded==null||busy)return@LaunchedEffect
        val current=try{guard(owner)}catch(e:CancellationException){throw e}catch(_:Exception){false}
        if(target.owner!=owner.subject||!current){
            cajuzToast(context,context.getString(R.string.carluz_search_not_available));onSearchTargetConsumed();return@LaunchedEffect
        }
        val accountItem=activeTargets.firstOrNull{it.id==target.id}
        val posting=view.postings.firstOrNull{it.source.entityId==target.id}
        val recurring=view.recurring.firstOrNull{it.entityId==target.id}
        val category=personalCategories.firstOrNull{it.name==target.id&&!it.archived}
        val old=financeItems(loaded.old).firstOrNull{it.id==target.id&&it.kind=="financeEntry"}
        when{
            target.kind=="category" && category!=null && !categoryConflict->{saveError=false;categoryEditor=category}
            accountItem!=null&&!conflict->{start(accountItem.kind,accountItem,accountItem.field("bankId"))}
            posting!=null&&!conflict->{
                month=YearMonth.from(posting.acquired)
                bankId=null;cardId=null;categoryFilter="";tagFilter="";targetFilter=""
                tab=if(view.cards.any{it.id==posting.target})FinanceTab.CARDS.name else FinanceTab.STATEMENT.name
                if(posting.source.kind=="financeWalletEntry")start(posting.source.kind,FinanceItem(posting.source))
                else startLedger(LedgerEditor(posting.source.kind,posting.source))
            }
            recurring!=null&&!conflict->startLedger(LedgerEditor("financeRecurring",recurring))
            old!=null->legacySearchPreview=old
            else->cajuzToast(context,context.getString(R.string.carluz_search_not_available))
        }
        onSearchTargetConsumed()
    }
    fun save(data: Map<String, Any>, edit: FinanceEditor) {
        scope.launch {
            if (busy || conflict) return@launch
            busy = true; saveError = false
            try {
                val linked = (data["target"] ?: data["bankId"])?.toString()
                val wallet = edit.existing?.wallet ?: targets.firstOrNull { it.id == linked }?.wallet ?: FinanceWallet.PERSONAL
                val clean = data.filterKeys { !it.startsWith("__") } + ("wallet" to wallet.wire)
                val op = DriveOp.create(edit.kind, edit.existing?.id ?: UUID.randomUUID().toString(),
                    edit.existing?.let { listOf(it.op.opId) }.orEmpty(), clean,
                    financeCategory = data["__category"] as? String, financeArchived = data["__archived"] as? Boolean, financeGoal = data["__goal"] as? String, financeBrand = data["__brand"] as? String, financeTags = (data["__tags"] as? String)?.let(::parseFinanceTags))
                financeIo {
                    if(ledgerRemote!=null) moneySync.sync(ledgerRemote,::checkAccount)
                    sync.editFinanceValidated(remote,op,::checkAccount){latestBase->
                        val latestLedger=moneyJournal.records()
                        if(projectFinanceLedger(latestBase,latestLedger).blocked)throw DriveIntegrityException()
                        if(!financeClosingChangeAllowed(latestBase,latestLedger,op,today))throw DriveIntegrityException()
                        if(edit.kind=="financeWalletEntry" ) { val impacts=financePaidCreditImpacts(projectFinanceLedger(latestBase,latestLedger),edit.existing,clean["target"].toString(),LocalDate.parse(clean.getValue("day").toString()),clean.getValue("cents").toString().toLong()*(if(clean["direction"]=="income")1 else -1),today);if(impacts.isNotEmpty()&&data["__paidCorrection"]!=financeCreditKey(impacts))throw DriveIntegrityException() }
                    }
                }
                reload()
                if (!managementOnly && edit.existing == null && edit.kind == "financeBank") { tab=FinanceTab.STATEMENT.name;bankId=op.entityId;cardId=null }
                if (edit.kind == "financeWalletEntry") {
                    val date=LocalDate.parse(clean.getValue("day").toString());val destination=cards.firstOrNull { it.id==clean["target"] }
                    month=YearMonth.from(date)
                }
                editor=null;launchEditor=null
            } catch(e:CancellationException){throw e} catch(_:Exception){notifySaveFailed();runCatching{reload()}}
            finally{busy=false}
            if(editor==null&&launchEditor==null&&!saveError)notifySaved()
        }
    }
    fun deleteEntry(item:FinanceItem,legacyEntry:Boolean=false,paidCorrection:String="") {
        scope.launch {
            if(busy||conflict)return@launch
            busy=true;saveError=false
            try {
                val op=DriveOp.create(item.kind,item.id,listOf(item.op.opId),data=null)
                financeIo{
                    if(legacyEntry) legacySync.deleteLegacyFinance(access?.takeIf{online&&it.owner.subject==owner.subject}?.let{GoogleDriveTransport(it.token,finance=true)},op,::checkAccount)
                    else {
                        if(ledgerRemote!=null)moneySync.sync(ledgerRemote,::checkAccount)
                        sync.editFinanceValidated(remote,op,::checkAccount){latest->val fresh=projectFinanceLedger(latest,moneyJournal.records());if(fresh.blocked)throw DriveIntegrityException();val impacts=financePaidCreditImpacts(fresh,item,"",null,null,today);if(impacts.isNotEmpty()&&paidCorrection!=financeCreditKey(impacts))throw DriveIntegrityException()}
                    }
                }
                reload();editor=null;legacyDelete=null
            }catch(e:CancellationException){throw e}catch(_:Exception){notifySaveFailed()}finally{busy=false}
            if(editor==null&&legacyDelete==null&&!saveError)notifySaved()
        }
    }
    fun saveLedger(data: Map<String,Any>?, edit: LedgerEditor) {
        scope.launch {
            if(busy)return@launch
            busy=true;saveError=false
            try{
                val op=DriveOp.create(edit.kind,edit.existing?.entityId?:UUID.randomUUID().toString(),edit.existing?.let{listOf(it.opId)}.orEmpty(),data?.filterKeys{!it.startsWith("__")},financeTags=(data?.get("__tags") as? String)?.let(::parseFinanceTags) ?: if(data!=null&&edit.kind=="financeConfirmation")edit.template?.let{tags(it)} else null)
                financeIo{
                    if(remote!=null)sync.sync(remote,::checkAccount)
                    moneySync.editFinanceLedger(ledgerRemote,journal.records(),op,today,::checkAccount)
                }
                reload()
                if(data!=null&&!managementOnly)when(edit.kind){
                    "financeTransfer"->{tab=FinanceTab.STATEMENT.name;cardId=null;month=YearMonth.from(LocalDate.parse(data.getValue("day").toString()))}
                    "financePayment"->{tab=FinanceTab.CARDS.name;bankId=null;targetFilter="";cardId=data["cardId"].toString();month=month}
                    "financeInstallment"->{tab=FinanceTab.CARDS.name;bankId=null;targetFilter="";cardId=data["cardId"].toString();month=YearMonth.parse(data["firstCycle"].toString())}
                    "financeRecurring","financeConfirmation"->{tab=FinanceTab.OVERVIEW.name}
                }
                ledgerEditor=null;launchEditor=null
            }catch(e:CancellationException){throw e}catch(_:Exception){notifySaveFailed()}finally{busy=false}
            if(ledgerEditor==null&&launchEditor==null&&!saveError)notifySaved()
        }
    }
    fun resolveReview(review:FinanceConflictReview,option:FinanceResolutionOption){
        scope.launch {
            if(busy||remote==null||categoryRemote==null||option.reason!=null)return@launch
            busy=true;saveError=false
            try{
                financeIo{
                    if(review.kind=="financeCategoryCatalog")categoriesSync.resolveFinanceConflict(categoryRemote,review.kind,review.entityId,option.op.opId,review.token,option.op.deleted,::checkAccount)
                    else sync.resolveFinanceConflict(remote,review.kind,review.entityId,option.op.opId,review.token,option.op.deleted,::checkAccount)
                }
                reload();financeReview=null
            }catch(e:CancellationException){throw e}catch(_:Exception){saveError=true;runCatching{reload()}}finally{busy=false}
            if(financeReview==null&&!saveError)notifySaved()
        }
    }
    // Finance is the single ledger. When the private document was already selected,
    // adopt safe identities immediately on opening any Finance screen, not only Passport.
    val passportDoc=remember(account,owner.subject){PassportDocument(context,account,owner.subject)}
    var passportUri by remember(passportDoc){mutableStateOf(passportDoc.selected())}
    DisposableEffect(passportDoc){
        val unsubscribe=passportDoc.observeSelection{passportUri=it}
        onDispose { unsubscribe() }
    }
    var passportSnapshot by remember(journal,passportUri){mutableStateOf<PassportSnapshot?>(null)}
    var passportPhase by remember(journal,passportUri){mutableStateOf(PassportImportPhase.WAITING)}
    var passportNeedsChoice by remember(journal,passportUri){mutableStateOf(false)}
    var passportReport by remember(journal,passportUri){mutableStateOf<PassportImportSummary?>(null)}
    var passportRefreshRequest by remember(journal){mutableIntStateOf(0)}
    val passportReviewCount=passportReport?.review?:0
    suspend fun importPassport(request:PassportAdoptRequest?=null,announce:Boolean=false):Boolean {
        val uri=passportUri?:return false
        if(busy||remote==null||ledgerRemote==null||categoryRemote==null)return false
        suspend fun checkImport(){
            checkAccount()
            check(passportDoc.selected()==uri)
        }
        busy=true;saveError=false
        var failedPhase=PassportImportPhase.READ_ERROR
        try{
            passportPhase=PassportImportPhase.READING
            val snap=passportDoc.read(owner.email,uri)
            checkImport()
            passportSnapshot=snap
            if(snap.accounts.none{passportFresh(snap,it)}){
                passportPhase=PassportImportPhase.STALE
                return false
            }
            failedPhase=PassportImportPhase.DRIVE_ERROR
            passportPhase=PassportImportPhase.FETCHING
            val report=financeIo{
                // Pull before planning without uploading hundreds of pending records.
                // Pending local edits are already part of each journal's records().
                sync.pull(remote,::checkImport)
                moneySync.pull(ledgerRemote,::checkImport)
                categoriesSync.pull(categoryRemote,::checkImport)
                var latest=journal.records()
                val money=moneyJournal.records()
                val cats=categoriesJournal.records()
                failedPhase=PassportImportPhase.PLAN_ERROR
                withContext(Dispatchers.Main){passportPhase=PassportImportPhase.IMPORTING}
                val initial=projectFinanceLedger(latest,money)
                if(initial.blocked||financeHasConflicts(cats))throw PassportImportConflict()
                if(request!=null){
                    val live=snap.accounts.singleOrNull{it.id==request.source.id}?:throw DriveIntegrityException()
                    val existing=passportBoundAccount(latest,initial,live)
                    if(existing==null){
                        val op=passportAdopt(latest,initial,request.copy(source=live,snapshot=snap,
                            start=maxOf(snap.from,request.start)))
                        validateFinanceEdit(latest,op);checkImport();sync.enqueue(op)
                        latest=journal.records()
                    }else require(existing.id==request.existingId)
                }
                val automaticallyBound=passportAutoBindings(snap,latest,money,LocalDate.now())
                sync.enqueueBatch(automaticallyBound,::checkImport)
                latest=journal.records()
                val plan=try{planPassportIntegration(snap,latest,money,cats,LocalDate.now())}
                    catch(e:CancellationException){throw e}catch(e:Exception){throw PassportImportPlanningError()}
                // No shadow accounts. All operations enter the normal ledger; checkpoints last.
                failedPhase=PassportImportPhase.WRITE_ERROR
                sync.enqueueBatch(plan.wallet.filter{it.kind=="financeWalletEntry"},::checkImport)
                moneySync.enqueueBatch(plan.ledger,::checkImport)
                sync.enqueueBatch(plan.wallet.filter{it.kind!="financeWalletEntry"},::checkImport)
                plan
            }
            // Show the durable local journal immediately, before publishing to Drive.
            checkImport()
            reload()
            passportReport=PassportImportSummary(report.accounts,report.imported,report.matched,report.review)
            passportPhase=PassportImportPhase.READY
            if(announce)cajuzToast(context,context.getString(R.string.carluz_passport_import_report,report.imported,report.matched,report.review))
            return true
        }catch(e:CancellationException){throw e}catch(e:Exception){
            passportPhase=when(e){
                is PassportImportConflict->PassportImportPhase.CONFLICT
                is PassportImportPlanningError->PassportImportPhase.PLAN_ERROR
                is DriveHttpException->if(e.status==401||e.status==403)PassportImportPhase.AUTH_ERROR else failedPhase
                else->failedPhase
            }
            if(e is DriveHttpException&&e.status==401)onRenewAuthorization()
            if(announce)notifySaveFailed()
            try { reload() } catch(e:CancellationException){throw e}catch(_:Exception){}
            return false
        }finally{busy=false}
    }
    fun adoptPassport(request:PassportAdoptRequest){scope.launch{if(importPassport(request,true))push()}}
    fun refreshPassport(){passportRefreshRequest++}
    // One loop owns the initial remote read, import and publication. This prevents
    // the previous initial sync from monopolizing busy while Passport waits.
    LaunchedEffect(journal,access,online,passportUri){
        try { reload() }
        catch(e:CancellationException){throw e}catch(_:Exception){error=true}
        if(remote==null){
            passportPhase=if(online)PassportImportPhase.AUTH_ERROR else PassportImportPhase.OFFLINE
            return@LaunchedEffect
        }
        var nextImport=0L
        var nextSync=0L
        var observedRequest=passportRefreshRequest
        var retry=2_000L
        while(true){
            if(busy||editor!=null||ledgerEditor!=null||launchEditor!=null||categoryEditor!=null||financeReview!=null){
                delay(250);continue
            }
            val now=android.os.SystemClock.elapsedRealtime()
            val requested=observedRequest!=passportRefreshRequest
            if(passportUri!=null&&(requested||now>=nextImport)){
                observedRequest=passportRefreshRequest
                val imported=importPassport(announce=requested)
                nextImport=android.os.SystemClock.elapsedRealtime()+if(imported)300_000L else 30_000L
                nextSync=0L
            }
            if(!busy&&now>=nextSync){
                push()
                nextSync=android.os.SystemClock.elapsedRealtime()+if(error)retry else 30_000L
                retry=if(error)(retry*2).coerceAtMost(60_000L)else 2_000L
            }
            delay(1_000L)
        }
    }
    val passportUnlinked=passportSnapshot?.accounts?.filter{source->
        passportFresh(passportSnapshot!!,source)&&passportBoundAccount(base,view,source)==null
    }?.sortedBy{if(it.type=="BANK")0 else 1}.orEmpty()
    if(passportNeedsChoice&&passportSnapshot!=null){
        val current=passportUnlinked.firstOrNull()
        if(current!=null)PassportQuickLinkDialog(passportSnapshot!!,current,view,base,!busy&&remote!=null,
            dismiss={passportNeedsChoice=false},adopt={request->adoptPassport(request)})
        else LaunchedEffect(passportNeedsChoice,passportUnlinked.size){passportNeedsChoice=false}
    }
    fun recordPassport(source:PassportAccount,target:FinanceItem,row:PassportTransaction,category:String,existing:FinancePosting?) {
        scope.launch {
            if(busy||conflict||categoryConflict||remote==null||ledgerRemote==null)return@launch
            busy=true;saveError=false
            try{
                val snap=passportDoc.read(owner.email)
                require(passportFresh(snap,source)&&!passportRequiresSpecialReview(snap,row)&&snap.transactions.singleOrNull{it.id==row.id}==row)
                require(passportBoundAccount(base,view,source)?.id==target.id)
                require(!passportAlreadyRecorded(base+loaded?.ledger.orEmpty(),target.id,row))
                val op=passportReviewedOperation(base,view,source,target,row,category,today,existing)
                financeIo{
                    moneySync.sync(ledgerRemote,::checkAccount)
                    if(categoryRemote!=null)categoriesSync.sync(categoryRemote,::checkAccount)
                    sync.editFinanceValidated(remote,op,::checkAccount){latest->
                        val fresh=projectFinanceLedger(latest,moneyJournal.records())
                        val freshTarget=fresh.accounts.singleOrNull{it.id==target.id}?:throw DriveIntegrityException()
                        require(passportBoundAccount(latest,fresh,source)?.id==freshTarget.id)
                        require(!passportAlreadyRecorded(latest+moneyJournal.records(),freshTarget.id,row))
                        val verified=passportReviewedOperation(latest,fresh,source,freshTarget,row,category,today,existing)
                        if(!verified.sameContent(op))throw DriveIntegrityException()
                        if(existing==null){
                            val cs=categoriesJournal.records()
                            if(financeHasConflicts(cs)||financeCategories(cs,fresh.postings,freshTarget.wallet).none{it.name==category&&!it.archived})throw DriveIntegrityException()
                            if(affectedPaidPurchase(fresh,null,freshTarget.id,row.day,today))throw DriveIntegrityException()
                        }
                    }
                }
                reload()
            }catch(e:CancellationException){throw e}catch(_:Exception){notifySaveFailed();runCatching{reload()}}
            finally{busy=false}
            if(!saveError)notifySaved()
        }
    }
    fun saveCategory(item: FinanceCategoryItem, label: String, archived: Boolean) {
        scope.launch {
            if(busy||categoryConflict)return@launch
            busy=true;saveError=false
            try{
                val source=item.source
                val op=DriveOp.create("financeCategoryCatalog",source?.entityId?:UUID.randomUUID().toString(),source?.let{listOf(it.opId)}.orEmpty(),
                    mapOf("wallet" to (source?.ledgerField("wallet")?:"personal"),"name" to item.name.ifEmpty{label},"label" to label,"archived" to if(archived)"yes" else "no"))
                financeIo{categoriesSync.editFinanceCategory(categoryRemote,op,::checkAccount)}
                reload();categoryEditor=null
            }catch(e:CancellationException){throw e}catch(_:Exception){notifySaveFailed()}finally{busy=false}
            if(categoryEditor==null&&!saveError)notifySaved()
        }
    }
    val listState=rememberLazyListState()
    val reducedMotion=HomeAppearanceManager.isReducedMotionEffective(context)
    val leftToRight=LocalLayoutDirection.current==LayoutDirection.Ltr
    var sectionSlide by remember(journal){mutableStateOf<FinanceSectionSlide?>(null)}
    fun slide(step:Int?) {
        sectionSlide=if(step==null||reducedMotion)null else FinanceSectionSlide(conversationSlideSign(step,leftToRight))
    }
    fun selectTab(next:FinanceTab) {
        if(next==activeTab)return
        slide(homeNavigationStep(financeTabs.indexOf(activeTab),financeTabs.indexOf(next)))
        tab=next.name;bankId=null;cardId=null;targetFilter="";categoryFilter="";tagFilter=""
    }
    val bodyMotion=homeSectionSlideModifier(sectionSlide,FinanceSectionSlide::direction,true,!reducedMotion){
        if(sectionSlide===it)sectionSlide=null
    }
    LaunchedEffect(reducedMotion){if(reducedMotion)sectionSlide=null}
    LaunchedEffect(activeTab,bankId,cardId,management){listState.scrollToItem(0)}
    // Keep the animation above the lazy list: scrolling or a sync banner must not recreate it.
    val uncategorized=stringResource(R.string.carluz_fin_ledger_uncategorized)
    val cashIds=activeCashIds
    val spending=view.postings.filter{it.target in cashIds&&!it.transfer&&!it.payment&&it.day<=today&&YearMonth.from(it.day)==month}
        .groupBy{categoryLabel(it.category,it.wallet)?:uncategorized}
        .map{(label,rows)->label to -rows.sumOf{it.signed}}
        .filter{it.second>0}
        .sortedWith(compareByDescending<Pair<String,Long>>{it.second}.thenBy{it.first})
    val spendingSweep=rememberFinanceCategorySweep(month,spending,reducedMotion)
    val chartCards=if(card==null)activeCards else listOf(card)
    val cardCategoryValues=chartCards.flatMap{c->ledgerInvoice(view,c,displayedFinanceCycle(c,month,today),today).purchases}.filter{matchesTag(it.source)}.groupBy{it.category?:"uncategorized:*"}.map{(category,rows)->category to -rows.sumOf{it.signed}}.filter{it.second>0}.sortedWith(compareByDescending<Pair<String,Long>>{it.second}.thenBy{it.first})
    val cardCategorySweep=rememberFinanceCategorySweep(month,cardCategoryValues,reducedMotion)
    CajuzPinnedChrome(fixed = {
        if (managementOnly) {
            FinanceManagementToolbar(management,reducedMotion){management=it}
            if(management==FinanceManagementSection.ARCHIVED) FinanceMonth(month,uiLocale){month=it}
        }
        else FinanceSectionStrip(financeTabs.map{stringResource(if(it==FinanceTab.STATEMENT)R.string.carluz_fin_ledger_current else it.label)},
            financeTabs.indexOf(activeTab),reducedMotion){selectTab(financeTabs[it])}
    }, body = {
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()
            .swipeHomeSections(!managementOnly&&editor==null&&ledgerEditor==null&&categoryEditor==null&&launchEditor==null){step->
                financeTabs.getOrNull(financeTabs.indexOf(activeTab)+step)?.let(::selectTab)
            }){
            // Scroll across the whole viewport; reserve the FAB and navigation only in the
            // scrollable end padding, so the rows never end at an opaque fixed strip.
            val actionLane = !managementOnly || management !in setOf(FinanceManagementSection.ARCHIVED,FinanceManagementSection.PASSPORT)
            FinanceScrollableBody(listState,bottom,actionLane,Modifier.fillMaxSize().clipToBounds().then(bodyMotion)){
                if(!online)item{CajuzSyncInline(CajuzSyncTone.OFFLINE)}
                else if(busy||loaded==null&&!error)item{CajuzSyncInline(CajuzSyncTone.WORKING)}
                else if(pending)item{CajuzSyncInline(CajuzSyncTone.PENDING)}
                if(error||access==null&&online)item{TextButton(onClick=onGoogle){Text(stringResource(R.string.carluz_finance_retry))}}
                if(passportUri!=null&&(!managementOnly||management==FinanceManagementSection.PASSPORT)){
                    item(key="passport-import-status"){
                        ListItem(
                            headlineContent={Text(stringResource(R.string.carluz_passport))},
                            supportingContent={
                                Text(if(passportPhase==PassportImportPhase.READY&&passportReport!=null)
                                    stringResource(R.string.carluz_passport_import_status,passportReport!!.accounts,passportReport!!.imported,passportReport!!.matched,passportReport!!.review)
                                    else stringResource(passportPhase.label))
                            },
                            trailingContent={IconButton(enabled=!busy,onClick={
                                if(passportPhase==PassportImportPhase.AUTH_ERROR)onGoogle()else refreshPassport()
                            }){Icon(Icons.Rounded.Refresh,stringResource(R.string.carluz_passport_refresh))}}
                        )
                    }
                }

                if(revisionReviews.isNotEmpty())items(revisionReviews,key={it.kind+"|"+it.entityId}){review->ListItem(headlineContent={Text(review.options.firstOrNull{!it.op.deleted}?.op?.ledgerField(if(review.kind=="financeCategoryCatalog")"label" else "title")?:stringResource(R.string.carluz_fin_conflict_title))},supportingContent={Text(if(review.reason!=null)financeConflictReason(review.reason)else stringResource(R.string.carluz_fin_conflict_versions,review.options.size))},trailingContent={if(review.reason==null)TextButton(enabled=!busy&&remote!=null&&categoryRemote!=null,onClick={saveError=false;financeReview=review}){Text(stringResource(R.string.carluz_fin_ledger_review))}})}
                if(conflict){
                    item{Text(stringResource(R.string.carluz_fin_ledger_incomplete),color=MaterialTheme.colorScheme.error)}
                    items(view.divergent.flatten(),key={it.entityId}){o->
                        ListItem(headlineContent={Text(o.ledgerField("title"))},supportingContent={Text(brazilianDateLabel(o.ledgerField("day")) ?: o.ledgerField("day"))},
                            trailingContent={TextButton(onClick={startLedger(LedgerEditor("financeConfirmation",o))}){Text(stringResource(R.string.carluz_fin_ledger_review))}})
                    }
                }else if(managementOnly) when(management){
                    FinanceManagementSection.PASSPORT -> {
                        item(key="passport-pane"){
                            PassportPane(account,owner,guard,view,base,loaded?.ledger.orEmpty(),categories,loaded!=null&&!busy&&!categoryConflict&&remote!=null,::amount,::recordPassport,::adoptPassport,::refreshPassport)
                        }
                    }
                    FinanceManagementSection.BANKS -> {
                        if(activeBanks.isEmpty())item{FinanceEmpty(R.string.carluz_finance_empty)}
                        items(activeBanks,key={it.id}){b->FinanceBankRow(b,amount(ledgerBalance(b,view,today)),base){start(b.kind,b)}}
                    }
                    FinanceManagementSection.CARDS -> {
                        if(activeCards.isEmpty())item{FinanceEmpty(R.string.carluz_finance_empty)}
                        items(activeCards,key={it.id}){c->FinanceCardRow(c,targetName(c.field("bankId")).orEmpty(),::amount,base,view,today,month){start(c.kind,c,c.field("bankId"))}}
                    }
                    FinanceManagementSection.POCKETS -> {
                        if(activePockets.isEmpty())item{FinanceEmpty(R.string.carluz_fin_empty_goals)}
                        items(activePockets,key={it.id}){p->FinanceGoalCard(p.title,banks.firstOrNull{it.id==p.field("bankId")}?.title.orEmpty(),ledgerBalance(p,view,today),financeGoal(p,base),::amount){start(p.kind,p,p.field("bankId"))}}
                    }
                    FinanceManagementSection.CATEGORIES -> {
                                items(managementCategories,key={it.source?.entityId?:"category:"+it.name}){c->FinanceCategoryRow(c.label+(if(c.source?.ledgerField("wallet")=="company")" · PJ" else ""),c.archived,!categoryConflict){saveError=false;categoryEditor=c}}
                    }
                    FinanceManagementSection.RECURRING -> {
                        val confirmed=view.confirmations.map(::confirmationKey).toSet()
                                if(view.recurring.isEmpty())item{FinanceEmpty(R.string.carluz_fin_empty_recurring)}
                                items(view.recurring,key={it.entityId}){r->
                                    val end=r.ledgerField("end")
                                    val next=financeOccurrenceDays(r,YearMonth.from(today)).firstOrNull{it>=today&&r.entityId+"|"+it !in confirmed}?:nextFinanceOccurrence(r,YearMonth.from(today),confirmed)
                                    val frequency=when(r.ledgerField("frequency")){"weekly"->R.string.carluz_fin_ledger_weekly;"yearly"->R.string.carluz_fin_ledger_yearly;else->R.string.carluz_fin_ledger_monthly}
                                    FinanceRecurringCard(r.ledgerField("title"),amount(r.ledgerField("cents").toLong()),targetName(r.ledgerField("target")).orEmpty(),frequency,next,activeTargets.none{it.id==r.ledgerField("target")},end.isNotEmpty()&&LocalDate.parse(end)<today,end.isEmpty()||LocalDate.parse(end)>today){startLedger(LedgerEditor("financeRecurring",r))}
                                }
                    }
                    FinanceManagementSection.ARCHIVED -> {
                        if(targets.none(::archived))item{FinanceEmpty(R.string.carluz_finance_empty)}
                                items(targets.filter(::archived),key={it.id}){t->ListItem(headlineContent={Text(t.title)},supportingContent={if(t.kind!="financeCard")Text(amount(ledgerBalance(t,view,today))) else{val cycle=displayedFinanceCycle(t,month,today);val bill=ledgerInvoice(view,t,cycle,today);if(bill.remaining>0)TextButton(enabled=activeBanks.isNotEmpty(),onClick={startLedger(LedgerEditor("financePayment",target=t.id,cycle=cycle))}){Text(stringResource(R.string.carluz_fin_ledger_pay_invoice)+" · "+amount(bill.remaining))}}},trailingContent={IconButton(onClick={start(t.kind,t,t.field("bankId"))}){Icon(Icons.Rounded.Edit,stringResource(R.string.carluz_finance_edit))}})}
                    }
                }else when(activeTab){
                    FinanceTab.OVERVIEW->{
                        val confirmed = view.confirmations.map(::confirmationKey).toSet()
                        val planned = view.recurring.flatMap { r ->
                            financeOccurrenceDays(r,month).map { r to it }
                        }.filter { (r,d) -> r.entityId+"|"+d !in confirmed }
                            .sortedWith(compareBy<Pair<DriveOp,LocalDate>> { it.second }.thenBy { it.first.entityId })
                        val upcoming = view.recurring.mapNotNull { r ->
                            nextFinanceOccurrence(r,month,confirmed)?.let { r to it }
                        }.sortedWith(compareBy<Pair<DriveOp,LocalDate>> { it.second }.thenBy { it.first.entityId })
                        val highlighted = (planned+upcoming).firstOrNull { (r,_) ->
                            activeTargets.any { it.id==r.ledgerField("target") }
                        }?.let { (r,d) -> r.entityId+"|"+d }
                        fun dueKey(r:DriveOp,d:LocalDate)=r.entityId+"|"+d
                        fun dueValue(r:DriveOp)=amount(r.ledgerField("cents").toLong() *
                            if(r.ledgerField("direction")=="income") 1L else -1L)
                        financePrioritiesOverview(
                            summary = if (loaded!=null) ({
                                Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                                    FinancePriorityCashOverview(cashBook,::amount)
                                    if(passportUnlinked.isNotEmpty()||passportReviewCount>0){
                                        Surface(onClick={
                                            when{
                                                passportUnlinked.isNotEmpty()->passportNeedsChoice=true
                                                else->onManage(FinanceManagementSection.PASSPORT)
                                            }
                                        },shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surfaceContainerLow){
                                            Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                                Icon(Icons.Rounded.AccountBalance,null)
                                                Text(when{
                                                    passportUnlinked.isNotEmpty()->stringResource(R.string.carluz_passport_link_remaining,passportUnlinked.size)
                                                    else->stringResource(R.string.carluz_passport_review_remaining,passportReviewCount)
                                                },Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null)
                                            }
                                        }
                                    }else if(passportUri==null){
                                        TextButton(onClick={onManage(FinanceManagementSection.PASSPORT)}){
                                            Text(stringResource(R.string.carluz_passport))
                                        }
                                    }
                                }
                            }) else null,
                            recurrences = {
                                if(planned.isNotEmpty())item(key="overview-planned-heading"){
                                    FinancePriorityHeading(R.string.carluz_fin_planned_month,Icons.Rounded.Event)
                                }
                                items(planned,key={"planned-"+dueKey(it.first,it.second)}){(r,d)->
                                    val paused=activeTargets.none{it.id==r.ledgerField("target")}
                                    FinancePlannedRow(r.ledgerField("title"),dueValue(r),targetName(r.ledgerField("target")).orEmpty(),d,paused,d<=today&&!paused,
                                        priority=highlighted==dueKey(r,d)){
                                        startLedger(LedgerEditor("financeConfirmation",template=r,occurrence=d))
                                    }
                                }
                                if(upcoming.isNotEmpty())item(key="overview-upcoming-heading"){
                                    FinancePriorityHeading(R.string.carluz_fin_upcoming,Icons.Rounded.Repeat)
                                }
                                items(upcoming,key={"upcoming-"+dueKey(it.first,it.second)}){(r,d)->
                                    FinancePlannedRow(r.ledgerField("title"),dueValue(r),targetName(r.ledgerField("target")).orEmpty(),d,
                                        activeTargets.none{it.id==r.ledgerField("target")},false,priority=highlighted==dueKey(r,d)){}
                                }
                            },
                            goals = {
                                if(activePockets.isNotEmpty())item(key="overview-goals-heading"){
                                    FinancePriorityHeading(R.string.carluz_fin_ledger_goals,Icons.Rounded.Flag)
                                }
                                items(activePockets,key={"overview-pocket-"+it.id}){p->
                                    FinancePriorityGoalRow(p.title,banks.firstOrNull{it.id==p.field("bankId")}?.title.orEmpty(),
                                        ledgerBalance(p,view,today),financeGoal(p,base),::amount){
                                        onManage(FinanceManagementSection.POCKETS)
                                    }
                                }
                            },
                            chart = if(loaded!=null&&spending.isNotEmpty()) ({ FinanceCategoryBars(spending,::amount,spendingSweep) }) else null,
                            banks = {
                                if(activeBanks.isEmpty()&&loaded!=null)item(key="overview-add-bank"){
                                    TextButton(onClick={onManage(FinanceManagementSection.BANKS)}){Text(stringResource(R.string.carluz_finance_new_bank))}
                                }
                                if(activeBanks.isNotEmpty())item(key="overview-banks-heading"){
                                    FinancePriorityHeading(R.string.carluz_finance_banks,Icons.Rounded.AccountBalance)
                                }
                                items(activeBanks,key={"overview-bank-"+it.id}){b->
                                    FinancePriorityBankRow(b,amount(ledgerBalance(b,view,today)),base){
                                        selectTab(FinanceTab.STATEMENT);bankId=b.id;targetFilter=""
                                    }
                                }
                            },
                            cards = {
                                if(activeCards.isNotEmpty()){
                                    item{Text(stringResource(R.string.carluz_finance_cards),style=MaterialTheme.typography.titleMedium)}
                                    item(key="finance-overview-card-list"){
                                        val names=financeOverviewCardNames(activeCards.map{it.id to it.title})
                                        val dateFormat=DateTimeFormatter.ofPattern("dd/MM",uiLocale)
                                        val summaries=activeCards.map{c->
                                            val bill=ledgerInvoice(view,c,displayedFinanceCycle(c,month,today),today)
                                            val total=c.number("limit");val available=passportReportedAvailable(base,c)?:ledgerAvailable(view,c,today);val used=(total-available).coerceAtLeast(0)
                                            FinanceOverviewCardSummary(c.id,names.getValue(c.id),amount(bill.remaining),amount(available),
                                                amount(total),amount(used),amount(bill.paid),amount(bill.total),bill.close.format(dateFormat),bill.due.format(dateFormat),
                                                if(total>0)(used.toDouble()/total).toFloat().coerceIn(0f,1f)else if(used>0)1f else 0f,available<0)
                                        }
                                        FinanceOverviewCardList(summaries,expandedOverviewCard,reducedMotion,
                                            onExpand={id->expandedOverviewCard=if(expandedOverviewCard==id)null else id},
                                            onStatement={id->selectTab(FinanceTab.CARDS);cardId=id},
                                            badge={id->
                                                activeCards.firstOrNull{it.id==id}?.let{c->
                                                    val parent=banks.firstOrNull{it.id==c.field("bankId")}
                                                    if(parent==null)FinanceAccountBadge(c,base,true)
                                                    else Box(Modifier.size(39.dp,36.dp)){
                                                        Box(Modifier.align(Alignment.TopStart)){FinanceAccountBadge(parent,base,true)}
                                                        Box(Modifier.align(Alignment.BottomEnd).size(20.dp,15.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(3.dp))){
                                                            FinanceBrandBadge(financeBrand(c,base),true,MaterialTheme.colorScheme.secondary,true)
                                                        }
                                                    }
                                                }
                                            })
                                    }
                                }
                            },
                            history = {
                                // Confirmations from the selected month remain editable; keep them below
                                // the actual priorities (and never count them again as planned).
                                val rows=view.postings.filter{it.recurring&&it.source.ledgerField("occurrence").startsWith(month.toString())}
                                if(rows.isNotEmpty())item(key="overview-recurring-history-heading"){
                                    FinancePriorityHeading(R.string.carluz_fin_ledger_recurring,Icons.Rounded.Repeat)
                                }
                                items(rows,key={"overview-confirmed-"+it.key}){e->
                                    FinancePostingRow(e,targetName(e.target),categoryLabel(e.category,e.wallet),::amount,tags(e.source),
                                        targets.firstOrNull{it.id==e.target},base){startLedger(LedgerEditor(e.source.kind,e.source))}
                                }
                            }
                        )
                    }
                    FinanceTab.STATEMENT,FinanceTab.BANKS->{
                        item{FinanceCashToolbar(bank?.title,bankId.orEmpty(),activeBanks.map{it.id to it.title},targetFilter,(activeBanks+activePockets).filter{bankId==null||it.id==bankId||it.field("bankId")==bankId}.map{it.id to it.title},categoryFilter,categories.map{it.name to it.label},tagFilter,tagOptions.map{financeTagKey(it) to it},onBank={bankId=it.ifEmpty{null};targetFilter=""},onTarget={targetFilter=it},onCategory={categoryFilter=it},onTag={tagFilter=it},onAdd=null)}
                        if(targetFilter.isNotEmpty()||categoryFilter.isNotEmpty()||tagFilter.isNotEmpty())item{FinanceActiveFilters(listOfNotNull(targetName(targetFilter)?.takeIf{targetFilter.isNotEmpty()},categories.firstOrNull{it.name==categoryFilter}?.label,tagOptions.firstOrNull{financeTagKey(it)==tagFilter})){targetFilter="";categoryFilter="";tagFilter=""}}
                        if(bank!=null){
                            item{FinanceBankRow(bank,amount(ledgerBalance(bank,view,today)),base){onManage(FinanceManagementSection.BANKS)}}
                            item{Text(stringResource(R.string.carluz_finance_pockets),style=MaterialTheme.typography.titleMedium)}
                            items(activePockets.filter{it.field("bankId")==bank.id},key={it.id}){p->ListItem(headlineContent={Text(p.title)},trailingContent={Text(amount(ledgerBalance(p,view,today)))},modifier=Modifier.clickable{onManage(FinanceManagementSection.POCKETS)})}
                        }
                        val cashIds=(activeBanks+activePockets).filter{bankId==null||it.id==bankId||it.field("bankId")==bankId}.map{it.id}.toSet()
                        val scopedIds=if(targetFilter.isNotEmpty())setOf(targetFilter) else cashIds
                        item{FinanceCashOverview(scopedLedgerCashBook(view,today,month,scopedIds,targetFilter.isNotEmpty()),::amount)}
                        val seen=mutableSetOf<String>()
                        val rows=view.postings.filter{it.target !in cardIds&&YearMonth.from(it.day)==month&&(it.target in cashIds||bankId==null&&it.target.isEmpty())&&(targetFilter.isEmpty()||targetFilter==it.target)&&(categoryFilter.isEmpty()||categoryFilter==it.category)&&matchesTag(it.source)}
                            .filter{!it.transfer||it.pairedTarget !in cashIds||targetFilter.isNotEmpty()||seen.add(it.source.entityId)}.sortedByDescending{it.day}
                        rows.groupBy{it.day}.forEach{(day,group)->
                            item(key="cash-day-$day"){FinanceDayHeading(day,uiLocale)}
                            items(group,key={it.key}){e->
                                val display=if(e.transfer&&targetFilter.isEmpty()&&e.pairedTarget in cashIds)e.copy(signed=kotlin.math.abs(e.signed))else e
                                FinancePostingRow(display,if(e.transfer)targetName(e.source.ledgerField("from")).orEmpty()+" → "+targetName(e.source.ledgerField("to")).orEmpty()else targetName(e.target),categoryLabel(e.category,e.wallet),::amount,tags(e.source),targets.firstOrNull{it.id==e.target},base){
                                    if(e.source.kind=="financeWalletEntry")start(e.source.kind,FinanceItem(e.source))else startLedger(LedgerEditor(e.source.kind,e.source))
                                }
                            }
                        }
                        val legacyRows=if(bankId==null&&targetFilter.isEmpty()&&categoryFilter.isEmpty())financeItems(loaded?.old.orEmpty()).filter{it.field("day").startsWith(month.toString())}.sortedByDescending{it.field("day")}else emptyList()
                        items(legacyRows,key={it.op.opId}){e->FinanceEntryRow(e,null,::amount){saveError=false;legacyDelete=e}}
                        if(rows.isEmpty()&&legacyRows.isEmpty()&&loaded!=null)item{FinanceEmpty(R.string.carluz_finance_empty)}
                    }
                    FinanceTab.CARDS->{
                        // No bank constraint on cards: all institutions stay visible.
                        item{FinanceCardToolbar(card?.let{targetName(it.id)},card?.id.orEmpty(),activeCards.map{it.id to (targetName(it.id)?:it.title)},
                            categoryFilter,categories.map{it.name to it.label}+if(cardCategoryValues.any{it.first=="uncategorized:*"})listOf("uncategorized:*" to uncategorized)else emptyList(),
                            onCard={cardId=it.ifEmpty{null};bankId=null;targetFilter="";categoryFilter=""},
                            onCategory={categoryFilter=it},onAdd=null,selectedTag=tagFilter,tagOptions=tagOptions.map{financeTagKey(it) to it},onTag={tagFilter=it})}
                        if(categoryFilter.isNotEmpty()||tagFilter.isNotEmpty())item{FinanceActiveFilters(listOfNotNull(categories.firstOrNull{it.name==categoryFilter}?.label,tagOptions.firstOrNull{financeTagKey(it)==tagFilter})){categoryFilter="";tagFilter=""}}
                        val selectedCards=if(card==null)activeCards else listOf(card)
                        val bills=selectedCards.map{it to ledgerInvoice(view,it,displayedFinanceCycle(it,month,today),today)}
                        if(card!=null){
                            val cycle=displayedFinanceCycle(card,month,today)
                            val bill=ledgerInvoice(view,card,cycle,today)
                            item{Surface(shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surfaceContainer,contentColor=MaterialTheme.colorScheme.onSurface){
                                Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                                    Row(verticalAlignment=Alignment.CenterVertically){
                                        FinanceAccountBadge(card,base,true)
                                        Text(cycle.format(DateTimeFormatter.ofPattern("MMM yyyy",uiLocale))+" · "+stringResource(invoiceStateLabel(bill.status))+" · "+bill.due.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                                    }
                                    Text(amount(bill.remaining),style=MaterialTheme.typography.headlineMedium)
                                    FinanceLimitBar(card,view,today,::amount,base)
                                    Text(stringResource(R.string.carluz_fin_ledger_invoice_balance,amount(bill.remaining),amount(bill.total),amount(bill.paid)),style=MaterialTheme.typography.bodySmall)
                                    if(bill.total>0){val fraction by animateFloatAsState((bill.paid.toDouble()/bill.total).toFloat().coerceIn(0f,1f),label="invoice");LinearProgressIndicator(progress={fraction},modifier=Modifier.fillMaxWidth())}
                                    if(bill.remaining>0)TextButton(enabled=activeBanks.isNotEmpty(),onClick={startLedger(LedgerEditor("financePayment",target=card.id,cycle=cycle))}){Text(stringResource(R.string.carluz_fin_ledger_pay_invoice))}
                                }
                            }}
                        }
                        if(card==null&&bills.isNotEmpty())item{
                            Surface(shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surfaceContainer,contentColor=MaterialTheme.colorScheme.onSurface){
                                Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                    Text(stringResource(R.string.carluz_finance_cards),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(amount(bills.sumOf{it.second.remaining}),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                                    Text(stringResource(R.string.carluz_fin_ledger_invoice_balance,amount(bills.sumOf{it.second.remaining}),amount(bills.sumOf{it.second.total}),amount(bills.sumOf{it.second.paid})),style=MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        val purchases=bills.flatMap{(c,bill)->(bill.purchases+view.postings.filter{it.target==c.id&&!it.transfer&&!it.payment&&it.acquired>today&&ledgerCycleOf(it,c)==displayedFinanceCycle(c,month,today)}).map{c to it}}.filter{(_,e)->(categoryFilter.isEmpty()||e.category==categoryFilter||categoryFilter=="uncategorized:*"&&e.category==null)&&matchesTag(e.source)}.sortedByDescending{it.second.day}
                        if(cardCategoryValues.isNotEmpty())item{FinanceCategoryBars(cardCategoryValues,::amount,cardCategorySweep,displayLabel={key->categories.firstOrNull{it.name==key}?.label?:if(key=="uncategorized:*")uncategorized else key},selected=categoryFilter,onSelect={key->categoryFilter=if(categoryFilter==key)"" else key})}
                        if(purchases.isEmpty()&&loaded!=null)item{FinanceEmpty(R.string.carluz_finance_empty)}
                        purchases.groupBy{it.second.day}.forEach{(day,group)->
                            item(key="card-day-$day"){FinanceDayHeading(day,uiLocale)}
                            items(group,key={it.second.key}){(c,e)->FinancePostingRow(e,targetName(c.id),categoryLabel(e.category,e.wallet),::amount,tags(e.source),c,base){if(e.source.kind=="financeWalletEntry")start(e.source.kind,FinanceItem(e.source))else startLedger(LedgerEditor(e.source.kind,e.source))}}
                        }
                        if(card!=null){
                            val payments=view.postings.filter{it.payment&&it.source.ledgerField("cardId")==card.id&&it.source.ledgerField("cycle")==displayedFinanceCycle(card,month,today).toString()}
                            if(payments.isNotEmpty())item{Text(stringResource(R.string.carluz_fin_ledger_payments),style=MaterialTheme.typography.titleMedium)}
                            items(payments,key={it.key}){e->FinancePostingRow(e,targetName(e.target),null,::amount,tags(e.source),targets.firstOrNull{it.id==e.target},base){startLedger(LedgerEditor(e.source.kind,e.source))}}
                        }
                    }
                }
            }
            if(loaded!=null&&!busy&&!conflict) {
                if(managementOnly && management !in setOf(FinanceManagementSection.ARCHIVED,FinanceManagementSection.PASSPORT)){
                    Box(Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottom)){
                        val label=when(management){
                            FinanceManagementSection.BANKS->R.string.carluz_finance_new_bank
                            FinanceManagementSection.CARDS->R.string.carluz_finance_new_card
                            FinanceManagementSection.POCKETS->R.string.carluz_finance_new_pocket
                            FinanceManagementSection.CATEGORIES->R.string.carluz_fin_add_category
                            else->R.string.carluz_fin_ledger_recurring
                        }
                        CajuzFab(onClick={when(management){
                            FinanceManagementSection.BANKS->start("financeBank")
                            FinanceManagementSection.CARDS->if(activeBanks.isEmpty())management=FinanceManagementSection.BANKS else start("financeCard")
                            FinanceManagementSection.POCKETS->if(activeBanks.isEmpty())management=FinanceManagementSection.BANKS else start("financePocket")
                            FinanceManagementSection.CATEGORIES->if(!categoryConflict){saveError=false;categoryEditor=FinanceCategoryItem("","",false)}
                            FinanceManagementSection.RECURRING->if(activeTargets.isEmpty())management=FinanceManagementSection.BANKS else startLedger(LedgerEditor("financeRecurring"))
                            FinanceManagementSection.ARCHIVED,FinanceManagementSection.PASSPORT->Unit
                        }}){Icon(Icons.Rounded.Add,stringResource(label))}
                    }
                }
            }
            CajuzSyncNotice(syncNotice,Modifier.align(Alignment.TopCenter).padding(top=LocalCajuzScrollTop.current+4.dp))
            // The daily action is independent of the lazy list, overview subsection and sync progress.
            if(!managementOnly){
                val canLaunch=loaded!=null&&!busy&&!conflict
                Box(Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottom)){
                    FinanceLaunchFab(canLaunch){
                        saveError=false
                        launchEditor=FinanceLaunchRequest(
                            if(activeTab==FinanceTab.CARDS)FinanceLaunchMode.CREDIT else FinanceLaunchMode.PIX,
                            targetFilter.ifEmpty{bank?.id.orEmpty()},card?.id.orEmpty(),categoryFilter)
                    }
                }
            }
        }
    })
    launchEditor?.let{request->key(request){
        FinanceLaunchDialog(request,view,base,categoryRows,busy,saveError,blocked=conflict,
            dismiss={if(!busy)launchEditor=null},
            save={_,kind,data->
                if(kind=="financeWalletEntry")save(data,FinanceEditor(kind,target=data["target"].toString()))
                else saveLedger(data,LedgerEditor(kind,target=(data["cardId"]?:data["from"]).toString()))
            })
    }}
    editor?.let{edit->key(edit){
        FinanceEditDialog(edit,banks,targets,busy,saveError,{if(!busy)editor=null}, {data->save(data,edit)},base,categoryRows,view,categoryFilter, {paid->edit.existing?.let{deleteEntry(it,paidCorrection=paid)}})
    }}
    ledgerEditor?.let{edit->key(edit){
        FinanceLedgerDialog(edit,view,base,allRecords,categoryRows,busy,saveError,{if(!busy)ledgerEditor=null}){data->saveLedger(data,edit)}
    }}
    legacySearchPreview?.let{e->com.wa.beastclient.ui.components.CajuzExpandedDialog(onDismissRequest={legacySearchPreview=null},
        title={Text(stringResource(R.string.carluz_search_legacy_entry))},text={Column{Text(e.title);Text(brazilianDateLabel(e.field("day")));Text(amount(e.signedCents))}},
        confirmButton={TextButton(onClick={legacySearchPreview=null}){Text(stringResource(R.string.common_close))}})}
    legacyDelete?.let{e->AlertDialog(onDismissRequest={if(!busy)legacyDelete=null},title={Text(stringResource(R.string.carluz_fin_ledger_delete))},text={Column{Text(e.title+" · "+amount(e.signedCents));Text(stringResource(R.string.carluz_fin_ledger_delete_warning)) }},confirmButton={TextButton(enabled=!busy,onClick={deleteEntry(e,true)}){Text(stringResource(R.string.carluz_fin_ledger_delete))}},dismissButton={TextButton(onClick={legacyDelete=null}){Text(stringResource(android.R.string.cancel))}})}
    financeReview?.let{review->key(review.token){FinanceConflictDialog(review,today,::amount,busy,saveError,{if(!busy)financeReview=null}){resolveReview(review,it)}}}
    categoryEditor?.let{c->key(c){
        var label by remember{mutableStateOf(c.label)}
        com.wa.beastclient.ui.components.CajuzExpandedDialog(dismissEnabled = !busy, onDismissRequest={if(!busy)categoryEditor=null},title={Text(stringResource(R.string.carluz_fin_ledger_category))},
            text={Column{OutlinedTextField(label,{label=it.take(80)},label={Text(stringResource(R.string.carluz_finance_name))}) }},
            confirmButton={TextButton(enabled=!busy&&validFinanceCategory(label.trim()),onClick={saveCategory(c,label.trim(),c.archived)}){Text(stringResource(android.R.string.ok))}},
            dismissButton={Row{if(c.name.isNotEmpty())TextButton(enabled=!busy,onClick={saveCategory(c,c.label,!c.archived)}){Text(stringResource(if(c.archived)R.string.carluz_fin_ledger_reactivate else R.string.carluz_fin_ledger_archive))}
                TextButton(enabled=!busy,onClick={categoryEditor=null}){Text(stringResource(android.R.string.cancel))}}})
    }}
}

@Composable
internal fun FinanceMonth(month: YearMonth, locale: Locale, compact: Boolean = false, change: (YearMonth) -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val arrow = if (compact) Modifier.size(40.dp) else Modifier
    var pickMonth by rememberSaveable { mutableStateOf(false) }
    Row(if (compact) Modifier.wrapContentWidth() else Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { change(month.minusMonths(1)) }, modifier=arrow, enabled=month>YearMonth.of(2000,1)) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.carluz_finance_previous), tint = ink)
        }
        Text(month.format(DateTimeFormatter.ofPattern("MMM yyyy", locale)),
            Modifier.clip(RoundedCornerShape(12.dp)).clickable { pickMonth=true }
                .padding(horizontal=if(compact) 2.dp else 12.dp,vertical=8.dp).testTag("finance-month-picker"),
            style = if(compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
            color = ink, maxLines = 1, softWrap = false)
        IconButton(onClick = { change(month.plusMonths(1)) }, modifier=arrow, enabled=month<YearMonth.of(2099,12)) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.carluz_finance_next), tint = ink)
        }
    }
    if(pickMonth)CajuzMaterialMonthDialog(month,stringResource(R.string.carluz_finance_month_select),
        onDismiss={pickMonth=false},onMonth=change,
        pickerModifier=Modifier.testTag("finance-month-calendar"),minMonth=YearMonth.from(financeDateMin),maxMonth=YearMonth.from(financeDateMax))
}

// Keep text readable on themed finance cards even with a customized palette.
internal fun financeReadableInk(preferred: Color, background: Color, fallback: Color): Color =
    if (paletteContrast(preferred, background) >= 4.5f) preferred else fallback

@Composable
internal fun FinanceMonthSummary(net: String, income: String, expense: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(20.dp), color = scheme.surfaceContainer, contentColor = scheme.onSurface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.carluz_finance_month_net), style = MaterialTheme.typography.labelMedium,
                color = financeReadableInk(scheme.onSurfaceVariant, scheme.surfaceContainer, scheme.onSurface))
            Text(net, style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.carluz_finance_totals, income, expense),
                color = financeReadableInk(scheme.onSurfaceVariant, scheme.surfaceContainer, scheme.onSurface),
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** One overview, one lazy scroll: no independent Summary/Goals/Recurrences selector or pager. */
internal fun LazyListScope.financePrioritiesOverview(
    summary: (@Composable () -> Unit)?,
    recurrences: LazyListScope.() -> Unit,
    goals: LazyListScope.() -> Unit,
    chart: (@Composable () -> Unit)?,
    banks: LazyListScope.() -> Unit,
    cards: LazyListScope.() -> Unit,
    history: LazyListScope.() -> Unit,
) {
    if(summary!=null)item(key="finance-overview-summary"){Box(Modifier.testTag("finance-priority-summary")){summary()}}
    recurrences()
    goals()
    if(chart!=null)item(key="finance-overview-charts"){Box(Modifier.testTag("finance-priority-chart")){chart()}}
    banks()
    cards()
    history()
}

@Composable
internal fun FinancePriorityHeading(label:Int,icon:ImageVector){
    Row(Modifier.fillMaxWidth().padding(top=4.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(6.dp)){
        Icon(icon,null,tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(18.dp))
        Text(stringResource(label),style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold)
    }
}

@Composable
private fun FinancePriorityAmount(value:String,style:androidx.compose.ui.text.TextStyle,weight:FontWeight,color:Color){
    // TextAutoSize uses the actual glyph layout, including locale grouping and
    // font scale. Never truncate a monetary amount or use an ellipsis.
    Text(value,modifier=Modifier.fillMaxWidth(),style=style.copy(lineHeight=androidx.compose.ui.unit.TextUnit.Unspecified),
        fontWeight=weight,color=color,softWrap=false,maxLines=1,
        autoSize=androidx.compose.foundation.text.TextAutoSize.StepBased(
            minFontSize=10.sp,maxFontSize=style.fontSize,stepSize=0.5.sp))
}

@Composable
internal fun FinancePriorityCashOverview(cash:FinanceCashBook,amount:(Long)->String){
    val scheme=MaterialTheme.colorScheme
    val surface=scheme.surfaceContainer
    val muted=financeReadableInk(scheme.onSurfaceVariant,surface,scheme.onSurface)
    val incomeInk=financeReadableInk(
        if(LocalWaColors.current.isDark)Color(0xFF84DBA1)else Color(0xFF166E3A),surface,scheme.primary)
    val expenseInk=financeReadableInk(scheme.error,surface,scheme.onSurface)
    val titleStyle=MaterialTheme.typography.headlineSmall
    val bodyStyle=MaterialTheme.typography.bodyMedium
    val balanceText=amount(cash.currentBankBalance)
    val incomeText=amount(cash.income)
    val expenseText=amount(cash.expense)
    val incomeLabel=stringResource(R.string.carluz_finance_income)
    val expenseLabel=stringResource(R.string.carluz_finance_expense)
    val balanceLabel=stringResource(R.string.carluz_finance_bank_balance)
    val labelStyle=MaterialTheme.typography.labelMedium
    val measurer=androidx.compose.ui.text.rememberTextMeasurer()
    val density=LocalDensity.current
    fun needed(value:String,style:androidx.compose.ui.text.TextStyle):Dp=
        with(density){measurer.measure(value,style,softWrap=false,maxLines=1).size.width.toDp()}+4.dp
    val balanceWidth=maxOf(needed(balanceText,titleStyle.copy(fontWeight=FontWeight.Bold)),
        needed(balanceLabel,labelStyle)+23.dp)
    val movementWidth=maxOf(needed(incomeText,bodyStyle.copy(fontWeight=FontWeight.SemiBold)),
        needed(expenseText,bodyStyle.copy(fontWeight=FontWeight.SemiBold)),
        needed(incomeLabel,labelStyle),needed(expenseLabel,labelStyle))+23.dp
    val balance:@Composable ()->Unit={
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically){
                Icon(Icons.Rounded.AccountBalanceWallet,null,tint=muted,modifier=Modifier.size(18.dp))
                Text(balanceLabel,style=labelStyle,color=muted)
            }
            FinancePriorityAmount(balanceText,titleStyle,FontWeight.Bold,scheme.onSurface)
        }
    }
    val movement:@Composable (Boolean,String)->Unit={incoming,value->
        val ink=if(incoming)incomeInk else expenseInk
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically){
            Icon(if(incoming)Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,null,
                tint=ink,modifier=Modifier.size(18.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Text(if(incoming)incomeLabel else expenseLabel,style=labelStyle,color=muted)
                FinancePriorityAmount(value,bodyStyle,FontWeight.SemiBold,ink)
            }
        }
    }
    Surface(shape=RoundedCornerShape(22.dp),color=surface,contentColor=scheme.onSurface,modifier=Modifier.fillMaxWidth()){
        BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)){
            val available=maxWidth
            val wideMovementRow=available>=movementWidth*2+12.dp
            if(available>=310.dp && available>=balanceWidth+movementWidth+12.dp){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.weight(1f)){balance()}
                    Column(Modifier.width(movementWidth),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        movement(true,incomeText);movement(false,expenseText)
                    }
                }
            }else{
                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)){
                    balance()
                    if(wideMovementRow){
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                            Box(Modifier.weight(1f)){movement(true,incomeText)}
                            Box(Modifier.weight(1f)){movement(false,expenseText)}
                        }
                    }else{
                        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            movement(true,incomeText);movement(false,expenseText)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FinancePriorityGoalRow(title:String,bank:String,balance:Long,goal:Long,amount:(Long)->String,open:()->Unit){
    val scheme=MaterialTheme.colorScheme
    val progress=if(goal>0)(balance.toDouble()/goal).coerceIn(0.0,1.0).toFloat() else 0f
    Surface(onClick=open,shape=RoundedCornerShape(18.dp),color=scheme.surfaceContainer){
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                Icon(Icons.Rounded.Flag,null,tint=scheme.primary,modifier=Modifier.size(20.dp))
                Column(Modifier.weight(1f)){
                    Text(title,style=MaterialTheme.typography.bodyLarge,fontWeight=FontWeight.SemiBold)
                    if(bank.isNotBlank())Text(bank,style=MaterialTheme.typography.labelSmall,color=scheme.onSurfaceVariant)
                }
                Text(amount(balance),style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.End)
            }
            if(goal>0){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                    LinearProgressIndicator(progress={progress},modifier=Modifier.weight(1f))
                    Text(((progress*100).toInt()).toString()+"%",style=MaterialTheme.typography.labelMedium)
                }
                Text(stringResource(R.string.carluz_fin_ledger_goal_amount,amount(goal)),style=MaterialTheme.typography.labelSmall,color=scheme.onSurfaceVariant)
            }else Text(stringResource(R.string.carluz_fin_set_goal),style=MaterialTheme.typography.labelMedium,color=scheme.primary)
        }
    }
}

@Composable
internal fun FinancePriorityBankRow(bank:FinanceItem,balance:String,base:List<DriveRecord>,open:()->Unit){
    val scheme=MaterialTheme.colorScheme
    Surface(onClick=open,shape=RoundedCornerShape(16.dp),color=scheme.surfaceContainer,contentColor=scheme.onSurface){
        Row(Modifier.fillMaxWidth().heightIn(min=52.dp).padding(horizontal=12.dp,vertical=8.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            FinanceAccountBadge(bank,base,true)
            Text(bank.title,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
            Text(balance,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.End)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null,tint=scheme.onSurfaceVariant,modifier=Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun FinanceCashOverview(cash: FinanceCashBook, amount: (Long) -> String) {
    val colors=MaterialTheme.colorScheme
    val largest=maxOf(cash.income,cash.expense,1L).toDouble()
    Surface(shape=RoundedCornerShape(22.dp),color=colors.surfaceContainer,contentColor=colors.onSurface){
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
                Text(stringResource(R.string.carluz_finance_bank_balance),style=MaterialTheme.typography.labelMedium,
                    color=financeReadableInk(colors.onSurfaceVariant,colors.surfaceContainer,colors.onSurface))
                Text(amount(cash.currentBankBalance),style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.SemiBold)
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp)){
                listOf(Triple(R.string.carluz_finance_income,cash.income,colors.primary),Triple(R.string.carluz_finance_expense,cash.expense,colors.error)).forEach{(label,cents,color)->
                    val ratio by animateFloatAsState((cents/largest).toFloat().coerceIn(0f,1f),tween(420),label="cash-bar")
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                        Text(stringResource(label),style=MaterialTheme.typography.labelMedium,
                            color=financeReadableInk(colors.onSurfaceVariant,colors.surfaceContainer,colors.onSurface))
                        Text(amount(cents),style=MaterialTheme.typography.bodyLarge,fontWeight=FontWeight.Medium)
                        Box(Modifier.fillMaxWidth().height(5.dp).background(colors.surfaceVariant.copy(alpha=.5f),RoundedCornerShape(8.dp)),contentAlignment=Alignment.CenterStart){
                            if(ratio>0f)Box(Modifier.fillMaxWidth(ratio).fillMaxHeight().background(color,RoundedCornerShape(8.dp)))
                        }
                    }
                }
            }
        }
    }
}
@Composable
private fun FinanceEmpty(label: Int) {
    Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp))
}

@Composable
private fun FinanceSection(label: Int, add: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        IconButton(onClick = add) { Icon(Icons.Rounded.Add, stringResource(R.string.carluz_finance_add)) }
    }
}
@Composable
internal fun FinanceBankRow(bank: FinanceItem, balance: String, base:List<DriveRecord>, open: () -> Unit) {
    val scheme=MaterialTheme.colorScheme
    Surface(onClick = open, shape = RoundedCornerShape(18.dp), color = scheme.surfaceContainer,
        contentColor = scheme.onSurface) {
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FinanceAccountBadge(bank,base,true)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                Text(bank.title, style = MaterialTheme.typography.bodyMedium,
                    color=financeReadableInk(scheme.onSurfaceVariant,scheme.surfaceContainer,scheme.onSurface))
                Text(balance, style = MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant,
                modifier=Modifier.size(18.dp))
        }
    }
}
// Overview only: the account/card management and statement keep their existing routes.
internal data class FinanceOverviewCardSummary(
    val id:String,val title:String,val invoice:String,val available:String,val limit:String,val used:String,
    val paid:String,val total:String,val closing:String,val due:String,val fraction:Float,val overLimit:Boolean=false
)

internal fun financeOverviewCardNames(cards:List<Pair<String,String>>):Map<String,String>{
    val suffix=Regex("\\s*[-–·]?\\s+(visa|mastercard|master|elo)$",RegexOption.IGNORE_CASE)
    val simplified=cards.map{(id,title)->id to title.replace(suffix,"").trim().ifEmpty{title}}
    val frequencies=simplified.groupingBy{it.second.lowercase(Locale.ROOT)}.eachCount()
    return cards.zip(simplified).associate{(original,short)->
        original.first to if(frequencies.getValue(short.second.lowercase(Locale.ROOT))==1)short.second else original.second
    }
}

@Composable
private fun FinanceOverviewUsageBar(fraction:Float,modifier:Modifier=Modifier){
    val colors=MaterialTheme.colorScheme
    Box(modifier.height(4.dp).background(colors.primary.copy(alpha=.35f),RoundedCornerShape(4.dp))){
        if(fraction>0f)Box(Modifier.fillMaxWidth(fraction.coerceIn(0f,1f)).fillMaxHeight().background(colors.error,RoundedCornerShape(4.dp)))
    }
}

@Composable
internal fun FinanceOverviewCardList(cards:List<FinanceOverviewCardSummary>,expandedId:String?,reducedMotion:Boolean,
    onExpand:(String)->Unit,onStatement:(String)->Unit,badge:@Composable (String)->Unit={}){
    val colors=MaterialTheme.colorScheme
    val muted=financeReadableInk(colors.onSurfaceVariant,colors.surfaceContainer,colors.onSurface)
    val cardLabel=stringResource(R.string.carluz_fin_overview_card_column)
    val invoiceLabel=stringResource(R.string.carluz_fin_overview_invoice_column)
    val availableLabel=stringResource(R.string.carluz_fin_overview_available_column)
    Surface(shape=RoundedCornerShape(18.dp),color=colors.surfaceContainer,contentColor=colors.onSurface,
        modifier=Modifier.fillMaxWidth().testTag("finance-overview-card-list")){
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=10.dp)){
            val compact=maxWidth>=300.dp&&LocalDensity.current.fontScale<=1.2f
            Column(Modifier.fillMaxWidth()){
                if(compact){
                    Row(Modifier.fillMaxWidth().padding(vertical=11.dp),horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(cardLabel,Modifier.weight(1.4f),style=MaterialTheme.typography.labelSmall,color=muted)
                        Text(invoiceLabel,Modifier.weight(1f),style=MaterialTheme.typography.labelSmall,color=muted,textAlign=TextAlign.End)
                        Text(availableLabel,Modifier.weight(1.15f),style=MaterialTheme.typography.labelSmall,color=muted,textAlign=TextAlign.End)
                        Spacer(Modifier.width(16.dp))
                    }
                }
                cards.forEachIndexed{index,card->
                    val expanded=expandedId==card.id
                    val state=stringResource(if(expanded)R.string.carluz_fin_overview_expanded else R.string.carluz_fin_overview_collapsed)
                    val action=stringResource(if(expanded)R.string.carluz_fin_overview_collapse else R.string.carluz_fin_overview_expand)
                    val availableInk=financeReadableInk(if(card.overLimit)colors.error else colors.primary,colors.surfaceContainer,colors.onSurface)
                    if(index>0||compact)HorizontalDivider(color=colors.outlineVariant.copy(alpha=.55f))
                    Column(Modifier.fillMaxWidth().then(if(reducedMotion)Modifier else Modifier.animateContentSize(tween(180)))){
                        if(compact){
                            Row(Modifier.fillMaxWidth().heightIn(min=66.dp).testTag("finance-overview-card-"+card.id)
                                .semantics{stateDescription=state}.clickable(onClickLabel=action){onExpand(card.id)}.padding(vertical=10.dp),
                                horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically){
                                Row(Modifier.weight(1.4f),horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically){
                                    badge(card.id)
                                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
                                        Text(card.title,style=MaterialTheme.typography.bodySmall,fontWeight=FontWeight.SemiBold,maxLines=3,overflow=TextOverflow.Ellipsis)
                                        FinanceOverviewUsageBar(card.fraction,Modifier.fillMaxWidth())
                                    }
                                }
                                Text(card.invoice,Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.End)
                                Text(card.available,Modifier.weight(1.15f),style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.SemiBold,color=availableInk,textAlign=TextAlign.End)
                                Icon(if(expanded)Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,null,tint=muted,modifier=Modifier.size(16.dp))
                            }
                        }else{
                            Column(Modifier.fillMaxWidth().testTag("finance-overview-card-"+card.id).semantics{stateDescription=state}
                                .clickable(onClickLabel=action){onExpand(card.id)}.padding(vertical=10.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically){
                                    badge(card.id);Text(card.title,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.SemiBold)
                                    Icon(if(expanded)Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,null,tint=muted,modifier=Modifier.size(20.dp))
                                }
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                    Column(Modifier.weight(1f)){Text(invoiceLabel,style=MaterialTheme.typography.labelSmall,color=muted);Text(card.invoice,fontWeight=FontWeight.SemiBold)}
                                    Column(Modifier.weight(1f),horizontalAlignment=Alignment.End){Text(availableLabel,style=MaterialTheme.typography.labelSmall,color=muted);Text(card.available,color=availableInk,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.End)}
                                }
                                FinanceOverviewUsageBar(card.fraction,Modifier.fillMaxWidth())
                            }
                        }
                        if(expanded){
                            Surface(shape=RoundedCornerShape(13.dp),color=colors.surfaceVariant,contentColor=colors.onSurface,
                                modifier=Modifier.fillMaxWidth().padding(bottom=8.dp).testTag("finance-overview-details-"+card.id)){
                                Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
                                    val detailMuted=financeReadableInk(colors.onSurfaceVariant,colors.surfaceVariant,colors.onSurface)
                                    listOf(
                                        listOf(R.string.carluz_fin_overview_limit to card.limit,R.string.carluz_fin_overview_used to card.used),
                                        listOf(R.string.carluz_fin_overview_closing to card.closing,R.string.carluz_fin_overview_due to card.due),
                                        listOf(R.string.carluz_fin_overview_paid to card.paid,R.string.carluz_fin_overview_invoice_total to card.total)
                                    ).forEachIndexed{idx,pair->
                                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                                            pair.forEach{(label,value)->Column(Modifier.weight(1f)){
                                                Text(stringResource(label),style=MaterialTheme.typography.labelSmall,color=detailMuted)
                                                Text(value,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.SemiBold)
                                            }}
                                        }
                                        if(idx==0)FinanceOverviewUsageBar(card.fraction,Modifier.fillMaxWidth())
                                    }
                                    TextButton(onClick={onStatement(card.id)},modifier=Modifier.align(Alignment.End).testTag("finance-overview-statement-"+card.id)){
                                        Text(stringResource(R.string.carluz_fin_overview_statement))
                                        Spacer(Modifier.width(4.dp));Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,null,modifier=Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FinanceCardRow(card: FinanceItem, bank: String, amount: (Long) -> String, base:List<DriveRecord>,view:FinanceLedgerView,today:LocalDate,month:YearMonth, open: () -> Unit) {
    Surface(onClick = open, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FinanceAccountBadge(card,base)
            Column(Modifier.weight(1f)) {
                Text(card.title, style = MaterialTheme.typography.titleMedium)
                if (bank.isNotEmpty()) Text(bank, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FinanceLimitBar(card,view,today,amount,base)
                passportReportedAvailable(base,card)?.let{observed->
                    Text(stringResource(R.string.carluz_passport_reported_available)+" · "+amount(observed),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
                }
                Text(stringResource(R.string.carluz_fin_ledger_invoice_balance,amount(ledgerInvoice(view,card,displayedFinanceCycle(card,month,today),today).remaining),amount(ledgerInvoice(view,card,displayedFinanceCycle(card,month,today),today).total),amount(ledgerInvoice(view,card,displayedFinanceCycle(card,month,today),today).paid)),style=MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.carluz_finance_card_days, card.number("closing").toInt(), card.number("due").toInt()),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
@Composable
private fun FinanceEntryRow(entry: FinanceItem, target: String?, amount: (Long) -> String, edit: (() -> Unit)?) {
    val scheme=MaterialTheme.colorScheme
    val tone=if(entry.signedCents<0)scheme.error else scheme.primary
    Surface(shape=RoundedCornerShape(16.dp),color=scheme.surfaceContainer,contentColor=scheme.onSurface,
        modifier=if(edit==null)Modifier else Modifier.clickable(onClick=edit)){
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Box(Modifier.size(36.dp).background(tone.copy(alpha=.16f),CircleShape),contentAlignment=Alignment.Center){
                Icon(if(entry.signedCents<0)Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,null,tint=tone,modifier=Modifier.size(21.dp))
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Text(entry.title,style=MaterialTheme.typography.bodyLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text(listOfNotNull(brazilianDateLabel(entry.field("day")),target).joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=financeReadableInk(scheme.onSurfaceVariant,scheme.surfaceContainer,scheme.onSurface),maxLines=2,overflow=TextOverflow.Ellipsis)
            }
            Text(amount(entry.signedCents),style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.SemiBold,color=financeReadableInk(tone,scheme.surfaceContainer,scheme.onSurface))
        }
    }
}

// Full-width transaction form; management-only editors retain the existing compact dialog.
@Composable
internal fun FinanceEditorFrame(
    fullScreen:Boolean, busy:Boolean, onDismissRequest:()->Unit,
    title:@Composable ()->Unit, text:@Composable ()->Unit,
    confirmButton:@Composable ()->Unit, dismissButton:@Composable ()->Unit,
    immersiveScroll:Boolean=false
){
    if(!fullScreen){
        com.wa.beastclient.ui.components.CajuzExpandedDialog(scrollBody = false,dismissEnabled = !busy, onDismissRequest=onDismissRequest,title=title,text=text,confirmButton=confirmButton,dismissButton=dismissButton)
        return
    }
    Dialog(onDismissRequest={if(!busy)onDismissRequest()},properties=DialogProperties(
        usePlatformDefaultWidth=false,decorFitsSystemWindows=false,
        dismissOnClickOutside=false,dismissOnBackPress=!busy
    )){
        Surface(Modifier.fillMaxSize().testTag("finance-fullscreen-editor"),
            color=financeEditorBackground(),contentColor=MaterialTheme.colorScheme.onSurface){
            CajuzImmersiveForm(financeEditorBackground(),header={
                Column {
                Row(Modifier.fillMaxWidth().padding(start=4.dp,end=16.dp,top=4.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton(onClick=onDismissRequest,enabled=!busy){
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack,stringResource(android.R.string.cancel))
                    }
                    Box(Modifier.weight(1f)){ProvideTextStyle(MaterialTheme.typography.titleLarge){title()}}
                }
                if(busy)CajuzSyncInline(CajuzSyncTone.WORKING,Modifier.padding(horizontal=16.dp))
                }
            },body={
                Box(Modifier.fillMaxSize().padding(horizontal=20.dp)
                    .then(if(immersiveScroll)Modifier else Modifier.padding(top=LocalCajuzScrollTop.current,bottom=LocalCajuzFormBottom.current))){text()}
            },footer={
                Column {
                HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp),
                    horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.End),verticalAlignment=Alignment.CenterVertically){
                    dismissButton()
                    confirmButton()
                }
                }
            })
        }
    }
}

@Composable
private fun FinanceConfirmAction(fullScreen:Boolean,enabled:Boolean,onClick:()->Unit,label:Int=R.string.common_save){
    if(fullScreen)Button(onClick=onClick,enabled=enabled){Text(stringResource(label))}
    else TextButton(onClick=onClick,enabled=enabled){Text(stringResource(label))}
}

internal enum class FinanceLaunchMode(val label:Int) {
    PIX(R.string.carluz_fin_launch_pix), CREDIT(R.string.carluz_fin_launch_credit), TRANSFER(R.string.carluz_fin_ledger_transfer)
}
internal data class FinanceLaunchRequest(val mode:FinanceLaunchMode,val cashTarget:String="",val cardTarget:String="",val category:String="")
internal fun financeLaunchTargets(mode:FinanceLaunchMode,view:FinanceLedgerView,base:List<DriveRecord>):List<FinanceItem> =
    view.accounts.filter { !archivedFinance(it,base,view.accounts) && when(mode){
        FinanceLaunchMode.PIX->it.kind=="financeBank"
        FinanceLaunchMode.CREDIT->it.kind=="financeCard"
        FinanceLaunchMode.TRANSFER->it.kind in setOf("financeBank","financePocket")
    }}
internal fun financeInitialPaymentTarget(requested:String,eligible:List<FinanceItem>):String =
    if(requested.isNotEmpty()) requested.takeIf{ id->eligible.any{it.id==id} }.orEmpty()
    else eligible.singleOrNull()?.id.orEmpty()
internal fun financeLaunchInstallmentAmounts(cents:Long,count:Int):List<Long> =
    if(count in 2..120&&cents>=count) List(count){i->cents/count+(if(i<cents%count)1L else 0L)} else emptyList()

/** Non-editable, bounded count; all touch targets stay at least 48dp. */
@Composable
internal fun FinanceInstallmentStepper(value:Int,enabled:Boolean,onChange:(Int)->Unit,
    modifier:Modifier=Modifier,tag:String="finance-installment-count") {
    Surface(modifier.fillMaxWidth().testTag(tag),shape=RoundedCornerShape(20.dp),
        color=MaterialTheme.colorScheme.surfaceContainer) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=6.dp)) {
            val label:@Composable ()->Unit={ Text(stringResource(R.string.carluz_fin_ledger_count),
                style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurface) }
            val buttons:@Composable ()->Unit={
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    FilledTonalIconButton(onClick={onChange(value-1)},enabled=enabled&&value>2,
                        modifier=Modifier.size(48.dp).testTag("$tag-minus")){
                        Icon(Icons.Rounded.Remove,stringResource(R.string.carluz_finance_installment_decrease))
                    }
                    Text(value.toString(),Modifier.widthIn(min=44.dp).testTag("$tag-value"),
                        textAlign=TextAlign.Center,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
                    FilledTonalIconButton(onClick={onChange(value+1)},enabled=enabled&&value<120,
                        modifier=Modifier.size(48.dp).testTag("$tag-plus")){
                        Icon(Icons.Rounded.Add,stringResource(R.string.carluz_finance_installment_increase))
                    }
                }
            }
            if(maxWidth>=264.dp&&LocalDensity.current.fontScale<=1.15f) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                    Box(Modifier.weight(1f)){label()};buttons()
                }
            } else Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)){
                label();Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd){buttons()}
            }
        }
    }
}

/** Closing/due are monthly day numbers, not absolute dates (including February). */
@Composable
internal fun FinanceMonthlyDayPicker(value:String,label:Int,enabled:Boolean,onChange:(String)->Unit,
    modifier:Modifier=Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val labelText=stringResource(label)
    FilledTonalButton(onClick={open=true},enabled=enabled,modifier=modifier.fillMaxWidth().heightIn(min=48.dp)
        .semantics{contentDescription=labelText}) {
        Icon(Icons.Rounded.DateRange,null,Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(value.takeIf{it.isNotBlank()}?.let{"$labelText: $it"}?:labelText)
    }
    if(open)AlertDialog(onDismissRequest={open=false},title={Text(labelText)},text={
        LazyVerticalGrid(columns=GridCells.Adaptive(48.dp),modifier=Modifier.fillMaxWidth().heightIn(max=320.dp),
            horizontalArrangement=Arrangement.spacedBy(4.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            items(31){index->
                val day=(index+1).toString()
                val chosen=day==value
                if(chosen)FilledTonalButton(onClick={onChange(day);open=false},enabled=enabled,
                    contentPadding=PaddingValues(0.dp),modifier=Modifier.heightIn(min=48.dp).testTag("finance-monthly-day-$day").semantics{selected=chosen}){
                    Text(day)
                }else TextButton(onClick={onChange(day);open=false},enabled=enabled,
                    contentPadding=PaddingValues(0.dp),modifier=Modifier.heightIn(min=48.dp).testTag("finance-monthly-day-$day").semantics{selected=chosen}){
                    Text(day)
                }
            }
        }
    },confirmButton={},dismissButton={TextButton(onClick={open=false}){Text(stringResource(android.R.string.cancel))}})
}

@Composable
private fun FinanceInstallmentPreview(portions:List<Long>,currency:NumberFormat,tag:String){
    if(portions.isNotEmpty()){
        val preview=portions.groupingBy{it}.eachCount().entries.joinToString(" + "){(p,n)->"$n × ${currency.format(BigDecimal.valueOf(p,2))}"}
        Text(preview,style=MaterialTheme.typography.titleMedium,modifier=Modifier.testTag(tag))
    }
}

internal fun financeListBottomInset(bottom: Dp, hasFab: Boolean): Dp =
    bottom + if(hasFab) 80.dp else 0.dp

@Composable
internal fun FinanceScrollableBody(
    state:androidx.compose.foundation.lazy.LazyListState,bottom:Dp,hasFab:Boolean,
    modifier:Modifier=Modifier,content:androidx.compose.foundation.lazy.LazyListScope.()->Unit,
){
    LazyColumn(state=state,modifier=modifier.testTag("finance-scroll-body"),
        contentPadding=PaddingValues(start=16.dp,top=LocalCajuzScrollTop.current+8.dp,end=16.dp,bottom=financeListBottomInset(bottom,hasFab)+8.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
}

@Composable
internal fun FinanceLaunchFab(enabled:Boolean,onClick:()->Unit){
    CajuzFab(onClick={if(enabled)onClick()},modifier=Modifier.testTag("finance-launch-fab")
        .alpha(if(enabled)1f else .55f).semantics{if(!enabled)disabled()}){
        Icon(Icons.Rounded.Add,stringResource(R.string.carluz_finance_add))
    }
}

/** Notes-inspired unframed field. Numeric parsing and draft state stay in the caller. */
@Composable
private fun FinanceFilledField(value:String,onChange:(String)->Unit,label:String,
    modifier:Modifier=Modifier,enabled:Boolean=true,singleLine:Boolean=false,
    dominant:Boolean=false,icon:ImageVector?=null,isError:Boolean=false,
    keyboardOptions:KeyboardOptions=KeyboardOptions.Default){
    val colors=MaterialTheme.colorScheme
    TextField(value,onChange,modifier=modifier.heightIn(min=if(dominant)76.dp else 52.dp),
        enabled=enabled,singleLine=singleLine,isError=isError,keyboardOptions=keyboardOptions,
        shape=RoundedCornerShape(if(dominant)24.dp else 16.dp),
        textStyle=if(dominant)MaterialTheme.typography.headlineLarge.copy(fontWeight=FontWeight.SemiBold)
            else MaterialTheme.typography.bodyLarge,
        label={Text(label)},
        placeholder=if(dominant) { { Text("0,00",style=MaterialTheme.typography.headlineLarge,color=colors.onSurfaceVariant) } } else null,
        leadingIcon=if(icon!=null) { { Icon(icon,null) } } else null,
        colors=TextFieldDefaults.colors(
            focusedContainerColor=colors.surfaceContainerHighest,
            unfocusedContainerColor=colors.surfaceContainer,
            disabledContainerColor=colors.surfaceContainer,
            errorContainerColor=colors.surfaceContainer,
            focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent,
            disabledIndicatorColor=Color.Transparent))
}

@Composable
internal fun FinanceLaunchDialog(request:FinanceLaunchRequest,view:FinanceLedgerView,base:List<DriveRecord>,
    categoryRows:List<DriveRecord>,busy:Boolean,failed:Boolean,blocked:Boolean=false,dismiss:()->Unit,
    save:(FinanceLaunchMode,String,Map<String,Any>)->Unit){
    val today=LocalDate.now()
    val reduced=HomeAppearanceManager.isReducedMotionEffective(LocalContext.current)
    var mode by rememberSaveable{mutableStateOf(request.mode)}
    val banks=financeLaunchTargets(FinanceLaunchMode.PIX,view,base)
    val cards=financeLaunchTargets(FinanceLaunchMode.CREDIT,view,base)
    val cash=financeLaunchTargets(FinanceLaunchMode.TRANSFER,view,base)
    var bankId by rememberSaveable{mutableStateOf(financeInitialPaymentTarget(request.cashTarget,banks))}
    var cardId by rememberSaveable{mutableStateOf(financeInitialPaymentTarget(request.cardTarget,cards))}
    var from by rememberSaveable{mutableStateOf(request.cashTarget.takeIf{v->cash.any{it.id==v}}.orEmpty())}
    var to by rememberSaveable{mutableStateOf("")}
    var value by rememberSaveable{mutableStateOf("")}
    var title by rememberSaveable{mutableStateOf("")}
    var day by rememberSaveable{mutableStateOf(today.toString())}
    var cashIncome by rememberSaveable{mutableStateOf(false)}
    var creditRefund by rememberSaveable{mutableStateOf(false)}
    var installment by rememberSaveable{mutableStateOf(false)}
    var count by rememberSaveable{mutableIntStateOf(2)}
    var category by rememberSaveable{mutableStateOf(request.category)}
    var tags by rememberSaveable{mutableStateOf("")}
    val amountFocus = remember { FocusRequester() }
    var initialFocusHandled by rememberSaveable { mutableStateOf(false) }
    val transfer=mode==FinanceLaunchMode.TRANSFER
    val credit=mode==FinanceLaunchMode.CREDIT
    val split=credit&&installment&&!creditRefund
    val selected=if(credit)cards.firstOrNull{it.id==cardId} else banks.firstOrNull{it.id==bankId}
    val categories=financeCategories(categoryRows,view.postings,selected?.wallet?:FinanceWallet.PERSONAL).filterNot{it.archived}
    val cents=financeCents(value)
    val date=parseFinanceDate(day)
    val portions=if(split&&cents!=null)financeLaunchInstallmentAmounts(cents,count)else emptyList()
    val firstCycle=if(split&&date!=null&&selected!=null)financeInvoiceMonth(date,selected.number("closing").toInt())else null
    val impacts=if(!transfer&&!split&&selected!=null&&cents!=null&&date!=null)
        financePaidCreditImpacts(view,null,selected.id,date,cents*(if(if(credit)creditRefund else cashIncome)1 else -1),today)else emptyList()
    val impactKey=financeCreditKey(impacts)
    var confirmedCorrection by remember(impactKey){mutableStateOf(false)}
    val valid= !blocked&&cents!=null&&date!=null&&(impacts.isEmpty()||confirmedCorrection)&&when{
        transfer->date<=today&&from!=to&&cash.any{it.id==from}&&cash.any{it.id==to}
        else->selected!=null&&title.isNotBlank()&&categories.any{it.name==category}&&parseFinanceTags(tags)!=null&&
            (!split||(date<=today&&portions.isNotEmpty()&&firstCycle!=null&&firstCycle.plusMonths(portions.size.toLong()-1)<=financeLastCycle))
    }
    val currency=remember{NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR"))}
    val transferTitle=stringResource(R.string.carluz_fin_ledger_transfer)
    FinanceEditorFrame(fullScreen=true,busy=busy,immersiveScroll=true,onDismissRequest=dismiss,title={Text(stringResource(R.string.carluz_finance_add))},
        text={
            CajuzPinnedChrome(fixed={
                FinanceSectionStrip(FinanceLaunchMode.entries.map{stringResource(it.label)},mode.ordinal,reduced,horizontalPadding=0.dp,enabled=!busy){index->
                    if(!busy)mode=FinanceLaunchMode.entries[index]
                }
            },body={
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).cajuzFormScrollPadding(),
                    verticalArrangement=Arrangement.spacedBy(8.dp)){
                    FinanceFilledField(value,{value=it.take(24)},
                        stringResource(if(split)R.string.carluz_fin_ledger_total else R.string.carluz_finance_amount),
                        enabled=!busy,singleLine=true,dominant=true,
                        modifier=Modifier.fillMaxWidth().focusRequester(amountFocus).testTag("finance-launch-amount"),
                        isError=value.isNotBlank()&&cents==null,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
                    val keyboard = LocalSoftwareKeyboardController.current
                    LaunchedEffect(Unit) {
                        if (!initialFocusHandled) {
                            initialFocusHandled = true
                            if (!busy && !blocked && value.isEmpty()) {
                                amountFocus.requestFocus()
                                keyboard?.show()
                            }
                        }
                    }
                    if(transfer){
                        FinanceAccountPicker(R.string.carluz_fin_ledger_from,from,cash,banks,base,enabled=!busy){from=it;if(to==it)to=""}
                        FinanceAccountPicker(R.string.carluz_fin_ledger_to,to,cash.filter{it.id!=from},banks,base,enabled=!busy){to=it}
                    }else{
                        Row(horizontalArrangement=Arrangement.spacedBy(2.dp), modifier=Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()){
                            val outgoing=if(credit)!creditRefund else !cashIncome
                            CajuzConversationSegment(stringResource(R.string.carluz_finance_expense),outgoing,true,false,reduced,
                                modifier=Modifier.selectable(selected=outgoing,enabled=!busy,role=Role.Tab,onClick={
                                    if(credit)creditRefund=false else cashIncome=false
                                }))
                            CajuzConversationSegment(stringResource(if(credit)R.string.carluz_fin_launch_refund else R.string.carluz_finance_income),
                                !outgoing,false,true,reduced,
                                modifier=Modifier.selectable(selected=!outgoing,enabled=!busy,role=Role.Tab,onClick={
                                    if(credit){creditRefund=true;installment=false}else cashIncome=true
                                }))
                        }
                        if(credit)FinanceAccountPicker(R.string.carluz_finance_cards,cardId,cards,banks,base,enabled=!busy){cardId=it}
                        else FinanceAccountPicker(R.string.carluz_finance_bank,bankId,banks,banks,base,enabled=!busy){bankId=it}
                        if(credit&&!creditRefund){
                            Row(Modifier.fillMaxWidth().testTag("finance-launch-installment"),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                                Text(stringResource(R.string.carluz_fin_launch_split))
                                Switch(checked=installment,onCheckedChange={installment=it},enabled=!busy)
                            }
                            if(split){
                                FinanceInstallmentStepper(count,!busy,{count=it},tag="finance-launch-count")
                                FinanceInstallmentPreview(portions,currency,"finance-launch-split-preview")
                            }
                        }
                        FinanceFilledField(title,{title=it.take(200)},stringResource(R.string.carluz_finance_title),
                            enabled=!busy,singleLine=true,icon=Icons.Rounded.Edit,modifier=Modifier.fillMaxWidth().testTag("finance-launch-title"))
                        FinancePicker(R.string.carluz_fin_ledger_category,category,categories.map{it.name to it.label},
                            enabled=!busy,modifier=Modifier.testTag("finance-launch-category")){category=it}
                        FinanceFilledField(tags,{tags=it},stringResource(R.string.carluz_fin_tags),enabled=!busy,
                            icon=Icons.Rounded.Label,isError=parseFinanceTags(tags)==null,modifier=Modifier.fillMaxWidth())
                    }
                    BrazilianDateButton(day,R.string.carluz_finance_day,!busy,{day=it},Modifier.fillMaxWidth(),
                        minDate=financeDateMin,maxDate=if(transfer||split)minOf(today,financeDateMax) else financeDateMax)
                    if((transfer&&cash.size<2)||(!transfer&&(if(credit)cards else banks).isEmpty()))
                        Text(stringResource(R.string.carluz_fin_launch_no_accounts),color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(impacts.isNotEmpty())Row(verticalAlignment=Alignment.CenterVertically){
                        Checkbox(confirmedCorrection,{confirmedCorrection=it},enabled=!busy)
                        Text(stringResource(R.string.carluz_fin_paid_correction)+"\n"+impacts.joinToString("\n"){it.title+" "+it.cycle+" · "+moneyInput(-it.remaining)})
                    }
                    if(blocked)Text(stringResource(R.string.carluz_fin_ledger_incomplete),color=MaterialTheme.colorScheme.error)
                }
            })
        },confirmButton={
            FinanceConfirmAction(fullScreen=true,enabled=valid&&!busy,onClick={
                if(valid&&!busy&&cents!=null&&date!=null){
                    val kind=when{transfer->"financeTransfer";split->"financeInstallment";else->"financeWalletEntry"}
                    val data:Map<String,Any> = when{
                        transfer->mapOf("from" to from,"to" to to,"day" to day,"cents" to cents.toString(),"title" to transferTitle)
                        split->mapOf("cardId" to cardId,"day" to day,"firstCycle" to firstCycle.toString(),"count" to portions.size.toString(),"cents" to cents.toString(),"title" to title.trim(),"category" to category,"__tags" to tags)
                        else->mapOf("title" to title.trim(),"target" to selected!!.id,"day" to day,"cents" to cents.toString(),
                            "direction" to if(if(credit)creditRefund else cashIncome)"income" else "expense","__category" to category,"__tags" to tags)
                    }
                    save(mode,kind,if(impacts.isNotEmpty()&&confirmedCorrection)data+("__paidCorrection" to impactKey)else data)
                }
            })
        },dismissButton={})
}

@Composable
private fun FinanceEditDialog(edit: FinanceEditor, banks: List<FinanceItem>, targets: List<FinanceItem>,
                              busy: Boolean, failed: Boolean, dismiss: () -> Unit, save: (Map<String, Any>) -> Unit,
                              base: List<DriveRecord>, categoryRows: List<DriveRecord>, view: FinanceLedgerView, preferredCategory: String, delete:(String)->Unit) {
    val old = edit.existing
    val isBank = edit.kind == "financeBank"
    val isPocket = edit.kind == "financePocket"
    val isCard = edit.kind == "financeCard"
    val isEntry = edit.kind == "financeWalletEntry"
    var title by remember { mutableStateOf(old?.title.orEmpty()) }
    var tags by remember{mutableStateOf(old?.let{inheritedFinanceTags(it.op,base)?.joinToString(", ")}.orEmpty())}
    var deleting by remember{mutableStateOf(false)}
    var bank by remember { mutableStateOf(old?.field("bankId") ?: edit.bankId.ifEmpty { banks.firstOrNull()?.id.orEmpty() }) }
    var target by remember { mutableStateOf(old?.field("target") ?: edit.target) }
    var brand by remember { mutableStateOf(old?.let{financeBrand(it,base)}?:FinanceBrand.NONE) }
    var color by remember { mutableStateOf(old?.field("color")?.takeIf { it.isNotEmpty() } ?: financeColors.first()) }
    var value by remember { mutableStateOf(if (old != null) moneyInput(old.number(if (isCard) "limit" else if (isEntry) "cents" else "opening")) else if (isEntry) "" else "0") }
    var closing by remember { mutableStateOf(old?.field("closing")?.takeIf { it.isNotEmpty() } ?: "") }
    var due by remember { mutableStateOf(old?.field("due")?.takeIf { it.isNotEmpty() } ?: "") }
    var day by remember { mutableStateOf(old?.field("day")?.takeIf { it.isNotEmpty() } ?: LocalDate.now().toString()) }
    var income by remember { mutableStateOf(old?.field("direction") == "income") }
    var category by remember { mutableStateOf(old?.let { financeHistoryMetadata(base,it.op,"financeCategory") as? String } ?: preferredCategory) }
    var archived by remember { mutableStateOf(old?.let { financeHistoryMetadata(base,it.op,"financeArchived") == true } ?: false) }
    var goal by remember { mutableStateOf(old?.let { financeGoal(it,base).takeIf { g->g>0 }?.let(::moneyInput) }.orEmpty()) }
    val categoryOwner=old?.wallet ?: targets.firstOrNull { it.id==target }?.wallet ?: FinanceWallet.PERSONAL
    val impacts=if(isEntry&&financeCents(value)!=null&&parseFinanceDate(day)!=null)financePaidCreditImpacts(view,old,target,parseFinanceDate(day),financeCents(value)?.times(if(income)1 else -1),LocalDate.now())else emptyList()
    val paidCorrection=impacts.isNotEmpty();val impactKey=financeCreditKey(impacts)
    val deleteImpacts=if(isEntry)financePaidCreditImpacts(view,old,"",null,null,LocalDate.now())else emptyList()
    val deletePaid=deleteImpacts.isNotEmpty();val deleteKey=financeCreditKey(deleteImpacts)
    var confirmedCorrection by remember(impactKey){mutableStateOf(false)}
    fun impactText(values:List<FinanceCreditImpact>)=values.joinToString("\n"){it.title+" "+it.cycle+" · "+moneyInput(-it.remaining)}

    val categories=financeCategories(categoryRows,view.postings,categoryOwner).filter { !it.archived || old!=null&&it.name==category }
    val allowedBanks=banks.filter { (old==null||it.wallet==old.wallet)&&(!archivedFinance(it,base,view.accounts)||it.id==old?.field("bankId")) }
    val allowedTargets=targets.filter { (old==null||it.wallet==old.wallet)&&(!archivedFinance(it,base,view.accounts)||it.id==old?.field("target")) }
    val goalCents=if(goal.isBlank())0L else financeOpeningCents(goal)
    val cents = if (isEntry) financeCents(value) else financeOpeningCents(value)
    val validColor = color.matches(Regex("#[0-9A-F]{6}"))
    val valid = title.isNotBlank() && cents != null &&
        (!isBank || validColor) && (!(isPocket || isCard) || allowedBanks.any { it.id == bank }) &&
        (!isCard || (validColor && cents >= 0 && closing.toIntOrNull()?.let { it in 1..31 } == true && due.toIntOrNull()?.let { it in 1..31 } == true)) &&
        (!isPocket || goalCents!=null&&goalCents>=0) && (!isEntry || parseFinanceTags(tags)!=null) && (!isEntry || parseFinanceDate(day) != null && (target.isEmpty() || allowedTargets.any { it.id == target }) && categories.any{it.name==category})
    val dialogTitle = if (old != null) R.string.carluz_finance_edit else when (edit.kind) {
        "financeBank" -> R.string.carluz_finance_new_bank
        "financePocket" -> R.string.carluz_finance_new_pocket
        "financeCard" -> R.string.carluz_finance_new_card
        else -> R.string.carluz_finance_add
    }
    FinanceEditorFrame(fullScreen = isEntry, busy = busy, immersiveScroll=true, onDismissRequest = dismiss, title = { Text(stringResource(dialogTitle)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).then(if(isEntry)Modifier.cajuzFormScrollPadding() else Modifier), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isEntry) {
                    OutlinedTextField(value, { value = it.take(24) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.headlineMedium,
                        label = { Text(stringResource(R.string.carluz_finance_amount)) },
                        isError=value.isNotBlank()&&cents==null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!income, { income = false }, { Text(stringResource(R.string.carluz_finance_expense)) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null, Modifier.size(18.dp)) })
                        FilterChip(income, { income = true }, { Text(stringResource(R.string.carluz_finance_income)) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null, Modifier.size(18.dp)) })
                    }
                    FinanceAccountPicker(R.string.carluz_finance_target,target,allowedTargets,banks,base,allowUnassigned=true){target=it;category=""}
                    OutlinedTextField(title, { title = it.take(200) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.carluz_finance_title)) })
                    FinancePicker(R.string.carluz_fin_ledger_category,category,categories.map{it.name to it.label}){category=it}
                    BrazilianDateButton(day, R.string.carluz_finance_day, !busy, { day = it }, Modifier.fillMaxWidth(),minDate=financeDateMin,maxDate=financeDateMax)
                    OutlinedTextField(tags,{tags=it},label={Text(stringResource(R.string.carluz_fin_tags))},isError=parseFinanceTags(tags)==null,modifier=Modifier.fillMaxWidth())
                }else{
                    OutlinedTextField(title, { title = it.take(200) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.carluz_finance_name)) })
                    if (isPocket || isCard) FinanceAccountPicker(R.string.carluz_finance_bank,bank,allowedBanks,banks,base){bank=it}
                    OutlinedTextField(value, { value = it.take(24) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(if (isCard)R.string.carluz_finance_limit else R.string.carluz_finance_opening)) },
                        keyboardOptions = KeyboardOptions(keyboardType = if (isCard) KeyboardType.Decimal else KeyboardType.Text))
                }
                if (isBank || isCard) {
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        FinanceBrand.options(edit.kind).forEach{choice->
                            val selected=choice==brand
                            Column(Modifier.clickable{
                                brand=choice
                                if(title.isBlank()&&choice!=FinanceBrand.NONE)title=choice.label
                            }.border(if(selected)2.dp else 1.dp,if(selected)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,RoundedCornerShape(12.dp)).padding(5.dp),
                                horizontalAlignment=Alignment.CenterHorizontally){
                                FinanceBrandBadge(choice,isCard,financeColor(color.takeIf{validColor}?:financeColors.first()))
                                Text(choice.label,style=MaterialTheme.typography.labelSmall,maxLines=1)
                            }
                        }
                    }
                    Text(stringResource(R.string.carluz_finance_color))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        financeColors.forEach { hex ->
                            Box(Modifier.size(32.dp).background(financeColor(hex), CircleShape).clickable { color = hex }, contentAlignment = Alignment.Center) {
                                if (color == hex) Icon(Icons.Rounded.Check, null, tint = financeColor(hex).contrastingContentColor(), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    OutlinedTextField(color, { color = it.uppercase(Locale.ROOT).take(7) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.carluz_finance_hex)) }, isError = !validColor)
                }
                if (isCard) {
                    FinanceMonthlyDayPicker(closing,R.string.carluz_finance_closing,!busy,{closing=it})
                    FinanceMonthlyDayPicker(due,R.string.carluz_finance_due,!busy,{due=it})
                }
                if(isPocket)OutlinedTextField(goal,{goal=it.take(24)},singleLine=true,label={Text(stringResource(R.string.carluz_fin_ledger_goal))},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),modifier=Modifier.fillMaxWidth())
                if(old!=null&&!isEntry)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                    Text(stringResource(R.string.carluz_fin_ledger_archived));Switch(checked=archived,onCheckedChange={archived=it},enabled=!busy)
                }
                if(paidCorrection)Row(verticalAlignment=Alignment.CenterVertically){Checkbox(confirmedCorrection,{confirmedCorrection=it});Text(stringResource(R.string.carluz_fin_paid_correction)+"\n"+impactText(impacts))}
            }
        },
        confirmButton = {
            FinanceConfirmAction(fullScreen=isEntry, enabled = valid && !busy && (!paidCorrection||confirmedCorrection), onClick = {
                val fields = mutableMapOf<String, Any>("title" to title.trim())
                when (edit.kind) {
                    "financeBank" -> { fields["color"] = color; fields["opening"] = cents.toString() }
                    "financePocket" -> { fields["bankId"] = bank; fields["opening"] = cents.toString() }
                    "financeCard" -> {
                        fields["bankId"] = bank; fields["color"] = color; fields["limit"] = cents.toString()
                        fields["closing"] = closing.toInt().toString(); fields["due"] = due.toInt().toString()
                    }
                    else -> {
                        fields["target"] = target; fields["day"] = day; fields["direction"] = if (income) "income" else "expense"; fields["cents"] = cents.toString();fields["__category"]=category;fields["__tags"]=tags
                    }
                }
                if(paidCorrection&&confirmedCorrection)fields["__paidCorrection"]=impactKey
                if(isBank||isCard)fields["__brand"]=brand.wire
                if(old!=null&&!isEntry)fields["__archived"]=archived
                if(isPocket)fields["__goal"]=(goalCents?:0L).toString()
                save(fields)
            })
        }, dismissButton = { Row{if(old!=null&&isEntry)TextButton(onClick={deleting=true},enabled=!busy){Text(stringResource(R.string.carluz_fin_ledger_delete))};if(!isEntry)TextButton(onClick = dismiss, enabled = !busy) { Text(stringResource(android.R.string.cancel)) }} })
    if(deleting)AlertDialog(onDismissRequest={deleting=false},title={Text(stringResource(R.string.carluz_fin_ledger_delete))},text={Column{Text(stringResource(R.string.carluz_fin_ledger_delete_warning));if(deletePaid)Text(stringResource(R.string.carluz_fin_paid_correction)+"\n"+impactText(deleteImpacts))}},confirmButton={TextButton(enabled=!busy,onClick={deleting=false;delete(deleteKey)}){Text(stringResource(R.string.carluz_fin_ledger_delete))}},dismissButton={TextButton(onClick={deleting=false}){Text(stringResource(android.R.string.cancel))}})
}

@Composable
internal fun FinanceSectionStrip(labels:List<String>, selected:Int, reducedMotion:Boolean, horizontalPadding:Dp=12.dp, enabled:Boolean=true, onSelect:(Int)->Unit){
    val strip=rememberLazyListState()
    LaunchedEffect(selected,reducedMotion){
        if(selected !in labels.indices)return@LaunchedEffect
        val layout=strip.layoutInfo
        val item=layout.visibleItemsInfo.firstOrNull{it.index==selected}
        if(item==null||item.offset<layout.viewportStartOffset||item.offset+item.size>layout.viewportEndOffset){
            if(reducedMotion)strip.scrollToItem(selected) else strip.animateScrollToItem(selected)
        }
    }
    LazyRow(state=strip,modifier=Modifier.fillMaxWidth().padding(vertical=4.dp).selectableGroup(),
        contentPadding=PaddingValues(horizontal=horizontalPadding),horizontalArrangement=Arrangement.spacedBy(2.dp),
        verticalAlignment=Alignment.CenterVertically){
        items(labels.size,key={it}){index->
            CajuzConversationSegment(labels[index],selected==index,index==0,index==labels.lastIndex,
                reducedMotion, modifier=Modifier.selectable(selected=selected==index,enabled=enabled,role=Role.Tab,onClick={onSelect(index)}))
        }
    }
}

@Composable
internal fun FinanceManagementToolbar(selected:FinanceManagementSection,reducedMotion:Boolean,onSelect:(FinanceManagementSection)->Unit){
    val sections=FinanceManagementSection.entries
    FinanceSectionStrip(sections.map{stringResource(it.label)},sections.indexOf(selected),reducedMotion){onSelect(sections[it])}
}

@Composable
internal fun FinanceCardToolbar(selectedTitle:String?,selectedCard:String,cardOptions:List<Pair<String,String>>,
    selectedCategory:String,categoryOptions:List<Pair<String,String>>,onCard:(String)->Unit,onCategory:(String)->Unit,onAdd:(()->Unit)?=null,selectedTag:String="",tagOptions:List<Pair<String,String>> = emptyList(),onTag:(String)->Unit={}){
    val all=stringResource(R.string.carluz_fin_ledger_all)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
        Text(selectedTitle?:all,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
        FinanceFilterIcon(Icons.Rounded.CreditCard,R.string.carluz_finance_cards,selectedCard,listOf("" to all)+cardOptions,onCard)
        FinanceCombinedFilter(selectedCategory,categoryOptions,selectedTag,tagOptions,onCategory,onTag)
        if(onAdd!=null)IconButton(onClick=onAdd){Icon(Icons.Rounded.Add,stringResource(R.string.carluz_finance_new_card))}
    }
}

@Composable
internal fun FinanceCashToolbar(title:String?,bank:String,banks:List<Pair<String,String>>,target:String,targets:List<Pair<String,String>>,
    category:String,categories:List<Pair<String,String>>,tag:String,tags:List<Pair<String,String>>,onBank:(String)->Unit,onTarget:(String)->Unit,onCategory:(String)->Unit,onTag:(String)->Unit,onAdd:(()->Unit)?=null){
    val all=stringResource(R.string.carluz_fin_ledger_all)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
        Text(title?:all,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
        FinanceFilterIcon(Icons.Rounded.AccountBalance,R.string.carluz_finance_bank,bank,listOf("" to all)+banks,onBank)
        FinanceFilterIcon(Icons.Rounded.AccountBalanceWallet,R.string.carluz_finance_target,target,listOf("" to all)+targets,onTarget)
        FinanceCombinedFilter(category,categories,tag,tags,onCategory,onTag)
        if(onAdd!=null)IconButton(onClick=onAdd){Icon(Icons.Rounded.Add,stringResource(R.string.carluz_finance_new_bank))}
    }
}
@Composable
internal fun FinanceCombinedFilter(category:String,categories:List<Pair<String,String>>,tag:String,tags:List<Pair<String,String>>,onCategory:(String)->Unit,onTag:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    val scheme=MaterialTheme.colorScheme;val active=category.isNotEmpty()||tag.isNotEmpty()
    val fill by animateColorAsState(if(active)scheme.secondaryContainer else scheme.surfaceContainer,label="combined-filter")
    val title=stringResource(R.string.carluz_fin_ledger_category)
    val desc=listOfNotNull(title+(categories.firstOrNull{it.first==category}?.second?.let{": "+it}.orEmpty()),tags.firstOrNull{it.first==tag}?.second?.let{stringResource(R.string.carluz_fin_tags)+": "+it}).joinToString(" · ")
    Box{
        IconButton(onClick={expanded=true},modifier=Modifier.background(fill,CircleShape)){
            Icon(Icons.Rounded.FilterList,desc,tint=if(active)scheme.onSecondaryContainer else scheme.onSurfaceVariant)
        }
        DropdownMenu(expanded,{expanded=false}){
            if(tags.isNotEmpty())Text(title,Modifier.padding(horizontal=12.dp,vertical=5.dp),style=MaterialTheme.typography.labelMedium)
            (listOf("" to stringResource(R.string.carluz_fin_ledger_all))+categories).forEach{(id,name)->DropdownMenuItem(text={Text(name)},trailingIcon={if(id==category)Icon(Icons.Rounded.Check,null)},onClick={onCategory(id);expanded=false})}
            if(tags.isNotEmpty()){
                HorizontalDivider();Text(stringResource(R.string.carluz_fin_tags),Modifier.padding(horizontal=12.dp,vertical=5.dp),style=MaterialTheme.typography.labelMedium)
                (listOf("" to stringResource(R.string.carluz_fin_all_tags))+tags).forEach{(id,name)->DropdownMenuItem(text={Text(name)},trailingIcon={if(id==tag)Icon(Icons.Rounded.Check,null)},onClick={onTag(id);expanded=false})}
            }
        }
    }
}

@Composable
internal fun FinanceFilterIcon(icon:ImageVector,label:Int,selected:String,options:List<Pair<String,String>>,onSelect:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    val scheme=MaterialTheme.colorScheme
    val active=selected.isNotEmpty()
    val fill by animateColorAsState(if(active)scheme.secondaryContainer else scheme.surfaceContainer,label="filter-fill")
    val selection=options.firstOrNull{it.first==selected}?.second.orEmpty()
    val title=stringResource(label)
    Box{
        IconButton(onClick={expanded=true},modifier=Modifier.background(fill,CircleShape)){
            Icon(icon,if(active)"$title: $selection" else title,tint=if(active)scheme.onSecondaryContainer else scheme.onSurfaceVariant)
        }
        DropdownMenu(expanded,{expanded=false}){
            options.forEach{(id,name)->DropdownMenuItem(text={Text(name)},trailingIcon={if(id==selected)Icon(Icons.Rounded.Check,null)},onClick={onSelect(id);expanded=false})}
        }
    }
}

@Composable
private fun FinanceActiveFilters(labels:List<String>,clear:()->Unit){
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
        Text(labels.joinToString(" · "),Modifier.weight(1f),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
        IconButton(onClick=clear){Icon(Icons.Rounded.Close,stringResource(R.string.carluz_fin_ledger_all))}
    }
}

@Composable
private fun FinanceDayHeading(day:LocalDate,locale:Locale){
    Text(day.format(DateTimeFormatter.ofPattern("dd MMM · EEE",locale)),Modifier.padding(top=7.dp,bottom=1.dp),color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.labelMedium)
}

@Composable
internal fun FinanceBrandBadge(brand:FinanceBrand,isCard:Boolean,customColor:Color,compact:Boolean=false){
    val logo=when(brand){FinanceBrand.NU->R.drawable.finance_nubank;FinanceBrand.BB->R.drawable.finance_bancodobrasil;FinanceBrand.CAIXA->R.drawable.finance_caixa;FinanceBrand.MERCADO_PAGO->R.drawable.finance_mercadopago;FinanceBrand.ELO->R.drawable.finance_elo;FinanceBrand.MASTERCARD->R.drawable.finance_mastercard;FinanceBrand.VISA->R.drawable.finance_visa;else->null}
    if(logo!=null){androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(logo),brand.label,Modifier.size(if(compact)32.dp else 42.dp).clip(RoundedCornerShape(if(isCard)6.dp else 9.dp)));return}
    val tint=if(brand==FinanceBrand.NONE)customColor else Color(brand.color)
    val shape=RoundedCornerShape(if(isCard)7.dp else 10.dp)
    val width=if(compact)32.dp else if(isCard)48.dp else 42.dp
    val height=if(compact){if(isCard)28.dp else 32.dp} else if(isCard)34.dp else 42.dp
    Box(Modifier.size(width,height).background(tint,shape).border(1.dp,MaterialTheme.colorScheme.outlineVariant.copy(alpha=.4f),shape),
        contentAlignment=Alignment.Center){
        when(brand){
            FinanceBrand.NONE->Icon(if(isCard)Icons.Rounded.CreditCard else Icons.Rounded.AccountBalance,null,tint=tint.contrastingContentColor(),modifier=Modifier.size(18.dp))
            FinanceBrand.MASTERCARD->Box(Modifier.size(28.dp,20.dp)){
                Box(Modifier.align(Alignment.CenterStart).size(19.dp).background(Color(0xFFEB001B),CircleShape))
                Box(Modifier.align(Alignment.CenterEnd).size(19.dp).background(Color(0xFFF79E1B).copy(alpha=.87f),CircleShape))
            }
            else->Text(brand.short,style=MaterialTheme.typography.labelMedium.copy(fontSize=if(brand==FinanceBrand.CAIXA)9.sp else 12.sp),
                fontWeight=FontWeight.ExtraBold,color=tint.contrastingContentColor(),maxLines=1)
        }
    }
}

@Composable
private fun FinanceAccountBadge(item:FinanceItem,base:List<DriveRecord>,compact:Boolean=false){
    if(financeBrand(item,base)==FinanceBrand.NONE&&item.title.lowercase(Locale.ROOT).contains(Regex("\\b(pierri|pierre)\\b"))){androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.finance_pierre),"Pierre",Modifier.size(if(compact)32.dp else 42.dp).clip(RoundedCornerShape(9.dp)));return}
    FinanceBrandBadge(financeBrand(item,base),item.kind=="financeCard",
        item.field("color").takeIf{it.matches(Regex("#[0-9A-F]{6}"))}?.let(::financeColor)?:MaterialTheme.colorScheme.secondary,compact)
}

@Composable
private fun FinanceAccountChoice(item:FinanceItem,banks:List<FinanceItem>,base:List<DriveRecord>,label:String?=null){
    val parent=banks.firstOrNull{it.id==item.field("bankId")}
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
        if(item.kind=="financeCard"&&parent!=null)FinanceAccountBadge(parent,base,true)
        FinanceAccountBadge(item,base,true)
        Column(Modifier.weight(1f)){
            if(label!=null)Text(label,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(item.title,style=MaterialTheme.typography.bodyLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
            if(label==null||item.kind=="financeCard"||item.kind=="financePocket"){
                val type=stringResource(when(item.kind){"financeCard"->R.string.carluz_finance_cards;"financePocket"->R.string.carluz_finance_pockets;else->R.string.carluz_fin_ledger_current})
                val brand=financeBrand(item,base)
                Text(listOfNotNull(parent?.title,type.takeIf{label==null},brand.label.takeIf{brand!=FinanceBrand.NONE&&brand.card})
                    .joinToString(" · "),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun FinanceSelectorSurface(enabled:Boolean,modifier:Modifier=Modifier,onClick:()->Unit,content:@Composable ()->Unit){
    Surface(onClick=onClick,enabled=enabled,modifier=modifier.fillMaxWidth().heightIn(min=52.dp),
        color=MaterialTheme.colorScheme.surfaceContainer,contentColor=MaterialTheme.colorScheme.onSurface,
        shape=RoundedCornerShape(16.dp)){
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Box(Modifier.weight(1f)){content()}
            Icon(Icons.Rounded.ArrowDropDown,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FinanceAccountPicker(label:Int,selected:String,accounts:List<FinanceItem>,banks:List<FinanceItem>,base:List<DriveRecord>,
    allowUnassigned:Boolean=false,enabled:Boolean=true,select:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    val pickerLabel=stringResource(label)
    val item=accounts.firstOrNull{it.id==selected}
    Box(Modifier.fillMaxWidth()){
        FinanceSelectorSurface(enabled,onClick={expanded=true}){
            if(item!=null)FinanceAccountChoice(item,banks,base,pickerLabel)
            else Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Icon(if(label==R.string.carluz_finance_cards)Icons.Rounded.CreditCard else Icons.Rounded.AccountBalance,
                    null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f)){
                    Text(pickerLabel,style=MaterialTheme.typography.bodyLarge)
                    if(allowUnassigned)Text(stringResource(R.string.carluz_finance_unassigned),style=MaterialTheme.typography.labelSmall,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        DropdownMenu(expanded&&enabled,{expanded=false},modifier=Modifier.widthIn(min=240.dp,max=340.dp)){
            if(allowUnassigned)DropdownMenuItem(text={Text(stringResource(R.string.carluz_finance_unassigned))},trailingIcon={if(selected.isEmpty())Icon(Icons.Rounded.Check,null)},onClick={select("");expanded=false})
            accounts.forEach{account->DropdownMenuItem(text={FinanceAccountChoice(account,banks,base)},trailingIcon={if(account.id==selected)Icon(Icons.Rounded.Check,null)},onClick={select(account.id);expanded=false})}
        }
    }
}

private fun financeCategoryIcon(title:String):ImageVector=when(title.lowercase(Locale.ROOT).substringBefore(" · ")){
    "alimentação"->Icons.Rounded.Restaurant
    "moradia"->Icons.Rounded.Home
    "transporte"->Icons.Rounded.DirectionsCar
    "saúde"->Icons.Rounded.Favorite
    "educação"->Icons.Rounded.School
    "compras"->Icons.Rounded.ShoppingCart
    else->Icons.Rounded.Label
}

@Composable
private fun FinanceCategoryBadge(title:String){
    val color=financeColor(financeColors[(title.hashCode() and Int.MAX_VALUE)%financeColors.size])
    Box(Modifier.size(30.dp).background(color,CircleShape),contentAlignment=Alignment.Center){
        Icon(financeCategoryIcon(title),null,tint=color.contrastingContentColor(),modifier=Modifier.size(17.dp))
    }
}

@Composable
private fun FinancePicker(label:Int,selected:String,options:List<Pair<String,String>>,
    enabled:Boolean=true,modifier:Modifier=Modifier,select:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    val pickerLabel=stringResource(label)
    val name=options.firstOrNull{it.first==selected}?.second
    val category=label==R.string.carluz_fin_ledger_category
    Box(Modifier.fillMaxWidth()){
        FinanceSelectorSurface(enabled,modifier,onClick={expanded=true}){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                if(category&&name!=null)FinanceCategoryBadge(name)else
                    Icon(if(category)Icons.Rounded.Label else Icons.Rounded.Repeat,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f)){
                    if(name!=null)Text(pickerLabel,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(name?:pickerLabel,style=MaterialTheme.typography.bodyLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
            }
        }
        DropdownMenu(expanded&&enabled,{expanded=false},modifier=Modifier.widthIn(min=220.dp,max=340.dp)){
            options.forEach{(id,name)->
                DropdownMenuItem(text={Text(name)},leadingIcon=if(category) { { FinanceCategoryBadge(name) } } else null,
                    trailingIcon={if(id==selected)Icon(Icons.Rounded.Check,null)},
                    onClick={select(id);expanded=false})
            }
        }
    }
}

private fun invoiceStateLabel(state: String): Int = when(state){
    "credit"->R.string.carluz_fin_ledger_credit
    "paid"->R.string.carluz_fin_ledger_paid
    "overdue"->R.string.carluz_fin_ledger_overdue
    "partial"->R.string.carluz_fin_ledger_partial
    "closed"->R.string.carluz_fin_ledger_closed
    else->R.string.carluz_fin_ledger_open
}
@Composable
private fun FinancePostingRow(entry: FinancePosting,target:String?,category:String?,amount:(Long)->String,tags:List<String> = emptyList(),account:FinanceItem?=null,base:List<DriveRecord> = emptyList(),edit:()->Unit){
    val scheme=MaterialTheme.colorScheme
    val tone=if(entry.transfer||entry.payment)scheme.secondary else if(entry.signed<0)scheme.error else scheme.primary
    val icon=if(entry.transfer)Icons.Rounded.SwapHoriz else if(entry.payment)Icons.Rounded.CreditCard else if(entry.signed<0)Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward
    Surface(onClick=edit,shape=RoundedCornerShape(16.dp),color=scheme.surfaceContainer,contentColor=scheme.onSurface){
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            if(account!=null&&!entry.transfer&&!entry.payment) FinanceAccountBadge(account,base,true) else Box(Modifier.size(36.dp).background(tone.copy(alpha=.16f),CircleShape),contentAlignment=Alignment.Center){Icon(icon,null,tint=tone,modifier=Modifier.size(21.dp))}
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Text(entry.title,style=MaterialTheme.typography.bodyLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                val subtitle=listOfNotNull(target,category,tags.joinToString(", ").takeIf{it.isNotEmpty()},if(entry.acquired>LocalDate.now())stringResource(R.string.carluz_fin_future)else null,if(entry.passportPending)stringResource(R.string.carluz_passport_pending)else null).joinToString(" · ")
                Text(subtitle,style=MaterialTheme.typography.bodySmall,color=financeReadableInk(scheme.onSurfaceVariant,scheme.surfaceContainer,scheme.onSurface),maxLines=2,overflow=TextOverflow.Ellipsis)
            }
            Text(amount(entry.signed),style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.SemiBold,color=financeReadableInk(tone,scheme.surfaceContainer,scheme.onSurface))
        }
    }
}
@Composable
internal fun FinanceLedgerDialog(edit:LedgerEditor,view:FinanceLedgerView,base:List<DriveRecord>,allRecords:List<DriveRecord>,categoryRows:List<DriveRecord>,
                                busy:Boolean,failed:Boolean,dismiss:()->Unit,save:(Map<String,Any>?)->Unit){
    val old=edit.existing
    val kind=edit.kind
    val today=LocalDate.now()
    fun oldField(k:String)=old?.ledgerField(k).orEmpty()
    val isTransfer=kind=="financeTransfer";val isPay=kind=="financePayment";val isInstall=kind=="financeInstallment";val isRecurring=kind=="financeRecurring";val isConfirm=kind=="financeConfirmation"
    val targets=view.accounts.filter { !archivedFinance(it,base,view.accounts) || it.id in listOf(oldField("target"),oldField("from"),oldField("to"),oldField("bankId"),oldField("cardId")) }
    val banks=targets.filter { it.kind=="financeBank" };val cash=targets.filter { it.kind in setOf("financeBank","financePocket") };val cards=targets.filter { it.kind=="financeCard" }
    var target by remember{mutableStateOf(oldField("target").ifEmpty{edit.target})}
    var from by remember{mutableStateOf(oldField("from").ifEmpty{edit.target.takeIf{v->cash.any{it.id==v}}.orEmpty()})}
    var to by remember{mutableStateOf(oldField("to"))}
    var cardId by remember{mutableStateOf(oldField("cardId").ifEmpty{edit.target.takeIf{v->view.cards.any{it.id==v}}.orEmpty()})}
    val card=view.cards.firstOrNull{it.id==cardId}
    var bankId by remember{mutableStateOf(oldField("bankId").ifEmpty{card?.field("bankId").orEmpty()})}
    val cycle=oldField("cycle").takeIf{it.isNotEmpty()}?.let(YearMonth::parse)?:edit.cycle?:YearMonth.now()
    val bill=if(isPay&&card!=null)ledgerInvoice(view,card,cycle,today,old?.entityId)else null
    val series=edit.template?:view.recurring.firstOrNull{it.entityId==oldField("templateId")}
    val occurrence=oldField("occurrence").takeIf{it.isNotEmpty()}?.let(LocalDate::parse)?:edit.occurrence
    var title by remember{mutableStateOf(oldField("title"))}
    var value by remember{mutableStateOf(oldField("cents").toLongOrNull()?.let(::moneyInput)?:if(isPay)moneyInput(bill?.remaining?.coerceAtLeast(0)?:0)else "")}
    var day by remember{mutableStateOf(oldField("day").ifEmpty{occurrence?.toString()?:today.toString()})}
    var count by rememberSaveable{mutableIntStateOf(oldField("count").toIntOrNull()?.coerceIn(2,120)?:2)}
    var category by remember{mutableStateOf(oldField("category"))}
    var tags by remember{mutableStateOf((old?.let{inheritedFinanceTags(it,allRecords)}?:series?.let{inheritedFinanceTags(it,allRecords)}).orEmpty().joinToString(", "))}
    var income by remember{mutableStateOf(oldField("direction")=="income")}
    var start by remember{mutableStateOf(oldField("start").ifEmpty{today.toString()})}
    var end by remember{mutableStateOf(oldField("end"))}
    var frequency by remember{mutableStateOf(oldField("frequency").ifEmpty{"monthly"})}
    var requireDelete by remember{mutableStateOf(false)}
    var hasEnd by remember{mutableStateOf(end.isNotEmpty())}
    val owner=targets.firstOrNull{it.id==if(isInstall)cardId else target}?.wallet?:FinanceWallet.PERSONAL
    val categories=financeCategories(categoryRows,view.postings,owner).filter{!it.archived||it.name==oldField("category")}
    val cents=financeCents(value)
    val dayValue=parseFinanceDate(day);val startValue=parseFinanceDate(start);val endValue=parseFinanceDate(end)
    val portions=if(isInstall&&cents!=null)financeLaunchInstallmentAmounts(cents,count)else emptyList()
    val firstCycle=if(isInstall&&dayValue!=null&&card!=null){
        if(old!=null&&oldField("cardId")==cardId&&oldField("day")==day)
            runCatching{YearMonth.parse(oldField("firstCycle"))}.getOrNull()
        else financeInvoiceMonth(dayValue,card.number("closing").toInt())
    }else null
    val currency=remember{NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR"))}
    val existingSeries=isRecurring&&old!=null
    val chosenTitle=when{
        requireDelete->R.string.carluz_fin_ledger_delete
        isTransfer->R.string.carluz_fin_ledger_transfer
        isPay->R.string.carluz_fin_ledger_pay_invoice
        isInstall->R.string.carluz_fin_ledger_installment
        existingSeries->R.string.carluz_fin_ledger_stop
        isRecurring->R.string.carluz_fin_ledger_recurring
        else->R.string.carluz_fin_ledger_confirm
    }
    val transferTitle=stringResource(R.string.carluz_fin_ledger_transfer)
    val paymentTitle=stringResource(R.string.carluz_fin_ledger_payment)
    val valid=when{
        requireDelete->old!=null
        existingSeries->true
        isConfirm->series!=null&&occurrence!=null&&dayValue!=null&&dayValue<=today
        isTransfer->cents!=null&&from!=to&&cash.any{it.id==from}&&cash.any{it.id==to}&&dayValue!=null&&dayValue<=today
        isPay->cents!=null&&bill!=null&&cents<=bill.remaining&&banks.any{it.id==bankId}&&dayValue!=null&&dayValue<=today
        isInstall->parseFinanceTags(tags)!=null&&cents!=null&&card!=null&&title.isNotBlank()&&portions.isNotEmpty()&&firstCycle!=null&&firstCycle.plusMonths(portions.size.toLong()-1)<=financeLastCycle&&categories.any{it.name==category}&&dayValue!=null&&dayValue<=today
        else->parseFinanceTags(tags)!=null&&cents!=null&&title.isNotBlank()&&targets.any{it.id==target}&&categories.any{it.name==category}&&startValue!=null&&(!hasEnd||endValue!=null&&endValue>=startValue)
    }
    FinanceEditorFrame(fullScreen=true,busy=busy,immersiveScroll=true,onDismissRequest={if(requireDelete&&!busy)requireDelete=false else dismiss()},title={Text(stringResource(chosenTitle))},text={
        Column(Modifier.verticalScroll(rememberScrollState()).cajuzFormScrollPadding(),verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(requireDelete)Text(stringResource(R.string.carluz_fin_ledger_delete_warning))
            else if(existingSeries)Text(stringResource(R.string.carluz_fin_ledger_stop_warning))
            else if(isConfirm){
                Text(series?.ledgerField("title").orEmpty())
                Text(occurrence?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")).orEmpty())
                BrazilianDateButton(day,R.string.carluz_finance_day,!busy,{day=it},Modifier.fillMaxWidth(),minDate=financeDateMin,maxDate=minOf(today,financeDateMax))
            }else{
                OutlinedTextField(value,{value=it.take(24)},label={Text(stringResource(if(isInstall)R.string.carluz_fin_ledger_total else R.string.carluz_finance_amount))},
                    textStyle=MaterialTheme.typography.headlineMedium,isError=value.isNotBlank()&&cents==null,
                    keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),singleLine=true,modifier=Modifier.fillMaxWidth())
                if(isTransfer){
                    FinanceAccountPicker(R.string.carluz_fin_ledger_from,from,cash,banks,base){from=it}
                    FinanceAccountPicker(R.string.carluz_fin_ledger_to,to,cash,banks,base){to=it}
                }
                if(isPay){
                    Text(card?.title.orEmpty())
                    Text(stringResource(R.string.carluz_fin_ledger_balance_value,moneyInput(bill?.remaining?:0)))
                    FinanceAccountPicker(R.string.carluz_finance_bank,bankId,banks,banks,base){bankId=it}
                }
                if(isInstall)FinanceAccountPicker(R.string.carluz_finance_cards,cardId,cards,banks,base){cardId=it;category=""}
                if(isRecurring){
                    FinanceAccountPicker(R.string.carluz_finance_target,target,targets,banks,base){target=it;category=""}
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        FilterChip(!income,{income=false},{Text(stringResource(R.string.carluz_finance_expense))})
                        FilterChip(income,{income=true},{Text(stringResource(R.string.carluz_finance_income))})
                    }
                }
                if(isInstall||isRecurring){
                    OutlinedTextField(title,{title=it.take(200)},label={Text(stringResource(R.string.carluz_finance_title))},singleLine=true,modifier=Modifier.fillMaxWidth())
                    FinancePicker(R.string.carluz_fin_ledger_category,category,categories.map{it.name to it.label}){category=it}
                    OutlinedTextField(tags,{tags=it},label={Text(stringResource(R.string.carluz_fin_tags))},isError=parseFinanceTags(tags)==null,modifier=Modifier.fillMaxWidth())
                }

                if(isInstall){
                    FinanceInstallmentStepper(count,!busy,{count=it},tag="finance-ledger-count")
                    FinanceInstallmentPreview(portions,currency,"finance-ledger-split-preview")
                }
                if(isRecurring){
                    FinancePicker(R.string.carluz_fin_ledger_frequency,frequency,listOf("monthly" to stringResource(R.string.carluz_fin_ledger_monthly),"weekly" to stringResource(R.string.carluz_fin_ledger_weekly),"yearly" to stringResource(R.string.carluz_fin_ledger_yearly))){frequency=it}
                    BrazilianDateButton(start,R.string.carluz_fin_ledger_start,!busy,{start=it},Modifier.fillMaxWidth(),minDate=financeDateMin,maxDate=financeDateMax)
                    Row(verticalAlignment=Alignment.CenterVertically){Checkbox(hasEnd,{hasEnd=it});Text(stringResource(R.string.carluz_fin_ledger_end))}
                    if(hasEnd)BrazilianDateButton(end,R.string.carluz_fin_ledger_end,!busy,{end=it},Modifier.fillMaxWidth(),minDate=startValue?:financeDateMin,maxDate=financeDateMax)
                    Text(stringResource(R.string.carluz_fin_ledger_planned_warning),style=MaterialTheme.typography.bodySmall)
                }else BrazilianDateButton(day,R.string.carluz_finance_day,!busy,{day=it},Modifier.fillMaxWidth(),minDate=financeDateMin,maxDate=minOf(today,financeDateMax))
            }
        }
    },confirmButton={
        FinanceConfirmAction(fullScreen=true,enabled=valid&&!busy,label=when{requireDelete->R.string.carluz_fin_ledger_delete;existingSeries->R.string.carluz_fin_ledger_stop;isConfirm->R.string.carluz_fin_ledger_confirm;else->R.string.common_save},onClick={
            val data:Map<String,Any>?=when{
                requireDelete->null
                existingSeries->if(LocalDate.parse(oldField("start"))>today)null else old!!.data!!+("end" to today.toString())
                isTransfer->mapOf("from" to from,"to" to to,"day" to day,"cents" to cents.toString(),"title" to oldField("title").ifEmpty{transferTitle})
                isPay->mapOf("bankId" to bankId,"cardId" to cardId,"cycle" to cycle.toString(),"day" to day,"cents" to cents.toString(),"title" to oldField("title").ifEmpty{paymentTitle})
                isInstall->mapOf("cardId" to cardId,"day" to day,"firstCycle" to firstCycle.toString(),"count" to count.toString(),"cents" to cents.toString(),"title" to title.trim(),"category" to category)
                isRecurring->mapOf("target" to target,"start" to start,"end" to if(hasEnd)end else "","frequency" to frequency,"direction" to if(income)"income" else "expense","cents" to cents.toString(),"title" to title.trim(),"category" to category)
                else->mapOf("templateId" to series!!.entityId,"occurrence" to occurrence!!.toString(),"target" to series.ledgerField("target"),"day" to day,"direction" to series.ledgerField("direction"),"cents" to series.ledgerField("cents"),"title" to series.ledgerField("title"),"category" to series.ledgerField("category"))
            }
            save(if(data!=null&&(isInstall||isRecurring||isConfirm))data+("__tags" to tags)else data)
        })
    },dismissButton={Row{
        if(old!=null&&!existingSeries&&!requireDelete)TextButton(enabled=!busy,onClick={requireDelete=true}){Text(stringResource(R.string.carluz_fin_ledger_delete))}
    }})
}

@Composable
internal fun rememberFinanceCategorySweep(month:YearMonth,values:List<Pair<String,Long>>,reducedMotion:Boolean, onAnimationStart:()->Unit = {}):State<Float>{
    val sweep=remember{Animatable(if(reducedMotion)1f else 0f)}
    val latestOnStart by rememberUpdatedState(onAnimationStart)
    LaunchedEffect(month,values,reducedMotion){
        if(reducedMotion||values.isEmpty())sweep.snapTo(1f)
        else {latestOnStart();sweep.snapTo(0f);sweep.animateTo(1f,tween(440))}
    }
    return sweep.asState()
}

@Composable
internal fun FinanceCategoryBars(values:List<Pair<String,Long>>,amount:(Long)->String,sweep:State<Float>,displayLabel:(String)->String={it},selected:String="",onSelect:((String)->Unit)?=null){
    val total=values.sumOf{it.second}.coerceAtLeast(1)
    val palette=listOf(Color(0xFF16A89A),Color(0xFF8D7BE6),Color(0xFFE7A35A),Color(0xFF589BDC),Color(0xFFE07E9B),Color(0xFF89B75B),Color(0xFFBD8FE1),Color(0xFF83B8CB))
    Surface(shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surfaceContainer,contentColor=MaterialTheme.colorScheme.onSurface){
        Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(stringResource(R.string.carluz_fin_ledger_spending_by_category),style=MaterialTheme.typography.titleMedium)
            Text(amount(total),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            BoxWithConstraints(Modifier.fillMaxWidth()){
                // Stack instead of truncating labels or figures on narrow screens / large text.
                val sideBySide=maxWidth>=320.dp&&LocalDensity.current.fontScale<=1.15f
                val ring:@Composable ()->Unit={
                    Canvas(Modifier.size(if(sideBySide)88.dp else 80.dp)){
                        val width=13.dp.toPx()
                        var start=-90f
                        values.forEachIndexed{i,(_,cents)->
                            val angle=(cents.toDouble()/total*360).toFloat()*sweep.value
                            drawArc(palette[i%palette.size],start,angle,false,topLeft=androidx.compose.ui.geometry.Offset(width/2,width/2),size=androidx.compose.ui.geometry.Size(size.width-width,size.height-width),style=Stroke(width=width,cap=StrokeCap.Butt))
                            start+=angle
                        }
                    }
                }
                val legend:@Composable ()->Unit={
                    Column(verticalArrangement=Arrangement.spacedBy(1.dp)){
                        values.forEachIndexed{i,(label,cents)->
                            Row(Modifier.fillMaxWidth().then(if(onSelect!=null)Modifier.clickable{onSelect(label)} else Modifier)
                                .background(if(selected.isNotEmpty()&&selected==label)MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,RoundedCornerShape(8.dp))
                                .heightIn(min=if(onSelect!=null)44.dp else 32.dp).padding(vertical=2.dp),
                                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                                Box(Modifier.size(8.dp).background(palette[i%palette.size],CircleShape))
                                Text(displayLabel(label),Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                                Text(amount(cents),style=MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                if(sideBySide)Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    ring()
                    Box(Modifier.weight(1f)){legend()}
                }else Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)){
                    ring()
                    legend()
                }
            }
        }
    }
}

@Composable
private fun FinanceLimitBar(card:FinanceItem,view:FinanceLedgerView,today:LocalDate,amount:(Long)->String,base:List<DriveRecord> = emptyList()){
 val total=card.number("limit");val available=passportReportedAvailable(base,card)?:ledgerAvailable(view,card,today);val used=(total-available).coerceAtLeast(0);val fraction=if(total>0)(used.toDouble()/total).toFloat().coerceIn(0f,1f)else if(used>0)1f else 0f
 Text(stringResource(R.string.carluz_fin_limit_summary,amount(total),amount(used),amount(available)),style=MaterialTheme.typography.labelSmall)
 LinearProgressIndicator(progress={fraction},modifier=Modifier.fillMaxWidth(),color=MaterialTheme.colorScheme.error,trackColor=MaterialTheme.colorScheme.primary.copy(alpha=.4f))
}

@Composable
private fun financeConflictReason(reason:String):String=stringResource(when(reason){"incomplete"->R.string.carluz_fin_conflict_incomplete;"changed"->R.string.carluz_fin_conflict_changed;"duplicate"->R.string.carluz_fin_conflict_duplicate;else->R.string.carluz_fin_conflict_unsafe})
@Composable
private fun FinanceConflictDialog(review:FinanceConflictReview,today:LocalDate,amount:(Long)->String,busy:Boolean,failed:Boolean,dismiss:()->Unit,resolve:(FinanceResolutionOption)->Unit){
    var chosen by remember{mutableStateOf<String?>(null)}
    var confirm by remember(chosen){mutableStateOf(false)}
    val selection=review.options.firstOrNull{it.op.opId==chosen}
    com.wa.beastclient.ui.components.CajuzExpandedDialog(scrollBody = false,dismissEnabled = !busy, onDismissRequest=dismiss,title={Text(stringResource(R.string.carluz_fin_conflict_choose))},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(stringResource(R.string.carluz_fin_conflict_history))
            review.options.forEachIndexed{index,v->
                val op=v.op
                Surface(shape=RoundedCornerShape(10.dp),color=MaterialTheme.colorScheme.surfaceContainer){
                    Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.Top){
                        RadioButton(selected=chosen==op.opId,onClick={chosen=op.opId},enabled=!busy&&v.reason==null)
                        Column(Modifier.weight(1f)){
                            Text(stringResource(R.string.carluz_fin_conflict_version,index+1),style=MaterialTheme.typography.labelMedium)
                            if(op.deleted)Text(stringResource(R.string.carluz_fin_conflict_removed))
                            else if(review.kind=="financeCategoryCatalog"){
                                Text(op.ledgerField("label"));Text(op.ledgerField("name")+" · "+op.ledgerField("wallet")+" · "+if(op.ledgerField("archived")=="yes")stringResource(R.string.carluz_fin_ledger_archived)else stringResource(R.string.carluz_fin_conflict_active))
                            }else{
                                val signed=op.ledgerField("cents").toLong()*(if(op.ledgerField("direction")=="income")1 else -1)
                                Text(op.ledgerField("title")+" · "+amount(signed))
                                Text(v.account.orEmpty()+" · "+op.ledgerField("wallet")+" · "+(brazilianDateLabel(op.ledgerField("day"))?:op.ledgerField("day")))
                                Text(v.category?:stringResource(R.string.carluz_fin_ledger_uncategorized))
                                if(v.tags.isNotEmpty())Text(v.tags.joinToString(" · "))
                                Text(if(LocalDate.parse(op.ledgerField("day"))>today)stringResource(R.string.carluz_fin_future)else stringResource(R.string.carluz_fin_conflict_impact,amount(signed)),style=MaterialTheme.typography.bodySmall)
                            }
                            if(v.reason!=null)Text(financeConflictReason(v.reason),color=MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            if(selection?.op?.deleted==true)Row(verticalAlignment=Alignment.CenterVertically){Checkbox(confirm,{confirm=it});Text(stringResource(R.string.carluz_fin_conflict_removed))}
            if(failed)Text(stringResource(R.string.carluz_fin_conflict_changed),color=MaterialTheme.colorScheme.error)
        }
    },confirmButton={TextButton(enabled=!busy&&selection!=null&&selection.reason==null&&(!selection.op.deleted||confirm),onClick={selection?.let(resolve)}){Text(stringResource(if(selection?.op?.deleted==true)R.string.carluz_fin_ledger_delete else android.R.string.ok))}},dismissButton={TextButton(onClick=dismiss,enabled=!busy){Text(stringResource(android.R.string.cancel))}})
}

@Composable
internal fun FinanceCategoryRow(title:String,archived:Boolean,enabled:Boolean,open:()->Unit){
    val color=financeColor(financeColors[(title.hashCode() and Int.MAX_VALUE)%financeColors.size])
    val icon=when(title.lowercase(Locale.ROOT).substringBefore(" · ")){
        "alimentação"->Icons.Rounded.Restaurant
        "moradia"->Icons.Rounded.Home
        "transporte"->Icons.Rounded.DirectionsCar
        "saúde"->Icons.Rounded.Favorite
        "educação"->Icons.Rounded.School
        "compras"->Icons.Rounded.ShoppingCart
        else->Icons.Rounded.Label
    }
    Surface(onClick=open,enabled=enabled,shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.surfaceContainer){
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Box(Modifier.size(34.dp).background(color,CircleShape),contentAlignment=Alignment.Center){Icon(icon,null,tint=color.contrastingContentColor(),modifier=Modifier.size(19.dp))}
            Text(title,Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
            if(archived)Text(stringResource(R.string.carluz_fin_ledger_archived),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,stringResource(R.string.carluz_finance_edit),modifier=Modifier.size(20.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
@Composable
internal fun FinanceGoalCard(title:String,bank:String,balance:Long,goal:Long,amount:(Long)->String,open:()->Unit){
    Surface(onClick=open,shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surfaceContainer){
        Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Icon(Icons.Rounded.AccountBalanceWallet,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(22.dp))
                Column(Modifier.weight(1f).padding(start=8.dp)){Text(title,style=MaterialTheme.typography.titleMedium);if(bank.isNotEmpty())Text(bank,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight,stringResource(R.string.carluz_finance_edit),tint=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(amount(balance),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
            if(goal>0){val progress=(balance.toDouble()/goal).coerceIn(0.0,1.0).toFloat();Row(Modifier.fillMaxWidth()){Text(stringResource(R.string.carluz_fin_ledger_goal_amount,amount(goal)),Modifier.weight(1f),style=MaterialTheme.typography.labelMedium);Text(((progress*100).toInt()).toString()+"%",style=MaterialTheme.typography.labelMedium)};LinearProgressIndicator(progress={progress},modifier=Modifier.fillMaxWidth())}
            else Text(stringResource(R.string.carluz_fin_set_goal),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
        }
    }
}
@Composable
internal fun FinanceRecurringCard(title:String,value:String,target:String,frequency:Int,next:LocalDate?,paused:Boolean,ended:Boolean,canStop:Boolean,stop:()->Unit){
    var menu by remember{mutableStateOf(false)}
    Surface(shape=RoundedCornerShape(18.dp),color=MaterialTheme.colorScheme.surfaceContainer){
        Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Icon(Icons.Rounded.Repeat,null,tint=MaterialTheme.colorScheme.primary)
                Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text(value,fontWeight=FontWeight.SemiBold)
                if(canStop)Box{IconButton(onClick={menu=true}){Icon(Icons.Rounded.MoreVert,stringResource(R.string.carluz_fin_manage_recurring))};DropdownMenu(menu,{menu=false}){DropdownMenuItem(text={Text(stringResource(R.string.carluz_fin_ledger_stop))},onClick={menu=false;stop()})}}
            }
            Text(listOfNotNull(stringResource(frequency),target.takeIf{it.isNotEmpty()}).joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            val status=when{ended->stringResource(R.string.carluz_fin_recurring_ended);paused->stringResource(R.string.carluz_fin_paused);next!=null->stringResource(R.string.carluz_fin_next_date,next.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));else->null}
            if(status!=null)Text(status,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
@Composable
internal fun FinancePlannedRow(title:String,value:String,target:String,day:LocalDate,paused:Boolean,canConfirm:Boolean,priority:Boolean=false,confirm:()->Unit){
    val scheme=MaterialTheme.colorScheme
    val ink=if(priority)scheme.onPrimaryContainer else scheme.onSurface
    val surface=if(priority)scheme.primaryContainer else scheme.surfaceContainer
    val muted=financeReadableInk(if(priority)ink else scheme.onSurfaceVariant,surface,ink)
    Surface(shape=RoundedCornerShape(16.dp),color=surface,contentColor=ink,
        modifier=Modifier.fillMaxWidth().then(if(priority)Modifier.testTag("finance-next-priority")else Modifier)){
        Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            if(priority)Icon(Icons.Rounded.Event,null,tint=ink,modifier=Modifier.size(22.dp))
            Column(Modifier.weight(1f)){
                Text(title,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.SemiBold)
                Text(day.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))+(if(target.isEmpty())"" else " · "+target),style=MaterialTheme.typography.bodySmall,color=muted)
                if(paused)Text(stringResource(R.string.carluz_fin_paused),style=MaterialTheme.typography.labelSmall)
            }
            Column(horizontalAlignment=Alignment.End){
                Text(value,style=MaterialTheme.typography.labelLarge,fontWeight=FontWeight.SemiBold)
                if(canConfirm)TextButton(onClick=confirm,colors=ButtonDefaults.textButtonColors(contentColor=ink)){
                    Text(stringResource(R.string.carluz_fin_ledger_confirm))
                }
            }
        }
    }
}
