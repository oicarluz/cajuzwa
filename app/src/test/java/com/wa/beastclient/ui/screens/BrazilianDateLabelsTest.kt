package com.wa.beastclient.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class BrazilianDateLabelsTest {
    @Test fun datesUseBrazilianOrderAndKeepTheYear() {
        assertEquals("02/01/2027", brazilianDateLabel("2027-01-02"))
        assertEquals("29/02/2028", brazilianDateLabel("2028-02-29"))
        assertEquals("31/12/2026 – 02/01/2027", brazilianPeriodLabel("2026-12-31", "2027-01-02"))
    }

    @Test fun localTimeDisplayDoesNotShiftTheTimeZone() {
        assertEquals("02/01/2027 06:05", brazilianLocalDateTimeLabel("2027-01-02T06:05:00"))
        assertEquals("", brazilianLocalDateTimeLabel(""))
    }
}
