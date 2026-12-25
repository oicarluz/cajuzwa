package com.wa.beastclient.domain.google

import java.time.LocalDate
import java.time.YearMonth

internal val financeWalletKinds = setOf("financeBank", "financePocket", "financeCard", "financeWalletEntry")
internal enum class FinanceWallet(val wire: String) { PERSONAL("personal"), COUPLE("couple"), COMPANY("company") }

/** Optional presentation metadata; older Web clients retain it in operation ancestry. */
internal enum class FinanceBrand(val wire:String,val label:String,val short:String,val color:Long,val card:Boolean=false) {
    NONE("none","—","",0xFF58656E),
    NU("nu","Nubank","nu",0xFF820AD1),
    BB("bb","Banco do Brasil","BB",0xFFF9DD16),
    CAIXA("caixa","Caixa","CAIXA",0xFF005CA9),
    MERCADO_PAGO("mercado-pago","Mercado Pago","MP",0xFF009EE3),
    ELO("elo","Elo","elo",0xFF141414,true),
    MASTERCARD("mastercard","Mastercard","",0xFF141414,true),
    VISA("visa","Visa","VISA",0xFF1434CB,true);
    companion object {
        fun options(kind:String)=entries.filter{it==NONE||(kind=="financeCard"&&it.card)||(kind=="financeBank"&&!it.card)}
        fun from(kind:String,wire:String?)=options(kind).firstOrNull{it.wire==wire}
        fun infer(kind:String,title:String):FinanceBrand {
            val n=title.lowercase(java.util.Locale.ROOT).replace(Regex("[^a-z0-9]+")," ")
            val words=n.trim().split(" ")
            return when(kind){
                "financeBank"->when{
                    "nubank" in words||"nu" in words->NU
                    "bb" in words||"banco do brasil" in n->BB
                    "caixa" in words||"cef" in words->CAIXA
                    "mercado pago" in n||"mercadopago" in words->MERCADO_PAGO
                    else->NONE
                }
                "financeCard"->when{
                    "visa" in words->VISA
                    "master" in words||"mastercard" in words->MASTERCARD
                    "elo" in words->ELO
                    else->NONE
                }
                else->NONE
            }
        }
    }
}
internal fun financeBrand(item:FinanceItem,records:List<DriveRecord>):FinanceBrand =
    FinanceBrand.from(item.kind,financeHistoryMetadata(records,item.op,"financeBrand") as? String)
        ?: FinanceBrand.infer(item.kind,item.title)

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
    require(op.kind in financeWalletKinds)
    if(op.deleted){
        val current=driveHeads(records.map{it.op}).firstOrNull{it.first().entityId==op.entityId&&it.first().kind==op.kind}?.singleOrNull()
        if(op.kind!="financeWalletEntry"||current==null||current.deleted||op.parents!=listOf(current.opId)||current.data?.get("wallet")=="couple")throw DriveIntegrityException()
        return
    }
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
