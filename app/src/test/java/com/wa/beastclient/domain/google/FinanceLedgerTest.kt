package com.wa.beastclient.domain.google

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class FinanceLedgerTest {
    @Test fun brandMetadataIsOptionalValidatedAndInheritedWithoutChangingLedgerData() {
        val old=bank("Nubank PJ","100000")
        assertEquals(FinanceBrand.NU,financeBrand(FinanceItem(old.op),listOf(old)))
        val branded=DriveOp.create("financeBank",old.op.entityId,listOf(old.op.opId),old.op.data,financeBrand="bb")
        assertEquals(old.op.data,branded.data)
        assertTrue(DriveOp.read(JSONObject(branded.json().toString())).sameContent(branded))
        val webEdit=DriveOp.create("financeBank",old.op.entityId,listOf(branded.opId),branded.data)
        val history=listOf(old,record(branded),record(webEdit))
        assertEquals(FinanceBrand.BB,financeBrand(FinanceItem(webEdit),history))
        assertEquals(100000L,ledgerCashBook(projectFinanceLedger(history,emptyList()),today,YearMonth.from(today)).currentBankBalance)
        val clear=DriveOp.create("financeBank",old.op.entityId,listOf(webEdit.opId),webEdit.data,financeBrand="none")
        assertEquals(FinanceBrand.NONE,financeBrand(FinanceItem(clear),history+record(clear)))
        assertThrows(DriveIntegrityException::class.java){DriveOp.create("financeBank",data=old.op.data,financeBrand="visa")}
        val c=card(old)
        for(brand in listOf(FinanceBrand.ELO,FinanceBrand.MASTERCARD,FinanceBrand.VISA)){
            val op=DriveOp.create("financeCard",c.op.entityId,listOf(c.op.opId),c.op.data,financeBrand=brand.wire)
            assertEquals(brand,financeBrand(FinanceItem(op),listOf(c,record(op))))
        }
        assertEquals(FinanceBrand.MASTERCARD,FinanceBrand.infer("financeCard","Master"))
        assertEquals(FinanceBrand.MERCADO_PAGO,FinanceBrand.infer("financeBank","Mercado Pago"))
    }

    @Test fun activeCashScopeExcludesArchivedBanksAndTheirPocketsButPreservesHistory(){
        val a=bank("Active","633255");val b=bank("Archived","-250020");val p=pocket(b)
        val activeEntry=DriveOp.create("financeWalletEntry",data=mapOf("wallet" to "personal","target" to a.op.entityId,"title" to "Active expense","day" to "2026-12-20","direction" to "expense","cents" to "1000"),financeCategory="Saúde")
        val archivedEntry=DriveOp.create("financeWalletEntry",data=activeEntry.data!!+("target" to b.op.entityId),financeCategory="Saúde")
        val archived=DriveOp.create(b.op.kind,b.op.entityId,listOf(b.op.opId),b.op.data,financeArchived=true)
        val records=listOf(a,b,p,record(activeEntry),record(archivedEntry),record(archived))
        val view=projectFinanceLedger(records,emptyList());val month=YearMonth.from(today)
        assertFalse(view.blocked)
        assertEquals(setOf(a.op.entityId),activeLedgerCashIds(view,records))
        assertEquals(FinanceCashBook(632255,0,1000),scopedLedgerCashBook(view,today,month,activeLedgerCashIds(view,records)))
        assertEquals(2,view.postings.size)
        assertEquals(-251020L,ledgerBalance(view.banks.first{it.id==b.op.entityId},view,today))
        val restored=records+record(DriveOp.create(b.op.kind,b.op.entityId,listOf(archived.opId),b.op.data,financeArchived=false))
        val restoredView=projectFinanceLedger(restored,emptyList())
        assertEquals(setOf(a.op.entityId,b.op.entityId,p.op.entityId),activeLedgerCashIds(restoredView,restored))
        assertEquals(FinanceCashBook(381235,0,2000),scopedLedgerCashBook(restoredView,today,month,activeLedgerCashIds(restoredView,restored)))
    }

    @Test fun webTagEditArchiveAndClosingParity(){
        val a=bank("Nu","10000");val b=bank("Nu","20000");val c=card(a)
        val entry=DriveOp.create("financeWalletEntry",data=mapOf("wallet" to "personal","target" to a.op.entityId,"title" to "Compra","day" to "2026-12-20","direction" to "expense","cents" to "1000"),financeCategory="Saúde",financeTags=listOf("Viagem","Natal"))
        val web=DriveOp.read(JSONObject(entry.json().toString()))
        val updated=DriveOp.create(web.kind,web.entityId,listOf(web.opId),web.data!!+("title" to "Compra editada"),financeCategory="Saúde",financeTags=inheritedFinanceTags(web,listOf(record(web))))
        assertEquals(listOf("Viagem","Natal"),inheritedFinanceTags(updated,listOf(record(web),record(updated))))
        assertEquals(listOf("Natal"),parseFinanceTags(" Natal; natal "))
        val archive=DriveOp.create(a.op.kind,a.op.entityId,listOf(a.op.opId),a.op.data,financeArchived=true)
        val records=listOf(a,b,c,record(web),record(updated),record(archive))
        val ledger=projectFinanceLedger(records,emptyList())
        assertEquals(listOf(b.op.entityId),ledger.banks.filterNot{archivedFinance(it,records,ledger.accounts)}.map{it.id})
        assertEquals(1,ledger.postings.size)
        assertEquals(9000L,ledgerBalance(ledger.banks.first{it.id==a.op.entityId},ledger,today))
        val tomb=DriveOp.create(updated.kind,updated.entityId,listOf(updated.opId),data=null)
        validateFinanceEdit(records,tomb);assertTrue(projectFinanceLedger(records+record(tomb),emptyList()).postings.isEmpty())
        val card=FinanceItem(c.op);val month=YearMonth.of(2026,12)
        assertEquals(month,displayedFinanceCycle(card,month,LocalDate.parse("2026-12-19")))
        assertEquals(month,displayedFinanceCycle(card,month,LocalDate.parse("2026-12-20")))
        assertEquals(month.plusMonths(1),displayedFinanceCycle(card,month,LocalDate.parse("2026-12-21")))
        assertEquals(LocalDate.parse("2027-01-31"),nextFinanceOccurrence(recurring(a),month,emptySet()))
    }
    @Test fun wrongWalletProjectionAndPaidCycles(){
        val a=bank("A","100000");val b=bank("B","100000","company");val c=card(a)
        val p=pocket(a)
        val wrong=DriveOp.create("financeWalletEntry",data=mapOf("wallet" to "company","target" to a.op.entityId,"title" to "Inválido","day" to "2026-12-19","direction" to "expense","cents" to "100"))
        val wrongView=projectFinanceLedger(listOf(a,b,c,p,record(wrong)),emptyList())
        assertTrue(wrongView.blocked);assertTrue(wrongView.postings.isEmpty())
        val badTransfer=DriveOp.create("financeTransfer",data=transfer(a,b,"100").data!!+("to" to c.op.entityId))
        assertTrue(projectFinanceLedger(listOf(a,b,c,p),listOf(record(badTransfer))).blocked)
        val purchase=DriveOp.create("financeWalletEntry",data=mapOf("wallet" to "personal","target" to c.op.entityId,"title" to "Compra","day" to "2026-12-23","direction" to "expense","cents" to "10000"),financeCategory="Saúde")
        val paid=payment(a,c,"1000")
        val base=listOf(a,b,c,p,record(purchase));val journal=listOf(record(paid));val view=projectFinanceLedger(base,journal)
        val editedCard=DriveOp.create(c.op.kind,c.op.entityId,listOf(c.op.opId),c.op.data!!+("closing" to "25"))
        assertFalse(financeClosingChangeAllowed(base,journal,editedCard,today))
        assertTrue(affectedPaidPurchase(view,FinanceItem(purchase),"",null,today))
        val impacts=financePaidCreditImpacts(view,FinanceItem(purchase),"",null,null,today)
        assertEquals(1,impacts.size);assertEquals(-1000L,impacts.single().remaining)
        assertNotEquals(financeCreditKey(impacts),financeCreditKey(financePaidCreditImpacts(view,FinanceItem(purchase),c.op.entityId,today,-500L,today)))
        val deletion=DriveOp.create(purchase.kind,purchase.entityId,listOf(purchase.opId),data=null)
        validateFinanceEdit(base,deletion)
        val corrected=projectFinanceLedger(base+record(deletion),journal)
        assertEquals("credit",ledgerInvoice(corrected,FinanceItem(c.op),YearMonth.of(2027,1),today).status)
        val installment=installment(c)
        val metaEdit=DriveOp.create(installment.kind,installment.entityId,listOf(installment.opId),installment.data!!+("title" to "Descrição corrigida"),financeTags=listOf("Tag"))
        assertEquals(1,validateFinanceLedgerEdit(listOf(a,b,c),listOf(record(installment),record(paid)),metaEdit,today).size)
        val changed=DriveOp.create(installment.kind,installment.entityId,listOf(installment.opId),installment.data!!+("cents" to "20000"))
        assertTrue(runCatching{validateFinanceLedgerEdit(listOf(a,b,c),listOf(record(installment),record(paid)),changed,today)}.isFailure)
    }

    @Test fun explicitCashAndCategoryConflictResolution(){
        val a=bank("A","10000");val c=card(a)
        val entry=DriveOp.create("financeWalletEntry",data=mapOf("wallet" to "personal","target" to a.op.entityId,"title" to "Compra","day" to "2026-12-20","direction" to "expense","cents" to "1000"),financeCategory="Saúde",financeTags=listOf("Tag"))
        val left=DriveOp.create(entry.kind,entry.entityId,listOf(entry.opId),entry.data!!+("cents" to "1200"),financeCategory="Compras")
        val right=DriveOp.create(entry.kind,entry.entityId,listOf(entry.opId),entry.data!!+("cents" to "1500"),financeTags=listOf("Outra"))
        val records=listOf(a,record(entry),record(left),record(right))
        val review=reviewFinanceConflict(records,entry.kind,entry.entityId)
        assertNull(review.reason);assertEquals(2,review.options.size)
        assertTrue(runCatching{resolveFinanceConflictOperation(records,entry.kind,entry.entityId,right.opId,"stale",false)}.isFailure)
        val resolved=resolveFinanceConflictOperation(records,entry.kind,entry.entityId,right.opId,review.token,false)
        assertEquals(setOf(left.opId,right.opId),resolved.parents.toSet())
        val after=records+record(resolved);assertEquals(listOf("Outra"),inheritedFinanceTags(resolved,after));assertEquals("Saúde",financeHistoryMetadata(after,resolved,"financeCategory"))
        assertEquals(8500L,ledgerBalance(FinanceItem(a.op),projectFinanceLedger(after,emptyList()),today))
        val tomb=DriveOp.create(entry.kind,entry.entityId,listOf(entry.opId),data=null)
        val withDelete=listOf(a,record(entry),record(left),record(tomb))
        val deleteReview=reviewFinanceConflict(withDelete,entry.kind,entry.entityId)
        assertTrue(runCatching{resolveFinanceConflictOperation(withDelete,entry.kind,entry.entityId,tomb.opId,deleteReview.token,false)}.isFailure)
        assertTrue(resolveFinanceConflictOperation(withDelete,entry.kind,entry.entityId,tomb.opId,deleteReview.token,true).deleted)
        val switched=DriveOp.create(entry.kind,entry.entityId,listOf(entry.opId),entry.data!!+("target" to c.op.entityId))
        assertNotNull(reviewFinanceConflict(listOf(a,c,record(entry),record(left),record(switched)),entry.kind,entry.entityId).reason)
        val category=DriveOp.create("financeCategoryCatalog",data=mapOf("wallet" to "personal","name" to "Teste","label" to "Teste","archived" to "no"))
        val one=DriveOp.create(category.kind,category.entityId,listOf(category.opId),category.data!!+("label" to "Primeira"))
        val two=DriveOp.create(category.kind,category.entityId,listOf(category.opId),category.data!!+("label" to "Segunda"))
        val cats=listOf(category,one,two).map(::record)
        val catReview=reviewFinanceConflict(cats,category.kind,category.entityId)
        assertNull(catReview.reason);assertEquals("Segunda",resolveFinanceConflictOperation(cats,category.kind,category.entityId,two.opId,catReview.token,false).data?.get("label"))
    }

    @Test fun sharedLedgerContract() = financeLedgerGoldenChecks()

    @Test fun rejectsDuplicateAndOverpayment() = financeLedgerEditChecks()
    @Test fun lostResponseAndRetryDoNotDuplicate() = financeLedgerSyncChecks()
}

private val today = LocalDate.parse("2026-12-23")
private fun record(op: DriveOp) = DriveRecord(op,false)
private fun bank(title:String,opening:String,wallet:String="personal") = record(DriveOp.create("financeBank",data=mapOf("wallet" to wallet,"title" to title,"color" to "#123456","opening" to opening)))
private fun card(bank:DriveRecord) = record(DriveOp.create("financeCard",data=mapOf("wallet" to "personal","bankId" to bank.op.entityId,"title" to "Cartão","color" to "#123456","closing" to "20","due" to "10","limit" to "100000")))
private fun pocket(bank:DriveRecord)=record(DriveOp.create("financePocket",data=mapOf("wallet" to "personal","bankId" to bank.op.entityId,"title" to "Reserva","opening" to "0")))
private fun transfer(a:DriveRecord,b:DriveRecord,cents:String)=DriveOp.create("financeTransfer",data=mapOf("from" to a.op.entityId,"to" to b.op.entityId,"day" to today.toString(),"cents" to cents,"title" to "Transferência"))
private fun installment(c:DriveRecord)=DriveOp.create("financeInstallment",data=mapOf("cardId" to c.op.entityId,"day" to today.toString(),"firstCycle" to "2027-01","count" to "3","cents" to "10000","title" to "Dentista","category" to "Saúde"))
private fun payment(b:DriveRecord,c:DriveRecord,cents:String)=DriveOp.create("financePayment",data=mapOf("bankId" to b.op.entityId,"cardId" to c.op.entityId,"cycle" to "2027-01","day" to today.toString(),"cents" to cents,"title" to "Pagamento de fatura"))
private fun recurring(a:DriveRecord)=DriveOp.create("financeRecurring",data=mapOf("target" to a.op.entityId,"start" to "2026-01-31","end" to "","frequency" to "monthly","direction" to "expense","cents" to "5000","title" to "Internet","category" to "Serviços"))
private fun confirm(a:DriveRecord,r:DriveOp,day:String="2026-12-01")=DriveOp.create("financeConfirmation",data=mapOf("templateId" to r.entityId,"occurrence" to "2026-11-30","target" to a.op.entityId,"day" to day,"direction" to "expense","cents" to "5000","title" to "Internet","category" to "Serviços"))

internal fun financeLedgerGoldenChecks() {
    val a=bank("A","100000");val b=bank("B PJ","50000","company");val c=card(a);val p=pocket(a)
    val base=listOf(a,b,c,p);val t=transfer(a,b,"10000");val saving=transfer(a,p,"20000");val i=installment(c)
    assertTrue(DriveNamespace.FINANCE_LEDGER.accepts(t.kind))
    assertFalse(DriveNamespace.FINANCE_WALLETS.accepts(t.kind))
    assertTrue(DriveOp.read(JSONObject(t.json().toString())).sameContent(t))
    assertTrue(DriveOp.read(JSONObject(i.json().toString())).sameContent(i))
    val view=projectFinanceLedger(base,listOf(t,saving,i).map(::record))
    assertFalse(view.blocked)
    assertEquals(FinanceCashBook(130000,0,0),ledgerCashBook(view,today,YearMonth.from(today)))
    assertEquals(70000L,ledgerBalance(view.banks.first{it.id==a.op.entityId},view,today))
    assertEquals(60000L,ledgerBalance(view.banks.first{it.id==b.op.entityId},view,today))
    assertEquals(20000L,ledgerBalance(view.pockets.single(),view,today))
    assertEquals(listOf(-3334L,-3333L,-3333L),view.postings.filter{it.source.kind=="financeInstallment"}.map{it.signed})
    assertEquals(listOf("2027-01","2027-02","2027-03"),view.postings.filter{it.source.kind=="financeInstallment"}.map{it.cycle.toString()})
    assertEquals(90000L,ledgerAvailable(view,view.cards.single(),today))
    val paid=projectFinanceLedger(base,listOf(t,saving,i,payment(b,c,"1000")).map(::record))
    val bill=ledgerInvoice(paid,paid.cards.single(),YearMonth.of(2027,1),today)
    assertEquals(3334L,bill.total);assertEquals(1000L,bill.paid);assertEquals(2334L,bill.remaining)
    assertEquals("partial",bill.status);assertEquals(91000L,ledgerAvailable(paid,paid.cards.single(),today))
    assertEquals(FinanceCashBook(129000,0,1000),ledgerCashBook(paid,today,YearMonth.from(today)))
    val full=projectFinanceLedger(base,listOf(i,payment(b,c,"1000"),payment(b,c,"2334")).map(::record))
    assertEquals("paid",ledgerInvoice(full,full.cards.single(),YearMonth.of(2027,1),today).status)
    assertEquals(93334L,ledgerAvailable(full,full.cards.single(),today))
    val r=recurring(a)
    assertEquals(listOf(LocalDate.parse("2026-02-28")),financeOccurrenceDays(r,YearMonth.of(2026,2)))
    assertEquals(listOf(LocalDate.parse("2026-03-31")),financeOccurrenceDays(r,YearMonth.of(2026,3)))
    val unconfirmed=projectFinanceLedger(base,listOf(record(r)))
    assertEquals(150000L,ledgerCashBook(unconfirmed,today,YearMonth.from(today)).currentBankBalance)
    val q=confirm(a,r);val dup=confirm(a,r)
    val done=projectFinanceLedger(base,listOf(r,q,dup).map(::record))
    assertEquals(1,done.confirmations.size);assertEquals(FinanceCashBook(145000,0,5000),ledgerCashBook(done,today,YearMonth.from(today)))
    val divergent=projectFinanceLedger(base,listOf(r,q,confirm(a,r,"2026-12-02")).map(::record))
    assertTrue(divergent.blocked);assertEquals(1,divergent.divergent.size);assertTrue(divergent.postings.none{it.recurring})
    val archived=DriveOp.create(a.op.kind,a.op.entityId,listOf(a.op.opId),a.op.data,financeArchived=true)
    val changed=DriveOp.create(a.op.kind,a.op.entityId,listOf(archived.opId),a.op.data)
    assertEquals(true,financeHistoryMetadata(listOf(a,record(archived),record(changed)),changed,"financeArchived"))
    val category=DriveOp.create("financeCategoryCatalog",data=mapOf("wallet" to "personal","name" to "Transporte","label" to "Mobilidade","archived" to "yes"))
    assertTrue(DriveNamespace.FINANCE_CATEGORIES.accepts(category.kind))
    assertEquals("Mobilidade",financeCategories(listOf(record(category)),view.postings,FinanceWallet.COMPANY).first{it.name=="Transporte"}.label)
}
internal fun financeLedgerEditChecks(){
    val a=bank("A","100000");val b=bank("B","50000","company");val c=card(a);val base=listOf(a,b,c)
    val i=installment(c);val p=payment(a,c,"1000");val r=recurring(a);val confirmed=confirm(a,r)
    assertEquals(1,validateFinanceLedgerEdit(base,emptyList(),i,today).size)
    assertEquals(1,validateFinanceLedgerEdit(base,listOf(record(i)),p,today).size)
    assertTrue(runCatching{validateFinanceLedgerEdit(base,listOf(i,p).map(::record),payment(b,c,"2335"),today)}.isFailure)
    assertTrue(runCatching{validateFinanceLedgerEdit(base,listOf(r,confirmed).map(::record),confirm(a,r),today)}.isFailure)
    assertTrue(runCatching{DriveOp.create("financeTransfer",data=transfer(a,b,"100").data!!+("to" to a.op.entityId))}.isFailure)
    assertTrue(runCatching{DriveOp.create("financeInstallment",data=i.data!!+("count" to "121"))}.isFailure)
    val deletion=DriveOp.create("financeConfirmation",confirmed.entityId,listOf(confirmed.opId),data=null)
    assertEquals(2,validateFinanceLedgerEdit(base,listOf(r,confirmed,confirm(a,r)).map(::record),deletion,today).size)
    val stale=DriveOp.create("financeTransfer",data=transfer(a,b,"100").data!!+("to" to java.util.UUID.randomUUID().toString()))
    assertTrue(runCatching{validateFinanceLedgerEdit(base,emptyList(),stale,today)}.isFailure)
}

internal fun financeLedgerSyncChecks() = runBlocking {
    val a=bank("A","100000");val b=bank("B","50000","company");val base=listOf(a,b)
    val local=linkedMapOf<String,DriveRecord>()
    val journal=object:DriveJournal{
        override fun records()=local.values.toList()
        override fun put(record:DriveRecord){local[record.op.opId]=record}
    }
    val remoteOps=linkedMapOf<String,DriveOp>()
    var next=0;var lose=true
    val remote=object:DriveRemote{
        override suspend fun list(page:String?)=DrivePage(remoteOps.map{(id,op)->DriveRemoteFile(id,op.opId)},null)
        override suspend fun fetch(fileId:String)=remoteOps.getValue(fileId)
        override suspend fun reserve()="file-"+(++next)
        override suspend fun create(fileId:String,op:DriveOp):Boolean{
            if(remoteOps.containsKey(fileId))return false
            remoteOps[fileId]=op
            if(lose){lose=false;throw IllegalStateException("response lost")}
            return true
        }
    }
    val sync=DriveSync(journal);val op=transfer(a,b,"10000")
    sync.editFinanceLedger(null,base,op,today){}
    assertTrue(journal.records().single().pending)
    assertTrue(runCatching{sync.sync(remote){}}.isFailure)
    sync.sync(remote){}
    assertEquals(1,remoteOps.size);assertFalse(journal.records().single().pending)
    val view=projectFinanceLedger(base,journal.records())
    assertEquals(FinanceCashBook(150000,0,0),ledgerCashBook(view,today,YearMonth.from(today)))
}
