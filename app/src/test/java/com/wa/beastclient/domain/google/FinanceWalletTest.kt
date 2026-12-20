package com.wa.beastclient.domain.google

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

// DriveOp uses Android's real org.json APIs, not the JVM's android.jar stubs.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FinanceWalletTest {
    private fun bank(wallet: String = "personal") = DriveOp.create("financeBank", data = mapOf(
        "wallet" to wallet, "title" to "Bank", "color" to "#123456", "opening" to "10000"))
    private fun entry(wallet: String, target: String) = DriveOp.create("financeWalletEntry", data = mapOf(
        "wallet" to wallet, "target" to target, "title" to "Purchase", "direction" to "expense",
        "day" to "2026-12-19", "cents" to "1500"))
    private fun records(vararg operations: DriveOp) = operations.map { DriveRecord(it, true) }

    @Test fun walletIsolationAndBalance() {
        val personal = bank()
        val company = bank("company")
        val purchase = entry("personal", personal.entityId)
        val all = records(personal, company, purchase)
        validateFinanceEdit(records(personal, company), purchase)
        val projected = financeItems(all)
        assertEquals(8500L, financeTargetBalance(FinanceItem(personal), projected))
        assertEquals(10000L, financeTargetBalance(FinanceItem(company), projected))
    }

    @Test(expected = DriveIntegrityException::class)
    fun crossWalletTargetRejected() {
        val personal = bank()
        validateFinanceEdit(records(personal), entry("company", personal.entityId))
    }

    @Test fun noLegacyNamespaceCollisionAndPreserveRoundTrip() {
        val b = bank()
        assertTrue(DriveNamespace.FINANCE_WALLETS.accepts(b.kind))
        assertFalse(DriveNamespace.FINANCE.accepts(b.kind))
        assertTrue(b.sameContent(DriveOp.read(b.json())))
    }

    @Test fun unlimitedIndependentSavingsAndCardSettings() {
        val b = bank()
        val savings = (1..120).map { n -> DriveOp.create("financePocket", data = mapOf(
            "wallet" to "personal", "bankId" to b.entityId, "title" to "Saving $n", "opening" to "0")) }
        val card = DriveOp.create("financeCard", data = mapOf(
            "wallet" to "personal", "bankId" to b.entityId, "title" to "Card", "color" to "#ABCDEF",
            "limit" to "900000", "closing" to "31", "due" to "10"))
        savings.forEach { validateFinanceEdit(records(b), it) }
        validateFinanceEdit(records(b), card)
        assertEquals(120, savings.map { it.entityId }.distinct().size)
        assertEquals("900000", DriveOp.read(card.json()).data?.get("limit"))
    }

    @Test fun invoiceCyclesHandleShortMonthsAndYearBoundary() {
        assertEquals(LocalDate.parse("2027-02-28"), financeCycleDate(YearMonth.of(2027, 2), 31))
        assertEquals(YearMonth.of(2027, 1), financeInvoiceMonth(LocalDate.parse("2026-12-21"), 20))
        assertEquals(YearMonth.of(2026, 12), financeInvoiceMonth(LocalDate.parse("2026-12-20"), 20))
        assertEquals(LocalDate.parse("2027-01-10"), financeDueDate(YearMonth.of(2026, 12), 31, 10))
        assertEquals(LocalDate.parse("2028-02-29"), financeDueDate(YearMonth.of(2028, 2), 5, 31))
    }

    @Test(expected = DriveIntegrityException::class)
    fun rejectsInvalidBillingDay() {
        financeWalletField("closing", "32")
    }

    @Test(expected = DriveIntegrityException::class)
    fun staleEditorRejected() {
        val b = bank()
        val first = DriveOp.create(b.kind, b.entityId, listOf(b.opId), b.data!! + ("title" to "First"))
        val stale = DriveOp.create(b.kind, b.entityId, listOf(b.opId), b.data!! + ("title" to "Stale"))
        validateFinanceEdit(records(b, first), stale)
    }
}
