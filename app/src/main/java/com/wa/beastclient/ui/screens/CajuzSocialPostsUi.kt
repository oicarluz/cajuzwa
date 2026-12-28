package com.wa.beastclient.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.ui.components.StatusCardVideo
import com.wa.beastclient.ui.components.formatChatListTime
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal const val SOCIAL_GRID_RATIO = 3f/4f
internal enum class SocialPage { FEED, PROFILE, COMPOSE, DETAIL, EDIT_PROFILE }
internal val LocalSocialMediaState=staticCompositionLocalOf<SocialPostsState?>{null}
internal val LocalSocialMediaOnline=staticCompositionLocalOf{true}

@Composable
internal fun rememberVerifiedSocialMedia(attachment:SocialPostAttachment?,allowed:Boolean,
                                        load:suspend(SocialPostAttachment)->File?):File? {
    val state=LocalSocialMediaState.current
    val enabled=allowed&&LocalSocialMediaOnline.current&&(state==null||state.access!=null)
    DisposableEffect(state,attachment,enabled){
        if(enabled&&attachment!=null)state?.watchMedia(attachment)
        onDispose{if(enabled&&attachment!=null)state?.unwatchMedia(attachment)}
    }
    val permitted=enabled&&(attachment==null||state?.mediaAllowed(attachment)!=false)
    // Key the retained value itself so revoked/hidden bytes disappear immediately, not on a later render.
    return key(state,attachment,permitted){
        val file by produceState<File?>(null){
            value=if(permitted&&attachment!=null)load(attachment)else null
        }
        file
    }
}

@Composable
internal fun SocialAvatar(profile:SocialProfileData?,size:Dp,load:suspend(SocialPostAttachment)->File?,
                          allowed:Boolean=true) {
    val fallback=stringResource(R.string.carluz_social_profile)
    val photo=profile?.avatar
    val file=rememberVerifiedSocialMedia(photo,allowed,load)
    val name=profile?.name?:fallback
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),contentAlignment=Alignment.Center){
        if(file!=null)AsyncImage(model=file,contentDescription=null,contentScale=ContentScale.Crop,modifier=Modifier.fillMaxSize())
        else Text(name.trim().take(1).uppercase().ifBlank{"C"},style=if(size>=64.dp)MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium)
    }
}
@Composable
private fun SocialVideoThumbnail(file:File?,modifier:Modifier){
    val bitmap by produceState<Bitmap?>(null,file){
        value=withContext(Dispatchers.IO){file?.let{
            runCatching{
                val r=MediaMetadataRetriever()
                try{r.setDataSource(it.absolutePath);r.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,480,640)}
                finally{r.release()}
            }.getOrNull()
        }}
    }
    bitmap?.let{Image(it.asImageBitmap(),contentDescription=null,modifier=modifier,contentScale=ContentScale.Crop)}
}
@Composable
internal fun SocialMediaTile(attachment:SocialPostAttachment,load:suspend(SocialPostAttachment)->File?,
                             modifier:Modifier=Modifier,allowed:Boolean=true,autoplay:Boolean=false,fit:Boolean=false,
                             onClick:(()->Unit)?=null) {
    val video=attachment.mime.startsWith("video/")
    val image=attachment.mime.startsWith("image/")
    val file=rememberVerifiedSocialMedia(attachment,allowed,load)
    var muted by remember(attachment,autoplay){mutableStateOf(true)}
    var failed by remember(attachment,file){mutableStateOf(false)}
    val colors=LocalWaColors.current
    val tap=if(onClick!=null)modifier.clickable(onClick=onClick)else modifier
    Box(tap.background(if(video)Color.Black else colors.elevatedBar),contentAlignment=Alignment.Center){
        if(image&&file!=null)AsyncImage(model=file,contentDescription=attachment.name,contentScale=if(fit)ContentScale.Fit else ContentScale.Crop,
            modifier=Modifier.fillMaxSize())
        else if(video){
            if(file!=null&&autoplay&&!failed){
                StatusCardVideo(file=requireNotNull(file),running=true,muted=muted,modifier=Modifier.fillMaxSize(),onPlaybackFailed={failed=true})
                IconButton(onClick={muted=!muted},modifier=Modifier.align(Alignment.BottomEnd).padding(8.dp).size(42.dp)
                    .clip(CircleShape).background(Color.Black.copy(alpha=.55f))){
                    Icon(if(muted)Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,stringResource(if(muted)R.string.carluz_feed_sound_on else R.string.carluz_feed_sound_off),tint=Color.White)
                }
            }else{
                if(file!=null)key(file){SocialVideoThumbnail(file,Modifier.fillMaxSize())}
                Icon(Icons.Rounded.PlayCircleOutline,stringResource(R.string.carluz_feed_open_video),Modifier.size(40.dp),tint=Color.White)
            }
        }else if(!image){
            Column(Modifier.padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally){
                Icon(Icons.Rounded.InsertDriveFile,null,Modifier.size(30.dp))
                Text(attachment.name,maxLines=2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
            }
        }else if(file==null)Icon(Icons.Rounded.AddPhotoAlternate,attachment.name,Modifier.size(36.dp),tint=colors.textSecondary)
    }
}

@Composable
internal fun CajuzSocialPostCard(
    post:SocialRevision,profile:SocialProfileData?,load:suspend(SocialPostAttachment)->File?,
    allowed:Boolean,autoplay:Boolean,onProfile:()->Unit,onOpen:()->Unit,onEdit:()->Unit,onDelete:()->Unit,
    onDocument:(SocialPostAttachment)->Unit={},onMediaSlot:(FeedMediaSlot)->Unit={},
    fit:Boolean=false,
) {
    val d=post.post?:return
    val colors=LocalWaColors.current
    var index by remember(post.id){mutableIntStateOf(0)}
    var menu by remember(post.id){mutableStateOf(false)}
    var delete by remember(post.id){mutableStateOf(false)}
    val media=d.attachments.getOrNull(index.coerceIn(0,(d.attachments.size-1).coerceAtLeast(0)))
    LaunchedEffect(post.id,index){if(media?.mime?.startsWith("video/")!=true)onMediaSlot(FeedMediaSlot("personal:${post.entityId}",0f,0f))}
    Column(Modifier.fillMaxWidth().background(colors.appSurface).testTag("social-post-${post.entityId}")){
        Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.clickable(onClick=onProfile)){SocialAvatar(profile,40.dp,load,allowed)}
            Column(Modifier.weight(1f).padding(horizontal=10.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    Text(profile?.name?:stringResource(R.string.carluz_social_profile),fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Icon(Icons.Rounded.Lock,null,Modifier.size(12.dp),tint=colors.textSecondary)
                    Text(stringResource(R.string.carluz_social_only_you),style=MaterialTheme.typography.labelSmall,color=colors.textSecondary)
                }
                Text(formatChatListTime(post.createdAt,includeSeconds=false,use24Hour=LocalWuppUse24Hour.current),
                    color=colors.textSecondary,style=MaterialTheme.typography.bodySmall)
            }
            Box{
                IconButton(onClick={menu=true},modifier=Modifier.testTag("social-post-menu-${post.entityId}")){
                    Icon(Icons.Rounded.MoreVert,stringResource(R.string.carluz_social_more))
                }
                DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                    DropdownMenuItem(text={Text(stringResource(R.string.carluz_social_edit))},onClick={menu=false;onEdit()})
                    DropdownMenuItem(text={Text(stringResource(R.string.carluz_social_delete))},onClick={menu=false;delete=true})
                }
            }
        }
        if(media!=null){
            val visual=media.mime.startsWith("image/")||media.mime.startsWith("video/")
            val slot=if(visual)Modifier.fillMaxWidth().aspectRatio(SOCIAL_GRID_RATIO)else Modifier.fillMaxWidth().heightIn(min=92.dp)
            Box(slot.onGloballyPositioned{coords->
                if(media.mime.startsWith("video/"))onMediaSlot(FeedMediaSlot("personal:${post.entityId}",coords.positionInParent().y,coords.size.height.toFloat()))
            }){
                SocialMediaTile(media,load,Modifier.fillMaxSize(),allowed,autoplay,fit,
                    onClick={if(visual)onOpen()else onDocument(media)})
                if(d.attachments.size>1){
                    Text("${index+1}/${d.attachments.size}",color=Color.White,
                        modifier=Modifier.align(Alignment.TopEnd).padding(10.dp).clip(CircleShape).background(Color.Black.copy(alpha=.55f)).padding(horizontal=10.dp,vertical=5.dp))
                    if(index>0)IconButton(onClick={index--},modifier=Modifier.align(Alignment.CenterStart).clip(CircleShape).background(Color.Black.copy(alpha=.35f))){
                        Icon(Icons.Rounded.ChevronLeft,stringResource(R.string.carluz_social_previous),tint=Color.White)}
                    if(index<d.attachments.lastIndex)IconButton(onClick={index++},modifier=Modifier.align(Alignment.CenterEnd).clip(CircleShape).background(Color.Black.copy(alpha=.35f))){
                        Icon(Icons.Rounded.ChevronRight,stringResource(R.string.carluz_social_next),tint=Color.White)}
                }
            }
        }
        if(d.caption.isNotBlank())Text(d.caption,Modifier.fillMaxWidth().clickable(onClick=onOpen).padding(horizontal=14.dp,vertical=12.dp),style=MaterialTheme.typography.bodyLarge)
        if(d.album.isNotBlank()||d.tags.isNotEmpty())Text(listOf(d.album,d.tags.joinToString(" · ")).filter{it.isNotBlank()}.joinToString(" · "),
            Modifier.padding(start=14.dp,end=14.dp,bottom=8.dp),style=MaterialTheme.typography.labelSmall,color=colors.textSecondary)
    }
    if(delete)AlertDialog(onDismissRequest={delete=false},title={Text(stringResource(R.string.carluz_social_delete))},
        text={Text(stringResource(R.string.carluz_social_delete_confirm))},
        confirmButton={TextButton(onClick={delete=false;onDelete()}){Text(stringResource(R.string.carluz_social_delete))}},
        dismissButton={TextButton(onClick={delete=false}){Text(stringResource(R.string.common_cancel))}})
}

@Composable
internal fun SocialProfileContent(posts:List<SocialRevision>,profile:SocialProfileData?,load:suspend(SocialPostAttachment)->File?,
                                  bottom:Dp,allowed:Boolean,onOpen:(SocialRevision)->Unit,onNew:()->Unit,onEdit:()->Unit,
                                  conflictCount:Int=0,onConflicts:()->Unit={}) {
    val colors=LocalWaColors.current
    LazyVerticalGrid(columns=GridCells.Fixed(3),modifier=Modifier.fillMaxSize().background(LocalWaColors.current.appSurface).testTag("social-profile-grid"),
        contentPadding=PaddingValues(start=4.dp,end=4.dp,bottom=bottom+8.dp),
        horizontalArrangement=Arrangement.spacedBy(3.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
        item(span={GridItemSpan(maxLineSpan)}){
            Column(Modifier.fillMaxWidth().padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(9.dp)){
                Box{SocialAvatar(profile,92.dp,load,allowed);SmallFloatingActionButton(onClick=onEdit,modifier=Modifier.align(Alignment.BottomEnd)){
                    Icon(Icons.Rounded.Edit,stringResource(R.string.carluz_social_edit_profile),modifier=Modifier.size(18.dp))
                }}
                Text(profile?.name?:stringResource(R.string.carluz_social_profile),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                profile?.bio?.takeIf{it.isNotBlank()}?.let{Text(it,style=MaterialTheme.typography.bodyMedium)}
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    Icon(Icons.Rounded.Lock,null,Modifier.size(14.dp),tint=colors.textSecondary)
                    Text(stringResource(R.string.carluz_social_only_you),color=colors.textSecondary)
                    Text("·",color=colors.textSecondary)
                    Text(stringResource(R.string.carluz_social_count,posts.size),color=colors.textSecondary)
                }
                if(conflictCount>0)TextButton(onClick=onConflicts){Text(stringResource(R.string.carluz_social_conflicts,conflictCount))}
                if(posts.isEmpty())Button(onClick=onNew){Text(stringResource(R.string.carluz_social_new))}
            }
        }
        items(posts,key={it.entityId}){post->
            val d=post.post?:return@items
            val one=d.attachments.firstOrNull()
            val tile=Modifier.fillMaxWidth().aspectRatio(SOCIAL_GRID_RATIO).testTag("social-tile-${post.entityId}")
            if(one!=null)SocialMediaTile(one,load,tile,allowed=allowed,onClick={onOpen(post)})
            else Box(tile.clip(RoundedCornerShape(7.dp)).background(MaterialTheme.colorScheme.secondaryContainer).clickable{onOpen(post)},contentAlignment=Alignment.Center){
                Text(d.caption,Modifier.padding(10.dp),maxLines=6,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}
@Composable
private fun SocialHeader(title:String,onBack:()->Unit,end:@Composable RowScope.()->Unit={}){
    Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
        IconButton(onClick=onBack){Icon(Icons.AutoMirrored.Rounded.ArrowBack,stringResource(R.string.carluz_social_back))}
        Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,maxLines=1,overflow=TextOverflow.Ellipsis)
        end()
    }
}
@Composable
internal fun SocialConnectNotice(state:SocialPostsState,connect:()->Unit){
    Column(Modifier.fillMaxWidth().padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Text(stringResource(R.string.carluz_social_private),style=MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.carluz_social_connect_description),style=MaterialTheme.typography.bodyMedium)
        Button(onClick=connect,enabled=!state.authorizationBusy){Text(stringResource(R.string.carluz_social_connect))}
        if(state.error)Text(stringResource(R.string.carluz_social_error),color=MaterialTheme.colorScheme.error)
    }
}
@Composable
internal fun SocialPostEditorContent(d:SocialPostDraft,bottom:Dp,busy:Boolean,error:Boolean,
                                     load:suspend(SocialPostAttachment)->File?,onBack:()->Unit,onPublish:()->Unit,
                                     onChoose:(Array<String>)->Unit,onDiscard:(()->Unit)?=null) {
    var discard by remember{mutableStateOf(false)}
    val enabled=!busy&&!d.frozen
    val valid=d.caption.isNotBlank()||d.existing.isNotEmpty()||d.picks.isNotEmpty()
    Column(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface).padding(bottom=bottom).testTag("social-composer")){
        SocialHeader(stringResource(if(d.prior==null)R.string.carluz_social_new else R.string.carluz_social_edit),onBack){
            Button(onClick=onPublish,enabled=!busy&&valid,modifier=Modifier.padding(end=8.dp).testTag("social-publish")){
                Text(stringResource(if(d.frozen)R.string.carluz_social_retry else R.string.carluz_social_publish))
            }
        }
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            if(d.existing.isNotEmpty()||d.picks.isNotEmpty())Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                d.existing.forEach{item->
                    Box(Modifier.width(146.dp).aspectRatio(SOCIAL_GRID_RATIO).clip(RoundedCornerShape(14.dp))){
                        SocialMediaTile(item,load,Modifier.fillMaxSize())
                        if(enabled)IconButton(onClick={d.existing.remove(item)},modifier=Modifier.align(Alignment.TopEnd).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha=.55f))){
                            Icon(Icons.Rounded.Close,stringResource(R.string.carluz_social_remove),tint=Color.White)}
                    }
                }
                d.picks.forEach{item->
                    Box(Modifier.width(146.dp).aspectRatio(SOCIAL_GRID_RATIO).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant),contentAlignment=Alignment.Center){
                        if(item.mime.startsWith("image/"))AsyncImage(model=item.uri,contentDescription=item.name,contentScale=ContentScale.Crop,modifier=Modifier.fillMaxSize())
                        else Column(horizontalAlignment=Alignment.CenterHorizontally){Icon(if(item.mime.startsWith("video/"))Icons.Rounded.PlayCircleOutline else Icons.Rounded.InsertDriveFile,null);Text(item.name,maxLines=2)}
                        if(enabled)IconButton(onClick={d.picks.remove(item)},modifier=Modifier.align(Alignment.TopEnd).size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha=.55f))){
                            Icon(Icons.Rounded.Close,stringResource(R.string.carluz_social_remove),tint=Color.White)}
                    }
                }
            }
            OutlinedTextField(d.caption,{d.caption=it.take(SocialPostWire.MAX_CAPTION)},Modifier.fillMaxWidth().heightIn(min=120.dp).testTag("social-caption"),
                enabled=enabled,placeholder={Text(stringResource(R.string.carluz_social_caption))},minLines=4)
            val canAdd=enabled&&d.existing.size+d.picks.size<SocialPostWire.MAX_ATTACHMENTS
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                listOf(Triple(Icons.Rounded.AddPhotoAlternate,R.string.carluz_social_photos,arrayOf("image/*")),
                    Triple(Icons.Rounded.VideoLibrary,R.string.carluz_social_video,arrayOf("video/*")),
                    Triple(Icons.Rounded.AttachFile,R.string.carluz_social_document,arrayOf("*/*"))).forEach{(icon,label,types)->
                    OutlinedButton(onClick={onChoose(types)},enabled=canAdd,modifier=Modifier.weight(1f),contentPadding=PaddingValues(6.dp)){
                        Column(horizontalAlignment=Alignment.CenterHorizontally){Icon(icon,null);Text(stringResource(label),style=MaterialTheme.typography.labelSmall)}
                    }
                }
            }
            OutlinedTextField(d.album,{d.album=it.take(120)},Modifier.fillMaxWidth(),enabled=enabled,singleLine=true,label={Text(stringResource(R.string.carluz_social_album))})
            OutlinedTextField(d.tags,{d.tags=it.take(768)},Modifier.fillMaxWidth(),enabled=enabled,singleLine=true,label={Text(stringResource(R.string.carluz_social_tags))})
            Surface(color=MaterialTheme.colorScheme.secondaryContainer,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth()){
                Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    Icon(Icons.Rounded.Lock,null);Column{Text(stringResource(R.string.carluz_social_only_you),fontWeight=FontWeight.SemiBold);Text(stringResource(R.string.carluz_social_private_post),style=MaterialTheme.typography.bodySmall)}
                }
            }
            if(error)Text(stringResource(R.string.carluz_social_post_error),color=MaterialTheme.colorScheme.error)
            if(onDiscard!=null)TextButton(onClick={discard=true},enabled=!busy){Text(stringResource(R.string.carluz_social_discard))}
        }
    }
    if(discard)AlertDialog(onDismissRequest={discard=false},title={Text(stringResource(R.string.carluz_social_discard))},
        text={Text(stringResource(R.string.carluz_social_discard_confirm))},confirmButton={TextButton(onClick={discard=false;onDiscard?.invoke()}){Text(stringResource(R.string.carluz_social_discard))}},
        dismissButton={TextButton(onClick={discard=false}){Text(stringResource(R.string.common_cancel))}})
}
@Composable
internal fun SocialPostEditor(state:SocialPostsState,connect:()->Unit,bottom:Dp,onBack:()->Unit,onDone:()->Unit){
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){state.addPicks(it)}
    BackHandler{if(!state.busy)onBack()}
    if(state.access==null){Column(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface)){SocialHeader(stringResource(R.string.carluz_social_new),onBack);SocialConnectNotice(state,connect)};return}
    val draft=state.draft?:return
    SocialPostEditorContent(draft,bottom,state.busy||state.refreshing,state.error,state::media,onBack,{state.publish(onDone)},{picker.launch(it)},{state.discardDraft();onBack()})
}
@Composable
internal fun SocialProfileEditor(state:SocialPostsState,bottom:Dp,onBack:()->Unit,onDone:()->Unit){
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){state.pickAvatar(it)}
    val draft=state.profileDraft?:return
    BackHandler{if(!state.busy)onBack()}
    val enabled=!state.busy&&!state.refreshing&&!draft.frozen
    Column(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface).padding(bottom=bottom)){
        SocialHeader(stringResource(R.string.carluz_social_edit_profile),onBack){
            Button(onClick={state.saveProfile(onDone)},enabled=!state.busy&&!state.refreshing&&draft.name.isNotBlank()){Text(stringResource(if(draft.frozen)R.string.carluz_social_retry else R.string.carluz_social_save))}
        }
        if(state.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            Box(Modifier.align(Alignment.CenterHorizontally).clickable(enabled=enabled){picker.launch(arrayOf("image/*"))}){
                if(draft.pick!=null)AsyncImage(model=draft.pick?.uri,contentDescription=stringResource(R.string.carluz_social_photos),modifier=Modifier.size(96.dp).clip(CircleShape),contentScale=ContentScale.Crop)
                else SocialAvatar(SocialProfileData(draft.name,draft.bio,draft.avatar),96.dp,state::media)
                Icon(Icons.Rounded.Edit,null,Modifier.align(Alignment.BottomEnd).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer).padding(6.dp))
            }
            if((draft.avatar!=null||draft.pick!=null)&&enabled)TextButton(onClick={draft.avatar=null;draft.pick=null},modifier=Modifier.align(Alignment.CenterHorizontally)){Text(stringResource(R.string.carluz_social_remove_photo))}
            OutlinedTextField(draft.name,{draft.name=it.take(100)},Modifier.fillMaxWidth(),enabled=enabled,label={Text(stringResource(R.string.carluz_social_name))},singleLine=true)
            OutlinedTextField(draft.bio,{draft.bio=it.take(300)},Modifier.fillMaxWidth(),enabled=enabled,label={Text(stringResource(R.string.carluz_social_bio))})
            if(state.error)Text(stringResource(R.string.carluz_social_post_error),color=MaterialTheme.colorScheme.error)
        }
    }
}
@Composable
internal fun SocialProfileScreen(state:SocialPostsState,connect:()->Unit,bottom:Dp,onBack:()->Unit,onNew:()->Unit,
                                 onEdit:()->Unit,onOpen:(SocialRevision)->Unit,allowed:Boolean){
    var showConflicts by remember{mutableStateOf(false)}
    BackHandler{onBack()}
    Column(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface)){
        SocialHeader(stringResource(R.string.carluz_social_profile),onBack){
            if(state.access!=null){
                IconButton(onClick=state::refreshNow,enabled=!state.refreshing&&!state.busy){Icon(Icons.Rounded.Refresh,stringResource(R.string.carluz_social_refresh))}
                IconButton(onClick=onNew){Icon(Icons.Rounded.Add,stringResource(R.string.carluz_social_new))}
            }
        }
        if(state.access==null)SocialConnectNotice(state,connect)
        else{
            if(state.refreshing||state.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(state.error)Text(stringResource(R.string.carluz_social_post_error),Modifier.padding(12.dp),color=MaterialTheme.colorScheme.error)
            SocialProfileContent(state.posts,state.profile?.profile,state::media,bottom,allowed,onOpen,onNew,onEdit,state.conflicts.size,{showConflicts=true})
        }
    }
    if(showConflicts){
        val groups=state.conflicts
        AlertDialog(onDismissRequest={showConflicts=false},title={Text(stringResource(R.string.carluz_social_conflict_title))},text={
            Column(Modifier.heightIn(max=380.dp).verticalScroll(rememberScrollState())){
                groups.forEach{group->
                    group.forEach{choice->
                        TextButton(onClick={state.resolveConflict(group,choice);showConflicts=false}){
                            Text(if(choice.deleted)stringResource(R.string.carluz_social_delete)else choice.post?.caption?.ifBlank{choice.id.take(8)}?:choice.profile?.name.orEmpty(),maxLines=2)
                        }
                    };HorizontalDivider()
                }
            }
        },confirmButton={TextButton(onClick={showConflicts=false}){Text(stringResource(R.string.common_cancel))}})
    }
}
@Composable
internal fun SocialDetailScreen(post:SocialRevision,state:SocialPostsState,bottom:Dp,onBack:()->Unit,onProfile:()->Unit,
                                onEdit:()->Unit,onDelete:()->Unit,onDocument:(SocialPostAttachment)->Unit){
    BackHandler{onBack()}
    Column(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface)){
        SocialHeader(stringResource(R.string.carluz_social_publication),onBack)
        LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=bottom)){
            item{CajuzSocialPostCard(post,state.profile?.profile,state::media,true,true,onProfile,{},onEdit,onDelete,onDocument,fit=true)}
        }
    }
}
internal fun openSocialDocument(context:android.content.Context,file:File,mime:String){
    runCatching{
        val uri=FileProvider.getUriForFile(context,context.packageName+".fileprovider",file)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
