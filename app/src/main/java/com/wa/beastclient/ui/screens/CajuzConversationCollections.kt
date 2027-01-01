package com.wa.beastclient.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.domain.lists.LocalStarredMessages
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.ui.components.WuppBackdropState
import com.wa.beastclient.ui.components.WuppGlassContainer
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

@Composable
internal fun CajuzHeaderActionPill(
    backdrop: WuppBackdropState?,
    classicMode: Boolean,
    content: @Composable RowScope.() -> Unit
) {
    val colors = LocalWaColors.current
    WuppGlassContainer(
        modifier = Modifier.testTag("cajuz-header-action-pill"),
        colors = colors, shape = CircleShape, backdropState = backdrop,
        elevation = 3.dp, blurRadius = 18.dp, refractionHeight = 0.dp,
        refractionAmount = 0.dp, classicMode = classicMode,
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            content = content
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CajuzProfileAvatarAction(
    jid: String?,
    avatarPath: String?,
    hideAvatar: Boolean,
    offlineMode: Boolean,
    canToggleOffline: Boolean,
    onOpenProfile: () -> Unit,
    onToggleOffline: () -> Unit
) {
    val colors = LocalWaColors.current
    val profileLabel = stringResource(R.string.cajuz_nav_profile)
    val offlineLabel = stringResource(if (offlineMode) R.string.home_offline_mode else R.string.carluz_sync_mode_active)
    val toggleLabel = stringResource(R.string.carluz_toggle_offline_mode)
    Box(
        Modifier.size(48.dp).testTag("cajuz-header-profile")
            .semantics {
                contentDescription = profileLabel
                if (canToggleOffline) stateDescription = offlineLabel
            }.clip(CircleShape)
            .combinedClickable(
                role = Role.Button,
                onClick = onOpenProfile,
                onLongClick = if (canToggleOffline) onToggleOffline else null,
                onLongClickLabel = if (canToggleOffline) toggleLabel else null
            ),
        contentAlignment = Alignment.Center
    ) {
        if (jid != null) {
            ContactAvatar(jid = jid, avatarPath = avatarPath, isGroup = false, size = 40.dp, hideAvatar = hideAvatar)
        } else {
            Icon(Icons.Rounded.Person, null, tint = colors.textPrimary, modifier = Modifier.size(26.dp))
        }
        if (canToggleOffline) Box(
            Modifier.align(Alignment.BottomEnd).padding(3.dp).size(11.dp)
                .background(if (offlineMode) Color(0xFFF04444) else Color(0xFF22C55E), CircleShape)
                .border(1.5.dp, colors.elevatedBar, CircleShape)
                .testTag("cajuz-offline-mode-indicator")
        )
    }
}

@Composable
internal fun CajuzStarredMessagesRow(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalWaColors.current
    Row(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(18.dp)).background(cajuzConversationListSurface(colors))
            .heightIn(min = 60.dp).testTag("cajuz-starred-messages-row")
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(44.dp).background(colors.pillActiveBg, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Star, null, tint = colors.accentGreen, modifier = Modifier.size(23.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.ui_home_starred_messages), fontWeight = FontWeight.SemiBold,
                fontSize = WuppTextSize.BodyLarge, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.carluz_local_star_scope), color = colors.textSecondary,
                fontSize = WuppTextSize.BodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun visibleLocalStarredMessages(
    messages: List<MessageEntity>,
    chats: List<ChatEntity>,
    hiddenIds: Set<String>,
    lidToPn: Map<String, String>
): List<MessageEntity> {
    if (messages.isEmpty() || chats.isEmpty()) return emptyList()
    val protected = cajuzSearchProtectedIdentities(hiddenIds + chats.filter { it.isLocked }.map { it.jid }, lidToPn)
    val allowedChats = chats.filterNot {
        it.isLocked || searchIdentity(it.jid) in protected ||
            it.parentGroupJid.isNotBlank() && searchIdentity(it.parentGroupJid) in protected
    }.mapTo(hashSetOf()) { it.jid }
    return messages.filter { it.chatJid in allowedChats && LocalStarredMessages.canStar(it) }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
internal fun CajuzStarredMessagesScreen(
    account: String,
    generation: Long,
    chats: List<ChatEntity>,
    hiddenIds: Set<String>,
    lidToPn: Map<String, String>,
    top: Dp,
    bottom: Dp,
    onOpenSource: (MessageEntity) -> Unit,
    onUnstar: (MessageEntity) -> Unit,
    onOpenFavoriteChats: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalWaColors.current
    // Only observe database rows while the virtual conversation is open. No copying or sending.
    val messages by remember(account, generation) {
        LocalStarredMessages.observe(context, account).flatMapLatest { ids ->
            if (ids.isEmpty() || AccountManager.activeAccountId.value != account ||
                AccountManager.accountGeneration.value != generation) flowOf(emptyList())
            else WaUiDatabase.getInstance(context).waDao().observeLocalStarredMessages(ids.toList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val safeMessages = remember(messages, chats, hiddenIds, lidToPn) {
        visibleLocalStarredMessages(messages, chats, hiddenIds, lidToPn)
    }
    val names = remember(chats) { chats.associate { it.jid to it.name } }

    LazyColumn(
        Modifier.fillMaxSize().testTag("cajuz-local-starred-screen"),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = top + 6.dp, bottom = bottom + 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        item(key = "favorite_chats_link") {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onOpenFavoriteChats).padding(horizontal = 10.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.StarBorder, null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.carluz_favorite_chats_title), color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall)
            }
        }
        if (safeMessages.isEmpty()) item(key = "starred_empty") {
            Text(stringResource(R.string.carluz_local_star_empty), color = colors.textSecondary,
                modifier = Modifier.padding(16.dp), fontSize = WuppTextSize.Body)
        }
        items(safeMessages, key = { it.id }) { message ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(colors.elevatedBar).clickable { onOpenSource(message) }
                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(names[message.chatJid].orEmpty(), color = colors.accentGreen,
                        fontWeight = FontWeight.SemiBold, fontSize = WuppTextSize.BodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(message.body.takeIf { it.isNotBlank() } ?: stringResource(R.string.carluz_local_star_media),
                        color = colors.textPrimary, fontSize = WuppTextSize.Body, maxLines = 8,
                        overflow = TextOverflow.Ellipsis)
                    Text(formatFullDateTime(message.timestamp), color = colors.textSecondary, fontSize = WuppTextSize.Label)
                }
                IconButton(onClick = { onUnstar(message) }) {
                    Icon(Icons.Rounded.Star, stringResource(R.string.carluz_local_star_remove), tint = colors.accentGreen)
                }
            }
        }
    }
}
