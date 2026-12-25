package com.wa.beastclient.domain.google

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FinanceMoneyTest {
    @Test fun parsesExactCentsWithCommaOrPoint() {
        assertEquals(101L, financeCents("1,01"))
        assertEquals(101L, financeCents("1.01"))
        assertEquals(100L, financeCents("1"))
        assertEquals(123456L, financeCents("R$ 1.234,56"))
        assertEquals(123400L, financeCents("1.234"))
        assertEquals(99999999999L, financeCents("999999999,99"))
    }
    @Test fun rejectsZeroNegativeAndAmbiguousPrecision() {
        listOf("0", "-1", "1,001", "1.23,45", "1000000000", "1e2", "").forEach {
            assertNull(it, financeCents(it))
        }
    }
    @Test fun rejectsImpossibleDates() {
        assertEquals("2028-02-29", parseFinanceDate("2028-02-29").toString())
        assertNull(parseFinanceDate("2026-02-29"))
        assertNull(parseFinanceDate("2026-2-01"))
    }
}
