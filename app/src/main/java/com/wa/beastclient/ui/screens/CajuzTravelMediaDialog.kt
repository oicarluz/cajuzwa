package com.wa.beastclient.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

internal data class TravelMediaTarget(val kind: String,val id: String,val label: String)

@Composable
internal fun CajuzTravelMediaDialog(
    tripId: String, title: String, targets: List<TravelMediaTarget>, profile: String, owner: GoogleOwner,
    access: VerifiedGoogleAccess?, online: Boolean, checkAccount: suspend () -> Unit, close: () -> Unit,
    coverId: String?, coverConflict: Boolean, canEditCover: Boolean, setCover: suspend (String?) -> Unit,
) {
    val context=LocalContext.current
    val check by rememberUpdatedState(checkAccount)
    val local=remember(profile,owner.subject){TravelMediaLocal(context.applicationContext,profile,owner.subject)}
    val repo=remember(local){TravelMediaRepository(local){check()}}
    val remote=remember(online,access,owner.subject){
        access?.takeIf { online && it.owner.subject==owner.subject }?.let(::TravelMediaRemote)
    }
    var rows by remember(repo,tripId){mutableStateOf<List<TravelMediaRecord>>(emptyList())}
    var target by remember(repo,tripId){mutableStateOf(targets.firstOrNull())}
    var menu by remember(repo,tripId){mutableStateOf(false)}
    var busy by remember(repo,tripId){mutableStateOf(false)}
    var status by remember(repo,tripId){mutableStateOf<Int?>(null)}
    var revision by remember(repo,tripId){mutableIntStateOf(0)}
    var photo by remember(repo,tripId){mutableStateOf<ImageBitmap?>(null)}
    var searchTarget by remember(repo,tripId){mutableStateOf<TravelMediaTarget?>(null)}
    val scope=rememberCoroutineScope()
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()){ uris ->
        val selected=target?.takeIf(targets::contains)
        if(uris.isNotEmpty() && selected!=null && !busy){
            busy=true;status=null
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        for(uri in uris){
                            check()
                            val (name,bytes)=readTravelMediaUri(context.contentResolver,uri)
                            if(travelMediaMime(bytes)!="application/pdf")throw DriveIntegrityException()
                            repo.add(tripId,selected.kind,selected.id,name,bytes)
                        }
                    }
                } catch(e: CancellationException){throw e}
                catch(_: Exception){status=R.string.carluz_travel_media_bad_file}
                finally {busy=false; revision++}
            }
        }
    }
    fun changeCover(id: String?) {
        if(busy || !canEditCover)return
        busy=true;status=null
        scope.launch {
            try { setCover(id) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { status=R.string.carluz_travel_cover_error }
            finally { busy=false }
        }
    }

    LaunchedEffect(repo,tripId,remote,revision) {
        while (true) {
            try {
                rows=withContext(Dispatchers.IO){repo.list(tripId)}
                if(remote!=null) withContext(Dispatchers.IO){repo.sync(tripId,remote)}
                rows=withContext(Dispatchers.IO){repo.list(tripId)}
                if(status==R.string.carluz_travel_media_sync_error)status=null
            } catch(e: CancellationException){throw e}
            catch(_: Exception){status=R.string.carluz_travel_media_sync_error}
            if(remote==null)break
            delay(25_000)
        }
    }
    fun open(row: TravelMediaRecord,pin: Boolean) {
        if(busy)return
        busy=true;status=null;photo=null
        val selected=target
        scope.launch {
            try{
                val info=row.info
                val bytes=withContext(Dispatchers.IO){repo.content(row,remote,pin)}
                check()
                if(target==selected){
                    if(pin) status=R.string.carluz_travel_media_kept
                    else if(info.mime.startsWith("image/")){
                        photo=withContext(Dispatchers.Default){decodeTravelMediaImage(bytes)}
                        if(photo==null)throw DriveIntegrityException()
                    } else {
                        // Explicit user action: grant a temporary, read-only URI to the chosen PDF viewer.
                        val pdf=withContext(Dispatchers.IO){
                            val dir=File(context.cacheDir,"carluz-travel-media-view")
                            dir.mkdirs()
                            dir.listFiles()?.filter { it.lastModified()<System.currentTimeMillis()-3_600_000 }?.forEach { it.delete() }
                            File.createTempFile("attachment-",".pdf",dir).also { it.writeBytes(bytes) }
                        }
                        check()
                        val uri=FileProvider.getUriForFile(context,context.packageName+".fileprovider",pdf)
                        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/pdf")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }
                }
            }catch(e: CancellationException){throw e}
            catch(_: Exception){status=R.string.carluz_travel_media_open_error}
            finally{busy=false;if(pin)revision++}
        }
    }
    AlertDialog(onDismissRequest={if(!busy && searchTarget==null)close()},
        title={Text(stringResource(R.string.carluz_travel_media))},
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(title,style=MaterialTheme.typography.titleMedium)
                Box {
                    OutlinedButton(onClick={menu=true},enabled=!busy && targets.isNotEmpty()){
                        Text(target?.label ?: stringResource(R.string.carluz_travel_media_no_target))
                    }
                    DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                        targets.forEach{ one -> DropdownMenuItem(text={Text(one.label)},onClick={
                            target=one;photo=null;status=null;menu=false
                        }) }
                    }
                }
                TextButton(onClick={searchTarget=target?.takeIf(targets::contains)},enabled=target?.let(targets::contains)==true&&!busy){
                    Text(stringResource(R.string.carluz_photo_search))
                }
                TextButton(onClick={pick.launch("application/pdf")},enabled=target?.let(targets::contains)==true&&!busy){
                    Text(stringResource(R.string.carluz_photo_add_pdf))
                }
                if(coverConflict) Text(stringResource(R.string.carluz_travel_cover_conflict))
                if((coverId!=null || coverConflict) && canEditCover) TextButton(onClick={changeCover(null)},enabled=!busy){
                    Text(stringResource(R.string.carluz_travel_cover_remove))
                }
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                status?.let{Text(stringResource(it))}
                val selected=target?.takeIf(targets::contains)
                val visible=rows.filter{it.info.targetKind==selected?.kind&&it.info.targetId==selected?.id}
                if(visible.isEmpty())Text(stringResource(R.string.carluz_travel_media_empty))
                for(row in visible){
                    if (travelPhotoCredit(row.info.name) != null) TravelPhotoAttribution(row.info.name)
                    else Text(row.info.name)
                    Text(stringResource(when {
                        row.pending -> R.string.carluz_travel_media_pending
                        row.offline -> R.string.carluz_travel_media_offline
                        else -> R.string.carluz_travel_media_synced
                    }),style=MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                        TextButton(onClick={open(row,false)},enabled=!busy && (row.offline || remote!=null)){
                            Text(stringResource(R.string.carluz_travel_media_open))
                        }
                        if(!row.offline)TextButton(onClick={open(row,true)},enabled=!busy&&remote!=null){
                            Text(stringResource(R.string.carluz_travel_media_pin))
                        }
                    }
                    if(row.info.mime.startsWith("image/") && row.info.attachmentId!=coverId)
                        TextButton(onClick={changeCover(row.info.attachmentId)},enabled=!busy&&canEditCover&&(row.offline || remote!=null)){
                            Text(stringResource(R.string.carluz_travel_cover_choose))
                        }
                }
                photo?.let{Image(it,stringResource(R.string.carluz_travel_media),Modifier.fillMaxWidth().heightIn(max=280.dp))}
            }
        },
        confirmButton={TextButton(onClick=close,enabled=!busy&&searchTarget==null){Text(stringResource(android.R.string.ok))}},
    )
    searchTarget?.let { selected ->
        TravelPhotoSearchDialog(selected.label, onDismiss = { searchTarget = null }, onPick = { result ->
            searchTarget = null
            if (!busy && selected in targets) {
                busy = true; status = null
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            check()
                            cachePickedTravelPhoto(repo, tripId, selected.kind, selected.id, result)
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { status = R.string.carluz_travel_media_bad_file }
                    finally { busy = false; revision++ }
                }
            }
        })
    }
}
private fun readTravelMediaUri(resolver: android.content.ContentResolver,uri: Uri): Pair<String,ByteArray> {
    val name=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{
        if(it.moveToFirst())it.getString(0)else null
    } ?: "Anexo"
    val stream=resolver.openInputStream(uri) ?: throw DriveIntegrityException()
    return name to stream.use { readTravelMediaBytes(it) }
}
private fun readTravelMediaBytes(stream: java.io.InputStream): ByteArray {
    val out=ByteArrayOutputStream();val buffer=ByteArray(8192)
    while(true){
        val read=stream.read(buffer);if(read<0)break
        if(read.toLong()+out.size()>TRAVEL_MEDIA_MAX)throw DriveIntegrityException()
        out.write(buffer,0,read)
    }
    return out.toByteArray()
}
internal fun decodeTravelMediaImage(bytes: ByteArray): ImageBitmap? {
    val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
    val dimension=maxOf(options.outWidth,options.outHeight)
    if(dimension<=0 || dimension>32768)return null
    var sample=1
    while(dimension/sample>2048)sample*=2
    options.inSampleSize=sample;options.inJustDecodeBounds=false
    return BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)?.asImageBitmap()
}
