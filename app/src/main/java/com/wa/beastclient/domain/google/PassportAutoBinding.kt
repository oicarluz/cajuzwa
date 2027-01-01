package com.wa.beastclient.domain.google

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.util.Locale

/** Suggestions are deterministic and never use amounts or last 4 digits as an identity.
 * Savings and checking accounts from the same institution are separate identities.
 * Only unambiguous bindings are committed without an explicit choice. */
private fun passportTokens(value:String)=Normalizer.normalize(value,Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"),"").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+")," ").trim().split(" ").toSet()
private fun savingsName(title:String)=passportTokens(title).any{it in setOf("poupanca","savings")}
private fun companyName(title:String)=passportTokens(title).any{it in setOf("pj","empresa","empresarial","business","cnpj")}
internal fun passportSourceInstitution(snapshot:PassportSnapshot,source:PassportAccount):FinanceBrand{
    val bank=if(source.type=="BANK")source else snapshot.accounts.firstOrNull{it.itemId==source.itemId&&it.type=="BANK"}
    val text=listOfNotNull(bank?.name,source.name,snapshot.connections.singleOrNull{it.id==source.itemId}?.name).joinToString(" ")
    return FinanceBrand.infer("financeBank",text)
}
private fun targetInstitution(view:FinanceLedgerView,base:List<DriveRecord>,target:FinanceItem):FinanceBrand{
    val bank=if(target.kind=="financeBank")target else view.banks.firstOrNull{it.id==target.field("bankId")}
    return bank?.let{financeBrand(it,base)}?.takeIf{it!=FinanceBrand.NONE}
        ?:FinanceBrand.infer("financeBank",target.title)
}
private fun passportHolderKind(snapshot:PassportSnapshot,source:PassportAccount):String =
    source.holderKind.ifEmpty{
        snapshot.accounts.filter{it.itemId==source.itemId&&it.type=="BANK"&&it.holderKind.isNotEmpty()}
            .map{it.holderKind}.distinct().singleOrNull().orEmpty()
    }
private fun businessTarget(t:FinanceItem)=companyName(t.title)||t.wallet==FinanceWallet.COMPANY
internal fun passportSuggestedTitle(snapshot:PassportSnapshot,source:PassportAccount):String{
    val institution=passportSourceInstitution(snapshot,source)
    val label=if(institution==FinanceBrand.NONE)source.name else institution.label
    val base=if(passportHolderKind(snapshot,source)=="PJ")"$label PJ" else label
    return when{
        source.type=="CREDIT"->(base+" · "+source.name).take(200)
        source.subtype=="SAVINGS_ACCOUNT"->"$base · Poupança"
        else->base
    }.take(200)
}
internal fun passportEligibleTargets(base:List<DriveRecord>,view:FinanceLedgerView,snapshot:PassportSnapshot,source:PassportAccount):List<FinanceItem>{
    val kind=if(source.type=="BANK")"financeBank" else "financeCard"
    val institution=passportSourceInstitution(snapshot,source)
    val cardBrand=FinanceBrand.infer("financeCard",source.brand+" "+source.name)
    val holder=passportHolderKind(snapshot,source)
    val linkedChecking=snapshot.accounts.filter{it.type=="BANK"&&it.itemId==source.itemId&&it.subtype!="SAVINGS_ACCOUNT"}
        .mapNotNull{passportBoundAccount(base,view,it)}.filterNot{archivedFinance(it,base,view.accounts)}.singleOrNull()
    return view.accounts.filter{t->
        t.kind==kind&&!archivedFinance(t,base,view.accounts)&&passportBinding(base,t)==null&&
            (institution==FinanceBrand.NONE||targetInstitution(view,base,t)==institution)&&
            (holder.isEmpty()||holder=="PJ"&&businessTarget(t)||holder=="PF"&&!businessTarget(t))&&
            (source.type!="BANK"||source.subtype.isEmpty()||savingsName(t.title)==(source.subtype=="SAVINGS_ACCOUNT"))&&
            (source.type!="CREDIT"||linkedChecking==null||t.field("bankId")==linkedChecking.id)&&
            (source.type!="CREDIT"||cardBrand==FinanceBrand.NONE||financeBrand(t,base).let{it==FinanceBrand.NONE||it==cardBrand})
    }
}
private fun sameIdentityKind(source:PassportAccount)=when{
    source.type=="CREDIT"->"card:"+source.brand.uppercase(Locale.ROOT)
    source.subtype=="SAVINGS_ACCOUNT"->"savings"
    else->"checking"
}
internal fun passportAutoBindings(snapshot:PassportSnapshot,base:List<DriveRecord>,ledger:List<DriveRecord>,
    today:LocalDate,now:Instant=Instant.now()):List<DriveOp>{
    var rows=base
    val result=mutableListOf<DriveOp>()
    val initial=projectFinanceLedger(rows,ledger)
    if(initial.blocked)return result
    // Checking before savings, and bank before cards. This makes the card's payment
    // account an identity constraint rather than guessing between PF/PJ credit cards.
    val ordered=snapshot.accounts.sortedWith(compareBy<PassportAccount>{if(it.type=="CREDIT")2 else if(it.subtype=="SAVINGS_ACCOUNT")1 else 0}.thenBy{it.id})
    for(source in ordered){
        val view=projectFinanceLedger(rows,ledger)
        if(view.blocked||passportBoundAccount(rows,view,source)!=null||!passportFresh(snapshot,source,now))continue
        val institution=passportSourceInstitution(snapshot,source)
        if(institution==FinanceBrand.NONE||source.type=="BANK"&&source.subtype !in setOf("CHECKING_ACCOUNT","SAVINGS_ACCOUNT"))continue
        // Same-brand accounts of the same type cannot be distinguished by the
        // bank's generic account label. Never assign them arbitrarily.
        val competing=snapshot.accounts.filter{it.id!=source.id&&passportSourceInstitution(snapshot,it)==institution&&sameIdentityKind(it)==sameIdentityKind(source)}
            .any{passportBoundAccount(rows,view,it)==null}
        if(competing)continue
        val choices=passportEligibleTargets(rows,view,snapshot,source)
        val selected=choices.singleOrNull()
        val checking=snapshot.accounts.filter{it.itemId==source.itemId&&it.type=="BANK"&&it.subtype!="SAVINGS_ACCOUNT"}
            .mapNotNull{passportBoundAccount(rows,view,it)}.filterNot{archivedFinance(it,rows,view.accounts)}.singleOrNull()
        // A customer with only a PJ record must not silently receive a personal
        // bank connection. The source does not report holder type reliably.
        if(selected!=null&&businessTarget(selected)&&checking==null&&passportHolderKind(snapshot,source)!="PJ")continue
        if(source.type=="CREDIT"&&checking==null)continue
        val title=passportSuggestedTitle(snapshot,source)
        val existingSimilar=view.accounts.any{it.kind==(if(source.type=="BANK")"financeBank" else "financeCard")&&
            targetInstitution(view,rows,it)==institution&&
            (source.type!="BANK"||savingsName(it.title)==(source.subtype=="SAVINGS_ACCOUNT"))}
        // Do not create an account over an archived/manual equivalent or a pocket
        // that may already represent the same savings account. Ask in Finanças.
        val possiblePocket=source.subtype=="SAVINGS_ACCOUNT"&&view.pockets.any{
            savingsName(it.title)&&targetInstitution(view,rows,it)==institution}
        if(choices.size>1||selected==null&&(existingSimilar||possiblePocket))continue
        val closing=source.closeDate?.dayOfMonth ?: snapshot.transactions.filter{it.accountId==source.id}
            .mapNotNull{it.billCloseDate}.maxOrNull()?.dayOfMonth
        val due=source.dueDate?.dayOfMonth
        if(selected==null&&source.type=="CREDIT"&&(closing==null||due==null))continue
        if(selected==null&&source.type=="BANK"&&(source.balance==null||source.subtype=="SAVINGS_ACCOUNT"&&checking==null))continue
        if(selected==null&&source.type=="CREDIT"&&(source.limit==null||source.limit<0))continue
        val request=PassportAdoptRequest(source,snapshot,selected?.id,title,checking?.id.orEmpty(),closing,due,
            maxOf(snapshot.from,today.minusDays(90)))
        val op=runCatching{passportAdopt(rows,view,request,now).also{validateFinanceEdit(rows,it)}}.getOrNull()?:continue
        rows=rows+DriveRecord(op,true)
        result+=op
    }
    return result
}
