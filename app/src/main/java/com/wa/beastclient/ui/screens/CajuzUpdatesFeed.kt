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
    onOpenStatus: (FeedPost.Story) -> Unit, onOpenChannel: (FeedPost.Channel) -> Unit,
    playbackAllowed: Boolean = true,
    reducedMotion: Boolean = false,
    downloadConnected: Boolean = true,
    downloadingIds: Set<String> = emptySet(), failedIds: Map<String, String> = emptyMap(),
    onRequestAutoDownload: (FeedPost) -> Boolean = { false },
) {
    val colors = LocalWaColors.current
    var filter by rememberSaveable { mutableStateOf(FeedFilter.ALL.name) }
    val filters = if (hideChannels) listOf(FeedFilter.ALL, FeedFilter.STATUS) else FeedFilter.entries
    val selected = filters.firstOrNull { it.name == filter } ?: FeedFilter.ALL
    val visible = remember(posts, selected) {
        when (selected) {
            FeedFilter.ALL -> posts
            FeedFilter.STATUS -> posts.filterIsInstance<FeedPost.Story>()
            FeedFilter.CHANNELS -> posts.filterIsInstance<FeedPost.Channel>()
        }
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    var preferences by remember { mutableStateOf(FeedMediaSettings.read(context)) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    fun changePreferences(value: FeedMediaPreferences) {
        FeedMediaSettings.write(context, value)
        preferences = value
    }
    val feedActive = playbackAllowed && resumed && !showSettings
    // The user's explicit Feed autoplay setting is independent of conversation smooth mode.
    val autoPlayback = feedActive && preferences.autoplay
    var networkAllowed by remember { mutableStateOf(false) }
    LaunchedEffect(feedActive, preferences, downloadConnected) {
        networkAllowed = false
        if (feedActive && downloadConnected) {
            while (true) {
                networkAllowed = FeedMediaSettings.networkPermitsDownload(context, preferences)
                delay(1200L)
            }
        }
    }
    val density = LocalDensity.current
    val reservedBottomPx = with(density) { bottomPadding.toPx() }
    val videoKeys = remember(visible) { visible.filter { it.isVideoPost() }.mapTo(mutableSetOf()) { it.key } }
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
    Column(Modifier.fillMaxSize().testTag("carluz-updates-feed")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            filters.forEach { mode ->
                val label = stringResource(when (mode) {
                    FeedFilter.ALL -> R.string.carluz_feed_all
                    FeedFilter.STATUS -> R.string.carluz_feed_status
                    FeedFilter.CHANNELS -> R.string.nav_channels
                })
                Text(label, color = if (selected == mode) colors.pillActiveText else colors.textSecondary,
                    fontSize = 13.sp, fontWeight = if (selected == mode) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.clip(RoundedCornerShape(24.dp))
                        .background(if (selected == mode) colors.pillActiveBg else colors.elevatedBar)
                        .clickable { filter = mode.name; scope.launch { listState.scrollToItem(0) } }
                        .padding(horizontal = 16.dp, vertical = 8.dp))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showSettings = true }, modifier = Modifier.size(44.dp).testTag("feed-media-settings")) {
                Icon(Icons.Rounded.Settings, stringResource(R.string.carluz_feed_settings), tint = colors.textSecondary)
            }
        }
        if (visible.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = bottomPadding), contentAlignment = Alignment.Center) {
                if (!ready && !failed) CircularProgressIndicator(modifier = Modifier.size(24.dp), color = colors.accentGreen)
                else Text(stringResource(if (failed) R.string.carluz_feed_failed else R.string.carluz_feed_empty), color = colors.textSecondary)
            }
        } else LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()
            .testTag("carluz-feed-list"),
            contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + 10.dp)) {
            items(visible, key = { it.key }) { post ->
                DisposableEffect(post.key) {
                    onDispose { slots.remove(post.key) }
                }
                FeedPostCard(
                    post = post, ownJid = ownJid, hideAvatars = hideAvatars,
                    autoplay = activeKey == post.key, downloadInFocus = downloadKey == post.key,
                    downloadingIds = downloadingIds, failedIds = failedIds,
                    onMediaSlot = { slot -> if (slots[slot.key] != slot) slots[slot.key] = slot },
                    onRequestAutoDownload = { onRequestAutoDownload(post) }
                ) {
                    when (post) {
                        is FeedPost.Story -> onOpenStatus(post)
                        is FeedPost.Channel -> onOpenChannel(post)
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
    Column(Modifier.fillMaxWidth().background(colors.appSurface)
        .clickable(onClick = onClick).testTag("carluz-feed-${post.key}")) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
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
            Box(Modifier.fillMaxWidth().aspectRatio(frameRatio)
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
        if (caption.isNotBlank() || !media) {
            Text(caption.ifBlank { stringResource(R.string.carluz_feed_open_post) }, color = colors.textPrimary,
                fontSize = 15.sp, lineHeight = 21.sp, maxLines = 6, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp))
        }
    }
}
