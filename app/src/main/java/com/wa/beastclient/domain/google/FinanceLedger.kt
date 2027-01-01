package com.wa.beastclient.domain.google

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

internal val financeLedgerShapes = mapOf(
    "financeTransfer" to listOf("from", "to", "day", "cents", "title"),
    "financePayment" to listOf("bankId", "cardId", "cycle", "day", "cents", "title"),
    "financeInstallment" to listOf("cardId", "day", "firstCycle", "count", "cents", "title", "category"),
    "financeRecurring" to listOf("target", "start", "end", "frequency", "direction", "cents", "title", "category"),
    "financeConfirmation" to listOf("templateId", "occurrence", "target", "day", "direction", "cents", "title", "category"),
)
internal val financeLedgerKinds = financeLedgerShapes.keys
internal val financeCategoryKinds = setOf("financeCategoryCatalog")
internal val financeDefaultCategories = listOf("Alimentação", "Moradia", "Transporte", "Saúde", "Educação", "Lazer", "Compras", "Serviços", "Impostos", "Investimentos", "Salário", "Outras receitas", "Outros")
private val ledgerId = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
private val ledgerCycle = Regex("20[0-9]{2}-(0[1-9]|1[0-2])")
internal fun validFinanceCategory(v: String) = v.length in 1..80 && trimDriveTripField(v) == v
internal fun financeLedgerField(key: String, raw: Any?): String {
    val v = raw as? String ?: throw DriveIntegrityException()
    val valid = when (key) {
        "from", "to", "bankId", "cardId", "target", "templateId" -> ledgerId.matches(v)
        "day", "start", "occurrence" -> parseFinanceDate(v) != null
        "end" -> v.isEmpty() || parseFinanceDate(v) != null
        "cycle", "firstCycle" -> ledgerCycle.matches(v)
        "count" -> v.toIntOrNull()?.let { it in 2..120 && it.toString() == v } == true
        "frequency" -> v in setOf("weekly", "monthly", "yearly")
        "category", "name", "label" -> validFinanceCategory(v)
        "archived" -> v in setOf("yes", "no")
        "wallet" -> v in setOf("personal", "company")
        "title", "cents", "direction" -> runCatching { financeWalletField(key, v); true }.getOrDefault(false)
        else -> false
    }
    if (!valid) throw DriveIntegrityException()
    return v
}
internal fun requireFinanceLedger(kind: String, data: Map<String, Any>) {
    val shape = financeLedgerShapes[kind] ?: throw DriveIntegrityException()
    if (data.keys != shape.toSet()) throw DriveIntegrityException()
    for ((k,v) in data) financeLedgerField(k,v)
    fun s(k: String) = data.getValue(k).toString()
    val ok = when (kind) {
        "financeTransfer" -> s("from") != s("to")
        "financeInstallment" -> {
            val first = YearMonth.parse(s("firstCycle"))
            val acquired = YearMonth.from(LocalDate.parse(s("day")))
            s("cents").toLong() >= s("count").toInt() &&
                first in acquired..acquired.plusMonths(1) &&
                first.plusMonths(s("count").toLong()-1) <= YearMonth.of(2099,12)
        }
        "financeRecurring" -> s("end").isEmpty() || s("end") >= s("start")
        else -> true
    }
    if (!ok) throw DriveIntegrityException()
}
private fun DriveOp.field(key: String) = data?.get(key)?.toString().orEmpty()
private fun DriveOp.cents() = field("cents").toLong()
internal fun financeHistoryMetadata(records: List<DriveRecord>, op: DriveOp, key: String): Any? {
    val indexed = records.associateBy { it.op.opId }
    var layer = listOf(op)
    val seen = mutableSetOf<String>()
    while (layer.isNotEmpty()) {
        val values = layer.mapNotNull { it.json().opt(key)?.takeUnless { x -> x == org.json.JSONObject.NULL } }.distinct()
        if (values.isNotEmpty()) return values.singleOrNull()
        layer = layer.filter { seen.add(it.opId) }.flatMap { x -> x.parents.mapNotNull { indexed[it]?.op?.takeIf { p -> p.entityId == op.entityId && p.kind == op.kind } } }
    }
    return null
}
internal fun archivedFinance(item: FinanceItem, records: List<DriveRecord>, items: List<FinanceItem>): Boolean =
    financeHistoryMetadata(records, item.op, "financeArchived") == true ||
        items.any { it.kind == "financeBank" && it.id == item.field("bankId") && financeHistoryMetadata(records, it.op, "financeArchived") == true }
internal fun financeGoal(item: FinanceItem, records: List<DriveRecord>): Long =
    financeHistoryMetadata(records,item.op,"financeGoal")?.toString()?.toLongOrNull() ?: 0L
internal data class FinanceCategoryItem(val name: String, val label: String, val archived: Boolean, val source: DriveOp? = null)
internal fun financeCategories(records: List<DriveRecord>, entries: List<FinancePosting>, wallet: FinanceWallet): List<FinanceCategoryItem> {
    val map = linkedMapOf<String,FinanceCategoryItem>()
    (financeDefaultCategories + entries.filter { !it.transfer && !it.payment }.mapNotNull { it.category }).distinct().forEach { map[it] = FinanceCategoryItem(it,it,false) }
    val ops = driveHeads(records.map { it.op }).mapNotNull { it.singleOrNull()?.takeUnless { op -> op.deleted } }
    fun apply(owner: String) = ops.filter { it.field("wallet") == owner }.forEach { op ->
        map[op.field("name")] = FinanceCategoryItem(op.field("name"),op.field("label"),op.field("archived") == "yes",op)
    }
    apply("personal")
    if (wallet == FinanceWallet.COMPANY) apply("company")
    return map.values.sortedBy { it.label.lowercase(java.util.Locale("pt","BR")) }
}
internal data class FinancePosting(
    val key: String, val target: String, val day: LocalDate, val signed: Long, val title: String,
    val category: String?, val wallet: FinanceWallet?, val source: DriveOp,
    val transfer: Boolean = false, val payment: Boolean = false, val pairedTarget: String? = null,
    val cycle: YearMonth? = null, val acquired: LocalDate = day, val recurring: Boolean = false, val passportPending:Boolean=false,
)
internal data class FinanceLedgerView(
    val accounts: List<FinanceItem>, val postings: List<FinancePosting>, val operations: List<DriveOp>,
    val recurring: List<DriveOp>, val confirmations: List<DriveOp>, val divergent: List<List<DriveOp>>,
    val incomplete: Boolean,
) {
    val banks get() = accounts.filter { it.kind == "financeBank" }
    val pockets get() = accounts.filter { it.kind == "financePocket" }
    val cards get() = accounts.filter { it.kind == "financeCard" }
    val blocked get() = incomplete || divergent.isNotEmpty()
}
private fun ledgerHasIncomplete(records: List<DriveRecord>): Boolean {
    val ids = records.map { it.op.opId }.toSet()
    return records.any { r -> r.op.parents.any { it !in ids } } ||
        driveHeads(records.map { it.op }).any { it.size != 1 }
}
internal fun financeOccurrenceDays(op: DriveOp, month: YearMonth): List<LocalDate> {
    val start = LocalDate.parse(op.field("start"))
    val end = op.field("end").takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
    val first = month.atDay(1); val last = month.atEndOfMonth()
    if (start > last || end != null && end < first) return emptyList()
    fun inside(day: LocalDate) = day in first..last && day >= start && (end == null || day <= end)
    if (op.field("frequency") == "weekly") {
        val gap = ((ChronoUnit.DAYS.between(start,first).coerceAtLeast(0)+6)/7)
        return generateSequence(start.plusWeeks(gap)) { it.plusWeeks(1) }.takeWhile { it <= last }.filter(::inside).toList()
    }
    if (op.field("frequency") == "yearly" && month.monthValue != start.monthValue) return emptyList()
    return listOf(financeCycleDate(month,start.dayOfMonth)).filter(::inside)
}
internal fun confirmationKey(op: DriveOp) = op.field("templateId")+"|"+op.field("occurrence")
internal fun projectFinanceLedger(base: List<DriveRecord>, journal: List<DriveRecord>): FinanceLedgerView {
    val items = financeItems(base).filter { it.wallet != FinanceWallet.COUPLE }
    val rawAccounts = items.filter { it.kind != "financeWalletEntry" }
    val banks=rawAccounts.filter{it.kind=="financeBank"}.associateBy{it.id}
    val accounts=rawAccounts.filter{it.kind=="financeBank"||banks[it.field("bankId")]?.wallet==it.wallet}
    val byId = accounts.associateBy { it.id }
    var incomplete = accounts.size!=rawAccounts.size || ledgerHasIncomplete(base) || ledgerHasIncomplete(journal)
    val ops = driveHeads(journal.map { it.op }).mapNotNull { it.singleOrNull()?.takeUnless { o -> o.deleted } }
    val rows = mutableListOf<FinancePosting>()
    for (e in items.filter { it.kind == "financeWalletEntry" }) {
        val target=e.field("target")
        if(target.isNotEmpty()&&byId[target]?.wallet!=e.wallet){incomplete=true;continue}
        val day = LocalDate.parse(e.field("day"))
        val providerCycle=if(byId[target]?.kind=="financeCard")
            (financeHistoryMetadata(base,e.op,"financePassportCycle") as? String)?.let(YearMonth::parse) else null
        val providerPending=financeHistoryMetadata(base,e.op,"financePassportStatus")=="PENDING"
        rows.add(FinancePosting(e.id,e.field("target"),day,e.signedCents,e.title,financeHistoryMetadata(base,e.op,"financeCategory") as? String,e.wallet,e.op,cycle=providerCycle,passportPending=providerPending))
    }
    fun add(op: DriveOp, target: String, day: LocalDate, signed: Long, title: String, category: String?,
            suffix: String = target, transfer: Boolean = false, payment: Boolean = false, paired: String? = null,
            cycle: YearMonth? = null, acquired: LocalDate = day, recurring: Boolean = false) {
        val account = byId[target]
        if (account == null) { incomplete = true; return }
        rows.add(FinancePosting(op.entityId+":"+suffix,target,day,signed,title,category,account.wallet,op,transfer,payment,paired,cycle,acquired,recurring))
    }
    val recurring = ops.filter { it.kind == "financeRecurring" }
    val confirmationGroups = ops.filter { it.kind == "financeConfirmation" }.groupBy(::confirmationKey)
    val divergent = confirmationGroups.values.filter { group -> group.map { it.data }.distinct().size > 1 }
    val confirmations = confirmationGroups.values.filter { group -> group.map { it.data }.distinct().size == 1 }.map { group -> group.minBy { it.entityId } }
    for (op in ops) when (op.kind) {
        "financeTransfer" -> {
            val from = op.field("from"); val to = op.field("to"); val day = LocalDate.parse(op.field("day"))
            if (byId[from]?.kind !in setOf("financeBank","financePocket") || byId[to]?.kind !in setOf("financeBank","financePocket")) incomplete = true
            else {
                add(op,from,day,-op.cents(),op.field("title"),"Transferência",transfer=true,paired=to)
                add(op,to,day,op.cents(),op.field("title"),"Transferência",transfer=true,paired=from)
            }
        }
        "financePayment" -> {
            if (byId[op.field("bankId")]?.kind != "financeBank" || byId[op.field("cardId")]?.kind != "financeCard") incomplete=true
            else add(op,op.field("bankId"),LocalDate.parse(op.field("day")),-op.cents(),op.field("title"),"Pagamento de fatura",payment=true)
        }
        "financeInstallment" -> {
            val card = op.field("cardId"); val day = LocalDate.parse(op.field("day")); val n = op.field("count").toInt()
            if (byId[card]?.kind != "financeCard") incomplete=true
            else for (i in 0 until n) {
                val date = if (i == 0) day else financeCycleDate(YearMonth.from(day).plusMonths(i.toLong()),day.dayOfMonth)
                val amount = op.cents()/n + (if (i < op.cents()%n) 1 else 0)
                add(op,card,date,-amount,op.field("title")+" · ${i+1}/$n",op.field("category"),i.toString(),cycle=YearMonth.parse(op.field("firstCycle")).plusMonths(i.toLong()),acquired=day)
            }
        }
    }
    for (op in confirmations) {
        val template = recurring.firstOrNull { it.entityId == op.field("templateId") }
        val date = LocalDate.parse(op.field("occurrence"))
        if (template == null || date !in financeOccurrenceDays(template,YearMonth.from(date)) ||
            listOf("target","direction","cents","title","category").any { op.field(it) != template.field(it) }) incomplete=true
        else add(op,op.field("target"),LocalDate.parse(op.field("day")),op.cents()*(if (op.field("direction")=="income") 1 else -1),op.field("title"),op.field("category"),recurring=true)
    }
    return FinanceLedgerView(accounts,rows,ops,recurring,confirmations,divergent,incomplete)
}
internal fun ledgerBalance(account: FinanceItem, view: FinanceLedgerView, today: LocalDate): Long =
    account.number("opening") + view.postings.filter { it.target == account.id && it.day <= today && it.wallet == account.wallet }.sumOf { it.signed }
internal fun ledgerCashBook(view: FinanceLedgerView, today: LocalDate, month: YearMonth): FinanceCashBook {
    val targets=(view.banks+view.pockets).map { it.id }.toSet()
    val movements=view.postings.filter { it.target in targets && !it.transfer && it.day <= today && YearMonth.from(it.day)==month }
    return FinanceCashBook(view.banks.sumOf { ledgerBalance(it,view,today) },
        movements.filter { it.signed>0 }.sumOf { it.signed }, -movements.filter { it.signed<0 }.sumOf { it.signed })
}
internal fun ledgerCycleOf(posting: FinancePosting, card: FinanceItem): YearMonth =
    posting.cycle ?: financeInvoiceMonth(posting.day,card.number("closing").toInt())
internal data class FinanceLedgerInvoice(val purchases: List<FinancePosting>, val payments: List<DriveOp>, val total: Long,
    val paid: Long, val close: LocalDate, val due: LocalDate, val status: String) { val remaining get()=total-paid }
internal fun ledgerInvoice(view: FinanceLedgerView, card: FinanceItem, cycle: YearMonth, today: LocalDate, omit: String? = null): FinanceLedgerInvoice {
    val purchases=view.postings.filter { it.target==card.id && !it.transfer && !it.payment && ledgerCycleOf(it,card)==cycle && it.acquired<=today }
    val total=-purchases.sumOf { it.signed }
    val payments=view.operations.filter { it.kind=="financePayment" && it.entityId!=omit && it.field("cardId")==card.id && it.field("cycle")==cycle.toString() && LocalDate.parse(it.field("day"))<=today }
    val paid=payments.sumOf { it.cents() };val rest=total-paid
    val close=financeCycleDate(cycle,card.number("closing").toInt());val due=financeDueDate(cycle,card.number("closing").toInt(),card.number("due").toInt())
    val status=when { rest<0->"credit";total>0 && rest==0L->"paid";rest>0 && today>due->"overdue";rest>0 && paid>0->"partial";today>close->"closed";else->"open" }
    return FinanceLedgerInvoice(purchases,payments,total,paid,close,due,status)
}
internal fun ledgerAvailable(view: FinanceLedgerView, card: FinanceItem, today: LocalDate): Long {
    val cycles=(view.postings.filter { it.target==card.id && it.acquired<=today }.map { ledgerCycleOf(it,card) }+
        view.operations.filter { it.kind=="financePayment" && it.field("cardId")==card.id && LocalDate.parse(it.field("day"))<=today }.map { YearMonth.parse(it.field("cycle")) }).distinct()
    return card.number("limit")-cycles.sumOf { ledgerInvoice(view,card,it,today).remaining.coerceAtLeast(0) }
}
internal fun validateFinanceLedgerEdit(base: List<DriveRecord>, records: List<DriveRecord>, op: DriveOp, today: LocalDate): List<DriveOp> {
    val view=projectFinanceLedger(base,records)
    if (view.incomplete || (view.divergent.isNotEmpty() && op.kind!="financeConfirmation")) throw DriveIntegrityException()
    val current=view.operations.firstOrNull { it.entityId==op.entityId && it.kind==op.kind }
    if ((current==null && op.parents.isNotEmpty()) || (current!=null && op.parents!=listOf(current.opId)) || (op.deleted && current==null)) throw DriveIntegrityException()
    fun f(k:String)=op.field(k)
    fun allowed(id:String,kinds:Set<String>,former:String?=null)=view.accounts.any { it.id==id && it.kind in kinds && (!archivedFinance(it,base,view.accounts)||it.id==former) }
    val cash=setOf("financeBank","financePocket");val card=setOf("financeCard")
    if(!op.deleted){
        requireFinanceLedger(op.kind,op.data?:throw DriveIntegrityException())
        if(op.kind!="financeRecurring" && LocalDate.parse(f("day"))>today)throw DriveIntegrityException()
        when(op.kind){
            "financeTransfer"->if(!allowed(f("from"),cash,current?.field("from"))||!allowed(f("to"),cash,current?.field("to")))throw DriveIntegrityException()
            "financePayment"->{
                if(!allowed(f("bankId"),setOf("financeBank"),current?.field("bankId")))throw DriveIntegrityException()
                val c=view.cards.firstOrNull{it.id==f("cardId")}?:throw DriveIntegrityException()
                if(op.cents()>ledgerInvoice(view,c,YearMonth.parse(f("cycle")),today,current?.entityId).remaining.coerceAtLeast(0))throw DriveIntegrityException()
            }
            "financeInstallment"->{
                if(!allowed(f("cardId"),card,current?.field("cardId")))throw DriveIntegrityException()
                val c=view.cards.first{it.id==f("cardId")}
                if((current==null||current.field("cardId")!=f("cardId")||current.field("day")!=f("day"))&&YearMonth.parse(f("firstCycle"))!=financeInvoiceMonth(LocalDate.parse(f("day")),c.number("closing").toInt()))throw DriveIntegrityException()
            }
            "financeRecurring"->{
                if(!allowed(f("target"),cash+card,current?.field("target")))throw DriveIntegrityException()
                if(current!=null&&(listOf("target","start","frequency","direction","cents","title","category").any{current.field(it)!=f(it)}||f("end").isEmpty()||LocalDate.parse(f("end"))<today||(current.field("end").isNotEmpty()&&f("end")>current.field("end"))))throw DriveIntegrityException()
            }
            "financeConfirmation"->{
                if(!allowed(f("target"),cash+card,current?.field("target"))||LocalDate.parse(f("occurrence"))>today)throw DriveIntegrityException()
                val t=view.recurring.firstOrNull{it.entityId==f("templateId")}?:throw DriveIntegrityException()
                val date=LocalDate.parse(f("occurrence"))
                if(date !in financeOccurrenceDays(t,YearMonth.from(date)) || listOf("target","direction","cents","title","category").any{t.field(it)!=f(it)}||
                    view.operations.any{it.kind==op.kind && it.entityId!=current?.entityId && confirmationKey(it)==confirmationKey(op)})throw DriveIntegrityException()
            }
        }
    }
    if(current!=null&&op.kind=="financeInstallment"){
        val structural=op.deleted||listOf("cardId","day","firstCycle","count","cents").any{current.field(it)!=f(it)}
        fun affected(source:DriveOp):Set<Pair<String,String>> = (0 until source.field("count").toInt()).map { i->source.field("cardId") to YearMonth.parse(source.field("firstCycle")).plusMonths(i.toLong()).toString() }.toSet()
        val cycles=affected(current)+(if(op.deleted)emptySet() else affected(op))
        if(structural&&view.operations.any{it.kind=="financePayment"&&(it.field("cardId") to it.field("cycle")) in cycles})throw DriveIntegrityException()
    }
    if(current!=null&&op.kind=="financeRecurring"&&op.deleted&&(LocalDate.parse(current.field("start"))<=today||view.confirmations.any{it.field("templateId")==current.entityId}))throw DriveIntegrityException()
    if(current!=null&&op.deleted&&op.kind=="financeConfirmation")return view.operations.filter { it.kind==op.kind&&confirmationKey(it)==confirmationKey(current)&&it.data==current.data }.map{if(it.entityId==current.entityId)op else DriveOp.create(op.kind,it.entityId,listOf(it.opId),data=null)}
    return listOf(op)
}

internal fun financeTagKey(tag:String) = java.text.Normalizer.normalize(tag, java.text.Normalizer.Form.NFKC).trim().lowercase(java.util.Locale("pt","BR"))
internal fun validFinanceTags(tags:List<String>) = tags.size<=20 && tags.all { it.isNotEmpty() && it.length<=60 && it.trim()==it && it.none { ch->ch.code<32 || ch==',' || ch==';' } } && tags.distinctBy(::financeTagKey).size==tags.size
internal fun parseFinanceTags(text:String):List<String>? = text.split(',', ';').map{it.trim()}.filter{it.isNotEmpty()}.distinctBy(::financeTagKey).takeIf(::validFinanceTags)
internal fun inheritedFinanceTags(op:DriveOp, records:List<DriveRecord>):List<String>? {
    val indexed=records.associateBy { it.op.opId };val seen=mutableSetOf<String>();var layer=listOf(op)
    while(layer.isNotEmpty()){
        val values=layer.mapNotNull { o->o.json().optJSONArray("financeTags")?.let { a->
            (0 until a.length()).map { a.opt(it) as? String }.let { v->if(v.any{it==null})null else v.filterNotNull().takeIf(::validFinanceTags) }
        }}.distinct()
        if(values.isNotEmpty())return values.singleOrNull()
        layer=layer.filter{seen.add(it.opId)}.flatMap{it.parents.mapNotNull{p->indexed[p]?.op?.takeIf{parent->parent.entityId==op.entityId&&parent.kind==op.kind}}}
    }
    return null
}
internal fun displayedFinanceCycle(card:FinanceItem, month:YearMonth,today:LocalDate):YearMonth =
    if(month==YearMonth.from(today)) financeInvoiceMonth(today,card.number("closing").toInt()) else month
internal fun nextFinanceOccurrence(op:DriveOp,month:YearMonth,confirmed:Set<String>):LocalDate? {
    var cursor=maxOf(month.plusMonths(1),YearMonth.from(LocalDate.parse(op.field("start"))))
    val end=op.field("end").takeIf{it.isNotEmpty()}?.let(LocalDate::parse)
    // At most one month per confirmed occurrence plus thirteen for yearly spacing.
    repeat((confirmed.size+1)*13){
        if(end!=null&&cursor.atDay(1)>end)return null
        financeOccurrenceDays(op,cursor).firstOrNull{op.entityId+"|"+it !in confirmed}?.let{return it}
        cursor=cursor.plusMonths(1)
    }
    return null
}
// Presentation scope only; the original journal retains every archived posting and transfer.
internal fun activeLedgerCashIds(view: FinanceLedgerView, records: List<DriveRecord>): Set<String> =
    (view.banks + view.pockets).filterNot { archivedFinance(it, records, view.accounts) }.map { it.id }.toSet()

internal fun scopedLedgerCashBook(view:FinanceLedgerView,today:LocalDate,month:YearMonth,ids:Set<String>,specific:Boolean=false):FinanceCashBook {
    val movements=view.postings.filter{it.target in ids&&!it.transfer&&it.day<=today&&YearMonth.from(it.day)==month}
    return FinanceCashBook((view.banks+if(specific)view.pockets else emptyList()).filter{it.id in ids}.sumOf{ledgerBalance(it,view,today)},movements.filter{it.signed>0}.sumOf{it.signed},-movements.filter{it.signed<0}.sumOf{it.signed})
}

internal fun financeClosingChangeAllowed(base:List<DriveRecord>, ledger:List<DriveRecord>,op:DriveOp,today:LocalDate):Boolean {
    if(op.kind!="financeCard"||op.deleted)return true
    val view=projectFinanceLedger(base,ledger)
    if(view.blocked)return false
    val old=view.cards.firstOrNull{it.id==op.entityId}?:return true
    val next=FinanceItem(op)
    if(old.number("closing")==next.number("closing"))return true
    val paidCycles=view.operations.filter{it.kind=="financePayment"&&it.field("cardId")==old.id&&LocalDate.parse(it.field("day"))<=today}.map{YearMonth.parse(it.field("cycle"))}.toSet()
    return view.postings.filter{it.target==old.id&&it.cycle==null&&!it.transfer&&!it.payment&&it.acquired<=today}.none{p->ledgerCycleOf(p,old)!=ledgerCycleOf(p,next)&&(ledgerCycleOf(p,old) in paidCycles||ledgerCycleOf(p,next) in paidCycles)}
}
internal fun affectedPaidPurchase(view:FinanceLedgerView,old:FinanceItem?,target:String,day:LocalDate?,today:LocalDate):Boolean{
    val relevant=listOfNotNull(old?.let { e->view.cards.firstOrNull{it.id==e.field("target")}?.let{c->c.id to financeInvoiceMonth(LocalDate.parse(e.field("day")),c.number("closing").toInt()).toString()} },day?.let { date-> view.cards.firstOrNull{it.id==target}?.let{c->c.id to financeInvoiceMonth(date,c.number("closing").toInt()).toString()} }).toSet()
    return view.operations.any{it.kind=="financePayment"&&(it.field("cardId") to it.field("cycle")) in relevant&&LocalDate.parse(it.field("day"))<=today}
}

internal data class FinanceCreditImpact(val cardId:String,val title:String,val cycle:YearMonth,val paid:Long,val remaining:Long)
internal fun financePaidCreditImpacts(view:FinanceLedgerView,old:FinanceItem?,target:String,day:LocalDate?,signed:Long?,today:LocalDate):List<FinanceCreditImpact>{
    if(old==null)return emptyList()
    val current=view.postings.firstOrNull{it.source.kind=="financeWalletEntry"&&it.source.entityId==old.id}?:return emptyList()
    val kept=view.postings.filterNot{it.source.kind=="financeWalletEntry"&&it.source.entityId==old.id}
    val changed=if(day!=null&&signed!=null)listOf(current.copy(target=target,day=day,signed=signed,acquired=day))else emptyList()
    val after=view.copy(postings=kept+changed)
    return view.cards.filter{it.id==current.target||it.id==target}.flatMap{card->
        (listOf(current)+changed).filter{it.target==card.id}.map{ledgerCycleOf(it,card)}.distinct().mapNotNull{cycle->
            val before=ledgerInvoice(view,card,cycle,today);val result=ledgerInvoice(after,card,cycle,today)
            if(result.paid>0&&result.remaining<0&&result.remaining<before.remaining)FinanceCreditImpact(card.id,card.title,cycle,result.paid,result.remaining)else null
        }
    }.sortedWith(compareBy<FinanceCreditImpact>{it.cardId}.thenBy{it.cycle})
}
internal fun financeCreditKey(impacts:List<FinanceCreditImpact>)=impacts.joinToString("|"){"${it.cardId}:${it.cycle}:${it.paid}:${it.remaining}"}

internal data class FinanceResolutionOption(val op:DriveOp,val category:String?=null,val tags:List<String> = emptyList(),val account:String?=null,val reason:String?=null)
internal data class FinanceConflictReview(val kind:String,val entityId:String,val options:List<FinanceResolutionOption> = emptyList(),val token:String="",val reason:String?=null)
internal fun reviewFinanceConflict(records:List<DriveRecord>,kind:String,entityId:String):FinanceConflictReview {
    fun fail(reason:String)=FinanceConflictReview(kind,entityId,reason=reason)
    if(kind !in setOf("financeWalletEntry","financeCategoryCatalog"))return fail("unsafe")
    val history=records.filter{it.op.kind==kind&&it.op.entityId==entityId}
    fun completeHeads(rows:List<DriveRecord>):List<DriveOp>?{
        val ids=rows.map{it.op.opId}.toSet()
        if(rows.isEmpty()||rows.any{r->r.op.parents.any{it !in ids}})return null
        return runCatching{driveHeads(rows.map{it.op}).singleOrNull()}.getOrNull()
    }
    val heads=completeHeads(history)?:return fail("incomplete")
    if(heads.size<2||heads.size>DRIVE_TRAVEL_MERGE_LIMIT)return fail("changed")
    val revisions=history.map{it.op}.filterNot{it.deleted}
    val wallets=revisions.map{it.field("wallet")}.distinct()
    if(wallets.singleOrNull() !in setOf("personal","company"))return fail("unsafe")
    val linked=mutableMapOf<String,String>();val refs=mutableSetOf<String>()
    if(kind=="financeWalletEntry"){
        for(old in revisions){
            val target=old.field("target");if(target.isEmpty())return fail("unsafe")
            val candidates=records.filter{it.op.entityId==target&&it.op.kind in setOf("financeBank","financePocket","financeCard")}
            val account=completeHeads(candidates)?.singleOrNull()?:return fail("unsafe")
            if(account.deleted||account.kind=="financeCard"||account.field("wallet")!=old.field("wallet"))return fail("unsafe")
            refs+=account.opId
            var label=account.field("title")
            if(account.kind=="financePocket"){
                val bank=completeHeads(records.filter{it.op.entityId==account.field("bankId")&&it.op.kind=="financeBank"})?.singleOrNull()?:return fail("unsafe")
                if(bank.deleted||bank.field("wallet")!=old.field("wallet"))return fail("unsafe")
                refs+=bank.opId;label=bank.field("title")+" · "+label
            }
            linked[target]=label
        }
    }else if(revisions.map{it.field("name")}.distinct().size!=1)return fail("unsafe")
    val options=heads.sortedBy{it.opId}.map{op->
        if(op.deleted)FinanceResolutionOption(op,reason=if(kind=="financeCategoryCatalog")"unsafe" else null)
        else if(kind=="financeWalletEntry"){
            val category=financeHistoryMetadata(history,op,"financeCategory") as? String
            val tags=inheritedFinanceTags(op,history).orEmpty()
            FinanceResolutionOption(op,category,tags,linked[op.field("target")],if(category==null&&revisions.any{it.json().optString("financeCategory").let(::validFinanceCategory)})"unsafe" else null)
        }else{
            val duplicate=records.filter{it.op.kind==kind&&it.op.entityId!=entityId}.groupBy{it.op.entityId}.values.any{group->
                val possible=completeHeads(group)?:group.map{it.op}
                possible.any{other->!other.deleted&&other.field("wallet")==op.field("wallet")&&
                    (financeTagKey(other.field("name"))==financeTagKey(op.field("name"))||financeTagKey(other.field("label"))==financeTagKey(op.field("label")))}
            }
            FinanceResolutionOption(op,reason=if(duplicate)"duplicate" else null)
        }
    }
    val token=org.json.JSONArray().apply{
        put(org.json.JSONArray(heads.map{it.opId}.sorted()));put(org.json.JSONArray(refs.sorted()))
        options.forEach{put(org.json.JSONArray(listOf(it.op.opId,it.category,it.tags.joinToString(","),it.account,it.reason)))}
    }.toString()
    return FinanceConflictReview(kind,entityId,options,token)
}
internal fun resolveFinanceConflictOperation(records:List<DriveRecord>,kind:String,entityId:String,chosenId:String,expectedToken:String,confirmDeletion:Boolean):DriveOp {
    val review=reviewFinanceConflict(records,kind,entityId)
    if(review.reason!=null||review.token!=expectedToken)throw DriveIntegrityException()
    val selected=review.options.singleOrNull{it.op.opId==chosenId&&it.reason==null}?:throw DriveIntegrityException()
    if(selected.op.deleted&&!confirmDeletion)throw DriveIntegrityException()
    return DriveOp.create(kind,entityId,review.options.map{it.op.opId}.sorted(),selected.op.data,
        financeCategory=selected.category,financeTags=if(!selected.op.deleted&&kind=="financeWalletEntry")selected.tags else null)
}
