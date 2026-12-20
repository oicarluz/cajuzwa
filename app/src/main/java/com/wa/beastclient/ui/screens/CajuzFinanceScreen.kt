package com.wa.beastclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.ui.components.CajuzFab
import com.wa.beastclient.ui.components.cajuzFabInset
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

@Composable
internal fun CajuzFinanceScreen(account: String, generation: Long, bottom: Dp, onGoogle: () -> Unit) {
    GoogleDriveEntry(account, generation, false, bottom, onGoogle, finance = true) {
        Text(stringResource(R.string.carluz_finance_connect), Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private enum class FinanceTab(val label: Int) {
    OVERVIEW(R.string.carluz_finance_overview), STATEMENT(R.string.carluz_finance_statement), BANKS(R.string.carluz_finance_banks), CARDS(R.string.carluz_finance_cards)
}
private data class FinanceEditor(val kind: String, val existing: FinanceItem? = null, val bankId: String = "", val target: String = "")
private val walletLabels = listOf(R.string.carluz_finance_personal, R.string.carluz_finance_couple, R.string.carluz_finance_company)
private val financeColors = listOf("#5865D8", "#7947AA", "#287D69", "#2E6EB6", "#B76D2E", "#BA4D64", "#455466", "#22272B")
private fun financeColor(hex: String): Color = Color(android.graphics.Color.parseColor(hex))
private fun moneyInput(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()

@Composable
internal fun FinancePersonalPane(
    account: String, owner: GoogleOwner, bottom: Dp, access: VerifiedGoogleAccess?,
    online: Boolean, onGoogle: () -> Unit, isCurrent: suspend (GoogleOwner) -> Boolean,
) {
    val context = LocalContext.current.applicationContext
    val legacy = remember(account, owner.subject) { EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.FINANCE) }
    val journal = remember(account, owner.subject) { EncryptedDriveJournal(context, account, owner.subject, DriveNamespace.FINANCE_WALLETS) }
    val legacySync = remember(legacy) { DriveSync(legacy) }
    val sync = remember(journal) { DriveSync(journal) }
    val scope = rememberCoroutineScope()
    val guard by rememberUpdatedState(isCurrent)
    var records by remember(journal) { mutableStateOf<List<DriveRecord>?>(null) }
    var oldRecords by remember(legacy) { mutableStateOf<List<DriveRecord>>(emptyList()) }
    var busy by remember(journal) { mutableStateOf(false) }
    var error by remember(journal) { mutableStateOf(false) }
    var saveError by remember(journal) { mutableStateOf(false) }
    var walletIndex by rememberSaveable(account, owner.subject) { mutableIntStateOf(0) }
    val wallet = FinanceWallet.entries[walletIndex]
    var tab by rememberSaveable(account, owner.subject) { mutableStateOf(FinanceTab.OVERVIEW.name) }
    val activeTab = FinanceTab.valueOf(tab)
    var bankId by rememberSaveable(account, owner.subject) { mutableStateOf<String?>(null) }
    var cardId by rememberSaveable(account, owner.subject) { mutableStateOf<String?>(null) }
    var editor by remember(journal) { mutableStateOf<FinanceEditor?>(null) }
    var addMenu by remember { mutableStateOf(false) }
    var month by remember(journal) { mutableStateOf(YearMonth.now()) }
    val uiLocale = context.resources.configuration.locales[0] ?: Locale.getDefault()
    val currency = remember(uiLocale) { NumberFormat.getCurrencyInstance(uiLocale).apply { currency = java.util.Currency.getInstance("BRL") } }
    fun amount(value: Long) = currency.format(BigDecimal.valueOf(value, 2))
    suspend fun checkAccount() { check(guard(owner)) }
    suspend fun read() = withContext(Dispatchers.IO) {
        checkAccount()
        val all = journal.records().also { if (it.any { r -> r.op.kind !in financeWalletKinds }) throw DriveIntegrityException() }
        val old = legacy.records().also { if (it.any { r -> r.op.kind != "financeEntry" }) throw DriveIntegrityException() }
        all to old
    }
    suspend fun reload() { val loaded = read(); records = loaded.first; oldRecords = loaded.second }
    val remote = remember(access, online) { access?.takeIf { online && it.owner.subject == owner.subject }?.let { GoogleDriveTransport(it.token, financeWallets = true) } }
    suspend fun push() {
        if (remote == null || access == null || busy) return
        busy = true
        try {
            withContext(Dispatchers.IO) {
                sync.sync(remote, ::checkAccount)
                legacySync.sync(GoogleDriveTransport(access.token, finance = true), ::checkAccount)
            }
            reload()
            error = false
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
        finally { busy = false }
    }
    LaunchedEffect(journal, access, online) {
        try { reload() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
        if (remote != null) while (true) {
            if (editor == null) push()
            delay(30_000L)
        }
    }
    val items = remember(records, wallet) { financeItems(records.orEmpty()).filter { it.wallet == wallet } }
    val banks = items.filter { it.kind == "financeBank" }.sortedBy { it.title.lowercase(uiLocale) }
    val pockets = items.filter { it.kind == "financePocket" }.sortedBy { it.title.lowercase(uiLocale) }
    val cards = items.filter { it.kind == "financeCard" }.sortedBy { it.title.lowercase(uiLocale) }
    val entries = items.filter { it.kind == "financeWalletEntry" }
    val bank = banks.firstOrNull { it.id == bankId }
    val card = cards.firstOrNull { it.id == cardId }
    val targets = banks + pockets + cards
    fun targetName(id: String): String? = targets.firstOrNull { it.id == id }?.let { t ->
        val parent = banks.firstOrNull { it.id == t.field("bankId") }
        if (parent == null) t.title else "${parent.title} · ${t.title}"
    }
    val allEntries = entries + if (wallet == FinanceWallet.PERSONAL) financeItems(oldRecords) else emptyList()
    val monthly = allEntries.filter { it.field("day").startsWith(month.toString()) }.sortedByDescending { it.field("day") }
    val today = LocalDate.now()
    val cashBook = financeCashBook(banks, pockets, entries, today, month)
    val cardIds = cards.map { it.id }.toSet()
    val statementEntries = monthly.filter { it.field("target") !in cardIds }
    val pending = records.orEmpty().any { it.pending } || oldRecords.any { it.pending }
    val conflict = financeHasConflicts(records.orEmpty()) || financeHasConflicts(oldRecords)
    fun start(kind: String, existing: FinanceItem? = null, parent: String = "", target: String = "") {
        saveError = false; addMenu = false; editor = FinanceEditor(kind, existing, parent, target)
    }
    fun save(data: Map<String, Any>, edit: FinanceEditor) {
        scope.launch {
            if (busy) return@launch
            busy = true
            saveError = false
            try {
                val op = DriveOp.create(edit.kind, edit.existing?.id ?: UUID.randomUUID().toString(),
                    edit.existing?.let { listOf(it.op.opId) }.orEmpty(), data + ("wallet" to wallet.wire))
                // Save locally first. A later sync can still reveal an independently edited revision.
                withContext(Dispatchers.IO) { sync.editFinance(null, op, ::checkAccount) }
                reload()
                if (edit.existing == null && edit.kind == "financeBank") {
                    tab = FinanceTab.BANKS.name
                    bankId = op.entityId
                    cardId = null
                }
                if (edit.kind == "financeWalletEntry") {
                    val date = requireNotNull(parseFinanceDate(data.getValue("day").toString()))
                    val destination = cards.firstOrNull { it.id == data["target"] }
                    month = if (activeTab == FinanceTab.CARDS && destination != null)
                        financeInvoiceMonth(date, destination.number("closing").toInt()) else YearMonth.from(date)
                }
                editor = null
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { saveError = true }
            finally { busy = false }
            if (editor == null) push()
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FinanceTab.entries.forEach { t ->
                AgendaChip(stringResource(t.label), activeTab == t, true) {
                    tab = t.name; bankId = null; cardId = null
                }
            }
        }
        Box(Modifier.padding(horizontal = 16.dp)) {
            FinancePicker(R.string.carluz_finance_wallet_scope, wallet.wire,
                FinanceWallet.entries.mapIndexed { i, w -> w.wire to stringResource(walletLabels[i]) }
            ) { wire ->
                walletIndex = FinanceWallet.entries.indexOfFirst { it.wire == wire }.coerceAtLeast(0)
                bankId = null; cardId = null; addMenu = false
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = bottom + 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (wallet == FinanceWallet.COUPLE) item {
                    Text(stringResource(R.string.carluz_finance_couple_private), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (busy || records == null && !error) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (error || access == null && online) item { TextButton(onClick = onGoogle) { Text(stringResource(R.string.carluz_finance_retry)) } }
                else if (pending) item { Text(stringResource(R.string.carluz_finance_waiting), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (conflict) item { Text(stringResource(R.string.carluz_finance_conflict), color = MaterialTheme.colorScheme.error) }
                when (activeTab) {
                    FinanceTab.OVERVIEW -> {
                        item { FinanceMonth(month, uiLocale) { month = it } }
                        if (records != null) item {
                            FinanceCashOverview(cashBook, ::amount)
                        }
                    }
                    FinanceTab.STATEMENT -> {
                        item { FinanceMonth(month, uiLocale) { month = it } }
                        if (statementEntries.isEmpty() && records != null) item { FinanceEmpty(R.string.carluz_finance_empty) }
                        items(statementEntries, key = { it.op.opId }) { entry ->
                            FinanceEntryRow(entry, targetName(entry.field("target")), ::amount,
                                if (entry.kind == "financeWalletEntry") ({ start(entry.kind, entry) }) else null)
                        }
                    }
                    FinanceTab.BANKS -> if (bank == null) {
                        if (banks.isEmpty() && records != null) item { FinanceEmpty(R.string.carluz_finance_no_banks) }
                        items(banks, key = { it.id }) { b ->
                            FinanceBankRow(b, amount(financeTargetBalance(b, entries))) { bankId = b.id }
                        }
                    } else {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                IconButton(onClick = { bankId = null }) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.carluz_finance_banks),
                                        tint = MaterialTheme.colorScheme.onSurface)
                                }
                                IconButton(onClick = { start(bank.kind, bank) }) { Icon(Icons.Rounded.Edit, stringResource(R.string.carluz_finance_edit)) }
                            }
                            FinanceBankRow(bank, amount(financeTargetBalance(bank, entries))) { start(bank.kind, bank) }
                        }
                        item { FinanceSection(R.string.carluz_finance_pockets) { start("financePocket", parent = bank.id) } }
                        val bankPockets = pockets.filter { it.field("bankId") == bank.id }
                        items(bankPockets, key = { it.id }) { p ->
                            ListItem(headlineContent = { Text(p.title) },
                                leadingContent = { Icon(Icons.Rounded.Savings, null) },
                                trailingContent = { Text(amount(financeTargetBalance(p, entries))) },
                                modifier = Modifier.clickable { start(p.kind, p, bank.id) })
                        }
                        item { FinanceSection(R.string.carluz_finance_cards) { start("financeCard", parent = bank.id) } }
                        items(cards.filter { it.field("bankId") == bank.id }, key = { it.id }) { c ->
                            FinanceCardRow(c, bank.title, ::amount) { tab = FinanceTab.CARDS.name; cardId = c.id; month = financeInvoiceMonth(LocalDate.now(), c.number("closing").toInt()) }
                        }
                        item { FinanceSection(R.string.carluz_finance_statement) { start("financeWalletEntry", target = bank.id) } }
                        val bankTargets = setOf(bank.id) + bankPockets.map { it.id }
                        items(entries.filter { it.field("target") in bankTargets }.sortedByDescending { it.field("day") }, key = { it.id }) { e ->
                            FinanceEntryRow(e, targetName(e.field("target")), ::amount) { start(e.kind, e) }
                        }
                    }
                    FinanceTab.CARDS -> if (card == null) {
                        if (cards.isEmpty() && records != null) item { FinanceEmpty(R.string.carluz_finance_no_cards) }
                        items(cards, key = { it.id }) { c ->
                            FinanceCardRow(c, banks.firstOrNull { it.id == c.field("bankId") }?.title.orEmpty(), ::amount) {
                                cardId = c.id; month = financeInvoiceMonth(LocalDate.now(), c.number("closing").toInt())
                            }
                        }
                    } else {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                IconButton(onClick = { cardId = null }) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.carluz_finance_cards),
                                        tint = MaterialTheme.colorScheme.onSurface)
                                }
                                IconButton(onClick = { start(card.kind, card, card.field("bankId")) }) { Icon(Icons.Rounded.Edit, stringResource(R.string.carluz_finance_edit)) }
                            }
                            FinanceCardRow(card, banks.firstOrNull { it.id == card.field("bankId") }?.title.orEmpty(), ::amount) {
                                start(card.kind, card, card.field("bankId"))
                            }
                        }
                        item { FinanceMonth(month, uiLocale) { month = it } }
                        val closing = card.number("closing").toInt()
                        val invoice = entries.filter { it.field("target") == card.id &&
                            parseFinanceDate(it.field("day"))?.let { date -> financeInvoiceMonth(date, closing) == month } == true }
                            .sortedByDescending { it.field("day") }
                        item {
                            Text(stringResource(R.string.carluz_finance_invoice_purchases, amount(-invoice.sumOf { it.signedCents })),
                                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                            Text(stringResource(R.string.carluz_finance_invoice_dates,
                                financeCycleDate(month, closing).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                                financeDueDate(month, closing, card.number("due").toInt()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (invoice.isEmpty()) item { FinanceEmpty(R.string.carluz_finance_empty) }
                        items(invoice, key = { it.id }) { e -> FinanceEntryRow(e, null, ::amount) { start(e.kind, e) } }
                    }
                }
            }
            if (records != null && !busy) Box(Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottom)) {
                CajuzFab(onClick = { addMenu = true }) { Icon(Icons.Rounded.Add, stringResource(R.string.carluz_finance_add)) }
                DropdownMenu(addMenu, onDismissRequest = { addMenu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.carluz_finance_add)) },
                        leadingIcon = { Icon(Icons.Rounded.ReceiptLong, null) }, onClick = {
                        start("financeWalletEntry", target = card?.id ?: bank?.id.orEmpty())
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.carluz_finance_new_bank)) },
                        leadingIcon = { Icon(Icons.Rounded.AccountBalance, null) }, onClick = { start("financeBank") })
                    DropdownMenuItem(text = { Text(stringResource(R.string.carluz_finance_new_pocket)) },
                        leadingIcon = { Icon(Icons.Rounded.Savings, null) },
                        enabled = banks.isNotEmpty(), onClick = { start("financePocket", parent = bank?.id.orEmpty()) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.carluz_finance_new_card)) },
                        leadingIcon = { Icon(Icons.Rounded.CreditCard, null) },
                        enabled = banks.isNotEmpty(), onClick = { start("financeCard", parent = bank?.id.orEmpty()) })
                }
            }
        }
    }
    editor?.let { edit ->
        key(edit) {
            FinanceEditDialog(edit, banks, targets, busy, saveError, { if (!busy) editor = null }) { data -> save(data, edit) }
        }
    }
}

@Composable
internal fun FinanceMonth(month: YearMonth, locale: Locale, change: (YearMonth) -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { change(month.minusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.carluz_finance_previous), tint = ink)
        }
        Text(month.format(DateTimeFormatter.ofPattern("MMM yyyy", locale)), style = MaterialTheme.typography.titleMedium, color = ink)
        IconButton(onClick = { change(month.plusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.carluz_finance_next), tint = ink)
        }
    }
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

@Composable
private fun FinanceCashOverview(cash: FinanceCashBook, amount: (Long) -> String) {
    val colors = MaterialTheme.colorScheme
    val largest = maxOf(cash.income, cash.expense, 1L).toDouble()
    Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainer, contentColor = colors.onSurface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.carluz_finance_bank_balance), style = MaterialTheme.typography.labelLarge)
            Text(amount(cash.currentBankBalance), style = MaterialTheme.typography.headlineMedium)
            HorizontalDivider(color = colors.outlineVariant)
            Text(stringResource(R.string.carluz_finance_cash_activity), style = MaterialTheme.typography.titleSmall)
            listOf(
                Triple(R.string.carluz_finance_income, cash.income, colors.primary),
                Triple(R.string.carluz_finance_expense, cash.expense, colors.error)
            ).forEach { (label, cents, color) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(label))
                    Text(amount(cents))
                }
                LinearProgressIndicator(progress = { (cents / largest).toFloat() },
                    modifier = Modifier.fillMaxWidth(), color = color, trackColor = colors.surfaceVariant)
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
private fun FinanceBankRow(bank: FinanceItem, balance: String, open: () -> Unit) {
    Surface(onClick = open, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val badge = financeColor(bank.field("color"))
            val shape = RoundedCornerShape(13.dp)
            Box(Modifier.size(42.dp).background(badge, shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.AccountBalance, null, tint = badge.contrastingContentColor())
            }
            Column(Modifier.weight(1f)) {
                Text(bank.title, style = MaterialTheme.typography.titleMedium)
                Text(balance, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
@Composable
private fun FinanceCardRow(card: FinanceItem, bank: String, amount: (Long) -> String, open: () -> Unit) {
    Surface(onClick = open, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val badge = financeColor(card.field("color"))
            val shape = RoundedCornerShape(9.dp)
            Box(Modifier.size(width = 54.dp, height = 38.dp).background(badge, shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.CreditCard, null, tint = badge.contrastingContentColor())
            }
            Column(Modifier.weight(1f)) {
                Text(card.title, style = MaterialTheme.typography.titleMedium)
                if (bank.isNotEmpty()) Text(bank, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.carluz_finance_card_limit_value, amount(card.number("limit"))), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.carluz_finance_card_days, card.number("closing").toInt(), card.number("due").toInt()),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
@Composable
private fun FinanceEntryRow(entry: FinanceItem, target: String?, amount: (Long) -> String, edit: (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    ListItem(headlineContent = { Text(entry.title) },
        supportingContent = { Text(listOfNotNull(travelDateLabel(entry.field("day")), target).joinToString(" · ")) },
        leadingContent = { Icon(if (entry.signedCents < 0) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, null,
            tint = scheme.onSurfaceVariant) },
        trailingContent = { Text(amount(entry.signedCents), color = if (entry.signedCents < 0) scheme.onSurface else
            financeReadableInk(scheme.primary, scheme.surface, scheme.onSurface)) },
        modifier = if (edit == null) Modifier else Modifier.clickable(onClick = edit))
}

@Composable
private fun FinanceEditDialog(edit: FinanceEditor, banks: List<FinanceItem>, targets: List<FinanceItem>,
                              busy: Boolean, failed: Boolean, dismiss: () -> Unit, save: (Map<String, Any>) -> Unit) {
    val old = edit.existing
    val isBank = edit.kind == "financeBank"
    val isPocket = edit.kind == "financePocket"
    val isCard = edit.kind == "financeCard"
    val isEntry = edit.kind == "financeWalletEntry"
    var title by remember { mutableStateOf(old?.title.orEmpty()) }
    var bank by remember { mutableStateOf(old?.field("bankId") ?: edit.bankId.ifEmpty { banks.firstOrNull()?.id.orEmpty() }) }
    var target by remember { mutableStateOf(old?.field("target") ?: edit.target) }
    var color by remember { mutableStateOf(old?.field("color")?.takeIf { it.isNotEmpty() } ?: financeColors.first()) }
    var value by remember { mutableStateOf(if (old != null) moneyInput(old.number(if (isCard) "limit" else if (isEntry) "cents" else "opening")) else if (isEntry) "" else "0") }
    var closing by remember { mutableStateOf(old?.field("closing")?.takeIf { it.isNotEmpty() } ?: "") }
    var due by remember { mutableStateOf(old?.field("due")?.takeIf { it.isNotEmpty() } ?: "") }
    var day by remember { mutableStateOf(old?.field("day")?.takeIf { it.isNotEmpty() } ?: LocalDate.now().toString()) }
    var income by remember { mutableStateOf(old?.field("direction") == "income") }
    val cents = if (isEntry) financeCents(value) else financeOpeningCents(value)
    val validColor = color.matches(Regex("#[0-9A-F]{6}"))
    val valid = title.isNotBlank() && cents != null &&
        (!isBank || validColor) && (!(isPocket || isCard) || banks.any { it.id == bank }) &&
        (!isCard || (validColor && cents >= 0 && closing.toIntOrNull()?.let { it in 1..31 } == true && due.toIntOrNull()?.let { it in 1..31 } == true)) &&
        (!isEntry || parseFinanceDate(day) != null && (target.isEmpty() || targets.any { it.id == target }))
    val dialogTitle = if (old != null) R.string.carluz_finance_edit else when (edit.kind) {
        "financeBank" -> R.string.carluz_finance_new_bank
        "financePocket" -> R.string.carluz_finance_new_pocket
        "financeCard" -> R.string.carluz_finance_new_card
        else -> R.string.carluz_finance_add
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(dialogTitle)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.take(200) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(if (isEntry) R.string.carluz_finance_title else R.string.carluz_finance_name)) })
                if (isPocket || isCard) FinancePicker(R.string.carluz_finance_bank, bank, banks.map { it.id to it.title }) { bank = it }
                if (isEntry) {
                    FinancePicker(R.string.carluz_finance_target, target,
                        listOf("" to stringResource(R.string.carluz_finance_unassigned)) + targets.map { t ->
                            val parent = banks.firstOrNull { it.id == t.field("bankId") }
                            t.id to if (parent == null) t.title else "${parent.title} · ${t.title}"
                        }) { target = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!income, { income = false }, { Text(stringResource(R.string.carluz_finance_expense)) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null, Modifier.size(18.dp)) })
                        FilterChip(income, { income = true }, { Text(stringResource(R.string.carluz_finance_income)) },
                            leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null, Modifier.size(18.dp)) })
                    }
                }
                OutlinedTextField(value, { value = it.take(14) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(if (isCard) R.string.carluz_finance_limit else if (isEntry) R.string.carluz_finance_amount else R.string.carluz_finance_opening)) },
                    keyboardOptions = KeyboardOptions(keyboardType = if (isCard || isEntry) KeyboardType.Decimal else KeyboardType.Text))
                if (isBank || isCard) {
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
                    OutlinedTextField(closing, { closing = it.filter(Char::isDigit).take(2) }, singleLine = true,
                        label = { Text(stringResource(R.string.carluz_finance_closing)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(due, { due = it.filter(Char::isDigit).take(2) }, singleLine = true,
                        label = { Text(stringResource(R.string.carluz_finance_due)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                if (isEntry) TravelDateButton(day, R.string.carluz_finance_day, !busy, { day = it }, Modifier.fillMaxWidth())
                if (failed) Text(stringResource(R.string.carluz_finance_save_error), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !busy, onClick = {
                val fields = mutableMapOf<String, Any>("title" to title.trim())
                when (edit.kind) {
                    "financeBank" -> { fields["color"] = color; fields["opening"] = cents.toString() }
                    "financePocket" -> { fields["bankId"] = bank; fields["opening"] = cents.toString() }
                    "financeCard" -> {
                        fields["bankId"] = bank; fields["color"] = color; fields["limit"] = cents.toString()
                        fields["closing"] = closing.toInt().toString(); fields["due"] = due.toInt().toString()
                    }
                    else -> {
                        fields["target"] = target; fields["day"] = day; fields["direction"] = if (income) "income" else "expense"; fields["cents"] = cents.toString()
                    }
                }
                save(fields)
            }) { Text(stringResource(android.R.string.ok)) }
        }, dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text(stringResource(android.R.string.cancel)) } })
}

@Composable
private fun FinancePicker(label: Int, selected: String, options: List<Pair<String, String>>, select: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(options.firstOrNull { it.first == selected }?.second.orEmpty(), modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.ArrowDropDown, null)
        }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { select(id); expanded = false })
            }
        }
    }
}
