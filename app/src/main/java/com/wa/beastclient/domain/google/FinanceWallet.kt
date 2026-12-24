package com.wa.beastclient.domain.google

import java.time.LocalDate
import java.time.YearMonth

internal val financeWalletKinds = setOf("financeBank", "financePocket", "financeCard", "financeWalletEntry")
internal enum class FinanceWallet(val wire: String) { PERSONAL("personal"), COUPLE("couple"), COMPANY("company") }

internal fun financeWalletField(key: String, raw: Any?): String {
    val s = raw as? String ?: throw DriveIntegrityException()
    val id = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
    val valid = when (key) {
        "wallet" -> FinanceWallet.entries.any { it.wire == s }
        "title" -> s.isNotBlank() && s == s.trim() && s.length <= 200
        "color" -> s.matches(Regex("#[0-9A-F]{6}"))
        "bankId" -> id.matches(s)
        "target" -> s.isEmpty() || id.matches(s)
        "opening" -> s.matches(Regex("-?(0|[1-9][0-9]{0,10})"))
        "limit" -> s.matches(Regex("(0|[1-9][0-9]{0,10})"))
        "cents" -> s.matches(Regex("[1-9][0-9]{0,10}"))
        "closing", "due" -> s.toIntOrNull()?.let { it in 1..31 && it.toString() == s } == true
        "day" -> parseFinanceDate(s) != null
        "direction" -> s in setOf("income", "expense")
        else -> false
    }
    if (!valid) throw DriveIntegrityException()
    return s
}

internal fun financeOpeningCents(input: String): Long? {
    val trimmed = input.trim()
    if (!trimmed.matches(Regex("-?[0-9]{1,9}(?:[,.][0-9]{1,2})?"))) return null
    return trimmed.replace(',', '.').toBigDecimal().movePointRight(2).longValueExact()
}

internal data class FinanceItem(val op: DriveOp) {
    val id get() = op.entityId
    val kind get() = op.kind
    val wallet get() = FinanceWallet.entries.first { it.wire == field("wallet") }
    val title get() = field("title")
    fun field(key: String): String = op.data?.get(key)?.toString().orEmpty()
    fun number(key: String): Long = field(key).toLongOrNull() ?: 0L
    val signedCents get() = number("cents") * if (field("direction") == "income") 1 else -1
}

internal fun financeItems(records: List<DriveRecord>): List<FinanceItem> =
    driveHeads(records.map { it.op }).mapNotNull { heads ->
        heads.singleOrNull()?.takeUnless { it.deleted }?.let(::FinanceItem)
    }

internal fun financeHasConflicts(records: List<DriveRecord>): Boolean =
    driveHeads(records.map { it.op }).any { it.size > 1 }

/** Short months clamp day 29–31 to the last calendar day. An invoice is identified by its closing month. */
internal fun financeCycleDate(month: YearMonth, day: Int): LocalDate =
    month.atDay(day.coerceIn(1, month.lengthOfMonth()))

internal fun financeInvoiceMonth(date: LocalDate, closing: Int): YearMonth {
    val month = YearMonth.from(date)
    return if (date.isAfter(financeCycleDate(month, closing))) month.plusMonths(1) else month
}

internal fun financeDueDate(month: YearMonth, closing: Int, due: Int): LocalDate =
    financeCycleDate(if (due <= closing) month.plusMonths(1) else month, due)

internal fun financeTargetBalance(target: FinanceItem, entries: List<FinanceItem>): Long =
    target.number("opening") + entries.filter {
        it.kind == "financeWalletEntry" && it.wallet == target.wallet && it.field("target") == target.id
    }.sumOf { it.signedCents }

/** Preserve the editor's revision and reject cross-wallet bank/entry links. */
internal fun validateFinanceEdit(records: List<DriveRecord>, op: DriveOp) {
    require(op.kind in financeWalletKinds && !op.deleted)
    val heads = driveHeads(records.map { it.op }).firstOrNull { it.first().entityId == op.entityId && it.first().kind == op.kind }
    if (heads == null && op.parents.isNotEmpty() || heads != null &&
        (heads.size != 1 || heads.single().deleted || op.parents != listOf(heads.single().opId) ||
            heads.single().data?.get("wallet") != op.data?.get("wallet"))) throw DriveIntegrityException()
    val item = FinanceItem(op)
    val items = financeItems(records)
    val current=heads?.singleOrNull()
    val linked=when(item.kind){"financePocket","financeCard"->item.field("bankId");"financeWalletEntry"->item.field("target");else->""}
    val former=when(item.kind){"financePocket","financeCard"->current?.data?.get("bankId");"financeWalletEntry"->current?.data?.get("target");else->null}
    if(linked.isNotEmpty()&&linked!=former&&items.any{it.id==linked&&archivedFinance(it,records,items)})throw DriveIntegrityException()
    if (item.kind in setOf("financePocket", "financeCard") &&
        items.none { it.id == item.field("bankId") && it.kind == "financeBank" && it.wallet == item.wallet }) throw DriveIntegrityException()
    if (item.kind == "financeWalletEntry" && item.field("target").isNotEmpty() &&
        items.none { it.id == item.field("target") && it.kind in setOf("financeBank", "financePocket", "financeCard") && it.wallet == item.wallet }) throw DriveIntegrityException()
}

/** Cash excludes unfunded card authorizations and records without a known cash account. */
internal data class FinanceCashBook(val currentBankBalance: Long, val income: Long, val expense: Long)

internal fun financeCashBook(
    banks: List<FinanceItem>, pockets: List<FinanceItem>, entries: List<FinanceItem>,
    today: LocalDate, period: YearMonth,
): FinanceCashBook {
    val cashTargets = (banks + pockets).map { it.id }.toSet()
    val bankTargets = banks.map { it.id }.toSet()
    var balance = banks.sumOf { it.number("opening") }
    var income = 0L
    var expense = 0L
    for (entry in entries) {
        val target = entry.field("target")
        if (entry.kind != "financeWalletEntry" || target !in cashTargets) continue
        val date = parseFinanceDate(entry.field("day")) ?: continue
        if (date > today) continue
        val amount = entry.signedCents
        if (target in bankTargets) balance += amount
        if (YearMonth.from(date) == period) {
            if (amount > 0) income += amount else expense -= amount
        }
    }
    return FinanceCashBook(balance, income, expense)
}
