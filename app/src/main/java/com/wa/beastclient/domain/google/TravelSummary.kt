package com.wa.beastclient.domain.google

import java.time.Instant

internal enum class TravelSummaryStatus {
    Ready, Missing, Conflict, Incomplete,
}

internal data class TravelSummaryLeg(val route: DriveRouteLeg, val timing: DriveLegTiming, val underway: Boolean)

internal data class TravelSummary(
    val waypoints: List<String>?,
    val routeStatus: TravelSummaryStatus,
    val timingStatus: TravelSummaryStatus,
    val agendaStatus: TravelSummaryStatus,
    val leg: TravelSummaryLeg?,
    val scheduledLegs: List<TravelSummaryLeg>,
    val appointments: List<DriveAgendaItem>,
    val pending: Boolean,
)

/** A read-only projection. Unknown data and unresolved histories are distinct from empty plans. */
internal fun projectTravelSummary(
    trip: DriveTrip,
    stops: DriveStopOrder?,
    timing: DriveTimingOrder?,
    agenda: DriveAgendaVersions?,
    now: Instant,
    tripPending: Boolean,
    returnStops: DriveStopOrder = DriveStopOrder(emptyList(), false),
): TravelSummary {
    fun status(incomplete: Boolean?, count: Int?) = when {
        incomplete == null || count == null -> TravelSummaryStatus.Missing
        incomplete -> TravelSummaryStatus.Incomplete
        count > 1 -> TravelSummaryStatus.Conflict
        else -> TravelSummaryStatus.Ready
    }
    val outboundStatus = status(stops?.incomplete, stops?.versions?.size)
    val returnStatus = status(returnStops.incomplete, returnStops.versions.size)
    val routeStatus = if (outboundStatus != TravelSummaryStatus.Ready) outboundStatus else returnStatus
    val timingStatus = status(timing?.incomplete, timing?.versions?.size)
    val agendaStatus = status(agenda?.incomplete, agenda?.versions?.size)
    val hasReturn = plannedReturn(trip, returnStops, timing?.versions?.singleOrNull()?.legs.orEmpty().map { it.key }.toSet())
    val route = stops?.takeIf { routeStatus == TravelSummaryStatus.Ready }?.let {
        if (hasReturn) travelRouteWithReturn(trip, it, returnStops) else travelRouteLegs(trip, it)
    }
    val edges = route.orEmpty().associateBy { it.key }
    val sortByDeparture = compareBy<TravelSummaryLeg> { it.timing.departureInstant() }
    val scheduled = if (timingStatus == TravelSummaryStatus.Ready)
        timing?.versions?.singleOrNull()?.legs.orEmpty().mapNotNull { leg ->
            val edge = edges[leg.key] ?: return@mapNotNull null
            val depart = leg.departureInstant() ?: return@mapNotNull null
            val arrive = leg.arrivalInstant() ?: return@mapNotNull null
            if (arrive <= depart) null else TravelSummaryLeg(edge, leg, depart <= now && now < arrive)
        }.sortedWith(sortByDeparture)
    else emptyList()

    val remaining = scheduled.filter { it.timing.arrivalInstant()?.let { arrive -> now < arrive } == true }
    val stopIds = (stops?.versions?.singleOrNull()?.stops.orEmpty() + returnStops.versions.singleOrNull()?.stops.orEmpty())
        .takeIf { routeStatus == TravelSummaryStatus.Ready }.orEmpty().map { it.id }.toSet()
    val commitments = if (agendaStatus == TravelSummaryStatus.Ready)
        tripAgendaDays(agenda?.versions?.singleOrNull()?.items.orEmpty(), now).current
            .filter { item -> item.startLocal.isNotEmpty() &&
                (item.stopId in stopIds || item.stopId == "origin" || item.stopId == "destination") }.take(3)
    else emptyList()

    return TravelSummary(route?.let { legs -> legs.firstOrNull()?.let { first -> listOf(first.from) + legs.map { it.to } } },
        routeStatus, timingStatus, agendaStatus,
        remaining.firstOrNull { it.underway } ?: remaining.firstOrNull(), scheduled, commitments,
        tripPending || stops?.versions.orEmpty().any { it.pending } || returnStops.versions.any { it.pending } ||
            timing?.versions.orEmpty().any { it.pending } || agenda?.versions.orEmpty().any { it.pending })
}

internal data class TravelCopyLabels(
    val route: String, val legs: String, val departure: String, val arrival: String,
    val appointments: String, val pending: String, val missing: String, val conflict: String,
    val incomplete: String, val noLeg: String, val noAppointment: String,
)

/** Export only the fields meant for the itinerary, never addresses, links or account details. */
internal fun formatTravelSummaryCopy(title: String, summary: TravelSummary, labels: TravelCopyLabels): String {
    fun status(value: TravelSummaryStatus) = when (value) {
        TravelSummaryStatus.Missing -> labels.missing
        TravelSummaryStatus.Conflict -> labels.conflict
        TravelSummaryStatus.Incomplete -> labels.incomplete
        TravelSummaryStatus.Ready -> labels.missing
    }
    fun stamp(local: String, offset: String) = local.replace('T', ' ') + " (UTC" + offset + ")"
    return buildString {
        appendLine(title)
        if (summary.pending) appendLine(labels.pending)
        appendLine()
        appendLine(labels.route)
        val route = summary.waypoints?.takeIf { summary.routeStatus == TravelSummaryStatus.Ready }
        appendLine(route?.joinToString(" → ") ?: status(summary.routeStatus))
        appendLine()
        appendLine(labels.legs)
        when {
            route == null -> appendLine(status(summary.routeStatus))
            summary.timingStatus != TravelSummaryStatus.Ready -> appendLine(status(summary.timingStatus))
            summary.scheduledLegs.isEmpty() -> appendLine(labels.noLeg)
            else -> summary.scheduledLegs.forEach { (edge, timing) ->
                appendLine(edge.from + " → " + edge.to)
                appendLine(labels.departure + ": " + stamp(timing.departLocal, timing.departOffset))
                appendLine(labels.arrival + ": " + stamp(timing.arriveLocal, timing.arriveOffset))
            }
        }
        appendLine()
        appendLine(labels.appointments)
        when {
            summary.agendaStatus != TravelSummaryStatus.Ready -> appendLine(status(summary.agendaStatus))
            summary.appointments.isEmpty() -> appendLine(labels.noAppointment)
            else -> summary.appointments.forEach { item ->
                appendLine(item.title + " · " + stamp(item.startLocal, item.startOffset))
            }
        }
    }.trimEnd()
}
