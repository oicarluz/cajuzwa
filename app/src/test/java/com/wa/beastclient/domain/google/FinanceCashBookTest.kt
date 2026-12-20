package com.wa.beastclient.domain.google

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FinanceCashBookTest {
    @Test fun cardPurchasesAndUnassignedItemsDoNotReduceTheBankBalance() {
        fun bank(opening: String) = FinanceItem(DriveOp.create("financeBank", data = mapOf(
            "wallet" to "personal", "title" to "Banco", "color" to "#123456", "opening" to opening)))
        val a = bank("200000")
        val b = bank("120000")
        val card = DriveOp.create("financeCard", data = mapOf("wallet" to "personal",
            "title" to "Cartão", "bankId" to b.id, "color" to "#123456", "limit" to "500000",
            "closing" to "28", "due" to "11"))
        fun entry(target: String, cents: String, direction: String, day: String) =
            FinanceItem(DriveOp.create("financeWalletEntry", data = mapOf("wallet" to "personal",
                "title" to "Teste", "target" to target, "cents" to cents, "direction" to direction, "day" to day)))
        val result = financeCashBook(listOf(a, b), emptyList(), listOf(
            entry(a.id, "50000", "income", "2026-12-04"),
            entry(b.id, "20000", "expense", "2026-12-18"),
            entry(card.entityId, "62000", "expense", "2026-12-18"),
            entry("", "9000", "expense", "2026-12-18"),
            entry(b.id, "30000", "expense", "2027-01-06")
        ), LocalDate.parse("2026-12-19"), YearMonth.parse("2026-12"))
        assertEquals(FinanceCashBook(350000, 50000, 20000), result)
    }
}
