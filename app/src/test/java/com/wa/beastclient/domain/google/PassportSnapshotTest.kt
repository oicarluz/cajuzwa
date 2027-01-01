package com.wa.beastclient.domain.google

import java.time.Instant
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class PassportSnapshotTest {
    private val today=LocalDate.parse("2026-12-31")
    private val now=Instant.parse("2027-01-01T00:00:00Z")
    private val item="11111111-1111-4111-8111-111111111111"
    private val account="22222222-2222-4222-8222-222222222222"
    private val tx="33333333-3333-4333-8333-333333333333"
    private val sample="""{"schema":1,"source":"pluggy-passport","ownerEmail":"fake@example.com","generatedAt":"2026-12-31T20:00:00Z","from":"2026-10-02","to":"2026-12-31","connections":[{"id":"$item","name":"Banco fictício","status":"UPDATED","updatedAt":"2026-12-31T18:00:00Z"}],"accounts":[{"id":"$account","itemId":"$item","type":"BANK","name":"Banco","balanceCents":"12345","creditLimitCents":null,"availableCreditLimitCents":null}],"transactions":[{"id":"$tx","accountId":"$account","providerId":"movement-123","day":"2026-12-30","cents":"1234","direction":"DEBIT","status":"POSTED","title":"Loja","category":"Retail","installmentNumber":null,"totalInstallments":null,"paymentMethod":"PIX"}]}"""
    private fun parse()=parsePassportSnapshot(sample,"fake@example.com",now)
    private fun bank()=DriveRecord(DriveOp.create("financeBank",data=mapOf("wallet" to "personal","title" to "Banco","color" to "#123456","opening" to "50000")),false)
    @Test fun parseValidatesOwnerAndDates() {
        val s=parse()
        assertEquals(12345L,s.accounts.single().balance!!)
        assertEquals(-1234L,s.transactions.single().signed)
        assertThrows(DriveIntegrityException::class.java){parsePassportSnapshot(sample,"another@example.com",now)}
        assertThrows(IllegalArgumentException::class.java){parsePassportSnapshot(sample.replace("2026-12-30","2027-01-02"),"fake@example.com",now)}
        assertThrows(DriveIntegrityException::class.java){parsePassportSnapshot(sample.replace("\"1234\"","\"12.34\""),"fake@example.com",now)}
    }
    @Test fun reviewedEntryIsDeterministicAndDoesNotResurrectDeletion() {
        val s=parse();val a=s.accounts.single();val t=s.transactions.single();val b=bank();val base=listOf(b)
        val view=projectFinanceLedger(base,emptyList())
        val op=passportReviewedOperation(base,view,a,FinanceItem(b.op),t,"Alimentação",today)
        assertTrue(op.sameContent(passportReviewedOperation(base,view,a,FinanceItem(b.op),t,"Alimentação",today)))
        validateFinanceEdit(base,op)
        val history=base+DriveRecord(op,false)
        assertEquals(48766L,ledgerBalance(FinanceItem(b.op),projectFinanceLedger(history,emptyList()),today))
        assertTrue(passportRecorded(history,b.op.entityId,t))
        val deleted=DriveOp.create(op.kind,op.entityId,listOf(op.opId),null)
        assertTrue(passportRecorded(history+DriveRecord(deleted,false),b.op.entityId,t))
        val reconnect=t.copy(id="44444444-4444-4444-8444-444444444444")
        assertTrue(passportRecorded(history,b.op.entityId,reconnect))
    }
    @Test fun existingEntryLinksWithoutDuplicateOrCategoryChange() {
        val s=parse();val a=s.accounts.single();val t=s.transactions.single();val b=bank()
        val prior=DriveOp.create("financeWalletEntry",data=mapOf("wallet" to "personal","target" to b.op.entityId,"title" to "Padaria","day" to t.day.toString(),"direction" to "expense","cents" to "1234"),financeCategory="Comida")
        val base=listOf(b,DriveRecord(prior,false));val view=projectFinanceLedger(base,emptyList());val match=view.postings.single()
        assertThrows(IllegalArgumentException::class.java){passportReviewedOperation(base,view,a,FinanceItem(b.op),t,"Comida",today)}
        val link=passportReviewedOperation(base,view,a,FinanceItem(b.op),t,"",today,match)
        assertEquals(prior.entityId,link.entityId);assertEquals(prior.data,link.data)
        assertEquals("Comida",link.json().getString("financeCategory"))
        val joined=base+DriveRecord(link,false)
        assertEquals(1,projectFinanceLedger(joined,emptyList()).postings.size)
        assertTrue(passportRecorded(joined,b.op.entityId,t))
    }
    @Test fun pendingInstallmentsAndInvoicePaymentsAreNotOrdinaryPostings() {
        val s=parse();val a=s.accounts.single();val t=s.transactions.single()
        assertFalse(passportCanRecord(a,t.copy(status="PENDING"),today))
        assertFalse(passportCanRecord(a,t.copy(totalInstallments=3,installmentNumber=1),today))
        assertFalse(passportCanRecord(a.copy(type="CREDIT"),t.copy(direction="CREDIT"),today))
        assertFalse(passportCanRecord(a,t.copy(day=today.plusDays(1)),today))
    }
}
