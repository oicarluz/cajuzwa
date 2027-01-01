package com.wa.beastclient.domain.google

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class PassportIntegrationTest {
    private val today=LocalDate.parse("2026-12-31")
    private val now=Instant.parse("2027-01-01T00:00:00Z")
    private val stamp="2026-12-31T18:00:00Z"
    private val link=PassportConnection("synthetic-connection","Banco fictício","UPDATED",stamp)
    private fun account(id:String,balance:Long=10000L,kind:String="BANK")=PassportAccount(id,link.id,kind,id,balance,if(kind=="CREDIT")20000L else null,if(kind=="CREDIT")15000L else null)
    private fun snapshot(accounts:List<PassportAccount>,rows:List<PassportTransaction>)=PassportSnapshot(now,listOf(link),accounts,rows,today.minusDays(90),today,2)
    private fun row(id:String,a:PassportAccount,cents:Long,direction:String="DEBIT",title:String="Mercado",day:LocalDate=today.minusDays(1),ref:String="",status:String="POSTED",operation:String="",number:Int?=null,total:Int?=null)=
        PassportTransaction(id,a.id,id,day,cents,direction,status,title,"Groceries",number,total,"PIX",operationType=operation,referenceHash=ref)
    private fun bank(title:String)=DriveRecord(DriveOp.create("financeBank",data=mapOf("wallet" to "personal","title" to title,"color" to "#123456","opening" to "20000")),false)
    private fun card(bank:DriveRecord)=DriveRecord(DriveOp.create("financeCard",data=mapOf("wallet" to "personal","bankId" to bank.op.entityId,"title" to "Cartão","color" to "#123456","limit" to "20000","closing" to "15","due" to "22")),false)
    private fun bind(base:List<DriveRecord>,s:PassportSnapshot,a:PassportAccount,item:DriveRecord):List<DriveRecord>{
        val op=passportAdopt(base,projectFinanceLedger(base,emptyList()),PassportAdoptRequest(a,s,item.op.entityId,item.op.entityId,start=s.from),now)
        validateFinanceEdit(base,op)
        return base+DriveRecord(op,false)
    }
    private fun plan(s:PassportSnapshot,base:List<DriveRecord>,ledger:List<DriveRecord> = emptyList())=planPassportIntegration(s,base,ledger,emptyList(),today,now)
    private fun apply(base:List<DriveRecord>,ops:List<DriveOp>)=base+ops.map{DriveRecord(it,false)}
    @Test fun adoptsExistingBankAndAnchorsBalanceWithoutDuplicate(){
        val a=account("Bank A");val b=bank("Bank A")
        val t=row("one",a,1200);val t2=row("two",a,2345,title="Padaria")
        val manual=DriveOp.create("financeWalletEntry",data=mapOf("wallet" to "personal","target" to b.op.entityId,"day" to t.day.toString(),"title" to t.title,"cents" to t.cents.toString(),"direction" to "expense"),financeCategory="Comida")
        val s=snapshot(listOf(a),listOf(t,t2,row("pending",a,100,status="PENDING")))
        val base=bind(listOf(b,DriveRecord(manual,false)),s,a,b)
        val p=plan(s,base);val after=apply(base,p.wallet)
        val v=projectFinanceLedger(after,emptyList())
        assertEquals(1,p.imported);assertEquals(1,p.matched);assertEquals(1,p.pending)
        assertEquals(1,v.banks.size);assertEquals(2,v.postings.size)
        assertEquals(10000L,ledgerBalance(v.banks.single(),v,today))
        assertEquals("Comida",v.postings.single{it.source.entityId==manual.entityId}.category)
        assertTrue(plan(s,after).wallet.isEmpty())
        val imported=v.postings.single{it.source.entityId!=manual.entityId}.source
        val deleted=DriveOp.create(imported.kind,imported.entityId,listOf(imported.opId),null)
        assertTrue(passportAlreadyRecorded(after+DriveRecord(deleted,false),b.op.entityId,t2))
    }
    @Test fun provenTransferIsOneLedgerMovementAndAmbiguousPairIsNotImported(){
        val a=account("A");val c=account("B");val b1=bank("A");val b2=bank("B")
        val h="a".repeat(64)
        val rows=listOf(row("debit",a,5000,ref=h),row("credit",c,5000,"CREDIT",ref=h),
            row("ambiguous-debit",a,2222,title="Transferência mesma titularidade"),row("ambiguous-credit",c,2222,"CREDIT"))
        val s=snapshot(listOf(a,c),rows)
        val b=bind(bind(listOf(b1,b2),s,a,b1),s,c,b2)
        val p=plan(s,b)
        assertEquals(1,p.ledger.size);assertEquals("financeTransfer",p.ledger.single().kind)
        assertEquals(2,p.review);assertEquals(2,p.imported)
        val v=projectFinanceLedger(apply(b,p.wallet),apply(emptyList(),p.ledger))
        assertEquals(2,v.postings.size);assertTrue(v.postings.all{it.transfer});assertEquals(0L,v.postings.sumOf{it.signed})
        assertTrue(plan(s,apply(b,p.wallet),apply(emptyList(),p.ledger)).ledger.isEmpty())
    }
    @Test fun creditInstallmentAndPaymentNeverInventFuturePurchasesOrDoubleDebit(){
        val a=account("A");val c=account("C",5000,"CREDIT");val b=bank("A");val cc=card(b)
        val purchase=row("purchase",c,5000,title="Loja",day=today.withDayOfMonth(2),number=1,total=3)
        val debit=row("debit",a,5000,title="Movimentação",day=today.withDayOfMonth(22),operation="CARTAO").copy(category="Credit card payment")
        val credit=row("credit",c,5000,"CREDIT","Pagamento fatura",day=today.withDayOfMonth(22),operation="PAGAMENTO_FATURA")
        val s=snapshot(listOf(a,c),listOf(purchase,debit,credit))
        val base=bind(bind(listOf(b,cc),s,a,b),s,c,cc)
        val p=plan(s,base)
        assertEquals(1,p.ledger.size);assertEquals("financePayment",p.ledger.single().kind)
        val v=projectFinanceLedger(apply(base,p.wallet),apply(emptyList(),p.ledger))
        assertEquals(2,v.postings.size);assertEquals(1,v.postings.count{it.payment})
        assertEquals(1,v.postings.count{it.target==cc.op.entityId});assertTrue(v.postings.any{it.title.endsWith("1/3")})
        assertEquals(0L,ledgerInvoice(v,v.cards.single(),java.time.YearMonth.from(today),today).remaining)
        assertEquals(10000L,ledgerBalance(v.banks.single(),v,today))
    }
    @Test fun openCardPurchaseIsProvisionalAndBecomesPostedWithoutDuplicate(){
        val a=account("A");val c=account("C",5000,"CREDIT");val b=bank("A");val cc=card(b)
        val pending=row("open",c,5000,title="Loja",day=today.minusDays(1),status="PENDING")
        val s=snapshot(listOf(a,c),listOf(pending))
        val base=bind(listOf(b,cc),s,c,cc)
        val first=plan(s,base);val intermediate=apply(base,first.wallet)
        assertTrue(projectFinanceLedger(intermediate,emptyList()).postings.single().passportPending)
        val posted=pending.copy(status="POSTED",billDueDate=today.plusDays(22),cents=5100)
        val second=plan(s.copy(transactions=listOf(posted)),intermediate)
        val result=projectFinanceLedger(apply(intermediate,second.wallet),emptyList())
        assertEquals(1,result.postings.size)
        assertFalse(result.postings.single().passportPending)
        assertEquals(-5100L,result.postings.single().signed)
        assertEquals(java.time.YearMonth.of(2027,1),ledgerCycleOf(result.postings.single(),result.cards.single()))
    }
    @Test fun automaticBindingFeedsNormalOverviewAndNeverCreatesDuplicates(){
        val b=bank("Banco do Brasil");val cc=card(b)
        val checking=account("checking").copy(name="BANCO DO BRASIL S/A",subtype="CHECKING_ACCOUNT")
        val savings=account("saving",2000).copy(name="BANCO DO BRASIL S/A",subtype="SAVINGS_ACCOUNT")
        val credit=account("credit",5000,"CREDIT").copy(name="OUROCARD VISA",brand="VISA")
        val s=snapshot(listOf(savings,checking,credit),listOf(row("pix",checking,1200),row("buy",credit,900)))
        val base=listOf(b,cc)
        val ops=passportAutoBindings(s,base,emptyList(),today,now)
        assertEquals(3,ops.size)
        val adopted=apply(base,ops)
        val v=projectFinanceLedger(adopted,emptyList())
        assertEquals(b.op.entityId,passportBoundAccount(adopted,v,checking)!!.id)
        assertEquals(cc.op.entityId,passportBoundAccount(adopted,v,credit)!!.id)
        assertEquals(2,v.banks.size)
        assertEquals("Banco do Brasil · Poupança",passportBoundAccount(adopted,v,savings)!!.title)
        val p=plan(s,adopted)
        val result=projectFinanceLedger(apply(adopted,p.wallet),emptyList())
        assertEquals(10000L,ledgerBalance(result.banks.single{it.id==b.op.entityId},result,today))
        assertTrue(result.postings.any{it.target==cc.op.entityId&&it.signed==-900L})
        assertTrue(passportAutoBindings(s,adopted,emptyList(),today,now).isEmpty())
    }
    @Test fun multipleNuAccountsRequireChoiceThenCreditFollowsBoundBank(){
        val pf=bank("Nubank PF");val pj=bank("Nu PJ")
        val pc=card(pf);val jc=card(pj)
        val checking=account("nu").copy(name="Nu Pagamentos S.A.",subtype="CHECKING_ACCOUNT")
        val credit=account("card",1000,"CREDIT").copy(name="gold",brand="MASTERCARD")
        val s=snapshot(listOf(checking,credit),emptyList())
        val base=listOf(pf,pj,pc,jc)
        assertTrue(passportAutoBindings(s,base,emptyList(),today,now).isEmpty())
        val chosen=bind(base,s,checking,pf)
        val ops=passportAutoBindings(s,chosen,emptyList(),today,now)
        val after=apply(chosen,ops)
        assertEquals(1,ops.size)
        assertEquals(pc.op.entityId,passportBoundAccount(after,projectFinanceLedger(after,emptyList()),credit)!!.id)
        assertNull(passportBinding(after,FinanceItem(pj.op)))
    }
    @Test fun reportedPersonalHolderNeverBindsBusinessAccount(){
        val pf=bank("Nubank PF");val pj=bank("Nu PJ")
        val a=account("nu").copy(name="Nu Pagamentos",subtype="CHECKING_ACCOUNT",holderKind="PF")
        val s=snapshot(listOf(a),emptyList())
        val rows=apply(listOf(pf,pj),passportAutoBindings(s,listOf(pf,pj),emptyList(),today,now))
        assertEquals(pf.op.entityId,passportBoundAccount(rows,projectFinanceLedger(rows,emptyList()),a)!!.id)
    }
    @Test fun noAutomaticRebindingOfArchivedOrReconnectedAccount(){
        val b=bank("Banco do Brasil")
        val old=account("old").copy(name="Banco do Brasil",subtype="CHECKING_ACCOUNT")
        val s=snapshot(listOf(old),emptyList())
        val base=bind(listOf(b),s,old,b)
        val newer=old.copy(id="new")
        assertTrue(passportAutoBindings(s.copy(accounts=listOf(newer)),base,emptyList(),today,now).isEmpty())
    }
    @Test fun ambiguousManualAndStaleConnectionDoNotCreateEntries(){
        val a=account("A");val b=bank("A");val t=row("t",a,1000)
        val s=snapshot(listOf(a),listOf(t))
        val manual=DriveOp.create("financeWalletEntry",data=mapOf("wallet" to "personal","target" to b.op.entityId,"day" to t.day.toString(),"title" to "Outra compra","cents" to t.cents.toString(),"direction" to "expense"))
        val base=bind(listOf(b,DriveRecord(manual,false)),s,a,b)
        val p=plan(s,base)
        assertEquals(0,p.imported);assertEquals(1,p.review)
        assertTrue(plan(s.copy(connections=listOf(link.copy(status="LOGIN_ERROR"))),base).wallet.isEmpty())
        val other=bank("B")
        assertThrows(IllegalArgumentException::class.java){
            passportAdopt(base+other,projectFinanceLedger(base+other,emptyList()),PassportAdoptRequest(a,s,other.op.entityId,"B",start=s.from),now)
        }
    }
}
