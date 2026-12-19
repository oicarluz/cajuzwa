package com.wa.beastclient.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class CajuzIgDiagnosticTest {
    @Test fun expiredSessionIsNotANetworkFailure() {
        assertEquals("IG-D01", cajuzIgDiagnostic(401))
    }

    @Test fun refusalsAndRateLimitsAreNotRetriedAsNetworkFailures() {
        assertEquals("IG-D02", cajuzIgDiagnostic(403))
        assertEquals("IG-D02", cajuzIgDiagnostic(429))
    }

    @Test fun unexpectedOrOversizedPayloadDoesNotLookLikeAnEmptyInbox() {
        listOf(200, 413, 422).forEach { assertEquals("IG-D03", cajuzIgDiagnostic(it)) }
    }

    @Test fun transportFailureOnlyUsesTheGenericCode() {
        listOf(0, 503).forEach { assertEquals("IG-D04", cajuzIgDiagnostic(it)) }
    }
}
