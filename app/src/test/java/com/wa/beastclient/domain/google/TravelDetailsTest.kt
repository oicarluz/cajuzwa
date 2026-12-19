package com.wa.beastclient.domain.google

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TravelDetailsTest {
    private fun sample() = JSONObject(checkNotNull(javaClass.getResourceAsStream("/carluz-tripdetails-valid.json"))
        .bufferedReader().use { it.readText() })

    @Test fun sharedFixtureRoundTripsWithoutAlteringLegacyNamespaces() {
        val operation = DriveOp.read(sample())
        assertTrue(DriveNamespace.TRAVEL_DETAILS.accepts(operation.kind))
        assertFalse(DriveNamespace.TRAVEL.accepts(operation.kind))
        assertFalse(DriveNamespace.TRAVEL_AGENDA.accepts(operation.kind))
        assertTrue(operation.sameContent(DriveOp.read(operation.json())))
        assertEquals("2026-12-24", operation.data?.get("startDate"))
    }

    @Test fun invertedPeriodAndFractionalMinorUnitsAreRejected() {
        val inverted = sample()
        inverted.getJSONObject("data").put("endDate", "2026-12-23")
        assertThrows(DriveIntegrityException::class.java) { DriveOp.read(inverted) }
        val fractional = sample()
        fractional.getJSONObject("data").getJSONArray("hotels").getJSONObject(0).put("amountMinor", 0.5)
        assertThrows(DriveIntegrityException::class.java) { DriveOp.read(fractional) }
    }

    @Test fun legacyNoDatesAndDivergentHeadsArePreserved() {
        val fixture = DriveOp.read(sample())
        val data = mapOf("startDate" to "", "endDate" to "", "transports" to emptyList<Any>(), "hotels" to emptyList<Any>())
        val a = tripDetailsOperation(fixture.entityId, listOf(fixture.opId), data)
        val b = tripDetailsOperation(fixture.entityId, listOf(fixture.opId), fixture.data!!)
        val heads = tripDetailsHeads(listOf(fixture,a,b).map { DriveRecord(it, false) }, fixture.entityId)
        assertEquals(setOf(a.opId,b.opId), heads.map(DriveOp::opId).toSet())
    }
}
