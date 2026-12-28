package com.wa.beastclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.DropdownMenuItem
import com.wa.beastclient.domain.google.SocialRevision
import androidx.compose.material.icons.rounded.AddReaction
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import com.wa.beastclient.ui.components.formatWhatsAppBody
import com.wa.beastclient.ui.components.MESSAGE_URL_TAG
import com.wa.beastclient.ui.components.openLinkInWuppFirst
import com.wa.beastclient.ui.components.ReactionQuickAddDialog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import com.wa.beastclient.domain.appearance.FeedMediaSettings
import com.wa.beastclient.domain.appearance.FeedMediaPreferences
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.graphics.BitmapFactory
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.StatusEntity
import com.wa.beastclient.data.media.MediaThumbs
import com.wa.beastclient.ui.components.StatusPreview
import com.wa.beastclient.ui.components.StatusCardVideo
import com.wa.beastclient.ui.components.probeVideoMetadata
import com.wa.beastclient.ui.components.STATUS_EXPIRATION_WINDOW_MILLIS
import com.wa.beastclient.ui.components.isOwnStatusSender
import com.wa.beastclient.ui.components.formatChatListTime
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal data class UpdatesFeedSnapshot(
    val generation: Long,
    val statuses: List<StatusEntity> = emptyList(),
    val posts: List<MessageEntity> = emptyList(),
    val chats: List<ChatEntity> = emptyList(),
    val ready: Boolean = false,
    val failed: Boolean = false,
)

internal sealed interface FeedPost {
    val key: String
    val timestamp: Long
    val sender: String
    data class Story(val status: StatusEntity, val chat: ChatEntity?) : FeedPost {
        override val key get() = "status:${status.id}"
        override val timestamp get() = status.timestamp
        override val sender get() = status.senderJid
    }
    data class Channel(val message: MessageEntity, val chat: ChatEntity) : FeedPost {
        override val key get() = "channel:${message.chatJid}:${message.id}"
        override val timestamp get() = message.timestamp
        override val sender get() = chat.jid
    }
}

internal sealed interface UnifiedFeedRow {
    val key:String
    val timestamp:Long
    data class Channel(val channel:FeedPost.Channel):UnifiedFeedRow {
        override val key get()=channel.key
        override val timestamp get()=channel.timestamp
    }
    data class Personal(val post:SocialRevision):UnifiedFeedRow {
        override val key get()="personal:${post.entityId}"
        override val timestamp get()=post.createdAt
    }
}
internal fun unifiedFeedRows(channels:List<FeedPost.Channel>,personal:List<SocialRevision>):List<UnifiedFeedRow> =
    (channels.map { UnifiedFeedRow.Channel(it) }+
        personal.filter{!it.deleted&&it.kind=="post"&&it.post!=null}.map{UnifiedFeedRow.Personal(it)})
        .distinctBy{it.key}.sortedWith(compareByDescending<UnifiedFeedRow>{it.timestamp}.thenBy{it.key})

internal enum class FeedFilter { ALL, STATUS, CHANNELS }

internal fun updatesFeedPosts(
    snapshot: UpdatesFeedSnapshot, generation: Long, now: Long,
    hidden: Set<String>, aliases: Map<String, String>, hideChannels: Boolean,
): List<FeedPost> {
    if (!snapshot.ready || snapshot.generation != generation) return emptyList()
    val protected = cajuzSearchProtectedIdentities(hidden + snapshot.chats.filter { it.isLocked }.map { it.jid }, aliases)
    fun protectedJid(jid: String) = searchIdentity(jid) in protected
    val chats = snapshot.chats.associateBy { it.jid }
    val chatByIdentity = snapshot.chats.filterNot { it.isLocked || protectedJid(it.jid) }.associateBy { searchIdentity(it.jid) }
    val rows = ArrayList<FeedPost>()
    snapshot.statuses.filter {
        it.id.isNotBlank() && it.senderJid.isNotBlank() && !it.isRevoked &&
            it.timestamp >= now - STATUS_EXPIRATION_WINDOW_MILLIS && !protectedJid(it.senderJid)
    }.forEach { s ->
        rows.add(FeedPost.Story(s, chats[s.senderJid] ?: chatByIdentity[searchIdentity(s.senderJid)]))
    }
    if (!hideChannels) snapshot.posts.forEach { m ->
        val c = chats[m.chatJid]
        if (c != null && c.jid.endsWith("@newsletter") && !c.isArchived && !c.isLocked &&
            !protectedJid(c.jid) && m.id.isNotBlank() && !m.isDeletedBySender && !m.isViewOnce && !m.isEphemeral) {
            rows.add(FeedPost.Channel(m, c))
        }
    }
    return rows.distinctBy { it.key }.sortedWith(compareByDescending<FeedPost> { it.timestamp }.thenBy { it.key })
}

internal fun feedViewerStories(rows: List<FeedPost>, ids: List<String>): List<FeedPost.Story> {
    val byId = rows.filterIsInstance<FeedPost.Story>().associateBy { it.status.id }
    return ids.mapNotNull { byId[it] }
}

internal data class FeedMediaSlot(val key: String, val top: Float, val height: Float)

/** Choose one substantially visible video, by distance to the unobscured viewport's center. */
internal fun feedAutoplayCandidate(
    slots: Collection<FeedMediaSlot>, viewportTop: Float, viewportBottom: Float,
    allowedKeys: Set<String>, minFraction: Float = 0.60f
): String? {
    val viewportHeight = viewportBottom - viewportTop
    if (!viewportHeight.isFinite() || viewportHeight <= 0f) return null
    val center = (viewportTop + viewportBottom) / 2f
    return slots.asSequence().filter { it.key in allowedKeys && it.top.isFinite() && it.height.isFinite() && it.height > 0f }
        .map { slot ->
            val start = maxOf(slot.top, viewportTop)
            val end = minOf(slot.top + slot.height, viewportBottom)
            val shown = (end - start).coerceAtLeast(0f)
            Triple(slot, shown / minOf(slot.height, viewportHeight),
                abs((start + end) / 2f - center))
        }
        .filter { it.second >= minFraction }
        .sortedWith(compareBy<Triple<FeedMediaSlot, Float, Float>> { it.third }
            .thenByDescending { it.second }.thenBy { it.first.key })
        .firstOrNull()?.first?.key
}

/** Instagram-like feed crop; portrait media opens at its full aspect in the existing viewer. */
internal fun feedFrameRatio(reported: Float?, story: Boolean): Float =
    (reported?.takeIf { it.isFinite() && it > 0f } ?: if (story) 0.8f else 1f).coerceIn(0.8f, 1.91f)

private fun FeedPost.isVideoPost(): Boolean = when (this) {
    is FeedPost.Story -> StatusPreview.isVideo(status.msgType, status.mimeType)
    is FeedPost.Channel -> StatusPreview.isVideo(message.msgType, message.mimeType)
}

private fun FeedPost.isVisualPost(): Boolean = when (this) {
    is FeedPost.Story -> FeedMediaSettings.isVisualMedia(status.msgType, status.mimeType)
    is FeedPost.Channel -> FeedMediaSettings.isVisualMedia(message.msgType, message.mimeType)
}
private fun FeedPost.mediaId(): String = when (this) {
    is FeedPost.Story -> status.id
    is FeedPost.Channel -> message.id
}
/** Lazy item offsets are updated on scroll even when the media's own layout does not change. */
internal fun feedVisibleMediaSlots(media: Map<String, FeedMediaSlot>, offsets: Map<String, Int>): List<FeedMediaSlot> =
    offsets.mapNotNull { (key, offset) -> media[key]?.let { it.copy(top = it.top + offset) } }
private data class FeedVideoSource(val checked: Boolean, val file: File? = null)

@Composable
internal fun CajuzUpdatesFeed(
    posts: List<FeedPost>, listState: LazyListState, bottomPadding: Dp,
    ready: Boolean, failed: Boolean, ownJid: String, hideAvatars: Boolean, hideChannels: Boolean,
    onOpenChannel: (FeedPost.Channel) -> Unit,
    playbackAllowed: Boolean = true,
    storiesStrip: @Composable () -> Unit = {},
    onOpenDirectory: (() -> Unit)? = null,
    onOpenSocial: (() -> Unit)? = null,
    onCreateSocial:(()->Unit)?=null,
    onBackToInbox:(()->Unit)?=null,
    personalPosts:List<SocialRevision> = emptyList(),
    personalNotice:@Composable ()->Unit = {},
    personalAvatar:@Composable ()->Unit = { Icon(Icons.Rounded.Person,stringResource(R.string.carluz_social_profile)) },
    personalCard:@Composable (SocialRevision,Boolean,Boolean,(FeedMediaSlot)->Unit)->Unit = {_,_,_,_->},
    observeMyReaction: (String) -> Flow<String?> = { flowOf(null) },
    onReact: ((FeedPost.Channel, String, (Boolean) -> Unit) -> Unit)? = null,
    reducedMotion: Boolean = false,
    downloadConnected: Boolean = true,
    downloadingIds: Set<String> = emptySet(), failedIds: Map<String, String> = emptyMap(),
    onRequestAutoDownload: (FeedPost) -> Boolean = { false },
) {
    val colors = LocalWaColors.current
    val visible = remember(posts, hideChannels) {
        if (hideChannels) emptyList() else posts.filterIsInstance<FeedPost.Channel>()
    }
    val timeline=remember(visible,personalPosts){unifiedFeedRows(visible,personalPosts)}
    val context = LocalContext.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    var preferences by remember { mutableStateOf(FeedMediaSettings.read(context)) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showMenu by rememberSaveable{mutableStateOf(false)}
    fun changePreferences(value: FeedMediaPreferences) {
        FeedMediaSettings.write(context, value)
        preferences = value
    }
    val feedActive = playbackAllowed && resumed && !showSettings && !showMenu
    // The user's explicit Feed autoplay setting is independent of conversation smooth mode.
    val autoPlayback = feedActive && preferences.autoplay
    var networkAllowed by remember { mutableStateOf(false) }
    LaunchedEffect(feedActive, preferences, downloadConnected) {
        networkAllowed = false
        if (feedActive) {
            while (true) {
                networkAllowed = FeedMediaSettings.networkPermitsDownload(context, preferences)
                delay(1200L)
            }
        }
    }
    val density = LocalDensity.current
    val reservedBottomPx = with(density) { bottomPadding.toPx() }
    val videoKeys = remember(visible,personalPosts) { visible.filter { it.isVideoPost() }.mapTo(mutableSetOf()) { it.key }.apply{
        addAll(personalPosts.filter{p->p.post?.attachments?.any{it.mime.startsWith("video/")}==true}.map{"personal:${it.entityId}"})
    } }
    val visualKeys = remember(visible) { visible.filter { it.isVisualPost() }.mapTo(mutableSetOf()) { it.key } }
    val latestVideoKeys by rememberUpdatedState(videoKeys)
    val latestVisualKeys by rememberUpdatedState(visualKeys)
    val slots = remember { mutableStateMapOf<String, FeedMediaSlot>() }
    val visibleSlots by remember {
        derivedStateOf {
            feedVisibleMediaSlots(slots, listState.layoutInfo.visibleItemsInfo.associate { it.key.toString() to it.offset })
        }
    }
    val candidate by remember(reservedBottomPx) {
        derivedStateOf {
            val layout = listState.layoutInfo
            feedAutoplayCandidate(visibleSlots, layout.viewportStartOffset.toFloat(),
                layout.viewportEndOffset - reservedBottomPx, latestVideoKeys, 0.50f)
        }
    }
    val downloadCandidate by remember(reservedBottomPx) {
        derivedStateOf {
            val layout = listState.layoutInfo
            feedAutoplayCandidate(visibleSlots, layout.viewportStartOffset.toFloat(),
                layout.viewportEndOffset - reservedBottomPx, latestVisualKeys, 0.25f)
        }
    }
    // Keep playing during slow scrolling; switch decoder only when the focused video changes.
    val activeKey = candidate.takeIf { autoPlayback }
    val busy = posts.any { it.mediaId() in downloadingIds }
    val downloadKey = downloadCandidate.takeIf { feedActive && downloadConnected && networkAllowed && preferences.autoDownload && !busy }
    Column(Modifier.fillMaxSize().background(colors.appSurface).testTag("carluz-updates-feed")) {
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()
            .testTag("carluz-feed-list"),
            contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + 10.dp)) {
            item(key="feed_header") {
                Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=3.dp),verticalAlignment=Alignment.CenterVertically){
                    if(onBackToInbox!=null)IconButton(onClick=onBackToInbox){Icon(Icons.AutoMirrored.Rounded.ArrowBack,stringResource(R.string.carluz_social_back))}
                    Text(stringResource(R.string.carluz_social_feed_title),Modifier.weight(1f).padding(start=8.dp),
                        color=colors.textPrimary,fontSize=22.sp,fontWeight=FontWeight.Bold)
                    if(onOpenSocial!=null)IconButton(onClick=onOpenSocial,modifier=Modifier.size(44.dp).testTag("feed-social")){personalAvatar()}
                    if(onCreateSocial!=null)IconButton(onClick=onCreateSocial,modifier=Modifier.size(44.dp).testTag("feed-social-create")){
                        Icon(Icons.Rounded.Add,stringResource(R.string.carluz_social_new),tint=colors.textPrimary)}
                    Box{
                        IconButton(onClick={showMenu=true},modifier=Modifier.size(44.dp).testTag("feed-more")){
                            Icon(Icons.Rounded.MoreVert,stringResource(R.string.carluz_social_more),tint=colors.textSecondary)
                        }
                        DropdownMenu(expanded=showMenu,onDismissRequest={showMenu=false}){
                            if(onOpenDirectory!=null&&!hideChannels)DropdownMenuItem(
                                text={Text(stringResource(R.string.nav_channels))},leadingIcon={Icon(Icons.Rounded.List,null)},
                                onClick={showMenu=false;onOpenDirectory()},modifier=Modifier.testTag("feed-channel-directory"))
                            DropdownMenuItem(text={Text(stringResource(R.string.carluz_feed_settings))},leadingIcon={Icon(Icons.Rounded.Settings,null)},
                                onClick={showMenu=false;showSettings=true},modifier=Modifier.testTag("feed-media-settings"))
                        }
                    }
                }
            }
            item(key = "feed_stories") { storiesStrip(); personalNotice() }
            if (timeline.isEmpty() && !hideChannels) item(key = "feed_empty") {
                Box(Modifier.fillMaxWidth().heightIn(min = 180.dp).padding(20.dp), contentAlignment = Alignment.Center) {
                    if (!ready && !failed) CircularProgressIndicator(modifier = Modifier.size(24.dp), color = colors.accentGreen)
                    else Text(stringResource(if (failed) R.string.carluz_feed_failed else R.string.carluz_feed_empty),
                        color = colors.textSecondary)
                }
            }
            items(timeline,key={it.key}){row->
                DisposableEffect(row.key){onDispose{slots.remove(row.key)}}
                when(row){
                    is UnifiedFeedRow.Personal->personalCard(row.post,feedActive&&networkAllowed&&preferences.autoDownload,
                        activeKey==row.key,{slot->if(slots[slot.key]!=slot)slots[slot.key]=slot})
                    is UnifiedFeedRow.Channel->{
                        val post=row.channel
                val reactionFlow = remember(post.key) { observeMyReaction(post.message.id) }
                val mine by reactionFlow.collectAsStateWithLifecycle(initialValue = null)
                FeedPostCard(
                    post = post, ownJid = ownJid, hideAvatars = hideAvatars,
                    myReaction = mine,
                    onReact = onReact?.let { handler -> { emoji, finished -> handler(post, emoji, finished) } },
                    autoplay = activeKey == post.key, downloadInFocus = downloadKey == post.key,
                    downloadingIds = downloadingIds, failedIds = failedIds,
                    onMediaSlot = { slot -> if (slots[slot.key] != slot) slots[slot.key] = slot },
                    onRequestAutoDownload = { onRequestAutoDownload(post) }
                ) {
                    onOpenChannel(post)
                }
                    }
                }
                HorizontalDivider(color = colors.divider.copy(alpha = 0.55f))
            }
        }
    }
    if (showSettings) AlertDialog(
        onDismissRequest = { showSettings = false },
        title = { Text(stringResource(R.string.carluz_feed_settings)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FeedSettingToggle(stringResource(R.string.carluz_feed_download_auto), preferences.autoDownload) {
                    changePreferences(preferences.copy(autoDownload = it))
                }
                FeedSettingToggle(stringResource(R.string.carluz_feed_play_auto), preferences.autoplay) {
                    changePreferences(preferences.copy(autoplay = it))
                }
                FeedSettingToggle(stringResource(R.string.carluz_feed_mobile_data), preferences.allowMetered,
                    enabled = preferences.autoDownload) {
                    changePreferences(preferences.copy(allowMetered = it))
                }
                Text(stringResource(R.string.carluz_feed_settings_hint), color = colors.textSecondary, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = { showSettings = false }) { Text(stringResource(R.string.carluz_feed_done)) } }
    )
}

@Composable
private fun FeedSettingToggle(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun FeedPostCard(
    post: FeedPost, ownJid: String, hideAvatars: Boolean,
    autoplay: Boolean, downloadInFocus: Boolean, downloadingIds: Set<String>, failedIds: Map<String, String>,
    onMediaSlot: (FeedMediaSlot) -> Unit, onRequestAutoDownload: () -> Unit,
    myReaction: String? = null, onReact: ((String, (Boolean) -> Unit) -> Unit)? = null,
    onClick: () -> Unit
) {
    val colors = LocalWaColors.current
    val status = (post as? FeedPost.Story)?.status
    val channel = post as? FeedPost.Channel
    val msg = channel?.message
    val name = if (status != null) {
        if (isOwnStatusSender(status.senderJid, ownJid)) stringResource(R.string.status_my_status)
        else (post as FeedPost.Story).chat?.name?.takeIf { it.isNotBlank() } ?: status.senderName.ifBlank { status.senderJid.substringBefore("@") }
    } else channel?.chat?.name.orEmpty()
    val avatar = if (post is FeedPost.Story) post.chat?.avatarPath else channel?.chat?.avatarPath
    val id = status?.id ?: msg?.id.orEmpty()
    val type = status?.msgType ?: msg?.msgType.orEmpty()
    val mime = status?.mimeType ?: msg?.mimeType.orEmpty()
    val caption = status?.caption ?: msg?.body.orEmpty()
    val path = status?.localMediaPath ?: msg?.localMediaPath
    val video = StatusPreview.isVideo(type, mime)
    val image = type.equals("IMAGE", true) || mime.startsWith("image/", true)
    val media = image || video
    val context = LocalContext.current
    val preview by produceState<File?>(null, post.key, path, media, video) {
        value = if (!media) null else withContext(Dispatchers.IO) {
            StatusPreview.cardImageFile(path, video, MediaThumbs.file(context, id))
        }
    }
    val source by produceState(FeedVideoSource(false), post.key, path, media, id in downloadingIds) {
        value = FeedVideoSource(false)
        value = FeedVideoSource(true, if (!media) null else withContext(Dispatchers.IO) { StatusPreview.downloadedVideoFile(path) })
    }
    val downloadedVideo = source.file.takeIf { video }
    val reportedRatio = if (msg != null && msg.mediaWidth > 0 && msg.mediaHeight > 0)
        msg.mediaWidth.toFloat() / msg.mediaHeight else null
    val frameRatio by produceState(feedFrameRatio(reportedRatio, status != null), post.key, reportedRatio, downloadedVideo, preview) {
        val actual = withContext(Dispatchers.IO) {
            downloadedVideo?.let { probeVideoMetadata(it).aspectRatio } ?: reportedRatio ?: preview?.let { f ->
                runCatching {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(f.absolutePath, opts)
                    if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth.toFloat() / opts.outHeight else null
                }.getOrNull()
            }
        }
        value = feedFrameRatio(actual, status != null)
    }
    var muted by remember(post.key, autoplay) { mutableStateOf(true) }
    var playbackFailed by remember(post.key, downloadedVideo) { mutableStateOf(false) }
    val downloading = id in downloadingIds
    val failed = id in failedIds
    // No read receipt, and only one focused image/video is queued at a time.
    LaunchedEffect(downloadInFocus, source, downloading, failed) {
        if (downloadInFocus && media && source.checked && source.file == null && !downloading && !failed) {
            delay(350L)
            onRequestAutoDownload()
        }
    }
    // Only the identity and media open the channel. Caption links and reactions have
    // their own native touch targets and cannot accidentally open the channel.
    Column(Modifier.fillMaxWidth().background(colors.appSurface)
        .testTag("carluz-feed-${post.key}")) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ContactAvatar(jid = post.sender, avatarPath = avatar, isGroup = channel != null, size = 40.dp, hideAvatar = hideAvatars)
            Column(Modifier.weight(1f).padding(start = 10.dp, end = 8.dp)) {
                Text(name, fontWeight = FontWeight.SemiBold, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(if (status != null) R.string.carluz_feed_status else R.string.carluz_feed_channel),
                    color = colors.textSecondary, fontSize = 12.sp)
            }
            Text(formatChatListTime(post.timestamp, includeSeconds = false, use24Hour = LocalWuppUse24Hour.current),
                color = colors.textSecondary, fontSize = 12.sp)
            if (status != null && !status.isViewed && !isOwnStatusSender(status.senderJid, ownJid)) {
                Box(Modifier.padding(start = 6.dp).size(7.dp).clip(RoundedCornerShape(50)).background(colors.accentGreen))
            }
        }
        if (media) {
            Box(Modifier.fillMaxWidth().aspectRatio(frameRatio).clickable(onClick = onClick)
                .testTag("carluz-feed-media-${post.key}")
                .onGloballyPositioned { coords ->
                    onMediaSlot(FeedMediaSlot(post.key, coords.positionInParent().y, coords.size.height.toFloat()))
                }
                .background(if (video) Color.Black else colors.elevatedBar),
                contentAlignment = Alignment.Center
            ) {
                preview?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                val playing = autoplay && downloadedVideo != null && !playbackFailed
                if (playing) {
                    StatusCardVideo(file = downloadedVideo!!, running = true, modifier = Modifier.fillMaxSize(),
                        muted = muted, onPlaybackFailed = { playbackFailed = true })
                    IconButton(
                        onClick = { muted = !muted },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).size(44.dp)
                            .clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                            contentDescription = stringResource(if (muted) R.string.carluz_feed_sound_on else R.string.carluz_feed_sound_off),
                            tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                } else if (downloading) {
                    CircularProgressIndicator(modifier = Modifier.size(30.dp), color = Color.White)
                } else if (video) {
                    Icon(Icons.Rounded.PlayCircleOutline, stringResource(R.string.carluz_feed_open_video),
                        Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
                        tint = Color.White)
                } else if (preview == null) Text(stringResource(R.string.carluz_feed_open_media), color = colors.textSecondary)
            }
        }
        val link = msg?.linkUrl.orEmpty().takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }
        val fullCaption = if (link != null && !caption.contains(link)) listOf(caption, link).filter { it.isNotBlank() }.joinToString("\n") else caption
        if (fullCaption.isNotBlank() || !media) {
            val text = fullCaption.ifBlank { stringResource(R.string.carluz_feed_open_post) }
            val uriHandler = LocalUriHandler.current
            val annotated = remember(text, colors.accentGreen, colors.elevatedBar, uriHandler, context) {
                val formatted = formatWhatsAppBody(text, colors.accentGreen, colors.elevatedBar)
                buildAnnotatedString {
                    append(formatted)
                    formatted.getStringAnnotations(MESSAGE_URL_TAG, 0, formatted.length).forEach { range ->
                        val url = range.item
                        if (url.startsWith("https://", true) || url.startsWith("http://", true)) {
                            addLink(LinkAnnotation.Url(url, linkInteractionListener = {
                                openLinkInWuppFirst(context, uriHandler, url)
                            }), range.start, range.end)
                        }
                    }
                }
            }
            Text(annotated, color = colors.textPrimary, fontSize = 15.sp, lineHeight = 21.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("feed-caption-${post.key}"))
        }
        if (channel != null && onReact != null) FeedChannelReactionBar(
            key = post.key, summary = msg?.reactionSummary.orEmpty(), mine = myReaction, onReact = onReact
        )
    }
}

/** Aggregate counts come from the server; the selected emoji is our acknowledged reaction only. */
@Composable
private fun FeedChannelReactionBar(key: String, summary: String, mine: String?,
    onReact: (String, (Boolean) -> Unit) -> Unit) {
    val colors = LocalWaColors.current
    var menu by remember(key) { mutableStateOf(false) }
    var custom by remember(key) { mutableStateOf(false) }
    var pending by remember(key) { mutableStateOf(false) }
    fun react(emoji: String) {
        if (pending) return
        menu = false
        custom = false
        pending = true
        onReact(emoji) { pending = false }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (summary.isNotBlank()) Text(summary, color = colors.textSecondary, fontSize = 13.sp,
            modifier = Modifier.weight(1f).padding(start = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        else Spacer(Modifier.weight(1f))
        Box {
            IconButton(onClick = { menu = true }, enabled = !pending,
                modifier = Modifier.size(44.dp).testTag("feed-react-${key}")) {
                when {
                    pending -> CircularProgressIndicator(modifier = Modifier.size(20.dp), color = colors.accentGreen, strokeWidth = 2.dp)
                    !mine.isNullOrBlank() -> Text(mine, fontSize = 22.sp)
                    else -> Icon(Icons.Rounded.AddReaction, stringResource(R.string.carluz_feed_react), tint = colors.textSecondary)
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("👍", "❤️", "😂", "😮", "😢", "🙏").forEach { emoji ->
                        IconButton(onClick = { react(emoji) }, modifier = Modifier.size(38.dp)
                            .clip(CircleShape).background(if (mine == emoji) colors.pillActiveBg else Color.Transparent)
                            .testTag("feed-emoji-$emoji")) { Text(emoji, fontSize = 21.sp) }
                    }
                    IconButton(onClick = { menu = false; custom = true }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Add, stringResource(R.string.carluz_feed_react), tint = colors.textSecondary)
                    }
                }
                if (!mine.isNullOrBlank()) TextButton(onClick = { react("") }) {
                    Text(stringResource(R.string.carluz_feed_remove_reaction))
                }
            }
        }
    }
    if (custom) ReactionQuickAddDialog(onPick = ::react, onDismiss = { custom = false })
}
