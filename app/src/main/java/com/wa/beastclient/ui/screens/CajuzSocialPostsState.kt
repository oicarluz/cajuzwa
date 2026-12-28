package com.wa.beastclient.ui.screens

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.wa.beastclient.domain.google.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

internal class SocialMediaPick(val uri:Uri,val name:String,val mime:String,
                               var reservedId:String?=null,var uploaded:SocialPostAttachment?=null)
internal class SocialPostDraft(val prior:SocialRevision?=null) {
    var caption by mutableStateOf(prior?.post?.caption.orEmpty())
    var album by mutableStateOf(prior?.post?.album.orEmpty())
    var tags by mutableStateOf(prior?.post?.tags?.joinToString(", ").orEmpty())
    val existing=mutableStateListOf<SocialPostAttachment>().apply{addAll(prior?.post?.attachments.orEmpty())}
    val picks=mutableStateListOf<SocialMediaPick>()
    var root:SocialCircle?=null
    var revision:SocialRevision?=null
    var reservation:String?=null
    val frozen get()=revision!=null || root!=null && picks.any{it.reservedId!=null}
}
internal class SocialProfileDraft(val prior:SocialRevision?,fallback:String) {
    var name by mutableStateOf(prior?.profile?.name?:fallback)
    var bio by mutableStateOf(prior?.profile?.bio.orEmpty())
    var avatar by mutableStateOf(prior?.profile?.avatar)
    var pick by mutableStateOf<SocialMediaPick?>(null)
    var root:SocialCircle?=null
    var revision:SocialRevision?=null
    var reservation:String?=null
    val frozen get()=revision!=null || pick?.reservedId!=null
}
private class RootReservation(val fileId:String,val circleId:String)
private data class PendingSocialRevision(val revision:SocialRevision,val fileId:String,val root:SocialCircle)

internal class SocialPostsState(private val context:Context, private val scope:CoroutineScope,
                               private val binding:GoogleOwnerBinding, private val current:()->Boolean) {
    var access by mutableStateOf<VerifiedGoogleAccess?>(null)
        private set
    var posts by mutableStateOf<List<SocialRevision>>(emptyList())
        private set
    var profile by mutableStateOf<SocialRevision?>(null)
        private set
    var conflicts by mutableStateOf<List<List<SocialRevision>>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var error by mutableStateOf(false)
        private set
    var draft by mutableStateOf<SocialPostDraft?>(null)
        private set
    var profileDraft by mutableStateOf<SocialProfileDraft?>(null)
        private set
    var syncConfirmed by mutableIntStateOf(0)
        private set
    var authorizationBusy by mutableStateOf(false)
    private var rootReservation:RootReservation?=null
    private var roots:List<SocialCircle> = emptyList()
    private var deletePending:PendingSocialRevision?=null
    private var conflictPending:PendingSocialRevision?=null
    private val mediaLimit=Semaphore(2)
    // Only composed media need ongoing ACL revalidation. A cached file alone is never authority.
    private val visibleMedia=mutableMapOf<SocialPostAttachment,Int>()
    private val invalidMedia=mutableStateMapOf<SocialPostAttachment,Boolean>()
    fun watchMedia(a:SocialPostAttachment){visibleMedia[a]=(visibleMedia[a]?:0)+1}
    fun unwatchMedia(a:SocialPostAttachment){
        val count=visibleMedia[a]?:return
        if(count<=1){visibleMedia.remove(a);invalidMedia.remove(a)}else visibleMedia[a]=count-1
    }
    fun mediaAllowed(a:SocialPostAttachment):Boolean = invalidMedia[a]!=true
    private fun mediaFile(a:SocialPostAttachment):File=File(dir,a.fileId+"_"+a.sha256+when{
        a.mime.startsWith("video/")->".mp4"
        a.mime.startsWith("image/")->".img"
        else->".bin"
    })
    private fun revokeMedia(a:SocialPostAttachment){
        if(a in visibleMedia)invalidMedia[a]=true
        mediaFile(a).delete()
    }
    private suspend fun revalidateVisibleMedia(client:SocialDriveTransport){
        for(a in visibleMedia.keys.toList()){
            try{
                mediaLimit.withPermit{client.verifyAttachment(a)}
                if(a in visibleMedia)invalidMedia.remove(a)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){revokeMedia(a)}
        }
    }
    private val dir=File(context.cacheDir,"carluz_social_session_"+UUID.randomUUID().toString()).apply{mkdirs()}
    private var disposed=false

    suspend fun guard(owner:GoogleOwner):Boolean = !disposed && current() && binding.load()?.subject==owner.subject
    private fun transport()=SocialDriveTransport(requireNotNull(access),::guard)
    private fun clearRows(){posts=emptyList();profile=null;conflicts=emptyList();roots=emptyList()}
    private fun handle(e:Exception){
        error=true
        clearRows()
        visibleMedia.keys.toList().forEach(::revokeMedia)
        if(!current() || e is GoogleIdentityException || e is SocialDriveException && e.status==401){
            access=null
            if(!current()){draft=null;profileDraft=null;rootReservation=null}
        }
    }
    suspend fun accept(verified:VerifiedGoogleAccess){
        check(guard(verified.owner))
        access=verified
        refresh()
    }
    private fun applyRows(ops:List<SocialRevision>){
        val heads=SocialPostWire.heads(ops)
        posts=SocialPostWire.activePosts(ops)
        profile=heads.mapNotNull{it.singleOrNull()}.firstOrNull{it.kind=="profile"}
        conflicts=heads.filter{it.size>1}
    }
    suspend fun refresh(){
        if(access==null || busy || refreshing)return
        refreshing=true;error=false
        try{
            val client=transport()
            val nextRoots=client.postRoots()
            val ops=client.loadRevisions(nextRoots)
            check(guard(requireNotNull(access).owner))
            roots=nextRoots;applyRows(ops)
            revalidateVisibleMedia(client)
        }catch(e:CancellationException){throw e}
        catch(e:Exception){handle(e)}
        finally{refreshing=false}
    }
    fun refreshNow(){scope.launch{refresh()}}
    fun authorizationFailed(){error=true}
    private suspend fun readLatest(client:SocialDriveTransport):List<SocialRevision>{
        roots=client.postRoots()
        return client.loadRevisions(roots)
    }
    private suspend fun ensureRoot(client:SocialDriveTransport,prior:SocialCircle?):SocialCircle{
        if(prior!=null)return client.openCircle(prior.fileId).also{check(it.postRoot&&it.circleId==prior.circleId&&it.canAdd)}
        roots=client.postRoots()
        roots.firstOrNull{it.canAdd}?.let{return it}
        val reservation=rootReservation?:RootReservation(client.reserveFileId(),SocialPostWire.newId()).also{rootReservation=it}
        val root=client.createPostRoot(reservation.fileId,reservation.circleId)
        rootReservation=null;roots=roots+root;return root
    }
    fun openDraft(prior:SocialRevision?=null){
        if(busy)return
        if(draft?.prior?.entityId==prior?.entityId && draft!=null)return
        if(draft?.frozen==true)return
        draft=SocialPostDraft(prior)
    }
    fun discardDraft(){if(!busy)draft=null}
    fun openProfileDraft(fallback:String){if(!busy && profileDraft==null)profileDraft=SocialProfileDraft(profile,fallback)}
    fun discardProfileDraft(){if(!busy)profileDraft=null}

    suspend fun describe(uri:Uri):SocialMediaPick=withContext(Dispatchers.IO){
        val r=context.contentResolver
        val name=r.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use{c->
            if(c.moveToFirst()){
                val i=c.getColumnIndex(OpenableColumns.SIZE)
                if(i>=0&&!c.isNull(i))require(c.getLong(i) in 1..SocialDriveContract.MAX_UPLOAD.toLong())
                val n=c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if(n>=0)c.getString(n)else null
            }else null
        }?:error("File name unavailable")
        val mime=r.getType(uri)?:"application/octet-stream"
        require(SocialDriveContract.validName(name)&&SocialDriveContract.validMime(mime))
        // Keep the draft readable when the editor is left and reopened; not shared outside the app.
        runCatching{r.takePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)}
        SocialMediaPick(uri,name,mime)
    }
    fun addPicks(uris:List<Uri>){
        val d=draft?:return
        if(busy||d.frozen)return
        scope.launch{
            try{
                val remaining=(SocialPostWire.MAX_ATTACHMENTS-d.existing.size-d.picks.size).coerceAtLeast(0)
                val fresh=uris.distinct().filterNot{u->d.picks.any{it.uri==u}}.take(remaining).map{describe(it)}
                if(current()&&draft===d)d.picks.addAll(fresh)
            }catch(e:CancellationException){throw e}catch(_:Exception){error=true}
        }
    }
    fun pickAvatar(uri:Uri?){
        val d=profileDraft?:return
        if(uri==null||busy||d.frozen)return
        scope.launch{
            try{
                val file=describe(uri);require(file.mime.startsWith("image/"))
                if(current()&&profileDraft===d)d.pick=file
            }catch(e:CancellationException){throw e}catch(_:Exception){error=true}
        }
    }
    private suspend fun pickBytes(pick:SocialMediaPick):ByteArray=withContext(Dispatchers.IO){
        requireNotNull(context.contentResolver.openInputStream(pick.uri)).use{stream->
            val out=ByteArrayOutputStream();val buffer=ByteArray(32768)
            while(true){val n=stream.read(buffer);if(n<0)break;require(out.size()+n<=SocialDriveContract.MAX_UPLOAD);out.write(buffer,0,n)}
            out.toByteArray().also{require(it.isNotEmpty())}
        }
    }
    private suspend fun uploadPick(client:SocialDriveTransport,root:SocialCircle,pick:SocialMediaPick):SocialPostAttachment{
        pick.uploaded?.let{client.verifyAttachment(it);return it}
        val id=pick.reservedId?:client.reserveFileId().also{pick.reservedId=it}
        return client.uploadAttachment(root,id,pick.name,pick.mime,pickBytes(pick)).also{pick.uploaded=it}
    }
    private fun write(action:suspend(SocialDriveTransport)->Unit){
        if(busy||refreshing||access==null)return
        busy=true;error=false
        scope.launch{
            try{check(current());action(transport());check(current());syncConfirmed++}
            catch(e:CancellationException){throw e}
            catch(e:Exception){handle(e)}
            finally{busy=false}
        }
    }
    private fun currentHeads(ops:List<SocialRevision>,kind:String,id:String):List<SocialRevision> =
        SocialPostWire.heads(ops).firstOrNull{h->h.first().kind==kind&&h.first().entityId==id}.orEmpty()
    private fun requireBasis(ops:List<SocialRevision>,prior:SocialRevision?){
        if(prior!=null)check(currentHeads(ops,prior.kind,prior.entityId).map{it.id}==listOf(prior.id)){"Social conflict"}
    }
    private suspend fun confirmRevision(client:SocialDriveTransport,root:SocialCircle,id:String,op:SocialRevision){
        client.uploadRevision(root,id,op)
        val ops=readLatest(client);check(ops.any{it==op})
        check(guard(requireNotNull(access).owner));applyRows(ops)
    }
    fun publish(onDone:()->Unit){
        val d=draft?:return
        val tags=d.tags.split(",").map{it.trim()}.filter{it.isNotBlank()}.distinct()
        if(!SocialPostWire.text(d.caption,SocialPostWire.MAX_CAPTION)||!SocialPostWire.text(d.album,120)||tags.size>SocialPostWire.MAX_TAGS||tags.any{!SocialPostWire.text(it,64)}||
            d.caption.isBlank()&&d.existing.isEmpty()&&d.picks.isEmpty()){error=true;return}
        write{client->
            val latest=readLatest(client)
            val already=d.revision?.let{op->latest.firstOrNull{it.id==op.id}}
            if(already!=null){check(already==d.revision);applyRows(latest)}
            else{
                requireBasis(latest,d.prior)
                val root=ensureRoot(client,d.root).also{d.root=it}
                val attachments=d.existing.toList()+d.picks.map{uploadPick(client,root,it)}
                val data=SocialPostData(d.caption,d.album.trim(),tags,attachments)
                val op=d.revision?: (if(d.prior==null)SocialPostWire.newPost(data.caption,data.album,data.tags,data.attachments,System.currentTimeMillis())
                    else SocialPostWire.editPost(d.prior,data,System.currentTimeMillis())).also{d.revision=it}
                val id=d.reservation?:client.reserveFileId().also{d.reservation=it}
                confirmRevision(client,root,id,op)
            }
            draft=null;onDone()
        }
    }
    fun saveProfile(onDone:()->Unit){
        val d=profileDraft?:return
        if(d.name.isBlank()||!SocialPostWire.text(d.name,100)||!SocialPostWire.text(d.bio,300)){error=true;return}
        write{client->
            val latest=readLatest(client)
            val already=d.revision?.let{op->latest.firstOrNull{it.id==op.id}}
            if(already!=null){check(already==d.revision);applyRows(latest)}
            else{
                if(d.prior==null)check(currentHeads(latest,"profile",SocialPostWire.PROFILE).isEmpty())
                else requireBasis(latest,d.prior)
                val root=ensureRoot(client,d.root).also{d.root=it}
                val avatar=d.pick?.let{uploadPick(client,root,it)}?:d.avatar
                val op=d.revision?:SocialPostWire.profile(d.prior,SocialProfileData(d.name.trim(),d.bio,avatar),System.currentTimeMillis()).also{d.revision=it}
                val id=d.reservation?:client.reserveFileId().also{d.reservation=it}
                confirmRevision(client,root,id,op)
            }
            profileDraft=null;onDone()
        }
    }
    fun delete(post:SocialRevision,onDone:()->Unit={}){
        write{client->
            val latest=readLatest(client)
            val pending=deletePending?.takeIf{it.revision.entityId==post.entityId}
            val existing=pending?.revision?.let{op->latest.firstOrNull{it.id==op.id}}
            if(existing!=null){check(existing==pending?.revision);applyRows(latest)}
            else{
                requireBasis(latest,post)
                val op=pending?.revision?:SocialPostWire.deletePost(post,System.currentTimeMillis())
                val root=ensureRoot(client,pending?.root)
                val id=pending?.fileId?:client.reserveFileId()
                deletePending=PendingSocialRevision(op,id,root)
                confirmRevision(client,root,id,op)
            }
            deletePending=null;onDone()
        }
    }
    fun resolveConflict(group:List<SocialRevision>,choice:SocialRevision){
        write{client->
            val latest=readLatest(client)
            val pending=conflictPending?.takeIf{it.revision.entityId==choice.entityId}
            val existing=pending?.revision?.let{op->latest.firstOrNull{it.id==op.id}}
            if(existing!=null){check(existing==pending?.revision);applyRows(latest)}
            else{
                val live=currentHeads(latest,choice.kind,choice.entityId)
                check(live.size>1 && live.map{it.id}.toSet()==group.map{it.id}.toSet() && choice.id in live.map{it.id})
                val op=pending?.revision?:SocialPostWire.validate(choice.copy(id=SocialPostWire.newId(),parents=live.map{it.id}.sorted(),
                    modifiedAt=maxOf(live.maxOf{it.modifiedAt},System.currentTimeMillis())))
                val root=ensureRoot(client,pending?.root)
                val id=pending?.fileId?:client.reserveFileId()
                conflictPending=PendingSocialRevision(op,id,root);confirmRevision(client,root,id,op)
            }
            conflictPending=null
        }
    }
    suspend fun media(a:SocialPostAttachment):File?=mediaLimit.withPermit {
        val verified=access?:return@withPermit null
        if(!guard(verified.owner))return@withPermit null
        val client=SocialDriveTransport(verified,::guard)
        if(!mediaAllowed(a))return@withPermit null
        val file=mediaFile(a)
        try{
            if(file.isFile && file.length()==a.size){
                client.verifyAttachment(a)
                return@withPermit file.takeIf{guard(verified.owner)}
            }
            val data=client.downloadAttachment(a)
            check(guard(verified.owner))
            withContext(Dispatchers.IO){
                if(!disposed){dir.mkdirs();val temporary=File.createTempFile("media",".part",dir)
                    temporary.writeBytes(data);check(temporary.renameTo(file)||file.isFile);temporary.delete()
                    val entries=dir.listFiles()?.filter{it.isFile&&!it.name.endsWith(".part")}?.sortedBy{it.lastModified()}.orEmpty()
                    var total=entries.sumOf{it.length()}
                    for(old in entries){if(total<=128L*1024*1024)break;if(old!=file){val n=old.length();if(old.delete())total-=n}}
                }
            }
            file.takeIf{it.isFile&&guard(verified.owner)}
        }catch(e:CancellationException){throw e}
        catch(_:Exception){revokeMedia(a);null}
    }
    fun dispose(){
        disposed=true;clearRows();access=null;draft=null;profileDraft=null
        visibleMedia.clear();invalidMedia.clear();dir.deleteRecursively()
    }
}

internal data class SocialPostsAccess(val state:SocialPostsState,val connect:()->Unit)

@Composable
internal fun rememberSocialPosts(account:String,generation:Long,active:Boolean,isCurrent:()->Boolean):SocialPostsAccess {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val current by rememberUpdatedState(isCurrent)
    val activity=context.googleActivity()
    val auth=remember(activity){activity?.let(::GoogleAccess)}
    val binding=remember(account,context){GoogleOwnerBinding(context,account.ifBlank{"not-connected"})}
    val state=remember(account,generation,binding){SocialPostsState(context.applicationContext,scope,binding){current()}}
    suspend fun accept(result:AuthorizationResult,explicit:Boolean){
        check(current()&&account.isNotBlank())
        val prior=binding.load()
        if(!explicit&&prior==null)return
        val access=requireNotNull(auth).verified(result,prior)
        check(current())
        if(explicit)binding.bind(access)
        state.accept(access)
    }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){result->
        scope.launch{
            try{if(result.resultCode==Activity.RESULT_OK&&result.data!=null)accept(requireNotNull(auth).resolve(requireNotNull(result.data)),true)}
            catch(e:CancellationException){throw e}catch(_:Exception){state.authorizationFailed()}
            finally{state.authorizationBusy=false}
        }
    }
    val connect:()->Unit={
        if(!state.authorizationBusy&&auth!=null&&account.isNotBlank()){
            state.authorizationBusy=true
            scope.launch{
                var delegated=false
                try{
                    val result=auth.requestSocial(binding.load())
                    if(result.hasResolution()){
                        launcher.launch(IntentSenderRequest.Builder(requireNotNull(result.pendingIntent).intentSender).build())
                        delegated=true
                    }else accept(result,true)
                }catch(e:CancellationException){throw e}catch(_:Exception){state.authorizationFailed()}
                finally{if(!delegated)state.authorizationBusy=false}
            }
        }
    }
    LaunchedEffect(state,active,auth){
        if(active&&auth!=null&&account.isNotBlank()&&state.access==null){
            try{
                val owner=binding.load()
                if(owner!=null&&current()){
                    val result=auth.requestSocial(owner)
                    if(!result.hasResolution())accept(result,false)
                }
            }catch(e:CancellationException){throw e}catch(_:Exception){}
        }
        if(active)while(true){delay(30_000L);if(current())state.refresh()}
    }
    DisposableEffect(state){onDispose{state.dispose()}}
    return SocialPostsAccess(state,connect)
}
