package com.wa.beastclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.wa.beastclient.ui.components.STATUS_EXPIRATION_WINDOW_MILLIS
import com.wa.beastclient.ui.components.isOwnStatusSender
import com.wa.beastclient.ui.components.formatChatListTime
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import kotlinx.coroutines.Dispatchers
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

@Composable
internal fun CajuzUpdatesFeed(
    posts: List<FeedPost>, listState: LazyListState, bottomPadding: Dp,
    ready: Boolean, failed: Boolean, ownJid: String, hideAvatars: Boolean, hideChannels: Boolean,
    onOpenStatus: (FeedPost.Story) -> Unit, onOpenChannel: (FeedPost.Channel) -> Unit,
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
        }
        if (visible.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = bottomPadding), contentAlignment = Alignment.Center) {
                if (!ready && !failed) CircularProgressIndicator(modifier = Modifier.size(24.dp), color = colors.accentGreen)
                else Text(stringResource(if (failed) R.string.carluz_feed_failed else R.string.carluz_feed_empty), color = colors.textSecondary)
            }
        } else LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomPadding + 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(visible, key = { it.key }) { post ->
                FeedPostCard(post, ownJid, hideAvatars) {
                    when (post) {
                        is FeedPost.Story -> onOpenStatus(post)
                        is FeedPost.Channel -> onOpenChannel(post)
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedPostCard(post: FeedPost, ownJid: String, hideAvatars: Boolean, onClick: () -> Unit) {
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
    val preview by produceState<File?>(null, id, path, media, video) {
        value = if (!media) null else withContext(Dispatchers.IO) {
            StatusPreview.cardImageFile(path, video, MediaThumbs.file(context, id))
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.elevatedBar)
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
            Box(Modifier.fillMaxWidth().height(236.dp).background(colors.pillActiveBg), contentAlignment = Alignment.Center) {
                preview?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
                if (video) Icon(Icons.Rounded.PlayCircleOutline, stringResource(R.string.carluz_feed_open_video), Modifier.size(52.dp), tint = colors.textPrimary)
                else if (preview == null) Text(stringResource(R.string.carluz_feed_open_media), color = colors.textSecondary)
            }
        }
        if (caption.isNotBlank() || !media) {
            Text(caption.ifBlank { stringResource(R.string.carluz_feed_open_post) }, color = colors.textPrimary,
                fontSize = 15.sp, lineHeight = 21.sp, maxLines = 6, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp))
        }
    }
}
