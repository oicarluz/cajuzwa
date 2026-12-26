package com.wa.beastclient.domain.google
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class TravelMapTest{
    private fun item(title:String,day:String,time:String,address:String="",link:String="",stop:String="destination")=
        DriveAgendaItem(DriveAgendaItem.newId(),stop,"activity",title,address,link,"$day"+"T$time","-03:00","","",false)
    @Test fun sharedAddressPreservesSchemaAndOriginalLink(){
        val original=item("A","2026-12-27","09:00","Rua 1","https://example.org/ticket")
        val point=TravelMapPoint(-1.45,-48.49)
        val pinned=original.copy(address=requireNotNull(travelMapAddressWithPoint(original.address,point)))
        assertEquals("Rua 1",travelMapAddressText(pinned.address))
        assertEquals(point,travelMapPoint(pinned))
        assertEquals(original.link,pinned.link)
        assertTrue(validDriveAgendaItem(pinned))
        assertEquals(original.fields().keys,pinned.fields().keys)
        val trip=DriveAgendaItem.newId()
        val op=agendaOperation(trip,null,listOf(pinned))
        val round=projectDriveAgenda(listOf(DriveRecord(DriveOp.read(op.json()),true)),trip).versions.single().items.single()
        assertEquals(pinned,round)
        assertEquals(pinned.address,travelMapEditedAddress(pinned,pinned.title,pinned.stopId,"Rua 1"))
        assertEquals("Rua 2",travelMapEditedAddress(pinned,pinned.title,pinned.stopId,"Rua 2"))
        assertNull(travelMapAddressWithPoint("a".repeat(300),point))
        assertNull(parseTravelMapPoint("NaN,200"))
    }
    @Test fun mapUsesConfirmedMarkerNotViewportOrShortLink(){
        val a=item("A","2026-12-27","09:00",link="https://www.google.com/maps/search/?api=1&query=-1.45%2C-48.49")
        assertEquals(TravelMapPoint(-1.45,-48.49),travelMapPoint(a))
        assertNull(travelMapPoint(a.copy(link="https://www.google.com/maps/@-1.45,-48.49,15z")))
        assertNull(travelMapPoint(a.copy(link="https://maps.app.goo.gl/abc")))
        assertNull(travelMapPoint(a.copy(link="https://example.org/?query=-1.45,-48.49")))
    }
    @Test fun chronologicalDailyStopsDoNotBridgeMissingOrOtherCities(){
        val a=item("A","2026-12-27","09:00","-1.45,-48.49")
        val b=item("B","2026-12-27","10:30")
        val c=item("C","2026-12-27","12:00","-1.46,-48.49")
        val d=item("D","2026-12-27","15:00","-1.47,-48.50")
        val e=item("E","2026-12-28","09:00","-1.48,-48.50")
        val f=item("F","2026-12-27","17:00","-1.49,-48.51",stop="origin")
        val items=listOf(f,c,a,e,b,d)
        val day=LocalDate.parse("2026-12-27")
        val stops=travelMapStops(items,mapOf("destination" to "Belém","origin" to "Aracaju"),day)
        assertEquals(listOf("A","B","C","D","F"),stops.map{it.item.title})
        assertEquals(listOf(1,2,3,4,5),stops.map{it.number})
        assertEquals(listOf(listOf("C","D")),travelMapRouteGroups(stops).map{it.map{row->row.item.title}})
        assertEquals(3,travelMapDates(items,"2026-12-26","2026-12-28").size)
    }
    @Test fun osrmGeometriesAreParsedAsActualLegsAndErrorsRejected(){
        val stops=travelMapStops(listOf(item("A","2026-12-27","09:00","-1.45,-48.49"),item("B","2026-12-27","10:00","-1.46,-48.50")),mapOf("destination" to "Belém"),LocalDate.parse("2026-12-27"))
        val result=parseTravelMapRoute("""{"code":"Ok","routes":[{"legs":[{"distance":1500,"duration":600,"steps":[{"geometry":{"type":"LineString","coordinates":[[-48.49,-1.45],[-48.495,-1.455],[-48.50,-1.46]]}}]}]}]}""",stops)
        assertEquals(3,result.single().points.size)
        assertEquals(stops.first().item.id,result.single().from)
        assertEquals(600.0,result.single().seconds,0.0)
        assertThrows(Exception::class.java){parseTravelMapRoute("""{"code":"NoRoute"}""",stops)}
        val p=TravelMapPoint(-1.45,-48.49)
        val round=travelMapUnproject(travelMapProject(p))
        assertEquals(p.latitude,round.latitude,1e-7)
        assertEquals(p.longitude,round.longitude,1e-7)
        assertNotNull(travelMapFit(stops.mapNotNull{it.point},360.0,400.0))
    }
    @Test fun radiusSeparatesCitiesAndFarStopsWithoutLosingUnlocatedEntries(){
        val day=LocalDate.parse("2026-12-26")
        val rows=listOf(
            item("Recife centro",day.toString(),"08:00","-8.05,-34.88",stop="origin"),
            item("Recife longe",day.toString(),"09:00","-8.65,-34.88",stop="origin"),
            item("Recife perto",day.toString(),"10:00","-8.10,-34.90",stop="origin"),
            item("Fortaleza",day.toString(),"15:00","-3.73,-38.52",stop="destination"),
            item("Fortaleza sem ponto",day.toString(),"16:00",stop="destination"))
        val all=travelMapStops(rows,mapOf("origin" to "Recife","destination" to "Fortaleza"),day)
        val regions=travelMapRegions(all)
        assertEquals(3,regions.size)
        assertEquals(listOf("Recife centro","Recife perto"),regions.first().stops.map{it.item.title})
        assertEquals(listOf("Fortaleza","Fortaleza sem ponto"),regions.last().stops.map{it.item.title})
        assertEquals("Recife",travelMapDefaultRegion(regions,java.time.Instant.parse("2026-12-26T11:30:00Z"),true)?.city)
        assertEquals("Fortaleza",travelMapDefaultRegion(regions,java.time.Instant.parse("2026-12-26T19:00:00Z"),true)?.city)
        assertEquals(regions[0],travelMapDefaultRegion(regions,java.time.Instant.MAX,false))
        val near=travelMapRenumber(travelMapNearbyStops(all,TravelMapPoint(-8.05,-34.88)))
        assertEquals(listOf(1,2),near.map{it.number})
        assertEquals(listOf(1,3),near.map{it.sequence})
        assertTrue(travelMapRouteGroups(near).isEmpty()) // Do not bridge a hidden intermediate stop.
        assertTrue(travelMapNearbyStops(all,TravelMapPoint(0.0,0.0)).isEmpty())
        assertTrue(travelMapDistanceKm(requireNotNull(all[0].point),requireNotNull(all[1].point))>50)
    }
    @Test fun radiusUsesEarthDistanceIncludingAntimeridian(){
        assertTrue(travelMapDistanceKm(TravelMapPoint(0.0,179.9),TravelMapPoint(0.0,-179.9))<50)
        assertEquals(0.0,travelMapDistanceKm(TravelMapPoint(0.0,0.0),TravelMapPoint(0.0,0.0)),0.000001)
    }
}
