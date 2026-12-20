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

    private fun stopOrder(vararg stops: DriveStop) = DriveStopOrder(listOf(DriveStopVersion("route", stops.toList(), false)), false)

    @Test fun returnScalesAreAnIndependentOrderedRouteWithLegacyDirectEdges() {
        val outbound = stopOrder(DriveStop(stopId, "Recife"))
        val first = DriveStop("10000000-0000-4000-8000-000000000003", "Fortaleza")
        val second = DriveStop("10000000-0000-4000-8000-000000000004", "Salvador")
        val returning = stopOrder(first, second)
        val combined = requireNotNull(travelRouteWithReturn(trip, outbound, returning))
        assertEquals(listOf("Recife", "Belém", "Fortaleza", "Salvador", "Aracaju"), combined.map { it.to })
        assertEquals(directReturnKey.from, combined[2].key.from)
        assertEquals(directReturnKey.to, combined.last().key.to)
        assertEquals(travelRouteLegs(trip, outbound), combined.take(2))
        assertEquals(listOf(directReturnLeg(trip)), travelReturnLegs(trip, stopOrder()))
        assertNull(travelRouteWithReturn(trip, outbound, stopOrder(DriveStop(stopId, "Duplicate"))))
        val tripId = "10000000-0000-4000-8000-000000000001"
        assertNotEquals(tripId, returnStopsId(tripId))
        assertEquals(returnStopsId(tripId), returnStopsId(tripId))
    }

    @Test fun returnStopChangeProtectsExistingFlightsAndActivities() {
        val outbound = stopOrder()
        val stop = DriveStop(stopId, "Recife")
        val existing = flight(directReturnLeg(trip), "2026-12-28T09:00", "2026-12-28T12:00")
        assertThrows(ReturnStopsInUseException::class.java) {
            validateReturnStopChange(trip, outbound, emptyList(), listOf(stop), listOf(existing), emptySet(), emptyList())
        }
        assertThrows(ReturnStopsInUseException::class.java) {
            validateReturnStopChange(trip, outbound, listOf(stop), emptyList(), emptyList(), emptySet(),
                listOf(item("stay", "2026-12-28T15:00", "2026-12-29T10:00", stop.id)))
        }
        validateReturnStopChange(trip, outbound, emptyList(), listOf(stop), emptyList(), emptySet(), emptyList())
        val legs = requireNotNull(travelRouteWithReturn(trip, outbound, stopOrder(stop)))
        val first = flight(legs[1], "2026-12-28T09:00", "2026-12-28T11:00")
        val second = flight(legs[2], "2026-12-28T10:00", "2026-12-28T12:00")
        assertTrue(travelScheduleConflicts(emptyList(), listOf(first, second), legs).isNotEmpty())
    }

    @Test fun summaryIncludesReturnScalesAndTheirAppointments() {
        val stop = DriveStop(stopId, "Recife")
        val returning = stopOrder(stop)
        val legs = requireNotNull(travelReturnLegs(trip, returning))
        val scheduled = flight(legs.first(), "2026-12-28T09:00", "2026-12-28T11:00")
        val appointment = item("activity", "2026-12-28T13:00", stop = stop.id)
        val summary = projectTravelSummary(trip, stopOrder(), DriveTimingOrder(listOf(DriveTimingVersion("t", listOf(scheduled), false)), false),
            DriveAgendaVersions(listOf(DriveAgendaVersion("a", listOf(appointment), false)), false),
            java.time.Instant.parse("2026-12-27T00:00:00Z"), false, returning)
        assertEquals(listOf("Aracaju", "Belém", "Recife", "Aracaju"), summary.waypoints)
        assertEquals(scheduled, summary.scheduledLegs.single().timing)
        assertEquals(listOf(appointment), summary.appointments)
    }
}
