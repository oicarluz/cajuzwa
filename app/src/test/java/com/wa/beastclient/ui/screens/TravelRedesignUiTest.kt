package com.wa.beastclient.ui.screens

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.wa.beastclient.domain.google.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "pt-rBR-w360dp-h800dp")
class TravelRedesignUiTest {
    @get:Rule val ui = createComposeRule()
    private val trip = DriveTrip("Belém", "Aracaju", "Belém")
    private val tripId = "10000000-0000-4000-8000-000000000001"
    private val stopId = "10000000-0000-4000-8000-000000000002"
    private val hotelId = "10000000-0000-4000-8000-000000000003"
    private val activityId = "10000000-0000-4000-8000-000000000004"
    private val clock = Instant.parse("2026-12-24T08:00:00Z")
    private val stays = listOf(
        DriveAgendaItem(hotelId, "destination", "stay", "Hotel Beira-Rio", "", "",
            "2026-12-24T15:00", "-03:00", "2026-12-27T12:00", "-03:00", false),
        DriveAgendaItem(activityId, "destination", "activity", "Ver-o-Peso", "", "https://example.com/",
            "2026-12-25T09:30", "-03:00", "", "", false)
    )
    private val timings = listOf(
        DriveLegTiming("origin", stopId, "2026-12-24T09:15", "-03:00", "2026-12-24T10:15", "-03:00"),
        DriveLegTiming(stopId, "destination", "2026-12-24T12:40", "-03:00", "2026-12-24T16:30", "-03:00")
    )
    private fun persisted(op: DriveOp) = DriveRecord(DriveOp.read(op.json()), pending = true)
    private fun restoredRows(): List<TravelTimelineRow> {
        val stops = projectDriveStops(listOf(persisted(stopOrderOperation(tripId, null, listOf(DriveStop(stopId, "Recife"))))), tripId)
        val legs = requireNotNull(travelRouteLegs(trip, stops))
        val timing = projectDriveTiming(listOf(persisted(timingOrderOperation(tripId, null, timings))), tripId).versions.single().legs
        val agenda = projectDriveAgenda(listOf(persisted(agendaOperation(tripId, null, stays))), tripId).versions.single().items
        return travelTimelineRows(trip, legs, timing, agenda, mapOf(legs.first().key to ("LATAM" to "")),
            mapOf(hotelId to "350,00"), mapOf(activityId to "test-photo"), clock)
    }

    @Test fun dailyMapOffersConfirmedPinWithoutMakingNetworkRequests(){
        val row=stays.last()
        var saved:TravelMapPoint?=null
        ui.setContent{
            MaterialTheme{
                TravelDailyMap(listOf(row),mapOf("destination" to "Belém"),"2026-12-25","2026-12-25",
                    false,true,onEdit={},onPin={_,p->saved=p;true},onList={},modifier=Modifier.fillMaxSize())
            }
        }
        val ctx=org.robolectric.RuntimeEnvironment.getApplication()
        ui.onNodeWithText(ctx.getString(com.wa.beastclient.R.string.carluz_map_locate)).assertHasClickAction().performClick()
        ui.onNodeWithTag("travel-map-coordinates").performTextInput("-1.45,-48.49")
        ui.onNodeWithText(ctx.getString(com.wa.beastclient.R.string.carluz_map_save_pin)).assertIsEnabled().performClick()
        ui.runOnIdle{assertEquals(TravelMapPoint(-1.45,-48.49),saved)}
    }

    @Test fun sameDayMapCanSwitchCityWithoutLoadingDistantStops(){
        val rows=listOf(stays.last().copy(stopId="origin",title="Recife cedo"),
            stays.last().copy(id=hotelId,stopId="destination",title="Belém tarde",startLocal="2026-12-25T17:00"))
        ui.setContent{
            MaterialTheme{
                TravelDailyMap(rows,mapOf("origin" to "Recife","destination" to "Belém"),"2026-12-25","2026-12-25",
                    false,true,onEdit={},onPin={_,_->true},onList={},modifier=Modifier.fillMaxSize())
            }
        }
        ui.onNodeWithText("Recife").assertExists()
        ui.onNodeWithText("Belém").performClick()
        ui.onNodeWithText("1/2 • 50 km").assertExists()
        ui.onNodeWithText("Ponto a ponto").performClick()
        ui.onNodeWithText("Belém tarde").assertExists()
        ui.onNodeWithText("Recife cedo").assertDoesNotExist()
    }

    @Test fun reopeningExistingDriveRecordsKeepsStopsTransportHotelAndActivity() {
        val rows = restoredRows()
        assertEquals(5, rows.size)
        assertTrue(rows.any { it.city == "Recife" })
        assertTrue(rows.any { it.subtitle.contains("LATAM") })
        assertTrue(rows.any { it.title == "Hotel Beira-Rio" && it.subtitle.contains("350,00") })
        assertTrue(rows.any { it.title == "Ver-o-Peso" && it.photoId == "test-photo" })
        assertEquals(35000L, travelPriceMinor("350,00") ?: -1L)
        assertNull(travelPriceMinor("350,000"))
    }

    @Test fun unscheduledFlightCanStillBeRemovedAndOtherRowsRemain() {
        val route = listOf(DriveRouteLeg(DriveLegKey("origin", "destination"), trip.origin, trip.destination))
        val transport = mapOf(route.single().key to ("LATAM" to "LA 123"))
        val rows = travelTimelineRows(trip, route, emptyList(), stays, transport, emptyMap(), emptyMap(), clock)
        assertEquals(route.single(), rows.single { it.type == "flight" }.leg)
        assertEquals(4, rows.size)
        val removed = travelTimelineRows(trip, route, emptyList(), stays, emptyMap(), emptyMap(), emptyMap(), clock)
        assertEquals(setOf(activityId, hotelId, "checkout:$hotelId"), removed.map { it.id }.toSet())
    }

    @Test fun hotelsHaveChronologicalCheckInAndCheckOutAroundActivities() {
        val rows = restoredRows()
        val checkIn = rows.indexOfFirst { it.id == hotelId }
        val activity = rows.indexOfFirst { it.id == activityId }
        val checkOut = rows.indexOfFirst { it.id == "checkout:$hotelId" }
        assertTrue(checkIn >= 0 && checkIn < activity && activity < checkOut)
        assertEquals("2026-12-27", rows[checkOut].day)
        assertTrue(rows.zipWithNext().all { (a, b) -> !a.instant!!.isAfter(b.instant!!) })
    }

    @Test fun coverActionIsAvailableOnExistingTripCard() {
        var coverPicked = false
        ui.setContent {
            MaterialTheme {
                TravelHero("Belém", "Aracaju → Belém", "24 dez – 27 dez", null,
                    modifier = Modifier, compact = true, onCover = { coverPicked = true })
            }
        }
        ui.onNodeWithText("Capa da viagem").assertHasClickAction().performClick()
        ui.runOnIdle { assertTrue(coverPicked) }
    }

    @Test fun lightTimeline() = showTimeline(false)
    @Test fun darkTimeline() = showTimeline(true)

    private fun showTimeline(dark: Boolean) {
        val photo = Bitmap.createBitmap(256, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(0xff357b82.toInt()) }.asImageBitmap()
        val rows = restoredRows()
        ui.setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Surface {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TravelHero("Belém", "Aracaju → Recife → Belém", "24 dez – 27 dez", photo)
                        TravelTimeline(rows, "2026-12-24", "2026-12-27", clock, { if (it == null) null else photo }, {})
                    }
                }
            }
        }
        ui.onNodeWithText("Belém").assertExists()
        ui.onNodeWithText("09:15 · Aracaju → Recife").assertExists()
        capture(if (dark) "timeline-dark" else "timeline-light")
        ui.onNodeWithText("25").performClick()
        ui.onNodeWithText("09:30 · Ver-o-Peso").assertExists()
        ui.onNodeWithText("09:15 · Aracaju → Recife").assertDoesNotExist()
    }

    private fun capture(name: String) {
        val dir = File("build/travel-preview").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
