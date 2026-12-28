package com.wa.beastclient.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

private class SocialUpload(val name:String,val mime:String,val bytes:ByteArray,val folder:SocialCircle,
                           var fileId:String?=null)
private class SocialFolderDraft(val name:String,val circleId:String=UUID.randomUUID().toString(),
                                var fileId:String?=null)

@Composable
internal fun GoogleSocialScreen(account:String,generation:Long,bottom:Dp,onBack:()->Unit,isCurrent:()->Boolean) {
    key(account,generation) {
        val context=LocalContext.current
        val activity=context.googleActivity()
        val auth=remember(activity){activity?.let(::GoogleAccess)}
        val binding=remember(context,account){GoogleOwnerBinding(context,account)}
        val current by rememberUpdatedState(isCurrent)
        val scope=rememberCoroutineScope()
        var access by remember{mutableStateOf<VerifiedGoogleAccess?>(null)}
        var circles by remember{mutableStateOf<List<SocialCircle>>(emptyList())}
        var circle by remember{mutableStateOf<SocialCircle?>(null)}
        var assets by remember{mutableStateOf<List<SocialAsset>>(emptyList())}
        var busy by remember{mutableStateOf(false)}
        var failed by remember{mutableStateOf(false)}
        var newFolder by remember{mutableStateOf(false)}
        var name by remember{mutableStateOf("")}
        var folderDraft by remember{mutableStateOf<SocialFolderDraft?>(null)}
        var upload by remember{mutableStateOf<SocialUpload?>(null)}
        suspend fun guard(owner:GoogleOwner):Boolean = current() && binding.load()?.subject == owner.subject
        fun clear(){circles=emptyList();circle=null;assets=emptyList();upload=null;folderDraft=null;access=null}
        fun handleError(e:Exception) {
            failed=true
            if (!current() || e is GoogleIdentityException || (e is SocialDriveException && e.status == 401)) clear()
            else if(e is SocialDriveException && e.status in setOf(403,404)){circle=null;assets=emptyList();circles=emptyList();upload=null}
        }
        fun transport() = SocialDriveTransport(requireNotNull(access), ::guard)
        suspend fun reload() {
            val client=transport()
            val list=client.listCircles()
            check(current())
            circles=list
            val selected=circle
            circle=list.firstOrNull{selected!=null && it.fileId==selected.fileId && it.circleId==selected.circleId}
            val live=circle
            assets=if(live==null)emptyList() else client.listAssets(live)
            check(current())
            if (upload?.folder?.fileId != circle?.fileId) upload=null
        }
        suspend fun accept(result:AuthorizationResult) {
            check(current())
            val verified=requireNotNull(auth).verified(result,binding.load())
            check(current())
            binding.bind(verified)
            check(guard(verified.owner))
            access=verified
            reload()
        }
        val authLauncher=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){result->
            scope.launch {
                try {
                    if(result.resultCode==Activity.RESULT_OK && result.data!=null){
                        accept(requireNotNull(auth).resolve(requireNotNull(result.data)))
                    }
                } catch(e:CancellationException){throw e}
                catch(e:Exception){handleError(e)}
                finally{busy=false}
            }
        }
        fun connect(){
            if(busy||auth==null)return
            busy=true; failed=false
            scope.launch {
                var delegated=false
                try {
                    check(current())
                    val result=auth.requestSocial(binding.load())
                    if(result.hasResolution()) {
                        val intent=requireNotNull(result.pendingIntent)
                        authLauncher.launch(IntentSenderRequest.Builder(intent.intentSender).build())
                        delegated=true
                    } else accept(result)
                } catch(e:CancellationException){throw e}
                catch(e:Exception){handleError(e)}
                finally{if(!delegated)busy=false}
            }
        }
        fun perform(action:suspend()->Unit){
            if(busy)return
            busy=true;failed=false
            scope.launch {
                try{check(current());action();check(current())}
                catch(e:CancellationException){throw e}
                catch(e:Exception){handleError(e)}
                finally{busy=false}
            }
        }
        fun openExternal(url:String) {
            context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))
        }
        val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
            val selected=circle
            if(uri!=null && selected!=null)perform {
                val draft=withContext(Dispatchers.IO){
                    val resolver=context.contentResolver
                    val fileName=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use{c->
                        if(c.moveToFirst()){
                            val length=c.getColumnIndex(OpenableColumns.SIZE)
                            if(length>=0&&!c.isNull(length))require(c.getLong(length) in 1..SocialDriveContract.MAX_UPLOAD.toLong())
                            val idx=c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if(idx>=0)c.getString(idx) else null
                        }else null
                    } ?: error("File name unavailable")
                    val mime=resolver.getType(uri) ?: "application/octet-stream"
                    require(SocialDriveContract.validName(fileName)&&SocialDriveContract.validMime(mime))
                    val bytes=requireNotNull(resolver.openInputStream(uri)).use{stream->
                        val out=ByteArrayOutputStream()
                        val buf=ByteArray(32768)
                        while(true){val n=stream.read(buf);if(n<0)break;require(out.size()+n<=SocialDriveContract.MAX_UPLOAD);out.write(buf,0,n)}
                        out.toByteArray().also{require(it.isNotEmpty())}
                    }
                    SocialUpload(fileName,mime,bytes,selected)
                }
                check(current() && circle?.fileId==selected.fileId)
                upload=draft
            }
        }
        fun submitFolder(draft:SocialFolderDraft)=perform {
            val client=transport()
            val reservation=draft.fileId?:client.reserveFileId().also{draft.fileId=it}
            val created=client.createCircle(reservation,draft.circleId,draft.name)
            folderDraft=null;newFolder=false;circle=created
            reload()
        }
        fun submitUpload(draft:SocialUpload)=perform {
            check(circle?.fileId==draft.folder.fileId)
            val client=transport()
            val reservation=draft.fileId?:client.reserveFileId().also{draft.fileId=it}
            client.uploadAsset(draft.folder,reservation,draft.name,draft.mime,draft.bytes)
            upload=null;reload()
        }
        LaunchedEffect(access) {
            while(access!=null){
                delay(30_000)
                if(!busy && upload==null && folderDraft==null && !newFolder){
                    busy=true
                    try{reload();failed=false}
                    catch(e:CancellationException){throw e}
                    catch(e:Exception){circles=emptyList();circle=null;assets=emptyList();handleError(e)}
                    finally{busy=false}
                }
            }
        }
        BackHandler { if(!busy){if(circle!=null){circle=null;assets=emptyList();upload=null}else onBack()} }
        Column(Modifier.fillMaxSize().padding(bottom=bottom).testTag("social-screen")){
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                IconButton(onClick={if(circle!=null){circle=null;assets=emptyList();upload=null}else onBack()},enabled=!busy){
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack,stringResource(R.string.carluz_social_back))
                }
                Text(circle?.name?:stringResource(R.string.carluz_social_title),Modifier.weight(1f),
                    style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
                if(access!=null){
                    circle?.takeIf{it.canShare && it.owned}?.let{selected->
                        IconButton(enabled=!busy,onClick={perform{
                            val live=transport().openCircle(selected.fileId)
                            check(live.circleId==selected.circleId && live.canShare && live.owned)
                            openExternal("https://drive.google.com/drive/folders/${live.fileId}")
                        }}){Icon(Icons.Rounded.Share,stringResource(R.string.carluz_social_manage_access))}
                    }
                    IconButton(enabled=!busy,onClick={perform{reload()}}){Icon(Icons.Rounded.Refresh,stringResource(R.string.carluz_social_refresh))}
                    IconButton(enabled=!busy&&(circle==null || circle?.let{it.owned&&it.canAdd}==true),onClick={
                        if(circle==null){name="";newFolder=true}else picker.launch(arrayOf("*/*"))
                    }){Icon(Icons.Rounded.Add,stringResource(if(circle==null)R.string.carluz_social_create else R.string.carluz_social_add))}
                }
            }
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(failed) Text(stringResource(R.string.carluz_social_error),Modifier.padding(16.dp),color=MaterialTheme.colorScheme.error)
            if(access==null){
                Column(Modifier.fillMaxWidth().padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    Text(stringResource(R.string.carluz_social_private),style=MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.carluz_social_connect_description),style=MaterialTheme.typography.bodyMedium)
                    Button(onClick=::connect,enabled=!busy&&auth!=null){Text(stringResource(R.string.carluz_social_connect))}
                }
            } else if(!failed) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(12.dp)){
                    if(circle==null){
                        if(circles.isEmpty()&&!busy)item{Text(stringResource(R.string.carluz_social_empty),Modifier.padding(12.dp))}
                        items(circles,key={it.fileId}){row->
                            ListItem(headlineContent={Text(row.name)},leadingContent={Icon(Icons.Rounded.Folder,null)},
                                modifier=Modifier.fillMaxWidth())
                            TextButton(enabled=!busy,onClick={perform{
                                val selected=transport().openCircle(row.fileId)
                                check(selected.circleId==row.circleId)
                                val children=transport().listAssets(selected)
                                circle=selected;assets=children
                            }}){Text(stringResource(R.string.carluz_social_open))}
                            HorizontalDivider()
                        }
                    }else{
                        if(assets.isEmpty()&&!busy)item{Text(stringResource(R.string.carluz_social_no_files),Modifier.padding(12.dp))}
                        items(assets,key={it.fileId}){asset->
                            ListItem(headlineContent={Text(asset.name)},leadingContent={Icon(Icons.Rounded.InsertDriveFile,null)},
                                supportingContent={Text(asset.mimeType)},trailingContent={
                                    TextButton(enabled=!busy,onClick={perform{
                                        val live=transport().verifyAsset(requireNotNull(circle),asset.fileId)
                                        openExternal("https://drive.google.com/file/d/${live.fileId}/view")
                                    }}){Text(stringResource(R.string.carluz_social_open))}
                                })
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
        if(newFolder){
            val pending=folderDraft
            AlertDialog(onDismissRequest={if(!busy){newFolder=false;folderDraft=null}},
                title={Text(stringResource(R.string.carluz_social_create))},
                text={OutlinedTextField(name,{if(pending==null)name=it},enabled=pending==null&&!busy,
                    singleLine=true,label={Text(stringResource(R.string.carluz_social_name))})},
                confirmButton={TextButton(enabled=!busy&&SocialDriveContract.validName(name.trim()),onClick={
                    val draft=pending?:SocialFolderDraft(name.trim()).also{folderDraft=it}
                    submitFolder(draft)
                }){Text(stringResource(if(pending==null)R.string.carluz_social_create else R.string.carluz_social_retry))}},
                dismissButton={TextButton(enabled=!busy,onClick={folderDraft=null;newFolder=false}){Text(stringResource(R.string.common_cancel))}})
        }
        upload?.let{draft->
            AlertDialog(onDismissRequest={if(!busy)upload=null},
                title={Text(stringResource(R.string.carluz_social_add))},
                text={Text(stringResource(R.string.carluz_social_upload_confirm,draft.name,draft.folder.name))},
                confirmButton={TextButton(enabled=!busy,onClick={submitUpload(draft)}){
                    Text(stringResource(if(draft.fileId==null)R.string.carluz_social_add else R.string.carluz_social_retry))
                }},
                dismissButton={TextButton(enabled=!busy,onClick={upload=null}){Text(stringResource(R.string.common_cancel))}})
        }
    }
}
