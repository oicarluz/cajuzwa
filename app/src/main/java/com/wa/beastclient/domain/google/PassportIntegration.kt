package com.wa.beastclient.domain.google

import org.json.JSONArray
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

private val keyPattern=Regex("[0-9a-f]{64}")
private val brZone=ZoneId.of("America/Maceio")
private fun passportHash(value:String)=MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray())
    .joinToString(""){"%02x".format(it.toInt() and 255)}
internal fun passportAccountKey(source:PassportAccount)=passportHash("passport-account-v2:${source.itemId}:${source.id}")
internal fun passportFresh(snapshot:PassportSnapshot,source:PassportAccount,now:Instant=Instant.now()):Boolean =
    snapshot.generated.plusSeconds(36*3600)>now && snapshot.connections.singleOrNull{it.id==source.itemId&&it.status=="UPDATED"}
        ?.updatedAt?.let { runCatching{Instant.parse(it).let{stamp->stamp<=now.plusSeconds(300)&&stamp.plusSeconds(48*3600)>now}}.getOrDefault(false) } == true
internal fun passportBinding(records:List<DriveRecord>,target:FinanceItem):String? =
    (financeHistoryMetadata(records,target.op,"financePassportAccountKey") as? String)?.takeIf(keyPattern::matches)
internal fun passportBoundAccount(records:List<DriveRecord>,view:FinanceLedgerView,source:PassportAccount):FinanceItem? =
    view.accounts.filter{passportBinding(records,it)==passportAccountKey(source)}.singleOrNull()
internal fun passportStart(records:List<DriveRecord>,target:FinanceItem):LocalDate?=
    (financeHistoryMetadata(records,target.op,"financePassportStart") as? String)?.let(::parseFinanceDate)
internal fun passportStable(op:DriveOp):DriveOp {
    val canonical=op.json().apply{remove("opId")}.toString()
    return DriveOp.read(op.json().put("opId",UUID.nameUUIDFromBytes(canonical.encodeToByteArray()).toString()))
}
private fun linkAccount(op:DriveOp,key:String,start:LocalDate):DriveOp =
    passportStable(DriveOp.read(op.json().put("financePassportAccountKey",key).put("financePassportStart",start.toString())))
internal data class PassportAdoptRequest(val source:PassportAccount,val snapshot:PassportSnapshot,val existingId:String?,
    val title:String,val bankId:String="",val closing:Int?=null,val due:Int?=null,val start:LocalDate)

/** Adopt an existing account ID instead of duplicating its history. Only create an
 * ordinary finance bank/card when explicitly requested. No raw provider IDs in Drive journal. */
internal fun passportAdopt(base:List<DriveRecord>,view:FinanceLedgerView,request:PassportAdoptRequest,
    now:Instant=Instant.now()):DriveOp {
    require(!view.blocked)
    val a=request.source
    require(request.snapshot.accounts.singleOrNull{it.id==a.id}==a && passportFresh(request.snapshot,a,now))
    require(request.start in request.snapshot.from..request.snapshot.to.plusDays(1))
    val kind=if(a.type=="BANK")"financeBank" else "financeCard"
    val key=passportAccountKey(a)
    val matches=view.accounts.filter{passportBinding(base,it)==key}
    require(matches.size<=1)
    val existing=request.existingId?.let{ id->view.accounts.singleOrNull{it.id==id&&it.kind==kind}?:throw DriveIntegrityException() }
    if(existing!=null){
        require(!archivedFinance(existing,base,view.accounts))
        require(matches.isEmpty()||matches.single().id==existing.id)
        require(passportBinding(base,existing).let{it==null||it==key})
        val previousStart=passportStart(base,existing)
        val start=previousStart?:request.start
        val op=DriveOp.create(kind,existing.id,listOf(existing.op.opId),existing.op.data)
        return linkAccount(op,key,start)
    }
    require(matches.isEmpty())
    val title=request.title.trim().take(200)
    require(title.isNotBlank())
    require(view.accounts.none{it.kind==kind&&!archivedFinance(it,base,view.accounts)&&it.title.equals(title,true)})
    require(if(kind=="financeBank") a.balance!=null else a.limit!=null && a.limit>=0)
    val id=UUID.nameUUIDFromBytes("passport-account-v2:$key".encodeToByteArray()).toString()
    require(base.none{it.op.entityId==id})
    val conn=request.snapshot.connections.single{it.id==a.itemId}
    val brand=FinanceBrand.infer(kind,conn.name+" "+a.name+" "+a.brand)
    val color="#"+(brand.color and 0xffffff).toString(16).padStart(6,'0').uppercase(Locale.ROOT)
    val data=if(kind=="financeBank")mapOf("wallet" to "personal","title" to title,"color" to color,
        "opening" to (a.balance?:0L).toString()) else {
        val bank=view.banks.singleOrNull{it.id==request.bankId&&!archivedFinance(it,base,view.accounts)}?:throw DriveIntegrityException()
        val close=request.closing?:a.closeDate?.dayOfMonth?:throw DriveIntegrityException()
        val due=request.due?:a.dueDate?.dayOfMonth?:throw DriveIntegrityException()
        require(close in 1..31 && due in 1..31)
        mapOf("wallet" to bank.wallet.wire,"title" to title,"bankId" to bank.id,"color" to color,
            "limit" to (a.limit?.coerceAtLeast(0)?:0L).toString(),"closing" to close.toString(),"due" to due.toString())
    }
    return linkAccount(DriveOp.create(kind,id,data=data,financeBrand=brand.wire),key,request.start)
}
private fun normalText(v:String)=java.text.Normalizer.normalize(v,java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"),"").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+")," ").trim()
private fun billText(row:PassportTransaction):Boolean =
    normalText(row.title).let{it.contains("fatura")||it.contains("payment received")||it.contains("pagamento recebido")||it.contains("pagamento cartao")||it.contains("pgto cartao")} ||
        normalText(row.category) in setOf("credit card payment","pagamento de fatura","pagamento cartao de credito")
private fun possibleOwnTransfer(row:PassportTransaction):Boolean =
    normalText(row.title).let{it.contains("entre contas")||it.contains("mesma titularidade")||it.contains("conta propria")||it.contains("transferencia mesma instituicao")} ||
        row.operationType in setOf("TRANSFERENCIA_MESMA_INSTITUICAO","RESGATE_APLIC_FINANCEIRA","APLICACAO_FINANCEIRA") ||
        normalText(row.category) in setOf("same person transfer","transferencia mesma titularidade","transferencia entre contas proprias")
private fun isCardPayment(row:PassportTransaction)=row.direction=="CREDIT"&&(row.operationType=="PAGAMENTO_FATURA"||billText(row))
private fun isCardRefund(row:PassportTransaction)=row.direction=="CREDIT"&&row.operationType in setOf("ESTORNO","CASHBACK")
private fun near(a:LocalDate,b:LocalDate,days:Long=1)=kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(a,b))<=days
private fun comparableId(row:PassportTransaction)=passportRecordId(row)
internal fun passportRequiresSpecialReview(snapshot:PassportSnapshot, row:PassportTransaction):Boolean {
    val source=snapshot.accounts.singleOrNull{it.id==row.accountId}?:return true
    return if(source.type=="BANK") possibleOwnTransfer(row)||billText(row)||row.operationType=="PAGAMENTO_FATURA"||
        snapshot.transactions.any{it.accountId!=row.accountId&&it.status=="POSTED"&&it.signed==-row.signed&&near(it.day,row.day,2)}
    else isCardPayment(row)||row.direction=="CREDIT"&&!isCardRefund(row)
}
internal fun passportAlreadyRecorded(records:List<DriveRecord>,target:String,row:PassportTransaction):Boolean {
    if(passportRecorded(records,target,row))return true
    val h=comparableId(row);val key=passportExternalKey(target,row)
    return records.any{ r-> val list=r.op.json().optJSONArray("financePassportRows");list!=null&&(0 until list.length()).any{list.optString(it)==h||list.optString(it)==key} }
}
private fun pairedMetadata(op:DriveOp, pairs:List<Pair<FinanceItem,PassportTransaction>>,existing:List<String> = emptyList()):DriveOp {
    val refs=(existing+pairs.flatMap{(target,row)->listOf(comparableId(row),passportExternalKey(target.id,row))}).distinct().sorted()
    return passportStable(DriveOp.read(op.json().put("financePassportRows",JSONArray(refs))))
}
internal fun passportCategory(row:PassportTransaction,categories:List<FinanceCategoryItem>):String? {
    val available=categories.filterNot{it.archived}
    val text=normalText(row.category+" "+row.title)
    val mapped=when {
        row.direction=="CREDIT" && (row.operationType=="FOLHA_PAGAMENTO"||text.contains("salary")||text.contains("salario"))->"Salário"
        text.contains("restaurant")||text.contains("food")||(text.contains("grocery")||text.contains("groceries"))||text.contains("supermercado")||text.contains("alimentacao")->"Alimentação"
        text.contains("transport")||text.contains("fuel")||text.contains("gasolina")||text.contains("uber")->"Transporte"
        text.contains("health")||text.contains("pharmacy")||text.contains("farmacia")||text.contains("saude")->"Saúde"
        text.contains("education")||text.contains("educacao")->"Educação"
        text.contains("housing")||text.contains("rent")||text.contains("aluguel")||text.contains("moradia")->"Moradia"
        text.contains("entertainment")||text.contains("lazer")||text.contains("cinema")->"Lazer"
        text.contains("tax")||text.contains("imposto")->"Impostos"
        text.contains("shopping")||text.contains("retail")||text.contains("compras")->"Compras"
        text.contains("investment")||text.contains("investimento")->"Investimentos"
        else->if(row.direction=="CREDIT")"Outras receitas" else "Outros"
    }
    return available.firstOrNull{it.label.equals(row.category,true)||it.name.equals(row.category,true)}?.name
        ?:available.firstOrNull{it.name==mapped||it.label==mapped}?.name
}
internal data class PassportIntegrationPlan(val wallet:List<DriveOp>,val ledger:List<DriveOp>,
    val imported:Int,val matched:Int,val pending:Int,val review:Int,val accounts:Int)
private fun importedPurchaseTitle(row:PassportTransaction):String {
    val suffix=if((row.totalInstallments?:0)>1&&row.installmentNumber!=null)" · ${row.installmentNumber}/${row.totalInstallments}" else ""
    return if(suffix.isNotEmpty()&&!row.title.endsWith(suffix))row.title.take(200-suffix.length)+suffix else row.title.take(200)
}
/** Closed-bill due dates override the estimate based on posting day. Open bills
 * have no billId until the bank closes them, so the existing cycle rules remain. */
internal fun passportCycle(card:FinanceItem,row:PassportTransaction):YearMonth? {
    if(card.kind!="financeCard")return null
    row.billCloseDate?.let{return YearMonth.from(it)}
    val due=row.billDueDate?:return null
    val month=YearMonth.from(due)
    val closing=card.number("closing").toInt()
    val dueDay=card.number("due").toInt()
    return listOf(month.minusMonths(1),month).singleOrNull{near(financeDueDate(it,closing,dueDay),due,3)}
}
private fun providerMetadata(op:DriveOp,target:FinanceItem,row:PassportTransaction):DriveOp {
    val j=op.json().put("financePassportStatus",row.status)
    passportCycle(target,row)?.let{j.put("financePassportCycle",it.toString())}
    return passportStable(DriveOp.read(j))
}
private fun newPosting(target:FinanceItem,row:PassportTransaction,category:String):DriveOp {
    val key=passportExternalKey(target.id,row)
    val id=UUID.nameUUIDFromBytes("passport-entry-v1:$key".encodeToByteArray()).toString()
    return providerMetadata(DriveOp.create("financeWalletEntry",id,data=mapOf("wallet" to target.wallet.wire,
        "target" to target.id,"title" to importedPurchaseTitle(row),"day" to row.day.toString(),
        "direction" to if(row.signed>0)"income" else "expense","cents" to row.cents.toString()),
        financeCategory=category,financeExternalKey=key,financeExternalId=comparableId(row)),target,row)
}
private fun attachExisting(current:FinancePosting,target:FinanceItem,row:PassportTransaction,base:List<DriveRecord>):DriveOp =
    providerMetadata(DriveOp.create(current.source.kind,current.source.entityId,listOf(current.source.opId),current.source.data,
        financeCategory=financeHistoryMetadata(base,current.source,"financeCategory") as? String,
        financeTags=inheritedFinanceTags(current.source,base),financeExternalKey=passportExternalKey(target.id,row),
        financeExternalId=comparableId(row)),target,row)

/** A full plan is generated from fresh journal heads. The sync layer writes exactly these
 * standard ledger/account shapes. Ambiguous items stay visible for manual reconciliation. */
internal fun planPassportIntegration(snapshot:PassportSnapshot,base:List<DriveRecord>,ledger:List<DriveRecord>,
    categories:List<DriveRecord>,today:LocalDate,now:Instant=Instant.now()):PassportIntegrationPlan {
    val initial=projectFinanceLedger(base,ledger)
    require(!initial.blocked&&!financeHasConflicts(categories))
    val mapped=snapshot.accounts.mapNotNull{a->passportBoundAccount(base,initial,a)?.takeIf{
        !archivedFinance(it,base,initial.accounts)&&passportFresh(snapshot,a,now)&&passportBinding(base,it)==passportAccountKey(a)
    }?.let{a.id to it}}.toMap()
    require(mapped.values.map{it.id}.distinct().size==mapped.size)
    val bySource=snapshot.accounts.associateBy{it.id}
    val all=snapshot.transactions
    val candidates=all.filter{r->mapped[r.accountId]?.let{target->passportStart(base,target)?.let{r.day>=it}}==true}
    val w=mutableListOf<DriveOp>();val l=mutableListOf<DriveOp>()
    val used=mutableSetOf<String>();var imported=0;var matched=0;var pending=0;var review=0
    fun currentView()=projectFinanceLedger(base+w.map{DriveRecord(it,true)},ledger+l.map{DriveRecord(it,true)})
    val refs=mutableSetOf<String>()
    fun rememberRefs(op:DriveOp) {
        val j=op.json()
        for(field in listOf("financeExternalKey","financeExternalId"))j.optString(field).takeIf{it.isNotEmpty()}?.let{refs+=it}
        j.optJSONArray("financePassportRows")?.let{a->for(i in 0 until a.length())refs+=a.getString(i)}
    }
    (base+ledger).forEach{rememberRefs(it.op)}
    fun recorded(target:FinanceItem,row:PassportTransaction)=comparableId(row) in refs||passportExternalKey(target.id,row) in refs
    // Proven Pix transfer: identical end-to-end hash, opposite amounts and distinct linked bank accounts.
    candidates.filter{it.status=="POSTED"&&it.day<=today&&it.direction=="DEBIT"&&bySource[it.accountId]?.type=="BANK"}.forEach{debit->
        val from=mapped[debit.accountId]?:return@forEach
        val opposing=candidates.filter{it.accountId!=debit.accountId&&bySource[it.accountId]?.type=="BANK"&&it.status=="POSTED"&&it.day<=today&&
            (debit.referenceHash.isEmpty()||it.referenceHash==debit.referenceHash)&&it.signed==-debit.signed&&near(it.day,debit.day)}
        val credit=opposing.singleOrNull()?:return@forEach
        val to=mapped[credit.accountId]?:return@forEach
        if(from.id==to.id||recorded(from,debit)||recorded(to,credit))return@forEach
        if(candidates.count{it.direction=="DEBIT"&&bySource[it.accountId]?.type=="BANK"&&it.signed==-credit.signed&&near(it.day,credit.day)&&
            (credit.referenceHash.isEmpty()||it.referenceHash==credit.referenceHash)}!=1)return@forEach
        val matching=initial.operations.filter{it.kind=="financeTransfer"&&it.data?.get("from")==from.id&&it.data?.get("to")==to.id&&
            it.data?.get("day")==debit.day.toString()&&it.data?.get("cents")==debit.cents.toString()}
        val op=if(matching.size==1)DriveOp.create("financeTransfer",matching.single().entityId,listOf(matching.single().opId),matching.single().data)
        else if(matching.isEmpty()&&(debit.referenceHash.isNotEmpty()||
            normalText(debit.category)=="same person transfer"&&normalText(credit.category)=="same person transfer")&&passportMatches(initial,from.id,debit).isEmpty()&&passportMatches(initial,to.id,credit).isEmpty())
            DriveOp.create("financeTransfer",UUID.nameUUIDFromBytes(("passport-transfer:"+debit.referenceHash.ifEmpty{comparableId(debit)+":"+comparableId(credit)}).encodeToByteArray()).toString(),
                data=mapOf("from" to from.id,"to" to to.id,"day" to debit.day.toString(),"cents" to debit.cents.toString(),"title" to debit.title.take(200)))
        else return@forEach
        val paired=pairedMetadata(op,listOf(from to debit,to to credit))
        if(runCatching{validateFinanceLedgerEdit(base+w.map{DriveRecord(it,true)},ledger+l.map{DriveRecord(it,true)},paired,today)}.isFailure)return@forEach
        l+=paired;rememberRefs(paired);used+=debit.id;used+=credit.id;if(matching.isEmpty())imported+=2 else matched+=2
    }
    for(row in candidates.sortedWith(compareBy<PassportTransaction>{it.day}.thenBy{it.id})){
        val target=mapped.getValue(row.accountId)
        val source=bySource.getValue(row.accountId)
        if(row.id in used)continue
        if(recorded(target,row)){
            val existing=initial.postings.singleOrNull{p->p.target==target.id&&p.source.kind=="financeWalletEntry"&&
                (p.source.json().optString("financeExternalKey")==passportExternalKey(target.id,row)||
                    p.source.json().optString("financeExternalId")==comparableId(row))}
            if(existing!=null&&source.type=="CREDIT"&&row.status=="POSTED"&&row.day<=today&&existing.passportPending){
                // Safe status transition only: if the bank changed the amount or date, review rather
                // than silently changing a manual history or a paid bill.
                val oldCycle=ledgerCycleOf(existing,target)
                val newCycle=passportCycle(target,row)?:financeInvoiceMonth(row.day,target.number("closing").toInt())
                if(listOf(oldCycle,newCycle).distinct().any{ledgerInvoice(initial,target,it,today).paid>0}){review++;continue}
                val next=if(existing.signed==row.signed&&existing.day==row.day)attachExisting(existing,target,row,base) else{
                    val root=UUID.nameUUIDFromBytes(("passport-entry-v1:"+passportExternalKey(target.id,row)).encodeToByteArray()).toString()
                    if(existing.source.entityId!=root){review++;continue}
                    val edited=existing.source.data!!.toMutableMap().apply{
                        put("day",row.day.toString());put("cents",row.cents.toString())
                        put("direction",if(row.signed>0)"income" else "expense")
                    }
                    providerMetadata(DriveOp.create(existing.source.kind,existing.source.entityId,listOf(existing.source.opId),edited,
                        financeCategory=existing.category,financeTags=inheritedFinanceTags(existing.source,base),
                        financeExternalKey=passportExternalKey(target.id,row),financeExternalId=comparableId(row)),target,row)
                }
                w+=next;rememberRefs(next);matched++
            }
            continue
        }
        val provisional=row.status=="PENDING"&&source.type=="CREDIT"&&row.direction=="DEBIT"&&row.day<=today
        if(row.status!="POSTED"&&!provisional||row.day>today){pending++;continue}
        // Existing manual specialized entries can be reconciled even when only
        // one bank side is provided (for example a caixinha or a manually entered card payment).
        val special=when {
            source.type=="BANK"&&possibleOwnTransfer(row)->initial.postings.filter{it.target==target.id&&it.transfer&&
                it.signed==row.signed&&near(it.day,row.day,2)}.map{it.source}
            source.type=="BANK"&&(billText(row)||row.operationType=="PAGAMENTO_FATURA")->initial.postings.filter{it.target==target.id&&it.payment&&
                it.signed==row.signed&&near(it.day,row.day,2)}.map{it.source}
            source.type=="CREDIT"&&isCardPayment(row)->initial.operations.filter{it.kind=="financePayment"&&
                it.data?.get("cardId")==target.id&&it.data?.get("cents")==row.cents.toString()&&near(LocalDate.parse(it.data?.get("day").toString()),row.day,2)}
            else->emptyList()
        }.distinctBy{it.entityId}
        if(special.size==1&&row.status=="POSTED"&&candidates.count{it.accountId==row.accountId&&it.signed==row.signed&&it.status=="POSTED"&&near(it.day,row.day,2)}==1){
            val former=special.single()
            val previous=l.lastOrNull{it.entityId==former.entityId}?:former
            val oldRefs=(financeHistoryMetadata(ledger+l.map{DriveRecord(it,true)},previous,"financePassportRows") as? JSONArray)
                ?.let{a->List(a.length()){a.getString(it)}}.orEmpty()
            val op=pairedMetadata(DriveOp.create(previous.kind,previous.entityId,listOf(previous.opId),previous.data),listOf(target to row),oldRefs)
            if(runCatching{validateFinanceLedgerEdit(base+w.map{DriveRecord(it,true)},ledger+l.map{DriveRecord(it,true)},op,today)}.isSuccess){
                l+=op;rememberRefs(op);matched++;continue
            }
        }
        // No bank debit is a card expense until it is clear that it is not a bill payment
        // or one side of a transfer between accounts connected to this same owner.
        val opposite=all.any{it.accountId!=row.accountId&&it.status=="POSTED"&&it.signed==-row.signed&&near(it.day,row.day,
            if(bySource[it.accountId]?.type=="CREDIT"||source.type=="CREDIT")2 else 1)}
        if(source.type=="BANK"&&(possibleOwnTransfer(row)||billText(row)||row.operationType=="PAGAMENTO_FATURA"||opposite)||
            source.type=="CREDIT"&&(isCardPayment(row)||row.direction=="CREDIT"&&!isCardRefund(row))){review++;continue}
        val matches=initial.postings.filter{it.target==target.id&&it.signed==row.signed&&near(it.day,row.day,2)}
        if(matches.isNotEmpty()){
            val same=matches.singleOrNull()?.takeIf{it.source.kind=="financeWalletEntry"&&
                normalText(it.title)==normalText(importedPurchaseTitle(row))&&
                financeHistoryMetadata(base,it.source,"financeExternalKey")==null&&w.none{x->x.entityId==it.source.entityId}}
            if(same!=null&&same.day==row.day){
                val op=attachExisting(same,target,row,base)
                w+=op;rememberRefs(op);matched++;continue
            }
            // A bank-reported part of an installment may match an already scheduled
            // manual installment. Link only the exact numbered part, never regenerate it.
            val part=matches.singleOrNull()?.takeIf{it.source.kind=="financeInstallment"&&
                it.day==row.day&&row.installmentNumber!=null&&row.totalInstallments!=null&&
                it.title.endsWith(" · ${row.installmentNumber}/${row.totalInstallments}")&&
                normalText(it.title)==normalText(importedPurchaseTitle(row))}
            if(part!=null){
                val existing=l.lastOrNull{it.entityId==part.source.entityId}?:part.source
                val oldRefs=existing.json().optJSONArray("financePassportRows")?.let{a->List(a.length()){a.getString(it)}}.orEmpty()
                val op=pairedMetadata(DriveOp.create(existing.kind,existing.entityId,listOf(existing.opId),existing.data),listOf(target to row),oldRefs)
                l+=op;rememberRefs(op);matched++;continue
            }
            review++;continue
        }
        val category=passportCategory(row,financeCategories(categories,initial.postings,target.wallet))
        if(category==null){review++;continue}
        if(source.type=="CREDIT"){
            val cycle=passportCycle(target,row)?:financeInvoiceMonth(row.day,target.number("closing").toInt())
            if(ledgerInvoice(initial,target,cycle,today).paid>0){review++;continue}
        }
        val op=newPosting(target,row,category);w+=op;rememberRefs(op);imported++
    }
    // Only a unique, explicitly identified card-payment pair can become a single
    // ledger payment. Bank cash is reduced once, card charge remains a purchase.
    for(credit in candidates.filter{it.status=="POSTED"&&it.day<=today&&bySource[it.accountId]?.type=="CREDIT"&&isCardPayment(it)}){
        val card=mapped.getValue(credit.accountId)
        if(recorded(card,credit))continue
        val debit=candidates.filter{it.status=="POSTED"&&it.day<=today&&
            bySource[it.accountId]?.type=="BANK"&&it.signed==-credit.signed&&near(it.day,credit.day,2)&&
            (it.operationType=="PAGAMENTO_FATURA"||billText(it)||credit.referenceHash.isNotEmpty()&&it.referenceHash==credit.referenceHash)
        }.singleOrNull()?:continue
        val bank=mapped[debit.accountId]?:continue
        if(recorded(bank,debit)||card.wallet!=bank.wallet)continue
        if(candidates.count{it.status=="POSTED"&&bySource[it.accountId]?.type=="CREDIT"&&isCardPayment(it)&&it.signed==-debit.signed&&near(it.day,debit.day,2)}!=1)continue
        val v=currentView()
        val manual=v.operations.filter{it.kind=="financePayment"&&it.data?.get("bankId")==bank.id&&it.data?.get("cardId")==card.id&&
            it.data?.get("cents")==debit.cents.toString()&&near(LocalDate.parse(it.data?.get("day").toString()),debit.day,2)}
        val op=if(manual.size==1)DriveOp.create("financePayment",manual.single().entityId,listOf(manual.single().opId),manual.single().data)
        else if(manual.isEmpty()&&v.postings.none{it.target==bank.id&&it.signed==debit.signed&&near(it.day,debit.day,2)}){
            val cycles=v.postings.filter{it.target==card.id}.map{ledgerCycleOf(it,card)}.distinct().filter{cycle->
                val bill=ledgerInvoice(v,card,cycle,debit.day)
                bill.close<=debit.day&&bill.remaining==debit.cents
            }
            val cycle=cycles.singleOrNull()?:continue
            DriveOp.create("financePayment",UUID.nameUUIDFromBytes(("passport-payment:"+comparableId(credit)+":"+comparableId(debit)).encodeToByteArray()).toString(),
                data=mapOf("bankId" to bank.id,"cardId" to card.id,"cycle" to cycle.toString(),"day" to debit.day.toString(),"cents" to debit.cents.toString(),"title" to debit.title.take(200)))
        }else continue
        val paired=pairedMetadata(op,listOf(bank to debit,card to credit))
        if(runCatching{validateFinanceLedgerEdit(base+w.map{DriveRecord(it,true)},ledger+l.map{DriveRecord(it,true)},paired,today)}.isFailure)continue
        l+=paired;rememberRefs(paired);review=(review-2).coerceAtLeast(0)
        if(manual.isEmpty())imported+=2 else matched+=2
    }
    // A fresh official balance is a checkpoint, not an extra income. Set the existing
    // account's opening by subtracting all actual posted movements through the bank's
    // date. Future/manual entries after that date remain distinct.
    for((sourceId,target) in mapped){
        val source=bySource.getValue(sourceId)
        val stamp=snapshot.connections.single{it.id==source.itemId}.updatedAt
        val date=runCatching{Instant.parse(stamp).atZone(brZone).toLocalDate()}.getOrNull()?:continue
        if(date>today)continue
        val previous=financeHistoryMetadata(base,target.op,"financePassportBalanceStamp") as? String
        if(previous!=null&&Instant.parse(stamp)<Instant.parse(previous))continue
        val newer=previous==null||Instant.parse(stamp)>Instant.parse(previous)
        if(!newer&&w.none{it.data?.get("target")==target.id}&&l.none{it.data?.get("from")==target.id||it.data?.get("to")==target.id||it.data?.get("bankId")==target.id})continue
        val v=currentView()
        val data=target.op.data!!.toMutableMap()
        if(source.type=="BANK"&&source.balance!=null){
            val opening=source.balance-v.postings.filter{it.target==target.id&&it.day<=date&&it.wallet==target.wallet}.sumOf{it.signed}
            if(opening !in -99_999_999_999L..99_999_999_999L)continue
            data["opening"]=opening.toString()
        }else if(source.type=="CREDIT"&&source.limit!=null&&source.limit>=0)data["limit"]=source.limit.toString()
        val op=DriveOp.create(target.kind,target.id,listOf(target.op.opId),data)
        val j=op.json().put("financePassportBalanceStamp",stamp)
        source.balance?.let{j.put("financePassportObservedBalance",it.toString())}
        if(source.type=="CREDIT")source.available?.let{j.put("financePassportObservedAvailable",it.toString())}
        w+=passportStable(DriveOp.read(j))
    }
    // New records are idempotent even across partial uploads and tombstones.
    var fresh=base
    for(op in w){validateFinanceEdit(fresh,op);fresh=fresh+DriveRecord(op,true)}
    var freshLedger=ledger
    for(op in l){validateFinanceLedgerEdit(fresh,freshLedger,op,today);freshLedger=freshLedger+DriveRecord(op,true)}
    require(!projectFinanceLedger(fresh,freshLedger).blocked)
    return PassportIntegrationPlan(w,l,imported,matched,pending,review,mapped.size)
}

/** Available limit is not a bank balance or invoice total; the provider observation
 * is shown only while recent. The normal calculated invoice remains independent. */
internal fun passportReportedAvailable(base:List<DriveRecord>,card:FinanceItem,now:Instant=Instant.now()):Long?{
    val stamp=(financeHistoryMetadata(base,card.op,"financePassportBalanceStamp") as? String)?.let{
        runCatching{Instant.parse(it)}.getOrNull()
    }?:return null
    if(stamp>now.plusSeconds(300)||stamp.plusSeconds(48*3600)<now)return null
    return base.filter{it.op.entityId==card.id&&runCatching{Instant.parse(it.op.json().optString("financePassportBalanceStamp"))}.getOrNull()==stamp}
        .mapNotNull{it.op.json().optString("financePassportObservedAvailable").toLongOrNull()}.distinct().singleOrNull()
}
