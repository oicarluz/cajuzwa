package com.wa.beastclient.domain.google

import org.junit.Assert.*
import org.junit.Test

class TravelScheduleTest {
    private val trip = DriveTrip("Belém", "Aracaju", "Belém")
    private val stopId = "10000000-0000-4000-8000-000000000002"
    private val route = listOf(
        DriveRouteLeg(DriveLegKey("origin", stopId), "Aracaju", "Recife"),
        DriveRouteLeg(DriveLegKey(stopId, "destination"), "Recife", "Belém"),
        directReturnLeg(trip)
    )
    private fun item(type: String, start: String, end: String = "", stop: String = "destination", offset: String = "-03:00") =
        DriveAgendaItem(DriveAgendaItem.newId(), stop, type, type, "", "", start, offset,
            end, if (end.isBlank()) "" else offset, false)
    private fun flight(edge: DriveRouteLeg, start: String, end: String, offset: String = "-03:00") =
        DriveLegTiming(edge.key.from, edge.key.to, start, offset, end, offset)
    private fun conflict(items: List<DriveAgendaItem>, flights: List<DriveLegTiming> = emptyList()) =
        travelScheduleConflicts(items, flights, route)

    @Test fun activitiesMayFitWithinSameStopHotelButNotEachOther() {
        val stay = item("stay", "2026-12-24T15:00", "2026-12-27T12:00")
        val visit = item("activity", "2026-12-25T10:00", "2026-12-25T12:00")
        val walk = item("activity", "2026-12-25T11:30", "2026-12-25T13:00")
        assertTrue(conflict(listOf(stay, visit)).isEmpty())
        assertEquals(1, conflict(listOf(stay, visit, walk)).size)
        assertEquals(1, conflict(listOf(stay, visit.copy(stopId = stopId))).size)
        assertEquals(1, conflict(listOf(stay, visit.copy(startLocal = "2026-12-24T14:00"))).size)
    }

    @Test fun hotelCannotOverlapHotelOrTransportAndBackToBackIsAllowed() {
        val stay = item("stay", "2026-12-24T15:00", "2026-12-27T12:00")
        val other = item("stay", "2026-12-26T15:00", "2026-12-28T12:00")
        assertEquals(1, conflict(listOf(stay, other)).size)
        val overlapping = flight(route.last(), "2026-12-27T11:30", "2026-12-27T14:00")
        assertEquals(1, conflict(listOf(stay), listOf(overlapping)).size)
        val adjacent = overlapping.copy(departLocal = "2026-12-27T12:00")
        assertTrue(conflict(listOf(stay), listOf(adjacent)).isEmpty())
    }

    @Test fun timedPointsAndDifferentOffsetsAreComparedByActualInstant() {
        val flight = flight(route.first(), "2026-12-24T09:00", "2026-12-24T11:00")
        val during = item("activity", "2026-12-24T10:30", offset = "-02:00")
        val after = item("activity", "2026-12-24T12:00", offset = "-02:00")
        assertEquals(1, conflict(listOf(during), listOf(flight)).size)
        assertTrue(conflict(listOf(after), listOf(flight)).isEmpty())
        assertEquals(1, conflict(listOf(after, after.copy(id = DriveAgendaItem.newId()))).size)
        assertTrue(conflict(listOf(after.copy(startLocal = "2026-12-24")), listOf(flight)).isEmpty())
    }

    @Test fun aLaterRouteLegCannotDepartBeforeAnEarlierLegArrives() {
        val first = flight(route.first(), "2026-12-25T11:00", "2026-12-25T13:00")
        val second = flight(route[1], "2026-12-24T10:00", "2026-12-24T12:00")
        assertEquals(1, conflict(emptyList(), listOf(second, first)).size)
        val next = second.copy(departLocal = "2026-12-25T13:00", arriveLocal = "2026-12-25T15:00")
        assertTrue(conflict(emptyList(), listOf(next, first)).isEmpty())
    }

    @Test fun validationRejectsNewConflictsButAllowsRepairAndNonScheduleChanges() {
        val a = item("activity", "2026-12-25T10:00", "2026-12-25T12:00")
        val b = item("activity", "2026-12-25T11:00", "2026-12-25T14:00")
        assertTrue(runCatching { validateTravelAgendaChange(listOf(a), listOf(a,b), emptyList(), route) }
            .exceptionOrNull() is TravelScheduleConflictException)
        validateTravelAgendaChange(listOf(a,b), listOf(a,b.copy(title = "Edited")), emptyList(), route)
        validateTravelAgendaChange(listOf(a,b), listOf(a), emptyList(), route)
        val flight = flight(route.last(), "2026-12-25T10:30", "2026-12-25T11:30")
        assertTrue(runCatching { validateTravelTimingChange(emptyList(), listOf(flight), listOf(a), route) }
            .exceptionOrNull() is TravelScheduleConflictException)
        val hotel = item("stay", "2026-12-25")
        assertFalse(validTravelScheduleFields(hotel))
        assertTrue(validTravelScheduleFields(hotel.copy(title = "Edited"), hotel))
    }
}
