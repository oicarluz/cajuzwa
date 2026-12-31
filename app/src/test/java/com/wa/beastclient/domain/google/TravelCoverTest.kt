package com.wa.beastclient.domain.google

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TravelCoverTest {
    private val trip = "10000000-0000-4000-8000-000000000001"
    private val other = "10000000-0000-4000-8000-000000000002"
    private val photoA = "20000000-0000-4000-8000-000000000001"
    private val photoB = "20000000-0000-4000-8000-000000000002"

    @Test fun compatibleWireRoundTripAndIsolatedByTrip() {
        val op = tripCoverOperation(trip, emptyList(), photoA)
        assertTrue(op.sameContent(DriveOp.read(op.json())))
        assertEquals(photoA, projectTripCover(listOf(DriveRecord(op, false)), trip).attachmentId)
        assertNull(projectTripCover(listOf(DriveRecord(op, false)), other).attachmentId)
        val remove = tripCoverOperation(trip, listOf(op.opId), null)
        assertTrue(remove.json().getJSONObject("data").isNull("attachmentId"))
        assertNull(projectTripCover(listOf(DriveRecord(op, false), DriveRecord(remove, true)), trip).attachmentId)
        assertTrue(projectTripCover(listOf(DriveRecord(remove, true)), trip).incomplete)
        assertTrue(runCatching { tripCoverOperation(trip, emptyList(), "not-an-id") }.isFailure)
    }


}
