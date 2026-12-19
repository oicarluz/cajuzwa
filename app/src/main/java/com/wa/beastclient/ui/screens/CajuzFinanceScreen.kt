package com.wa.beastclient.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.ui.components.CajuzFab
import com.wa.beastclient.ui.components.cajuzFabInset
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

@Composable
internal fun CajuzFinanceScreen(account: String, generation: Long, bottom: Dp, onGoogle: () -> Unit) {
    var couple by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!couple, { couple = false }, { Text(stringResource(R.string.carluz_finance_personal)) })
            FilterChip(couple, { couple = true }, { Text(stringResource(R.string.carluz_finance_couple)) })
        }
        Box(Modifier.weight(1f)) {
            if (couple) Text(stringResource(R.string.carluz_finance_couple_pending), Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            else GoogleDriveEntry(account, generation, false, bottom, onGoogle, finance = true) {
                Text(stringResource(R.string.carluz_finance_connect), Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun FinancePersonalPane(
    account: String, owner: GoogleOwner, bottom: Dp, access: VerifiedGoogleAccess?,
    online: Boolean, onGoogle: () -> Unit, isCurrent: suspend (GoogleOwner) -> Boolean,
) {
    val context = LocalContext.current.applicationContext
    val journal = remember(account, owner.subject) { EncryptedDriveJournal(context, account, owner.subject, finance = true) }
    val sync = remember(journal) { DriveSync(journal) }
    val scope = rememberCoroutineScope()
    val guard by rememberUpdatedState(isCurrent)
    var records by remember(journal) { mutableStateOf<List<DriveRecord>?>(null) }
    var busy by remember(journal) { mutableStateOf(false) }
    var error by remember(journal) { mutableStateOf(false) }
    var editing by remember(journal) { mutableStateOf(false) }
    var month by remember(journal) { mutableStateOf(YearMonth.now()) }
    val uiLocale = context.resources.configuration.locales[0] ?: Locale.getDefault()
    val money = remember(uiLocale) { NumberFormat.getCurrencyInstance(uiLocale).apply { currency = java.util.Currency.getInstance("BRL") } }
    fun amount(value: Long) = money.format(BigDecimal.valueOf(value, 2))

    suspend fun checkAccount() { check(guard(owner)) }
    suspend fun read() = withContext(Dispatchers.IO) { checkAccount(); journal.records().also {
        if (it.any { r -> r.op.kind != "financeEntry" }) throw DriveIntegrityException()
    } }
    suspend fun push() {
        if (access == null || !online || busy) return
        busy = true
        try {
            check(access.owner.subject == owner.subject)
            withContext(Dispatchers.IO) {
                sync.sync(GoogleDriveTransport(access.token, finance = true), ::checkAccount)
            }
            records = read()
            error = false
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
        finally { busy = false }
    }
    LaunchedEffect(journal, access, online) {
        try { records = read() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
        if (access != null && online) {
            while (true) {
                if (!editing) push()
                delay(30_000L)
            }
        }
    }

    val monthKey = month.toString()
    val values = records.orEmpty().filter { it.op.data?.get("day")?.toString()?.startsWith(monthKey) == true }
        .sortedByDescending { it.op.data?.get("day")?.toString() }
    val income = values.filter { it.op.data?.get("direction") == "income" }.sumOf { it.op.data?.get("cents").toString().toLong() }
    val expense = values.filter { it.op.data?.get("direction") == "expense" }.sumOf { it.op.data?.get("cents").toString().toLong() }
    val pending = records.orEmpty().any { it.pending }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = bottom + 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { month = month.minusMonths(1) }) { Text(stringResource(R.string.carluz_finance_previous)) }
                    Text(month.format(DateTimeFormatter.ofPattern("MMM yyyy", uiLocale)), color = MaterialTheme.colorScheme.onSurface)
                    TextButton(onClick = { month = month.plusMonths(1) }) { Text(stringResource(R.string.carluz_finance_next)) }
                }
            }
            item {
                ElevatedCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.carluz_finance_balance, amount(income - expense)), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.carluz_finance_totals, amount(income), amount(expense)))
                    }
                }
            }
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (error || (access == null && online)) item {
                TextButton(onClick = onGoogle) { Text(stringResource(R.string.carluz_finance_retry)) }
            } else if (pending) item {
                Text(stringResource(R.string.carluz_finance_waiting), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (values.isEmpty() && records != null) item {
                Text(stringResource(R.string.carluz_finance_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(values, key = { it.op.opId }) { record ->
                val data = requireNotNull(record.op.data)
                ListItem(headlineContent = { Text(data.getValue("title").toString()) },
                    supportingContent = { Text(data.getValue("day").toString()) },
                    trailingContent = {
                        val sign = if (data["direction"] == "income") "+" else "−"
                        Text(sign + amount(data.getValue("cents").toString().toLong()))
                    })
            }
        }
        if (records != null && !busy) Box(Modifier.align(Alignment.BottomEnd).cajuzFabInset(bottom)) {
            CajuzFab(onClick = { editing = true }) { Icon(Icons.Rounded.Add, stringResource(R.string.carluz_finance_add)) }
        }
    }
    if (editing) {
        var title by remember { mutableStateOf("") }
        var value by remember { mutableStateOf("") }
        var day by remember { mutableStateOf(LocalDate.now().toString()) }
        var isIncome by remember { mutableStateOf(false) }
        val cents = financeCents(value)
        AlertDialog(
            onDismissRequest = { if (!busy) editing = false },
            title = { Text(stringResource(R.string.carluz_finance_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!isIncome, { isIncome = false }, { Text(stringResource(R.string.carluz_finance_expense)) })
                        FilterChip(isIncome, { isIncome = true }, { Text(stringResource(R.string.carluz_finance_income)) })
                    }
                    OutlinedTextField(title, { title = it.take(200) }, singleLine = true, label = { Text(stringResource(R.string.carluz_finance_title)) })
                    OutlinedTextField(value, { value = it.take(13) }, singleLine = true, label = { Text(stringResource(R.string.carluz_finance_amount)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(day, { day = it.take(10) }, singleLine = true, label = { Text(stringResource(R.string.carluz_finance_day)) })
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && title.isNotBlank() && cents != null && parseFinanceDate(day) != null, onClick = {
                    val amount = cents ?: return@TextButton
                    scope.launch {
                        if (busy) return@launch
                        busy = true
                        try {
                            withContext(Dispatchers.IO) {
                                checkAccount()
                                sync.enqueue(DriveOp.create("financeEntry", data = mapOf("title" to title.trim(),
                                    "day" to day, "direction" to if (isIncome) "income" else "expense", "cents" to amount.toString())))
                            }
                            records = read()
                            month = YearMonth.from(requireNotNull(parseFinanceDate(day)))
                            editing = false
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { error = true }
                        finally { busy = false }
                        if (!editing) push()
                    }
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { editing = false }, enabled = !busy) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}
