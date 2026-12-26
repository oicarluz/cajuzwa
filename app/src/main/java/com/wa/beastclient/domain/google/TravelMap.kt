package com.wa.beastclient.domain.google

import java.net.URI
import java.net.URLDecoder
import java.time.LocalDate
import java.time.Instant
import java.util.Locale
import kotlin.math.*
import org.json.JSONObject

/** Backwards-compatible coordinate suffix within the existing shared address field. */
internal data class TravelMapPoint(val latitude:Double,val longitude:Double) {
    init { require(latitude.isFinite() && longitude.isFinite() && latitude in -85.05112878..85.05112878 && longitude in -180.0..180.0) }
    fun wire()=String.format(Locale.US,"%.6f,%.6f",latitude,longitude)
    fun osrm()=String.format(Locale.US,"%.6f,%.6f",longitude,latitude)
}
private val gpsSuffix=Regex("\\s*\\| GPS:\\s*([^|]+)$")
internal fun parseTravelMapPoint(value:String):TravelMapPoint? {
    val parts=value.trim().split(",").map{it.trim()}
    if(parts.size!=2)return null
    return runCatching{TravelMapPoint(parts[0].toDouble(),parts[1].toDouble())}.getOrNull()
}
internal fun travelMapAddressText(address:String):String {
    if(address.startsWith("GPS: ")&&parseTravelMapPoint(address.removePrefix("GPS: "))!=null)return ""
    val match=gpsSuffix.find(address)
    return if(match!=null&&parseTravelMapPoint(match.groupValues[1])!=null)address.substring(0,match.range.first).trim() else address
}
internal fun travelMapEditedAddress(original:DriveAgendaItem?,title:String,city:String,address:String):String {
    val clean=trimDriveTripField(address)
    return if(original!=null&&title.trim()==original.title&&city==original.stopId&&clean==travelMapAddressText(original.address))original.address else clean
}
internal fun travelMapAddressWithPoint(address:String,point:TravelMapPoint):String? {
    val clean=travelMapAddressText(address).takeUnless{parseTravelMapPoint(it)!=null}.orEmpty()
    val next=if(clean.isEmpty())"GPS: ${point.wire()}" else "${clean} | GPS: ${point.wire()}"
    return next.takeIf{it.length<=300}
}
internal fun travelMapPoint(item:DriveAgendaItem):TravelMapPoint? {
    gpsSuffix.find(item.address)?.groupValues?.getOrNull(1)?.let(::parseTravelMapPoint)?.let{return it}
    if(item.address.startsWith("GPS: "))parseTravelMapPoint(item.address.removePrefix("GPS: "))?.let{return it}
    parseTravelMapPoint(item.address)?.let{return it}
    // Only explicit marker coordinates, never a map viewport (@lat,lon), and never resolve shortened links.
    val uri=runCatching{URI(item.link)}.getOrNull()?:return null
    if(!uri.scheme.equals("https",true)||uri.userInfo!=null)return null
    val host=uri.host?.lowercase(Locale.ROOT)?:return null
    val params=uri.rawQuery.orEmpty().split("&").mapNotNull{part->
        val k=part.substringBefore("=")
        val v=runCatching{URLDecoder.decode(part.substringAfter("=",""),"UTF-8")}.getOrNull()?:return@mapNotNull null
        k to v
    }.toMap()
    return when(host){
        "www.google.com","maps.google.com","google.com","www.google.com.br","maps.google.com.br" ->
            (params["query"]?:params["q"])?.let(::parseTravelMapPoint)
        "www.openstreetmap.org","openstreetmap.org" -> parseTravelMapPoint("${params["mlat"]},${params["mlon"]}")
        else -> null
    }
}
internal data class TravelMapStop(val number:Int,val item:DriveAgendaItem,val city:String,val point:TravelMapPoint?,val sequence:Int=number)
internal fun travelMapDates(items:List<DriveAgendaItem>,start:String,end:String):List<LocalDate>{
    val planned=items.filter{it.type=="activity"||it.type=="stay"}.mapNotNull{runCatching{LocalDate.parse(it.startLocal.take(10))}.getOrNull()}.distinct()
    val a=runCatching{LocalDate.parse(start)}.getOrNull()
    val b=runCatching{LocalDate.parse(end)}.getOrNull()
    val span=if(a!=null&&b!=null&&!b.isBefore(a)&&java.time.temporal.ChronoUnit.DAYS.between(a,b)<=366)
        generateSequence(a){it.plusDays(1).takeUnless{d->d.isAfter(b)}}.toList() else emptyList()
    return (planned+span).distinct().sorted()
}
internal fun travelMapStops(items:List<DriveAgendaItem>,cities:Map<String,String>,day:LocalDate):List<TravelMapStop> =
    items.filter{it.type in setOf("activity","stay")&&it.startLocal.take(10)==day.toString()}
        .sortedWith(compareBy<DriveAgendaItem>({agendaInstant(it.startLocal,it.startOffset,false)?:Instant.MAX},{it.id}))
        .mapIndexed{i,it->TravelMapStop(i+1,it,cities[it.stopId].orEmpty(),travelMapPoint(it))}

/** Regional filters use geodesic distance, not screen zoom or city-name guesses. */
internal const val TRAVEL_MAP_RADIUS_KM=50.0
internal fun travelMapDistanceKm(a:TravelMapPoint,b:TravelMapPoint):Double{
    val lat1=Math.toRadians(a.latitude);val lat2=Math.toRadians(b.latitude)
    val dLat=lat2-lat1;val dLon=Math.toRadians(b.longitude-a.longitude)
    val h=sin(dLat/2).pow(2)+cos(lat1)*cos(lat2)*sin(dLon/2).pow(2)
    return 6371.0088*2*asin(sqrt(h.coerceIn(0.0,1.0)))
}
internal data class TravelMapRegion(val key:String,val city:String,val stops:List<TravelMapStop>,val anchor:TravelMapPoint?)
internal fun travelMapRegions(stops:List<TravelMapStop>):List<TravelMapRegion>{
    val regions=mutableListOf<TravelMapRegion>()
    for((_,cityStops) in stops.groupBy{it.item.stopId}){
        val clusters=mutableListOf<MutableList<TravelMapStop>>()
        for(stop in cityStops.filter{it.point!=null}){
            val cluster=clusters.firstOrNull{travelMapDistanceKm(requireNotNull(it.first().point),requireNotNull(stop.point))<=TRAVEL_MAP_RADIUS_KM}
            if(cluster!=null)cluster.add(stop)else clusters.add(mutableListOf(stop))
        }
        if(clusters.isEmpty())clusters.add(cityStops.toMutableList())
        else for(stop in cityStops.filter{it.point==null}){
            // Unlocated stops remain reachable in their itinerary region; never invent coordinates.
            val cluster=clusters.minBy{c->c.minOf{abs(it.sequence-stop.sequence)}}
            cluster.add(stop)
        }
        for(cluster in clusters){
            val anchor=cluster.firstOrNull{it.point!=null}
            val sorted=cluster.sortedBy{it.sequence}
            regions.add(TravelMapRegion(anchor?.item?.id?:sorted.first().item.id,sorted.first().city,sorted,anchor?.point))
        }
    }
    return regions.sortedBy{it.stops.first().sequence}
}
internal fun travelMapDefaultRegion(regions:List<TravelMapRegion>,now:Instant,isToday:Boolean):TravelMapRegion?{
    if(!isToday)return regions.firstOrNull()
    val latest=regions.flatMap{r->r.stops.map{r to it}}
        .mapNotNull{(r,s)->agendaInstant(s.item.startLocal,s.item.startOffset,false)?.let{Triple(r,s,it)}}
        .filter{!it.third.isAfter(now)}.maxByOrNull{it.third}
    return latest?.first?:regions.firstOrNull()
}
internal fun travelMapNearbyStops(stops:List<TravelMapStop>,center:TravelMapPoint):List<TravelMapStop>{
    val pinned=stops.filter{it.point?.let{p->travelMapDistanceKm(center,p)<=TRAVEL_MAP_RADIUS_KM}==true}
    val cityIds=pinned.map{it.item.stopId}.toSet()
    return stops.filter{it in pinned || it.point==null&&it.item.stopId in cityIds}
}
internal fun travelMapRenumber(stops:List<TravelMapStop>)=stops.mapIndexed{i,s->s.copy(number=i+1)}

/** Missing stops and inter-city transfers split routes; the app never bridges a gap by guessing. */
internal fun travelMapRouteGroups(stops:List<TravelMapStop>):List<List<TravelMapStop>> {
    val groups=mutableListOf<MutableList<TravelMapStop>>()
    var current=mutableListOf<TravelMapStop>()
    fun finish(){if(current.size>=2)groups.add(current);current=mutableListOf()}
    for(stop in stops){
        if(stop.point==null){finish();continue}
        if(current.lastOrNull()?.let{it.item.stopId!=stop.item.stopId||it.sequence+1!=stop.sequence}==true)finish()
        current.add(stop)
    }
    finish()
    return groups
}
internal enum class TravelMapMode(val path:String,val mapsMode:String){WALK("routed-foot","walking"),CAR("routed-car","driving")}
internal data class TravelMapLeg(val from:String,val to:String,val points:List<TravelMapPoint>,val meters:Double,val seconds:Double)
internal fun parseTravelMapRoute(json:String,stops:List<TravelMapStop>):List<TravelMapLeg> {
    val body=JSONObject(json)
    require(body.optString("code")=="Ok")
    val legs=body.getJSONArray("routes").getJSONObject(0).getJSONArray("legs")
    require(legs.length()==stops.size-1)
    return (0 until legs.length()).map{index->
        val leg=legs.getJSONObject(index)
        val meters=leg.getDouble("distance");val seconds=leg.getDouble("duration")
        require(meters.isFinite()&&meters>=0&&seconds.isFinite()&&seconds>=0)
        val steps=leg.getJSONArray("steps")
        val points=buildList{
            for(i in 0 until steps.length()){
                val geo=steps.getJSONObject(i).getJSONObject("geometry")
                require(geo.getString("type")=="LineString")
                val coordinates=geo.getJSONArray("coordinates")
                for(j in 0 until coordinates.length()){
                    val c=coordinates.getJSONArray(j)
                    val p=TravelMapPoint(c.getDouble(1),c.getDouble(0))
                    if(lastOrNull()!=p)add(p)
                }
            }
        }
        require(points.size>=2||meters==0.0)
        TravelMapLeg(stops[index].item.id,stops[index+1].item.id,points,meters,seconds)
    }
}
internal data class TravelMapXY(val x:Double,val y:Double)
internal fun travelMapProject(p:TravelMapPoint):TravelMapXY{
    val latitude=p.latitude*PI/180
    return TravelMapXY((p.longitude+180)/360,(1-ln(tan(latitude)+1/cos(latitude))/PI)/2)
}
internal fun travelMapUnproject(p:TravelMapXY)=TravelMapPoint(atan(sinh(PI*(1-2*p.y.coerceIn(0.0,1.0))))*180/PI,(p.x.coerceIn(0.0,1.0)*360-180))
internal data class TravelMapCamera(val center:TravelMapXY,val zoom:Int)
internal fun travelMapFit(points:List<TravelMapPoint>,widthDp:Double,heightDp:Double):TravelMapCamera?{
    if(points.isEmpty())return null
    val projected=points.map(::travelMapProject)
    val minX=projected.minOf{it.x};val maxX=projected.maxOf{it.x}
    val minY=projected.minOf{it.y};val maxY=projected.maxOf{it.y}
    val x=(maxX-minX).coerceAtLeast(.000004);val y=(maxY-minY).coerceAtLeast(.000004)
    val zoom=floor(log2(min((widthDp-70).coerceAtLeast(1.0)/(256*x),(heightDp-85).coerceAtLeast(1.0)/(256*y)))).toInt().coerceIn(2,16)
    return TravelMapCamera(TravelMapXY((minX+maxX)/2,(minY+maxY)/2),zoom)
}
