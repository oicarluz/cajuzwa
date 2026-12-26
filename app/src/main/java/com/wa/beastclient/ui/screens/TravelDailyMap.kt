package com.wa.beastclient.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.graphics.BitmapFactory
import android.location.Geocoder
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.*

private data class TravelTile(val z:Int,val x:Int,val y:Int)
private data class VisibleTravelTile(val key:TravelTile,val x:Int,val y:Int)

private object TravelMapHttp {
    private const val agent="CarluzWA/0.1.128 (https://github.com/oicarluz/cajuzwa)"
    private var tileClient:OkHttpClient?=null
    @Synchronized private fun tiles(context:Context):OkHttpClient=tileClient?:OkHttpClient.Builder()
        .cache(Cache(File(context.applicationContext.cacheDir,"travel-map-tiles"),32L*1024*1024))
        .followRedirects(false).followSslRedirects(false).callTimeout(15,TimeUnit.SECONDS)
        .addNetworkInterceptor{chain->
            val response=chain.proceed(chain.request())
            // Preserve the provider's cache policy; only fill missing expiry information.
            if(response.isSuccessful&&response.header("Cache-Control")==null&&response.header("Expires")==null)
                response.newBuilder().header("Cache-Control","public, max-age=604800").build()
            else response
        }.build().also{tileClient=it}
    private val routeClient=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).callTimeout(20,TimeUnit.SECONDS).build()
    private val routeLock=Mutex()
    private var lastRoute=0L
    suspend fun tile(context:Context,key:TravelTile):ImageBitmap?=withContext(Dispatchers.IO){
        try{
            val url="https://tile.openstreetmap.org/${key.z}/${key.x}/${key.y}.png"
            tiles(context).newCall(Request.Builder().url(url).header("User-Agent",agent).build()).execute().use{r->
                if(!r.isSuccessful||r.body?.contentType()?.subtype!="png")return@use null
                val body=r.body?:return@use null
                val src=body.source()
                if(src.request(1024*1024+1L))return@use null
                val bytes=src.readByteArray()
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                if(bounds.outWidth!=256||bounds.outHeight!=256)return@use null
                BitmapFactory.decodeByteArray(bytes,0,bytes.size)?.asImageBitmap()
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){null}
    }
    suspend fun route(stops:List<TravelMapStop>,mode:TravelMapMode):List<TravelMapLeg> = routeLock.withLock{
        val wait=(1100L-(SystemClock.elapsedRealtime()-lastRoute)).coerceAtLeast(0L)
        if(wait>0)delay(wait)
        lastRoute=SystemClock.elapsedRealtime()
        withContext(Dispatchers.IO){
            val coords=stops.joinToString(";"){requireNotNull(it.point).osrm()}
            val url="https://routing.openstreetmap.de/${mode.path}/route/v1/driving/${coords}?steps=true&geometries=geojson&overview=false&generate_hints=false"
            routeClient.newCall(Request.Builder().url(url).header("User-Agent",agent).build()).execute().use{response->
                check(response.isSuccessful)
                val source=requireNotNull(response.body).source()
                check(!source.request(4_000_001L))
                parseTravelMapRoute(source.readUtf8(),stops)
            }
        }
    }
}

private fun visibleTravelTiles(camera:TravelMapCamera,viewport:IntSize,tilePx:Double):List<VisibleTravelTile>{
    if(viewport.width<=0||viewport.height<=0)return emptyList()
    val count=1 shl camera.zoom;val world=count*tilePx
    val left=camera.center.x*world-viewport.width/2;val top=camera.center.y*world-viewport.height/2
    val firstX=floor(left/tilePx).toInt();val lastX=floor((left+viewport.width-1)/tilePx).toInt()
    val firstY=floor(top/tilePx).toInt().coerceAtLeast(0);val lastY=floor((top+viewport.height-1)/tilePx).toInt().coerceAtMost(count-1)
    return (firstY..lastY).flatMap{y->(firstX..lastX).map{x->
        VisibleTravelTile(TravelTile(camera.zoom,((x%count)+count)%count,y),round(x*tilePx-left).toInt(),round(y*tilePx-top).toInt())
    }}
}
private fun mapOffset(p:TravelMapPoint,camera:TravelMapCamera,size:IntSize,tilePx:Double):Offset{
    val v=travelMapProject(p);val world=(1 shl camera.zoom)*tilePx
    return Offset(((v.x-camera.center.x)*world+size.width/2).toFloat(),((v.y-camera.center.y)*world+size.height/2).toFloat())
}

@Composable
private fun TravelStreetMap(stops:List<TravelMapStop>,legs:List<TravelMapLeg>,selected:String?,onSelect:(String)->Unit,modifier:Modifier=Modifier){
    val context=LocalContext.current.applicationContext
    val density=LocalDensity.current.density
    val tilePx=256.0*density
    var size by remember{mutableStateOf(IntSize.Zero)}
    val points=remember(stops,legs){stops.mapNotNull{it.point}+legs.flatMap{it.points}}
    var camera by remember{mutableStateOf<TravelMapCamera?>(null)}
    val latestCamera by rememberUpdatedState(camera)
    val fit=travelMapFit(points,size.width/density.toDouble(),size.height/density.toDouble())
    LaunchedEffect(points,size){if(size.width>0&&size.height>0)camera=fit}
    val c=camera
    val visible=remember(c,size,tilePx){c?.let{visibleTravelTiles(it,size,tilePx)}.orEmpty()}
    val bitmaps=remember{mutableStateMapOf<TravelTile,ImageBitmap>()}
    var tileFailure by remember{mutableStateOf(false)}
    var retry by remember{mutableIntStateOf(0)}
    LaunchedEffect(visible.map{it.key}.distinct(),retry){
        if(visible.isEmpty())return@LaunchedEffect
        delay(180)
        val wanted=visible.map{it.key}.distinct()
        bitmaps.keys.toList().filter{it !in wanted}.forEach{bitmaps.remove(it)}
        tileFailure=false
        for(k in wanted)if(k !in bitmaps){
            val image=TravelMapHttp.tile(context,k)
            if(image!=null)bitmaps[k]=image else tileFailure=true
        }
    }
    val colors=MaterialTheme.colorScheme
    val dark=colors.surface.red+colors.surface.green+colors.surface.blue<1.5f
    val tint=if(dark)ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        -.80f,0f,0f,0f,220f,0f,-.80f,0f,0f,228f,0f,0f,-.80f,0f,231f,0f,0f,0f,1f,0f)))else null
    val uri=LocalUriHandler.current
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainerHigh).onSizeChanged{size=it}
        .pointerInput(Unit){
            var zoomAccumulator=1f
            detectTransformGestures{_,pan,zoomChange,_->
                val current=latestCamera?:return@detectTransformGestures
                zoomAccumulator*=zoomChange
                var z=current.zoom
                if(zoomAccumulator>1.45f){z=(z+1).coerceAtMost(18);zoomAccumulator=1f}
                else if(zoomAccumulator<.70f){z=(z-1).coerceAtLeast(2);zoomAccumulator=1f}
                val world=(1 shl z)*tilePx
                camera=TravelMapCamera(TravelMapXY((current.center.x-pan.x/world).coerceIn(0.0,1.0),(current.center.y-pan.y/world).coerceIn(0.0,1.0)),z)
            }
        }.testTag("travel-street-map")){
        Canvas(Modifier.fillMaxSize()){
            if(c!=null){
                for(tile in visible){
                    val image=bitmaps[tile.key]?:continue
                    drawImage(image,dstOffset=IntOffset(tile.x,tile.y),dstSize=IntSize(ceil(tilePx).toInt(),ceil(tilePx).toInt()),colorFilter=tint)
                }
                for(leg in legs){
                    if(leg.points.size<2)continue
                    val path=Path()
                    val start=mapOffset(leg.points.first(),c,IntSize(this.size.width.toInt(),this.size.height.toInt()),tilePx)
                    path.moveTo(start.x,start.y)
                    leg.points.drop(1).forEach{p->val o=mapOffset(p,c,IntSize(this.size.width.toInt(),this.size.height.toInt()),tilePx);path.lineTo(o.x,o.y)}
                    drawPath(path,Color(0xCC102E2B),style=Stroke(width=9.dp.toPx(),cap=StrokeCap.Round))
                    drawPath(path,if(selected==null||leg.from==selected)Color(0xFF55D5BB)else Color(0xFF7FABA6),style=Stroke(width=5.dp.toPx(),cap=StrokeCap.Round))
                }
            }
        }
        if(c!=null)for(stop in stops){
            val p=stop.point?:continue
            val o=mapOffset(p,c,size,tilePx)
            if(o.x<0||o.y<0||o.x>size.width||o.y>size.height)continue
            val selectedPin=selected==stop.item.id
            Row(Modifier.offset{IntOffset((o.x-16*density).roundToInt(),(o.y-32*density).roundToInt())}
                .clickable{onSelect(stop.item.id)}.testTag("travel-map-pin-${stop.number}"),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                Box(Modifier.size(32.dp).background(Color(0xFF58CDB8),CircleShape)
                    .border(if(selectedPin)3.dp else 1.dp,if(selectedPin)Color.White else Color(0xFF176A62),CircleShape),
                    contentAlignment=Alignment.Center){Text(stop.number.toString(),fontWeight=FontWeight.Bold,color=Color(0xFF0E3430))}
                if(size.width-o.x>122*density)Surface(color=Color(0xE91B292B),shape=RoundedCornerShape(7.dp)){
                    Text(stop.item.title,Modifier.widthIn(max=((size.width-o.x)/density-22).coerceIn(70f,150f).dp).padding(horizontal=6.dp,vertical=4.dp),
                        maxLines=1,overflow=TextOverflow.Ellipsis,color=Color.White,style=MaterialTheme.typography.labelSmall)
                }
            }
        }
        if(tileFailure||bitmaps.isEmpty()&&visible.isNotEmpty())Surface(Modifier.align(Alignment.TopStart).padding(8.dp),shape=RoundedCornerShape(12.dp),color=colors.surface.copy(alpha=.94f)){
            if(tileFailure)TextButton(onClick={retry++}){Text(stringResource(R.string.carluz_map_tiles_retry))}
            else Text(stringResource(R.string.carluz_map_loading),Modifier.padding(8.dp),style=MaterialTheme.typography.labelSmall)
        }
        Column(Modifier.align(Alignment.TopEnd).padding(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
            FilledTonalIconButton(onClick={camera=fit}){Icon(Icons.Rounded.CenterFocusStrong,stringResource(R.string.carluz_map_fit))}
            FilledTonalIconButton(onClick={camera=c?.copy(zoom=(c.zoom+1).coerceAtMost(18))}){Icon(Icons.Rounded.Add,stringResource(R.string.carluz_map_zoom_in))}
            FilledTonalIconButton(onClick={camera=c?.copy(zoom=(c.zoom-1).coerceAtLeast(2))}){Icon(Icons.Rounded.Remove,stringResource(R.string.carluz_map_zoom_out))}
        }
        Surface(Modifier.align(Alignment.BottomStart).padding(6.dp),shape=RoundedCornerShape(5.dp),color=colors.surface.copy(alpha=.94f)){
            Row(Modifier.padding(horizontal=5.dp,vertical=3.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                Text("© OpenStreetMap contributors",Modifier.clickable{runCatching{uri.openUri("https://www.openstreetmap.org/copyright")}},style=MaterialTheme.typography.labelSmall)
                Text(stringResource(R.string.carluz_map_report),Modifier.clickable{runCatching{uri.openUri("https://www.openstreetmap.org/fixthemap")}},style=MaterialTheme.typography.labelSmall)
                Text("OSRM",Modifier.clickable{runCatching{uri.openUri("https://routing.openstreetmap.de/about.html")}},style=MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private data class TravelMapCandidate(val label:String,val point:TravelMapPoint)
@Suppress("DEPRECATION")
private suspend fun findTravelMapCandidates(context:Context,query:String):List<TravelMapCandidate> = withContext(Dispatchers.IO){
    if(!Geocoder.isPresent())return@withContext emptyList()
    Geocoder(context,Locale.getDefault()).getFromLocationName(query,5).orEmpty().mapNotNull{a->
        if(!a.hasLatitude()||!a.hasLongitude())null else runCatching{
            TravelMapCandidate(a.getAddressLine(0)?:listOfNotNull(a.featureName,a.locality,a.adminArea).joinToString(", "),TravelMapPoint(a.latitude,a.longitude))
        }.getOrNull()
    }.distinctBy{it.point}
}

@Composable
private fun TravelPinEditor(stop:TravelMapStop,busy:Boolean,onDismiss:()->Unit,onSave:suspend(TravelMapPoint)->Boolean,modifier:Modifier=Modifier){
    val context=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    var query by remember(stop.item.id){mutableStateOf(listOf(travelMapAddressText(stop.item.address).takeIf{it.isNotBlank()&&parseTravelMapPoint(it)==null}?:stop.item.title,stop.city).filter{it.isNotBlank()}.distinct().joinToString(", "))}
    var coordinate by remember(stop.item.id){mutableStateOf(stop.point?.wire().orEmpty())}
    var candidates by remember(stop.item.id){mutableStateOf<List<TravelMapCandidate>>(emptyList())}
    var searching by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    var saving by remember{mutableStateOf(false)}
    val point=parseTravelMapPoint(coordinate)
    // Render in the existing itinerary surface rather than a second Android dialog window.
    Column(modifier.fillMaxWidth().imePadding(),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            IconButton(enabled=!saving&&!busy,onClick=onDismiss){Icon(Icons.Rounded.ArrowBack,stringResource(android.R.string.cancel))}
            Text(stop.item.title,style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(stringResource(R.string.carluz_map_search_explanation),style=MaterialTheme.typography.bodySmall)
            OutlinedTextField(query,{query=it.take(300);candidates=emptyList()},label={Text(stringResource(R.string.carluz_map_address))},modifier=Modifier.fillMaxWidth(),enabled=!searching&&!saving)
            TextButton(enabled=query.isNotBlank()&&!searching&&!saving,onClick={
                searching=true;failed=false
                scope.launch{
                    try{candidates=findTravelMapCandidates(context,query.trim());failed=candidates.isEmpty()}
                    catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
                    finally{searching=false}
                }
            }){Text(stringResource(R.string.carluz_map_search))}
            if(searching)Text(stringResource(R.string.carluz_map_searching),style=MaterialTheme.typography.labelSmall)
            for(candidate in candidates)Surface(onClick={coordinate=candidate.point.wire()},shape=RoundedCornerShape(12.dp),
                color=if(coordinate==candidate.point.wire())MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer){
                Text(candidate.label.ifBlank{candidate.point.wire()},Modifier.fillMaxWidth().padding(10.dp),style=MaterialTheme.typography.bodyMedium)
            }
            OutlinedTextField(coordinate,{coordinate=it.take(60)},label={Text(stringResource(R.string.carluz_map_coordinates))},
                singleLine=true,modifier=Modifier.fillMaxWidth().testTag("travel-map-coordinates"),isError=coordinate.isNotBlank()&&point==null,enabled=!saving)
            if(failed)Text(stringResource(R.string.carluz_map_location_error),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.error)
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
            TextButton(enabled=!saving&&!busy,onClick=onDismiss){Text(stringResource(android.R.string.cancel))}
            Button(enabled=point!=null&&!busy&&!saving&&!searching,onClick={
                val p=point?:return@Button
                saving=true;failed=false;scope.launch{
                    try{if(onSave(p))onDismiss()else failed=true}
                    catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
                    finally{saving=false}
                }
            }){Text(stringResource(R.string.carluz_map_save_pin))}
        }
    }
}

/** A single optional, approximate location fix. No background tracking or Drive write. */
@SuppressLint("MissingPermission")
private suspend fun travelMapDevicePoint(context:Context):TravelMapPoint?{
    if(ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return null
    val manager=context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager?:return null
    fun usable(location:Location?):TravelMapPoint?{
        if(location==null||!location.hasAccuracy()||location.accuracy>10_000f||
            SystemClock.elapsedRealtimeNanos()-location.elapsedRealtimeNanos !in 0L..300_000_000_000L)return null
        return runCatching{TravelMapPoint(location.latitude,location.longitude)}.getOrNull()
    }
    val provider=LocationManager.NETWORK_PROVIDER
    return try{
        val cached=usable(manager.getLastKnownLocation(provider))
        if(cached!=null)return cached
        if(Build.VERSION.SDK_INT<30||!manager.isProviderEnabled(provider))return null
        withTimeoutOrNull(10_000L){
            suspendCancellableCoroutine<TravelMapPoint?>{c->
                val signal=CancellationSignal()
                c.invokeOnCancellation{signal.cancel()}
                try{manager.getCurrentLocation(provider,signal,ContextCompat.getMainExecutor(context)){location->
                    if(c.isActive)c.resume(usable(location))
                }}catch(_:Exception){if(c.isActive)c.resume(null)}
            }
        }
    }catch(e:CancellationException){throw e}catch(_:Exception){null}
}

@Composable
internal fun TravelDailyMap(items:List<DriveAgendaItem>,cities:Map<String,String>,start:String,end:String,busy:Boolean,
    canEdit:Boolean,onEdit:(DriveAgendaItem)->Unit,onPin:suspend(DriveAgendaItem,TravelMapPoint)->Boolean,onList:()->Unit,
    modifier:Modifier=Modifier){
    val dates=remember(items,start,end){travelMapDates(items,start,end)}
    var chosen by remember{mutableStateOf<LocalDate?>(null)}
    val today=LocalDate.now()
    val day=chosen?.takeIf{it in dates}?:today.takeIf{it in dates}?:dates.firstOrNull()
    val dayStops=remember(items,cities,day){day?.let{travelMapStops(items,cities,it)}.orEmpty()}
    val regions=remember(dayStops){travelMapRegions(dayStops)}
    var regionKey by remember(day){mutableStateOf<String?>(null)}
    var nearbyCenter by remember(day){mutableStateOf<TravelMapPoint?>(null)}
    var locationAttempt by remember(day){mutableIntStateOf(0)}
    var locationBusy by remember(day){mutableStateOf(false)}
    var locationError by remember(day){mutableStateOf(false)}
    val context=LocalContext.current
    val locationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        if(granted&&day==today){locationAttempt++}else if(!granted){locationError=true}
    }
    LaunchedEffect(day,locationAttempt){
        if(day!=today||locationAttempt==0)return@LaunchedEffect
        locationBusy=true;locationError=false
        try{
            val point=travelMapDevicePoint(context)
            if(point!=null){nearbyCenter=point;regionKey=null}else locationError=true
        }finally{locationBusy=false}
    }
    val region=regions.firstOrNull{it.key==regionKey}?:travelMapDefaultRegion(regions,Instant.now(),day==today)
    val filtered=remember(dayStops,region,nearbyCenter){nearbyCenter?.let{travelMapNearbyStops(dayStops,it)}?:region?.stops.orEmpty()}
    val stops=remember(filtered){travelMapRenumber(filtered)}
    val missing=stops.filter{it.point==null}
    val groups=remember(stops){travelMapRouteGroups(stops)}
    var selectedId by remember(day,region?.key,nearbyCenter){mutableStateOf<String?>(null)}
    val selected=stops.firstOrNull{it.item.id==selectedId}
    val next=selected?.let{stops.getOrNull(it.number)}
    val previous=selected?.let{stops.getOrNull(it.number-2)}
    var pinId by remember(day){mutableStateOf<String?>(null)}
    var mode by remember{mutableStateOf(TravelMapMode.WALK)}
    var legs by remember(day,stops,mode){mutableStateOf<List<TravelMapLeg>>(emptyList())}
    var calculating by remember(day,stops,mode){mutableStateOf(false)}
    var routeError by remember(day,stops,mode){mutableStateOf(false)}
    var routeRequested by remember(day,stops,mode){mutableIntStateOf(0)}
    val uri=LocalUriHandler.current
    val formatter=remember{DateTimeFormatter.ofPattern("EEE, dd/MM",Locale.forLanguageTag("pt-BR"))}
    LaunchedEffect(day,stops,mode,routeRequested){
        if(routeRequested==0)return@LaunchedEffect
        calculating=true;routeError=false;legs=emptyList()
        try{
            val found=mutableListOf<TravelMapLeg>()
            for(group in groups)found+=TravelMapHttp.route(group,mode)
            legs=found
            if(found.isEmpty())routeError=true
        }catch(e:CancellationException){throw e}catch(_:Exception){routeError=true}
        finally{calculating=false}
    }
    val editing=dayStops.firstOrNull{it.item.id==pinId}
    if(editing!=null){
        TravelPinEditor(editing,busy,onDismiss={pinId=null},onSave={point->onPin(editing.item,point)},modifier=modifier)
        return
    }
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(dates.isNotEmpty())LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){
            items(dates,key={it.toString()}){date->
                FilterChip(selected=date==day,onClick={chosen=date},label={Text(date.format(formatter))})
            }
        }
        if(regions.isNotEmpty())Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
            LazyRow(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                items(regions,key={it.key}){area->
                    val sameCity=regions.filter{it.city==area.city}
                    val label=area.city.ifBlank{stringResource(R.string.carluz_map_region)}
                    val title=if(sameCity.size>1)"$label ${sameCity.indexOf(area)+1}"else label
                    FilterChip(selected=nearbyCenter==null&&region?.key==area.key,enabled=!locationBusy,onClick={
                        nearbyCenter=null;regionKey=area.key;locationError=false
                    },label={Text(title,maxLines=1,overflow=TextOverflow.Ellipsis)},modifier=Modifier.widthIn(max=180.dp))
                }
                if(nearbyCenter!=null)item{
                    FilterChip(selected=true,onClick={nearbyCenter=null;regionKey=null},label={Text(stringResource(R.string.carluz_map_nearby))})
                }
            }
            if(day==today)IconButton(enabled=!locationBusy,onClick={
                if(ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED)locationAttempt++
                else locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            },modifier=Modifier.testTag("travel-map-nearby")){
                if(locationBusy)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)
                else Icon(Icons.Rounded.MyLocation,stringResource(R.string.carluz_map_nearby),
                    tint=if(nearbyCenter!=null)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if(locationError)Text(stringResource(R.string.carluz_map_nearby_error),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.error)
        Row(verticalAlignment=Alignment.CenterVertically){
            Text(stringResource(R.string.carluz_map_regional_count,stops.size,dayStops.size),Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
            FilterChip(mode==TravelMapMode.WALK,{mode=TravelMapMode.WALK},{Text(stringResource(R.string.carluz_map_walk))},enabled=!calculating)
            Spacer(Modifier.width(5.dp))
            FilterChip(mode==TravelMapMode.CAR,{mode=TravelMapMode.CAR},{Text(stringResource(R.string.carluz_map_car))},enabled=!calculating)
        }
        if(stops.any{it.point!=null})TravelStreetMap(stops,legs,selectedId,{selectedId=it},Modifier.weight(1f).fillMaxWidth())
        else Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment=Alignment.Center){
            Column(Modifier.padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){
                Icon(Icons.Rounded.Map,null,Modifier.size(40.dp),tint=MaterialTheme.colorScheme.primary)
                Text(stringResource(if(stops.isEmpty()&&dayStops.isNotEmpty()&&nearbyCenter!=null)R.string.carluz_map_nearby_empty else if(stops.isEmpty())R.string.carluz_map_no_stops else R.string.carluz_map_no_pins))
                if(missing.isNotEmpty()&&canEdit)Button(onClick={pinId=missing.first().item.id},enabled=!busy){Text(stringResource(R.string.carluz_map_locate))}
                if(stops.isEmpty()&&nearbyCenter!=null)TextButton(onClick={nearbyCenter=null;regionKey=null}){Text(stringResource(R.string.carluz_map_itinerary_region))}
                if(dayStops.isEmpty())TextButton(onClick=onList){Text(stringResource(R.string.carluz_map_list))}
            }
        }
        if(missing.isNotEmpty()&&stops.any{it.point!=null})Row(verticalAlignment=Alignment.CenterVertically){
            Text(stringResource(R.string.carluz_map_missing_count,missing.size),Modifier.weight(1f),style=MaterialTheme.typography.labelSmall)
            TextButton(enabled=canEdit&&!busy,onClick={pinId=missing.first().item.id}){Text(stringResource(R.string.carluz_map_locate))}
        }
        if(selected!=null){
            Surface(shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.surfaceContainer){
                Column(Modifier.fillMaxWidth().padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(stringResource(R.string.carluz_map_selected,selected.number,stops.size),Modifier.weight(1f),color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelLarge)
                        Text(selected.item.startLocal.substringAfter('T',"").take(5),style=MaterialTheme.typography.labelLarge)
                        IconButton(onClick={selectedId=null},modifier=Modifier.size(36.dp)){Icon(Icons.Rounded.Close,stringResource(R.string.common_close))}
                    }
                    Text(selected.item.title,style=MaterialTheme.typography.titleLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                    val leg=legs.firstOrNull{it.from==selected.item.id&&it.to==next?.item?.id}
                    if(next!=null)Text(stringResource(R.string.carluz_map_next,next.item.title,next.item.startLocal.substringAfter('T',"").take(5)),style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                    if(leg!=null)Text(stringResource(R.string.carluz_map_estimate,String.format(Locale.forLanguageTag("pt-BR"),"%.1f",leg.meters/1000),ceil(leg.seconds/60).toInt()),style=MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                        IconButton(enabled=previous!=null,onClick={selectedId=previous?.item?.id}){Icon(Icons.Rounded.KeyboardArrowLeft,stringResource(R.string.carluz_map_previous))}
                        Button(modifier=Modifier.weight(1f),enabled=selected.point!=null&&next?.point!=null&&selected.item.stopId==next.item.stopId&&selected.sequence+1==next.sequence,onClick={
                            val from=selected.point?:return@Button;val to=next?.point?:return@Button
                            runCatching{uri.openUri("https://www.google.com/maps/dir/?api=1&origin=${from.wire()}&destination=${to.wire()}&travelmode=${mode.mapsMode}")}
                        }){Text(stringResource(R.string.carluz_map_open_leg),maxLines=1)}
                        IconButton(enabled=next!=null,onClick={selectedId=next?.item?.id}){Icon(Icons.Rounded.KeyboardArrowRight,stringResource(R.string.carluz_map_next_stop))}
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        TextButton(enabled=canEdit&&!busy,onClick={pinId=selected.item.id}){Text(stringResource(R.string.carluz_map_locate))}
                        TextButton(enabled=canEdit&&!busy,onClick={onEdit(selected.item)}){Text(stringResource(R.string.carluz_travel_edit))}
                    }
                }
            }
        }else if(stops.isNotEmpty()){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                Button(enabled=groups.isNotEmpty()&&!calculating,onClick={routeRequested++},modifier=Modifier.weight(1f).testTag("travel-map-route")){
                    Icon(Icons.Rounded.Directions,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text(stringResource(R.string.carluz_map_calculate),maxLines=1)
                }
                OutlinedButton(onClick={selectedId=stops.first().item.id}){Text(stringResource(R.string.carluz_map_start_steps))}
            }
        }
        if(calculating)Text(stringResource(R.string.carluz_map_calculating),style=MaterialTheme.typography.labelSmall)
        if(routeError)Text(stringResource(R.string.carluz_map_route_error),color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        else if(legs.isNotEmpty()){
            val meters=legs.sumOf{it.meters};val seconds=legs.sumOf{it.seconds}
            Text(stringResource(R.string.carluz_map_estimate,String.format(Locale.forLanguageTag("pt-BR"),"%.1f",meters/1000),ceil(seconds/60).toInt()),
                color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelMedium)
        }
        Text(stringResource(R.string.carluz_map_route_privacy),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
