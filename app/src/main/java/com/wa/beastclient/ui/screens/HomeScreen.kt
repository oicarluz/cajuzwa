package com.wa.beastclient.ui.screens

import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wa.beastclient.domain.retro.RetroGame
import com.wa.beastclient.domain.retro.retroGameForSearch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.core.i18n.appString

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Gif
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.MissedVideoCall
import androidx.compose.material.icons.automirrored.rounded.PhoneCallback
import androidx.compose.material.icons.automirrored.rounded.PhoneForwarded
import androidx.compose.material.icons.automirrored.rounded.PhoneMissed
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.HorizontalDivider
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.icons.WuppGlyphs
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.wa.beastclient.domain.drafts.ChatDraftManager
import com.wa.beastclient.domain.mentions.UnreadMentionManager
import com.wa.beastclient.domain.appearance.HomeAppearanceConfig
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.domain.appearance.CAJUZ_AGENDA_TAB_ID
import com.wa.beastclient.domain.appearance.CAJUZ_PROFILE_TAB_ID
import com.wa.beastclient.domain.appearance.DEFAULT_NAV_TAB_ORDER
import com.wa.beastclient.domain.appearance.sanitizeNavTabOrder
import com.wa.beastclient.domain.appearance.moveNavTab
import com.wa.beastclient.ui.components.NavBarEditorDialog
import com.wa.beastclient.ui.components.setNavTabVisible
import com.wa.beastclient.domain.appearance.HomeBadgeStyle
import com.wa.beastclient.domain.appearance.HomeLayoutPreset
import com.wa.beastclient.domain.appearance.HomeNavStyle
import com.wa.beastclient.domain.appearance.HomeNewChatStyle
import com.wa.beastclient.domain.appearance.HomeSectionKind
import com.wa.beastclient.domain.appearance.HomeSurfaceTone
import com.wa.beastclient.ui.components.HomeAppearanceSheet
import com.wa.beastclient.ui.components.WuppBrandMark
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.foundation.interaction.PressInteraction
import kotlinx.coroutines.Job
import com.wa.beastclient.BuildConfig
import com.wa.beastclient.R
import com.wa.beastclient.core.calling.CallStateManager
import com.wa.beastclient.core.calling.extractDialablePhoneDigits
import com.wa.beastclient.core.logging.AppLogManager
import com.wa.beastclient.core.service.OwnProfileUi
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.ui.applyLocalPins
import com.wa.beastclient.ui.withLocalPins
import com.wa.beastclient.core.update.UpdateUiState
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.ContactEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.StatusEntity
import com.wa.beastclient.domain.contacts.ContactDirectory
import com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
import com.wa.beastclient.domain.contacts.DirectoryPerson
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.security.AppLockMode
import com.wa.beastclient.domain.stealth.AntiCallMode
import com.wa.beastclient.domain.stealth.AutoDownloadNetwork
import com.wa.beastclient.domain.stealth.CallBackendMode
import com.wa.beastclient.domain.stealth.CallPipTapAction
import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.domain.stealth.ReadPopupPosition
import com.wa.beastclient.domain.stealth.ReadPopupScope
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.HomeFilterChip
import com.wa.beastclient.ui.calling.ActiveCallFloatingBar
import com.wa.beastclient.ui.calling.CallingSetupCard
import com.wa.beastclient.ui.calling.CallingSetupDialog
import com.wa.beastclient.ui.components.AppLanguageDialog
import com.wa.beastclient.ui.components.AppLockConfigDialog
import com.wa.beastclient.ui.components.AutoDownloadNetworkDialog
import com.wa.beastclient.ui.components.BlockedContactsDialog
import com.wa.beastclient.ui.components.ChatFontSizeDialog
import com.wa.beastclient.ui.components.CompanionScopeInfoDialog
import com.wa.beastclient.ui.components.CallLogDayHeader
import com.wa.beastclient.ui.components.CallLogFilterPill
import com.wa.beastclient.ui.components.CallLogRow
import com.wa.beastclient.ui.components.callLogDayLabel
import com.wa.beastclient.ui.components.groupCallLogs
import com.wa.beastclient.ui.components.HomeWallpaperLayer
import com.wa.beastclient.ui.components.LocalHomeWallpaperOn
import com.wa.beastclient.ui.components.withEmojiFont
import androidx.compose.runtime.CompositionLocalProvider
import com.wa.beastclient.ui.components.parseCallLog
import com.wa.beastclient.ui.components.DiagnosticsLogsDialog
import com.wa.beastclient.ui.components.ExpressiveIconBadge
import com.wa.beastclient.ui.components.ExpressiveSegmentPosition
import com.wa.beastclient.ui.components.ExpressiveSegmentedActionRow
import com.wa.beastclient.ui.components.ExpressiveSegmentedContainer
import com.wa.beastclient.ui.components.ExpressiveSegmentedGroup
import com.wa.beastclient.ui.components.ExpressiveSegmentedSliderRow
import com.wa.beastclient.ui.components.ExpressiveSegmentedSwitchRow
import com.wa.beastclient.ui.components.FullScreenStatusViewer
import com.wa.beastclient.ui.components.GalleryVisibilityContactsDialog
import com.wa.beastclient.ui.components.ProfileEditorDialog
import com.wa.beastclient.ui.components.SettingsBackupDialog
import com.wa.beastclient.ui.components.SettingsBackupMode
import com.wa.beastclient.ui.components.SettingsProfileHeaderCard
import com.wa.beastclient.ui.components.StatusComposerMode
import com.wa.beastclient.ui.components.StatusComposerSheet
import com.wa.beastclient.ui.components.StatusGroup
import com.wa.beastclient.ui.components.StatusViewerIdentity
import com.wa.beastclient.ui.components.StorageUsageDialog
import com.wa.beastclient.ui.components.WhatsAppAccountPrivacyDialog
import com.wa.beastclient.ui.components.buildContactStatusSummaries
import com.wa.beastclient.ui.components.formatFontScaleLabel
import com.wa.beastclient.ui.components.isOwnStatusSender
import com.wa.beastclient.ui.components.partitionOwnAndContactStatuses
import androidx.compose.material.icons.rounded.ManageAccounts
import com.wa.beastclient.ui.components.AccountSwitcherSheet
import com.wa.beastclient.ui.components.GitHubFeedbackDialog
import com.wa.beastclient.ui.components.GitHubFeedbackType
import com.wa.beastclient.ui.MainViewModel
import com.wa.beastclient.ui.TOP_CHAT_PREWARM_COUNT
import com.wa.beastclient.ui.archivedThreadsFor
import com.wa.beastclient.ui.components.ChatLongPressBehavior
import com.wa.beastclient.ui.components.StatusPreview
import com.wa.beastclient.ui.components.StatusCardVideo
import com.wa.beastclient.ui.components.ChatPeekPopupOverlay
import com.wa.beastclient.ui.components.resolveChatLongPressBehavior
import com.wa.beastclient.ui.components.ChatSelectionState
import com.wa.beastclient.ui.components.DeliveryTickIcon
import com.wa.beastclient.ui.components.FloatingChatSelectionMenuOverlay
import com.wa.beastclient.ui.components.applyChatLongPress
import com.wa.beastclient.ui.components.applyChatTapInSelection
import com.wa.beastclient.ui.components.MessageHistorySheet
import com.wa.beastclient.ui.components.ChatListEditorSheet
import com.wa.beastclient.ui.components.LabelManagerDialog
import com.wa.beastclient.ui.components.CajuzSyncedLabelsProfileSettings
import com.wa.beastclient.ui.components.FollowUpDialog
import com.wa.beastclient.domain.lists.FollowUpState
import com.wa.beastclient.domain.lists.followUpFor
import com.wa.beastclient.domain.lists.countLabelChats
import com.wa.beastclient.domain.lists.LabelColor
import com.wa.beastclient.ui.components.PerChatQuickControlsSheet
import com.wa.beastclient.ui.components.QuickContactDialog
import com.wa.beastclient.ui.components.ReactionEmojiCustomizerDialog
import com.wa.beastclient.ui.components.StickerStudioDialog
import com.wa.beastclient.ui.components.ThemeSelectorGrid
import com.wa.beastclient.ui.components.WallpaperPickerDialog
import com.wa.beastclient.ui.components.WuppGlassCircleButton
import com.wa.beastclient.ui.components.WuppGlassContainer
import com.wa.beastclient.ui.components.WuppGlassNavBar
import com.wa.beastclient.ui.components.horizontalScrollEdgeFade
import com.wa.beastclient.ui.components.WuppGlassTopBar
import com.wa.beastclient.ui.components.describeChatWallpaper
import com.wa.beastclient.ui.components.expressivePressScale
import com.wa.beastclient.ui.components.findFragmentActivity
import com.wa.beastclient.ui.components.formatDeletedLabel
import com.wa.beastclient.ui.components.formatMessageClock
import com.wa.beastclient.ui.components.rememberWuppBackdropState
import com.wa.beastclient.ui.components.wuppBackdropSource
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWaMonoFamily
import com.wa.beastclient.ui.theme.LocalWuppShowSeconds
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import com.wa.beastclient.ui.theme.LocaleHelper
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.wa.beastclient.ui.theme.WuppClockFormat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.wa.beastclient.ui.theme.WuppTextSize
import com.wa.beastclient.ui.theme.tightLetterSpacing
import com.wa.beastclient.ui.theme.WuppRadius

/**
 * Returns the bottom-bar tab IDs in the user's left-to-right order ([navTabOrder]), skipping
 * Groups and Channels when they are not split out, and omitting [hiddenNavTabs].
 */
internal fun resolveHomeTabOrder(
    separateGroupsAndChats: Boolean,
    separateChannelsTab: Boolean = false,
    hiddenNavTabs: Set<Int> = emptySet(),
    navTabOrder: List<Int> = DEFAULT_NAV_TAB_ORDER,
    mergeStatus: Boolean = false,
): List<Int> {
    val sorted = sanitizeNavTabOrder(navTabOrder)
    val full = (if (mergeStatus && sorted == DEFAULT_NAV_TAB_ORDER) listOf(0, 4, 5, 6, 2, 3) else sorted).filter { id ->
        when (id) {
            1 -> !mergeStatus
            4 -> separateGroupsAndChats
            6 -> separateChannelsTab
            else -> true
        }
    }
    val filtered = full.filterNot { it != CAJUZ_PROFILE_TAB_ID && it in hiddenNavTabs }
    return filtered.ifEmpty { listOf(0) }
}

internal fun filterChannelsByQuery(
    channels: List<ChatEntity>,
    searchQuery: String
): List<ChatEntity> {
    val q = searchQuery.trim().lowercase()
    return if (q.isEmpty()) {
        channels
    } else {
        channels.filter {
            it.name.lowercase().contains(q) ||
                it.lastMessagePreview.lowercase().contains(q) ||
                it.aboutText.lowercase().contains(q)
        }
    }
}

internal fun resolvePagerIndexForTab(tabOrder: List<Int>, tabId: Int): Int =
    tabOrder.indexOf(tabId).let { if (it >= 0) it else 0 }

internal fun resolveTabIdForPagerIndex(tabOrder: List<Int>, pageIndex: Int): Int =
    tabOrder.getOrElse(pageIndex) { tabOrder.firstOrNull() ?: 0 }

/**
 * The page the top bar, the tab pill and the new-chat button show. During a swipe or a tab-tap
 * slide that's where the pager is heading ([targetPage]), so they change with the page instead of
 * waiting for it to settle. At rest it's the page on screen.
 */
internal fun resolveHomeChromePage(isScrollInProgress: Boolean, currentPage: Int, targetPage: Int): Int =
    if (isScrollInProgress) targetPage else currentPage

/** What the home top bar and tab pill read from the pager. */
@androidx.compose.runtime.Stable
internal class HomePagerChrome(
    /** The tab the top bar, the pill and the new-chat button show. See [resolveHomeChromePage]. */
    val chromeTab: androidx.compose.runtime.State<Int>,
    /** Page + offset while a finger swipe (or its fling) runs, else null. For the pill. */
    val livePagerPosition: () -> Float?
)

@Composable
internal fun rememberHomePagerChrome(
    pagerState: androidx.compose.foundation.pager.PagerState,
    tabOrder: List<Int>
): HomePagerChrome {
    val latestTabOrder = rememberUpdatedState(tabOrder)
    val chromeTab = remember(pagerState) {
        derivedStateOf {
            resolveTabIdForPagerIndex(
                latestTabOrder.value,
                resolveHomeChromePage(
                    isScrollInProgress = pagerState.isScrollInProgress,
                    currentPage = pagerState.currentPage,
                    targetPage = pagerState.targetPage
                )
            )
        }
    }
    // Only finger swipes (and the fling after them) move the pill with the page. A tab tap
    // slides the pager too, but there the pill already springs to the tapped tab on its own.
    val userSwiping = remember(pagerState) { mutableStateOf(false) }
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { interaction ->
            if (interaction is androidx.compose.foundation.interaction.DragInteraction.Start) userSwiping.value = true
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) userSwiping.value = false
        }
    }
    return remember(pagerState) {
        HomePagerChrome(
            chromeTab = chromeTab,
            livePagerPosition = {
                if (userSwiping.value && pagerState.isScrollInProgress) {
                    pagerState.currentPage + pagerState.currentPageOffsetFraction
                } else {
                    null
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onOpenChat: (String) -> Unit,
    onOpenContactInfo: (String) -> Unit = {},
    onOpenProtectedChat: (String) -> Unit = {},
    currentTab: Int = 0,
    onSelectTab: (Int) -> Unit = {},
    chatsListState: LazyListState = rememberLazyListState(),
    groupsListState: LazyListState = rememberLazyListState(),
    updatesListState: LazyListState = rememberLazyListState(),
    channelsListState: LazyListState = rememberLazyListState(),
    communitiesListState: LazyListState = rememberLazyListState(),
    communitiesSelection: androidx.compose.runtime.MutableState<Boolean> = remember { mutableStateOf(false) },
    callsListState: LazyListState = rememberLazyListState(),
    toolsListState: LazyListState = rememberLazyListState(),
    highlightTelegramInSettings: Boolean = false,
    onTelegramSettingsHighlightConsumed: () -> Unit = {},
    pendingShortcutAction: com.wa.beastclient.core.shortcuts.AppShortcutManager.StaticShortcutAction? = null,
    onShortcutActionConsumed: () -> Unit = {},
    onCameraCaptured: (List<com.wa.beastclient.ui.camera.CapturedMedia>) -> Unit = {}
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current

    val chatProjection by viewModel.filteredChats.collectAsStateWithLifecycle()
    val chats = chatProjection.rows
    val groupsChats by viewModel.filteredGroups.collectAsStateWithLifecycle()
    val allChats by viewModel.allChats.collectAsStateWithLifecycle()
    val allContacts by viewModel.allContacts.collectAsStateWithLifecycle()
    val unsavedGroupSenders by viewModel.groupsWithUnsavedLastSender.collectAsStateWithLifecycle()
    val participantMeta by viewModel.participantMeta.collectAsStateWithLifecycle()
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val selectedChip by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val selectedGroupsChip by viewModel.selectedGroupsFilter.collectAsStateWithLifecycle()
    val chatLists by viewModel.chatLists.collectAsStateWithLifecycle()
    val localChatLists by viewModel.localChatLists.collectAsStateWithLifecycle()
    val remoteLabelsEnabled by viewModel.remoteLabelsEnabled.collectAsStateWithLifecycle()
    val selectedListId by viewModel.selectedListId.collectAsStateWithLifecycle()
    val selectedGroupsListId by viewModel.selectedGroupsListId.collectAsStateWithLifecycle()
    // Editor for your own chat lists (#279): Pair(list or null for a new one, opened from the Groups tab).
    var chatListEditor by remember { mutableStateOf<Pair<com.wa.beastclient.domain.lists.ChatList?, Boolean>?>(null) }
    var labelManagerTab by remember { mutableStateOf<Boolean?>(null) }
    val followUps by viewModel.followUps.collectAsStateWithLifecycle()
    val followUpAccount by viewModel.activeAccountId.collectAsStateWithLifecycle()
    var communitiesOpen by communitiesSelection
    var expandedCommunityJids by rememberSaveable(followUpAccount) { mutableStateOf(arrayListOf<String>()) }
    val conversationScope = rememberCoroutineScope()
    var instagramSelected by rememberSaveable(followUpAccount) { mutableStateOf(false) }
    var instagramActivated by remember(followUpAccount) { mutableStateOf(instagramSelected) }
    val conversationTarget = if (instagramSelected) ConversationDestination.Instagram else conversationDestination(
        communitiesOpen,
        selectedListId,
        allSelected = selectedChip == HomeFilterChip.ALL,
        inboxSelected = selectedChip == HomeFilterChip.INBOX,
        groupsSelected = selectedChip == HomeFilterChip.GROUPS
    )
    var lastVisibleLabelId by remember(followUpAccount) { mutableStateOf<String?>(null) }
    LaunchedEffect(selectedListId, chatLists) {
        val selected = selectedListId
        when {
            selected == null -> lastVisibleLabelId = null
            chatLists.any { it.id == selected } -> lastVisibleLabelId = selected
            selected == lastVisibleLabelId -> {
                lastVisibleLabelId = null
                viewModel.selectFilter(HomeFilterChip.INBOX)
            }
        }
    }
    var showFollowUps by remember(followUpAccount) { mutableStateOf(false) }
    val syncedLabelsAppLocked by viewModel.isAppLocked.collectAsStateWithLifecycle()
    // Open "Find by username" dialog (#98), holding what to search for; null = closed.
    var usernameLookupQuery by remember { mutableStateOf<String?>(null) }
    val searchQuery by viewModel.homeSearchQuery.collectAsStateWithLifecycle()
    val stealth by viewModel.stealthConfig.collectAsStateWithLifecycle()
    val appLockConfig by viewModel.appLockConfig.collectAsStateWithLifecycle()
    val archivedScreenOpen by viewModel.archivedScreenOpen.collectAsStateWithLifecycle()
    val archivedChats by viewModel.archivedChats.collectAsStateWithLifecycle()
    val allArchivedThreads by viewModel.allArchivedThreads.collectAsStateWithLifecycle()
    val archivedScreenGroupFilter by viewModel.archivedScreenGroupFilter.collectAsStateWithLifecycle()
    val lockedChatsRevealed by viewModel.lockedChatsRevealed.collectAsStateWithLifecycle()
    val hiddenLockedCount by viewModel.hiddenLockedChatsCount.collectAsStateWithLifecycle()
    val hiddenLockedJids by viewModel.hiddenLockedJids.collectAsStateWithLifecycle()
    val showSeconds = LocalWuppShowSeconds.current
    val bridgeStatus by viewModel.bridgeStatus.collectAsStateWithLifecycle()
    val heartbeat by viewModel.heartbeatStatus.collectAsStateWithLifecycle()
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val callLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    val downloadingMediaIds by viewModel.downloadingMediaIds.collectAsStateWithLifecycle()
    val failedMediaIds by viewModel.failedMediaIds.collectAsStateWithLifecycle()
    // Once Home has been quiet for a moment, load the newest messages of the top few chats so
    // they open without a stutter. Every list change restarts the wait, so this never runs during
    // a sync burst, and it stops while the app is in the background. Local database only.
    val homeLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(chats, hiddenLockedJids, homeLifecycle) {
        val topJids = chats.asSequence()
            .map { it.jid }
            .filter { it !in hiddenLockedJids }
            .take(TOP_CHAT_PREWARM_COUNT)
            .toList()
        if (topJids.isEmpty()) return@LaunchedEffect
        homeLifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(HOME_IDLE_PREWARM_DELAY_MS)
            viewModel.prewarmTopChats(topJids)
        }
    }
    val deletedHistory by viewModel.deletedMessagesHistory.collectAsStateWithLifecycle()
    val editedHistory by viewModel.editedMessagesHistory.collectAsStateWithLifecycle()
    val allEditsHistory by viewModel.allMessageEdits.collectAsStateWithLifecycle()
    val customStickers by viewModel.customStickers.collectAsStateWithLifecycle()
    val presenceLogs by viewModel.presenceLogs.collectAsStateWithLifecycle()
    val profileHistory by viewModel.profileHistory.collectAsStateWithLifecycle()
    val bulkResult by viewModel.bulkVerifyOutput.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // One count for the tab badges and the Unread chips, the same rows the Unread chip lists.
    val homeUnreadCounts by viewModel.homeUnreadCounts.collectAsStateWithLifecycle()
    val unreadChatsCount = homeUnreadCounts.chats
    val unreadGroupsCount = homeUnreadCounts.groups

    val showChannelsTab = stealth.separateChannelsTab && !stealth.hideChannels

    var editProfileRequestNonce by remember { mutableIntStateOf(0) }
    var showPairingDialog by remember { mutableStateOf(false) }
    var showQuickContactPicker by remember { mutableStateOf(false) }
    var showHomeCrashDialog by remember { mutableStateOf(AppLogManager.hasPendingCrashNotice(context)) }
    var showHomeLogsViewer by remember { mutableStateOf(false) }
    var quickContactTarget by remember { mutableStateOf<ChatEntity?>(null) }
    val quickContactChat = remember(quickContactTarget, allChats) {
        quickContactTarget?.let { t -> allChats.firstOrNull { it.jid == t.jid } ?: t }
    }
    var activeStatusViewer by remember { mutableStateOf<StatusEntity?>(null) }
    var statusComposerInitialMode by remember { mutableStateOf<StatusComposerMode?>(null) }
    var activeFeedbackType by remember { mutableStateOf<GitHubFeedbackType?>(null) }
    var showAccountSwitcherSheet by remember { mutableStateOf(false) }
    var showScheduledSheet by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var editingScheduledMessage by remember { mutableStateOf<com.wa.beastclient.domain.scheduling.ScheduledMessage?>(null) }
    var scheduleDialogChatJid by remember { mutableStateOf("") }
    var scheduleDialogChatTitle by remember { mutableStateOf("") }
    var showMessageHistorySheet by remember { mutableStateOf(false) }
    var messageHistoryChatFilter by remember { mutableStateOf<String?>(null) }
    var showStickerStudioDialog by remember { mutableStateOf(false) }
    var quickControlsChatTarget by remember { mutableStateOf<ChatEntity?>(null) }
    var quickControlsWallpaperChat by remember { mutableStateOf<ChatEntity?>(null) }
    var chatSelectionState by remember { mutableStateOf(ChatSelectionState()) }
    // Menus read the chat with its Wupp-only pin applied, so a chat pinned past WhatsApp's
    // 3-pin limit shows "Unpin" instead of "Pin".
    val localPins = stealth.localPinnedChats
    val liveSingleSelectedChat = remember(chatSelectionState.singleTarget, allChats, allArchivedThreads, localPins) {
        chatSelectionState.singleTarget?.let { target ->
            (allChats.firstOrNull { it.jid == target.jid }
                ?: allArchivedThreads.firstOrNull { it.jid == target.jid }
                ?: target).withLocalPins(localPins, WaRealtimeService.persistedLidToPn)
        }
    }
    var selectionOverflowExpanded by remember { mutableStateOf(false) }
    var pendingDeleteJids by remember { mutableStateOf<List<String>>(emptyList()) }
    var peekChatTarget by remember { mutableStateOf<ChatEntity?>(null) }
    val peekChat = remember(peekChatTarget, allChats, allArchivedThreads, localPins) {
        peekChatTarget?.let { target ->
            (allChats.firstOrNull { it.jid == target.jid }
                ?: allArchivedThreads.firstOrNull { it.jid == target.jid }
                ?: target).withLocalPins(localPins, WaRealtimeService.persistedLidToPn)
        }
    }
    var lastPeekChat by remember { mutableStateOf<ChatEntity?>(null) }
    LaunchedEffect(peekChat) {
        if (peekChat != null) lastPeekChat = peekChat
    }
    // Where each chat row sits, for the long-press menu. A plain map: rows report their spot on
    // every scroll frame, and writing that into Compose state made the whole Home screen do extra
    // work while scrolling. Only the long-pressed row's spot is kept in state, so the menu follows it.
    val rowBoundsInRoot = remember { HashMap<String, Rect>() }
    val activeRowJid = remember { mutableStateOf<String?>(null) }
    val activeRowBounds = remember { mutableStateOf<Rect?>(null) }
    val recordRowBounds: (String, Rect) -> Unit = remember {
        { jid, rect ->
            rowBoundsInRoot[jid] = rect
            if (jid == activeRowJid.value && activeRowBounds.value != rect) activeRowBounds.value = rect
        }
    }
    var overlayOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var overlaySizePx by remember { mutableStateOf(IntSize.Zero) }
    val haptics = LocalHapticFeedback.current
    val homeScope = rememberCoroutineScope()
    var showHomeCallingSetupDialog by remember { mutableStateOf(false) }
    var pendingHomeCall by remember { mutableStateOf<PendingHomeCallRequest?>(null) }

    val startResolvedHomeCall: (PendingHomeCallRequest) -> Unit = { req ->
        val isGroup = req.peerJid.endsWith("@g.us")
        homeScope.launch {
            val digits = if (isGroup) "" else withContext(Dispatchers.IO) {
                val direct = extractDialablePhoneDigits(req.peerJid)
                if (direct.isNotEmpty()) {
                    direct
                } else {
                    val rawJson = WaRealtimeService.resolveParticipantNamesJson(req.peerJid)
                    val entry = runCatching { JSONObject(rawJson).optJSONObject(req.peerJid) }.getOrNull()
                    val altJid = entry?.optString("altJid").orEmpty()
                    val resolvedPhone = entry?.optString("phone").orEmpty()
                    extractDialablePhoneDigits(req.peerJid, altJid, resolvedPhone)
                }
            }
            if (stealth.offlineMode) {
                Toast.makeText(context, appString(R.string.chat_disable_offline_mode_to_place_calls), Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (stealth.callBackendMode == CallBackendMode.OFF) {
                showHomeCallingSetupDialog = true
                return@launch
            }
            if (!isGroup && digits.isEmpty()) {
                Toast.makeText(context, appString(R.string.chat_unable_to_resolve_contact_phone_number), Toast.LENGTH_SHORT).show()
                return@launch
            }
            CallStateManager.startOutgoingCall(
                context = context,
                peerJid = req.peerJid,
                peerName = req.peerName,
                peerAvatarPath = req.avatarPath,
                phoneDigits = digits,
                isVideo = req.isVideo,
                isGroup = isGroup
            )
        }
    }

    val homeCallPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val req = pendingHomeCall ?: return@rememberLauncherForActivityResult
        pendingHomeCall = null
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val camGranted = !req.isVideo || grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (micGranted && camGranted) {
            startResolvedHomeCall(req)
        } else {
            Toast.makeText(
                context,
                if (req.isVideo) appString(R.string.chat_microphone_amp_camera_permissions_are_required)
                else appString(R.string.chat_microphone_permission_is_required_for_voice),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val launchHomeCall: (String, String, String?, Boolean) -> Unit = { peerJid, peerName, avatarPath, isVideo ->
        if (com.wa.beastclient.core.calling.isMetaAiCallBlocked(peerJid)) {
            Toast.makeText(context, appString(R.string.chat_this_chat_doesn_t_support_whatsapp), Toast.LENGTH_SHORT).show()
        } else if (stealth.offlineMode) {
            Toast.makeText(context, appString(R.string.chat_disable_offline_mode_to_place_calls), Toast.LENGTH_SHORT).show()
        } else if (stealth.callBackendMode == CallBackendMode.OFF) {
            showHomeCallingSetupDialog = true
        } else {
            val missing = buildList {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    add(Manifest.permission.RECORD_AUDIO)
                }
                if (isVideo && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    add(Manifest.permission.CAMERA)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                ) {
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }
            val request = PendingHomeCallRequest(peerJid, peerName, avatarPath, isVideo)
            if (missing.isEmpty()) {
                startResolvedHomeCall(request)
            } else {
                pendingHomeCall = request
                homeCallPermissionLauncher.launch(missing.toTypedArray())
            }
        }
    }

    val hostActivity = remember(context) { context.findFragmentActivity() }
    val pinAccountGeneration by viewModel.accountGeneration.collectAsStateWithLifecycle()
    val switchingProfileAccount by viewModel.isSwitchingAccount.collectAsStateWithLifecycle()
    val profileNavJid = bridgeStatus.ownJid.takeIf { !switchingProfileAccount && it.isNotBlank() }
    val profileNavAvatar = remember(profileNavJid, allChats, pinAccountGeneration) {
        profileNavJid?.substringBefore("@")?.substringBefore(":")?.takeIf { it.isNotBlank() }?.let { user ->
            allChats.firstOrNull { chat ->
                !chat.avatarPath.isNullOrBlank() && chat.jid.substringBefore("@").substringBefore(":") == user
            }?.avatarPath
        }
    }
    val statusSearchQuery by viewModel.statusSearchQuery.collectAsStateWithLifecycle()
    var callsSearchOpen by remember(pinAccountGeneration) { mutableStateOf(false) }
    LaunchedEffect(currentTab, pinAccountGeneration) {
        if (currentTab != 5) { callsSearchOpen = false; viewModel.updateStatusSearch("") }
    }
    LaunchedEffect(callsSearchOpen) { if (callsSearchOpen) updatesListState.scrollToItem(0) }
    val statusSearchProjection by viewModel.statusSearchProjection.collectAsStateWithLifecycle()
    val statusSearchResults = statusSearchProjection?.takeIf {
        it.generation == pinAccountGeneration && it.query == statusSearchQuery
    }?.results
    var lockedPinPrompt by remember(pinAccountGeneration) { mutableStateOf(false) }
    var lockedPinEnrolling by remember(pinAccountGeneration) { mutableStateOf(false) }
    var lockedPinError by remember(pinAccountGeneration) { mutableStateOf<Int?>(null) }
    var lockedPin by remember(pinAccountGeneration) { mutableStateOf("") }
    var lockedPinConfirm by remember(pinAccountGeneration) { mutableStateOf("") }
    var lockedPinLegacy by remember(pinAccountGeneration) { mutableStateOf("") }
    var lockedPinRequest by remember { mutableLongStateOf(0L) }
    var lockedPinBusy by remember(pinAccountGeneration) { mutableStateOf(false) }
    var lockedPinEnrollmentBusy by remember(pinAccountGeneration) { mutableStateOf(false) }
    var lockedPinEnrollmentAt by remember(pinAccountGeneration) { mutableLongStateOf(0L) }
    var lockedPinEnrollmentSession by remember { mutableLongStateOf(0L) }

    fun closeLockedPin() {
        lockedPinRequest++
        lockedPinPrompt = false
        lockedPinBusy = false
        lockedPin = ""
        lockedPinConfirm = ""
        lockedPinLegacy = ""
        lockedPinEnrollmentAt = 0L
        lockedPinError = null
    }

    DisposableEffect(hostActivity, pinAccountGeneration) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                closeLockedPin()
                viewModel.setLockedChatsRevealed(false)
            }
        }
        hostActivity?.lifecycle?.addObserver(observer)
        onDispose {
            hostActivity?.lifecycle?.removeObserver(observer)
            lockedPinRequest++
            lockedPinEnrollmentSession++
        }
    }

    fun requestRevealLockedChats() {
        val host = hostActivity ?: return
        if (lockedPinPrompt || lockedPinBusy || lockedPinEnrollmentBusy) return
        val account = viewModel.activeAccountId.value
        if (account.isBlank()) return
        lockedPinEnrolling = !runCatching {
            com.wa.beastclient.domain.security.LockedChatsPin.isConfigured(context, account)
        }.getOrDefault(true)
        if (!lockedPinEnrolling || appLockConfig.hasSecretCode) {
            lockedPinPrompt = true
            return
        }
        val credential = androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R ||
            androidx.biometric.BiometricManager.from(host).canAuthenticate(credential) !=
            androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
        ) {
            Toast.makeText(context, appString(R.string.cajuz_locked_pin_enrollment_required), Toast.LENGTH_LONG).show()
            return
        }
        val generation = viewModel.accountGeneration.value
        val enrollmentSession = ++lockedPinEnrollmentSession
        lockedPinEnrollmentBusy = true
        val auth = androidx.biometric.BiometricPrompt(
            host, androidx.core.content.ContextCompat.getMainExecutor(host),
            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                    if (enrollmentSession != lockedPinEnrollmentSession) return
                    lockedPinEnrollmentBusy = false
                    if (result.authenticationType != androidx.biometric.BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL ||
                        viewModel.activeAccountId.value != account || viewModel.accountGeneration.value != generation
                    ) return
                    lockedPinEnrollmentAt = android.os.SystemClock.elapsedRealtime()
                    lockedPinPrompt = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (enrollmentSession == lockedPinEnrollmentSession) lockedPinEnrollmentBusy = false
                }
            }
        )
        runCatching {
            auth.authenticate(androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                .setTitle(appString(R.string.cajuz_locked_pin_create))
                .setSubtitle(appString(R.string.cajuz_locked_pin_enrollment_hint))
                .setAllowedAuthenticators(credential)
                .build())
        }.onFailure {
            lockedPinEnrollmentBusy = false
            Toast.makeText(context, appString(R.string.cajuz_locked_pin_unavailable), Toast.LENGTH_LONG).show()
        }
    }

    if (lockedPinPrompt) {
        val pinStore = com.wa.beastclient.domain.security.LockedChatsPin
        val needsLegacy = lockedPinEnrolling && appLockConfig.hasSecretCode
        AlertDialog(
            onDismissRequest = { closeLockedPin() },
            properties = androidx.compose.ui.window.DialogProperties(
                securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn
            ),
            title = { Text(stringResource(if (lockedPinEnrolling) R.string.cajuz_locked_pin_create else R.string.home_filter_locked)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = lockedPin,
                        onValueChange = { lockedPin = it.filter { c -> c in '0'..'9' }.take(4); lockedPinError = null },
                        label = { Text(stringResource(R.string.cajuz_locked_pin_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        singleLine = true, enabled = !lockedPinBusy
                    )
                    if (lockedPinEnrolling) {
                        OutlinedTextField(
                            value = lockedPinConfirm,
                            onValueChange = { lockedPinConfirm = it.filter { c -> c in '0'..'9' }.take(4) },
                            label = { Text(stringResource(R.string.cajuz_locked_pin_repeat)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            singleLine = true, enabled = !lockedPinBusy
                        )
                    }
                    if (needsLegacy) {
                        OutlinedTextField(
                            value = lockedPinLegacy,
                            onValueChange = { lockedPinLegacy = it.take(32) },
                            label = { Text(stringResource(R.string.cajuz_locked_pin_legacy)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            singleLine = true, enabled = !lockedPinBusy
                        )
                    }
                    lockedPinError?.let { error -> Text(stringResource(error)) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !lockedPinBusy && lockedPin.length == 4 &&
                        (!lockedPinEnrolling || lockedPin == lockedPinConfirm) &&
                        (!needsLegacy || lockedPinLegacy.isNotBlank()),
                    onClick = {
                        val host = hostActivity ?: return@TextButton
                        val account = viewModel.activeAccountId.value
                        val generation = viewModel.accountGeneration.value
                        val request = ++lockedPinRequest
                        val pin = lockedPin
                        val confirm = if (lockedPinEnrolling) lockedPinConfirm else null
                        val legacy = lockedPinLegacy.let { if (it.startsWith("#")) it else "#$it" }
                        val groups = currentTab == 4 && stealth.separateGroupsAndChats
                        val enrollAt = lockedPinEnrollmentAt
                        val deviceEnrollmentConfirmed = enrollAt > 0L &&
                            android.os.SystemClock.elapsedRealtime() - enrollAt in 0L..120_000L
                        lockedPinBusy = true
                        homeScope.launch {
                            val result = withContext(Dispatchers.IO) {
                                if (viewModel.activeAccountId.value == account && viewModel.accountGeneration.value == generation)
                                    pinStore.submit(context, account, pin, confirm, legacy, deviceEnrollmentConfirmed)
                                else com.wa.beastclient.domain.security.LockedChatsPin.Result.UNAVAILABLE
                            }
                            if (request != lockedPinRequest || !lockedPinPrompt ||
                                viewModel.activeAccountId.value != account || viewModel.accountGeneration.value != generation ||
                                !host.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                            ) return@launch
                            lockedPinBusy = false
                            when (result) {
                                com.wa.beastclient.domain.security.LockedChatsPin.Result.ACCEPTED -> {
                                    closeLockedPin()
                                    viewModel.setLockedChatsRevealed(true)
                                    if (groups) viewModel.selectGroupsFilter(HomeFilterChip.LOCKED)
                                    else {
                                        communitiesOpen = false
                                        viewModel.updateHomeSearch("")
                                        viewModel.selectFilter(HomeFilterChip.LOCKED)
                                    }
                                }
                                com.wa.beastclient.domain.security.LockedChatsPin.Result.WAIT ->
                                    lockedPinError = R.string.cajuz_locked_pin_wait
                                com.wa.beastclient.domain.security.LockedChatsPin.Result.REJECTED ->
                                    lockedPinError = R.string.cajuz_locked_pin_wrong
                                com.wa.beastclient.domain.security.LockedChatsPin.Result.UNAVAILABLE ->
                                    lockedPinError = R.string.cajuz_locked_pin_unavailable
                            }
                        }
                    }
                ) { Text(stringResource(R.string.cajuz_locked_pin_continue)) }
            },
            dismissButton = { TextButton(onClick = { closeLockedPin() }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
    val openLockedChatsFromNewChat: () -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        requestRevealLockedChats()
    }

    val selectedChats = remember(chatSelectionState, allChats, chats, groupsChats, allArchivedThreads, localPins) {
        val merged = applyLocalPins(
            allChats + chats + groupsChats + allArchivedThreads,
            localPins,
            WaRealtimeService.persistedLidToPn
        ).associateBy { it.jid }
        val jids = if (chatSelectionState.multiSelectedJids.isNotEmpty()) {
            chatSelectionState.multiSelectedJids
        } else {
            chatSelectionState.singleTarget?.let { setOf(it.jid) }.orEmpty()
        }
        jids.mapNotNull { merged[it] }
    }

    LaunchedEffect(currentTab) {
        if (currentTab != 0 && currentTab != 4) {
            closeLockedPin()
            viewModel.setLockedChatsRevealed(false)
        }
        if (peekChatTarget != null) {
            peekChatTarget = null
        }
        if (chatSelectionState.hasAnySelection) {
            chatSelectionState = ChatSelectionState()
            selectionOverflowExpanded = false
        }
    }

    // Back steps out one level at a time, like WhatsApp: another tab goes to Chats first,
    // and an active search clears before the app closes. Handlers below take priority.
    BackHandler(enabled = currentTab != 0 && !archivedScreenOpen) {
        onSelectTab(0)
    }
    BackHandler(enabled = currentTab == 0 &&
        (communitiesOpen || selectedListId != null || selectedChip == HomeFilterChip.LOCKED) && !archivedScreenOpen
    ) {
        communitiesOpen = false
        if (lockedChatsRevealed) viewModel.setLockedChatsRevealed(false)
        viewModel.selectFilter(HomeFilterChip.INBOX)
    }
    BackHandler(enabled = (currentTab == 5 || currentTab == 6) && searchQuery.isNotEmpty() && !archivedScreenOpen) {
        viewModel.updateHomeSearch("")
    }
    BackHandler(enabled = currentTab == 5 && callsSearchOpen && !archivedScreenOpen) {
        callsSearchOpen = false
        viewModel.updateStatusSearch("")
    }

    BackHandler(enabled = archivedScreenOpen) {
        viewModel.closeArchivedScreen()
    }

    BackHandler(enabled = peekChat != null) {
        peekChatTarget = null
    }

    BackHandler(enabled = chatSelectionState.hasAnySelection) {
        chatSelectionState = ChatSelectionState()
        selectionOverflowExpanded = false
    }

    val backdropState = rememberWuppBackdropState()
    val homeAppearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val activeTabOrder = remember(
        showChannelsTab,
        homeAppearance.hiddenNavTabs,
        homeAppearance.navTabOrder
    ) {
        resolveHomeTabOrder(
            separateGroupsAndChats = false, // Groups now lives in its fixed Conversations chip.
            separateChannelsTab = showChannelsTab,
            hiddenNavTabs = homeAppearance.hiddenNavTabs,
            navTabOrder = homeAppearance.navTabOrder,
            mergeStatus = true,
        )
    }
    LaunchedEffect(activeTabOrder, currentTab) {
        if (currentTab !in activeTabOrder) {
            onSelectTab(activeTabOrder.first())
        }
    }
    // Settings normally lives on the You tab. When that tab is hidden, the menu opens Settings
    // as its own screen instead of un-hiding the tab (#335).
    var settingsScreenOpen by rememberSaveable { mutableStateOf(false) }
    var openAgendaProfileNonce by rememberSaveable { mutableIntStateOf(0) }
    var agendaProfileTarget by rememberSaveable { mutableStateOf(SettingsCategory.AGENDA) }
    val openIntegrationProfile: (SettingsCategory) -> Unit = { target ->
        agendaProfileTarget = target
        openAgendaProfileNonce++
        if (3 in activeTabOrder) {
            settingsScreenOpen = false
            onSelectTab(3)
        } else settingsScreenOpen = true
    }
    // Owned up here so the top bar and the tab pill can follow the swipe live, not just its result.
    val homePagerState = rememberPagerState(
        initialPage = resolvePagerIndexForTab(activeTabOrder, currentTab),
        pageCount = { activeTabOrder.size }
    )
    val homePagerChrome = rememberHomePagerChrome(homePagerState, activeTabOrder)
    val chromeTab by homePagerChrome.chromeTab
    val livePagerPosition = homePagerChrome.livePagerPosition
    LaunchedEffect(activeTabOrder, settingsScreenOpen) {
        if (settingsScreenOpen && 3 in activeTabOrder) {
            settingsScreenOpen = false
            onSelectTab(3)
        }
    }
    // Photo or video first, then pick the chat (#297, #384). Wupp's own camera unless turned off.
    val homeCamera = com.wa.beastclient.ui.camera.rememberWuppCameraLauncher(onCaptured = onCameraCaptured)
    val openCameraToChat: () -> Unit = { homeCamera.open() }
    com.wa.beastclient.ui.camera.WuppCameraHost(homeCamera)
    LaunchedEffect(pendingShortcutAction, activeTabOrder) {
        when (pendingShortcutAction) {
            com.wa.beastclient.core.shortcuts.AppShortcutManager.StaticShortcutAction.CAMERA -> {
                settingsScreenOpen = false
                com.wa.beastclient.core.shortcuts.AppShortcutManager.reportCameraUsed(context)
                onShortcutActionConsumed()
                openCameraToChat()
            }
            com.wa.beastclient.core.shortcuts.AppShortcutManager.StaticShortcutAction.NEW_CHAT -> {
                settingsScreenOpen = false
                showQuickContactPicker = true
                com.wa.beastclient.core.shortcuts.AppShortcutManager.reportNewChatUsed(context)
                onShortcutActionConsumed()
            }
            com.wa.beastclient.core.shortcuts.AppShortcutManager.StaticShortcutAction.SETTINGS -> {
                if (3 in activeTabOrder) {
                    settingsScreenOpen = false
                    onSelectTab(3)
                } else {
                    settingsScreenOpen = true
                }
                com.wa.beastclient.core.shortcuts.AppShortcutManager.reportSettingsUsed(context)
                onShortcutActionConsumed()
            }
            null -> Unit
        }
    }
    BackHandler(enabled = settingsScreenOpen) {
        settingsScreenOpen = false
    }
    var showNavBarEditor by remember { mutableStateOf(false) }
    if (showNavBarEditor) {
        NavBarEditorDialog(
            separateGroupsAndChats = stealth.separateGroupsAndChats,
            channelsAvailable = showChannelsTab,
            onSetSeparateGroups = { split ->
                viewModel.updateGlobalStealth { c -> c.copy(separateGroupsAndChats = split) }
            },
            onDismiss = { showNavBarEditor = false },
            mergeStatus = true,
        )
    }
    val isReducedMotion = remember(homeAppearance.reducedMotion, context) {
        HomeAppearanceManager.isReducedMotionEffective(context, homeAppearance)
    }
    val homeAccent = homeAppearance.accentStyle.resolve(colors.isDark)
    val effectiveAppSurface = when (homeAppearance.surfaceTone) {
        HomeSurfaceTone.OLED_PURE -> if (colors.isDark) Color(0xFF000000) else colors.appSurface
        HomeSurfaceTone.ELEVATED_CARDS -> if (colors.isDark) Color(0xFF101318) else Color(0xFFF6F7FA)
        HomeSurfaceTone.ADAPTIVE -> colors.appSurface
        HomeSurfaceTone.GRADIENT -> colors.appSurface
    }
    val useSurfaceGradient = homeAppearance.surfaceTone == HomeSurfaceTone.GRADIENT
    // Subtle, theme-derived vertical gradient for the Home background: a light accent wash at the
    // top, the flat surface through the middle, and a touch deeper at the base on dark themes.
    val surfaceGradientBrush = remember(effectiveAppSurface, colors.accentGreen, colors.isDark) {
        Brush.verticalGradient(
            listOf(
                lerp(effectiveAppSurface, colors.accentGreen, if (colors.isDark) 0.09f else 0.05f),
                effectiveAppSurface,
                if (colors.isDark) lerp(effectiveAppSurface, Color.Black, 0.22f)
                else lerp(effectiveAppSurface, colors.accentGreen, 0.03f)
            )
        )
    }
    var showHomeAppearanceSheet by remember { mutableStateOf(false) }
    // With a Home wallpaper the picture runs under the top bar too, so the bar goes see-through (#461).
    val homeWallpaperOn = stealth.homeWallpaperUri.startsWith("file:")

    val wuppAccounts by com.wa.beastclient.domain.accounts.AccountManager.accounts.collectAsStateWithLifecycle()
    val activeWuppAccountId by com.wa.beastclient.domain.accounts.AccountManager.activeAccountId.collectAsStateWithLifecycle()
    // Your own name comes from what Wupp already saved for this account; nothing is fetched for it.
    val ownPushName = wuppAccounts.firstOrNull { it.id == activeWuppAccountId }?.pushName.orEmpty()
    val selfChatIdentity = remember(bridgeStatus.ownJid, bridgeStatus.ownLid, ownPushName) {
        SelfChatIdentity(bridgeStatus.ownJid, bridgeStatus.ownLid, ownPushName)
    }
    CompositionLocalProvider(
        LocalHomeWallpaperOn provides homeWallpaperOn,
        LocalUnsavedGroupSenders provides unsavedGroupSenders,
        LocalSelfChatIdentity provides selfChatIdentity
    ) {
    Scaffold(
        containerColor = effectiveAppSurface,
        topBar = {
            val motionScheme = MaterialTheme.motionScheme
            Column(modifier = Modifier.background(if (homeWallpaperOn) Color.Transparent else colors.appSurface)) {
                val selectionTabActive = chromeTab in listOf(0, 1, 2, 4, 6)
                val topBarState = when {
                    settingsScreenOpen -> 4
                    selectionTabActive && chatSelectionState.multiSelectedJids.isNotEmpty() -> 2
                    selectionTabActive && liveSingleSelectedChat != null -> 1
                    archivedScreenOpen -> 3
                    else -> 0
                }
                AnimatedContent(
                    targetState = topBarState,
                    transitionSpec = {
                        (fadeIn(motionScheme.fastEffectsSpec()) + slideInVertically(motionScheme.fastSpatialSpec()) { -it / 4 }) togetherWith
                            (fadeOut(motionScheme.fastEffectsSpec()) + slideOutVertically(motionScheme.fastSpatialSpec()) { -it / 4 })
                    },
                    contentKey = { it },
                    label = "home_topbar_mode"
                ) { barState ->
                when (barState) {
                4 -> {
                    WuppGlassTopBar(
                        backdropState = backdropState,
                        classicMode = stealth.classicFlatLook,
                        showBottomDivider = false,
                        height = 56.dp,
                        leading = {
                            IconButton(
                                onClick = { settingsScreenOpen = false },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = appString(R.string.full_screen_status_viewer_back),
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.nav_settings),
                                fontSize = WuppTextSize.Headline,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    )
                }
                3 -> {
                    WuppGlassTopBar(
                        backdropState = backdropState,
                        classicMode = stealth.classicFlatLook,
                        showBottomDivider = false,
                        height = 56.dp,
                        leading = {
                            IconButton(
                                onClick = { viewModel.closeArchivedScreen() },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = appString(R.string.full_screen_status_viewer_back),
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (archivedScreenGroupFilter == true) {
                                    stringResource(R.string.home_archived_groups)
                                } else {
                                    stringResource(R.string.home_archived_chats)
                                },
                                fontSize = WuppTextSize.Headline,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    )
                }
                2 -> {
                    val selCount = chatSelectionState.multiSelectedJids.size
                    val allPinned = selectedChats.isNotEmpty() && selectedChats.all { it.isPinned }
                    val allMuted = selectedChats.isNotEmpty() && selectedChats.all { it.isMuted }
                    val allArchived = selectedChats.isNotEmpty() && selectedChats.all { it.isArchived }
                    val allFavorite = selectedChats.isNotEmpty() && selectedChats.all { it.isFavorite }
                    val anyUnread…84753 tokens truncated…_asks_for_confirmation_before_sending_messages)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(ghostOutboundGuardPrompt = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.TickSlash,
                            title = appString(R.string.home_hide_read_receipts),
                            checked = stealth.hideReadReceipts,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_read_receipts) to
                                    (appString(R.string.home_read_incoming_messages_privately_without_sending) +
                                        "\n\n" + appString(R.string.hide_read_receipts_still_see_others))
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideReadReceipts = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.ReplyTick,
                            title = appString(R.string.home_blue_ticks_after_reply),
                            checked = stealth.blueTicksAfterReply,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_blue_ticks_after_reply) to
                                    appString(R.string.home_keep_received_messages_unread_when_opening)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(blueTicksAfterReply = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.HeadphonesSlash,
                            title = appString(R.string.home_hide_played_receipts),
                            checked = stealth.hidePlayedReceipts,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_played_receipts) to
                                    appString(R.string.home_play_voice_notes_and_audio_messages)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hidePlayedReceipts = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.TypingBubble,
                            title = appString(R.string.home_hide_typing_amp_recording),
                            checked = stealth.hideTypingRecording,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_typing_amp_recording) to
                                    appString(R.string.home_suppresses_typing_and_recording_audio_indicators)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideTypingRecording = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.TrashRestore,
                            title = appString(R.string.home_anti_delete_messages_amp_statuses),
                            checked = stealth.antiDeleteEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_anti_delete_messages_amp_statuses) to
                                    appString(R.string.home_keeps_messages_media_and_statuses_even)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(antiDeleteEnabled = it) }
                            }
                        )
                        // View Once mode is for test builds only. Release builds show it only while it is on,
                        // so anyone already using it can switch back to standard linking.
                        if (WaRealtimeService.shouldShowViewOnceModeToggle(
                                available = WaRealtimeService.isAndroidCompanionModeAvailable,
                                currentlyOn = bridgeStatus.isAndroidCompanion
                            )
                        ) {
                            ExpressiveSegmentedSwitchRow(
                                icon = WuppGlyphs.OnceRing,
                                title = appString(R.string.home_view_once_media),
                                checked = bridgeStatus.isAndroidCompanion,
                                position = ExpressiveSegmentPosition.MIDDLE,
                                onInfoClick = {
                                    infoDialogContent = appString(R.string.home_view_once_media) to
                                        appString(R.string.home_receives_opens_and_saves_view_once)
                                },
                                onCheckedChange = { wantEnabled ->
                                    if (wantEnabled != bridgeStatus.isAndroidCompanion) {
                                        val key = com.wa.beastclient.ui.components.ExperimentalFeatures.VIEW_ONCE_LINKING
                                        if (wantEnabled && !com.wa.beastclient.ui.components.ExperimentalFeatures.hasSeen(context, key)) {
                                            pendingExperimental = Triple(key, appString(R.string.home_view_once_media)) {
                                                pendingViewOnceModeToggle = true
                                            }
                                        } else {
                                            pendingViewOnceModeToggle = wantEnabled
                                        }
                                    }
                                }
                            )
                        }
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Hourglass,
                            title = appString(R.string.home_disappearing_message_immunity),
                            checked = stealth.disappearingImmunity,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_disappearing_message_immunity) to
                                    appString(R.string.home_prevents_ephemeral_timers_from_expiring_messages)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(disappearingImmunity = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = Icons.AutoMirrored.Rounded.Forward,
                            title = appString(R.string.home_hide_forwarded_flag),
                            checked = stealth.hideForwardedFlag,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_forwarded_flag) to
                                    appString(R.string.home_hide_forwarded_flag_info)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideForwardedFlag = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Mask,
                            title = appString(R.string.ui_per_chat_quick_controls_hide_names_dps_in_chats),
                            checked = stealth.hideChatContactNames && stealth.hideChatProfilePictures,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.ui_per_chat_quick_controls_hide_names_dps_in_chats) to
                                    appString(R.string.home_turns_on_both_contact_name_masking)
                            },
                            onCheckedChange = { enabled ->
                                viewModel.updateGlobalStealth { c ->
                                    c.copy(
                                        hideChatContactNames = enabled,
                                        hideChatProfilePictures = enabled
                                    )
                                }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.NameTag,
                            title = appString(R.string.home_hide_contact_names_in_chats),
                            checked = stealth.hideChatContactNames,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_contact_names_in_chats) to
                                    appString(R.string.home_replaces_contact_group_and_sender_names)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideChatContactNames = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.AvatarHidden,
                            title = appString(R.string.home_hide_profile_pictures_dps_in_chats),
                            checked = stealth.hideChatProfilePictures,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_hide_profile_pictures_dps_in_chats) to
                                    appString(R.string.home_hides_contact_and_participant_profile_photos)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideChatProfilePictures = it) }
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Padlock,
                            title = stringResource(R.string.settings_applock_row_title),
                            subtitle = lockSubtitle,
                            badgeText = if (appLockConfig.mode != AppLockMode.OFF || appLockConfig.hasSecretCode) {
                                stringResource(R.string.common_enabled)
                            } else null,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showAppLockDialog = true }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Screenshot,
                            title = stringResource(R.string.settings_allow_screenshots_title),
                            checked = appLockConfig.allowScreenshots,
                            position = if (appLockConfig.mode != AppLockMode.OFF) {
                                ExpressiveSegmentPosition.MIDDLE
                            } else {
                                ExpressiveSegmentPosition.BOTTOM
                            },
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_allow_screenshots_title) to
                                    context.getString(R.string.settings_allow_screenshots_subtitle)
                            },
                            onCheckedChange = { AppLockManager.setAllowScreenshots(it) }
                        )
                        if (appLockConfig.mode != AppLockMode.OFF) {
                            ExpressiveSegmentedActionRow(
                                icon = WuppGlyphs.LockNow,
                                title = stringResource(R.string.settings_lock_now_title),
                                subtitle = stringResource(R.string.settings_lock_now_subtitle),
                                position = ExpressiveSegmentPosition.BOTTOM,
                                onClick = { AppLockManager.lockNow() }
                            )
                        }
                    }
                }
            }

            if (showCallingSection) {
                item(key = "patch_section_calling") {
                    ExpressiveSegmentedGroup(title = appString(R.string.nav_calls)) {
                        val nativeActive = stealth.callBackendMode != CallBackendMode.OFF
                        val linkBadge = if (nativeActive) appString(R.string.home_native_voip) else appString(R.string.home_official_app)
                        val statusSummary = when {
                            stealth.offlineMode -> appString(R.string.home_paused_while_offline_mode_is_enabled)
                            !nativeActive -> appString(R.string.calling_setup_handing_off_calls_to_official_whatsapp)
                            else -> appString(R.string.home_active_backend, stealth.callBackendMode.title)
                        }
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.CallSetup,
                            title = appString(R.string.home_in_app_calling_setup_amp_mode),
                            subtitle = statusSummary,
                            badgeText = linkBadge,
                            position = ExpressiveSegmentPosition.TOP,
                            onClick = { showCallingSetupDialog = true }
                        )
                        // Android 14+ can block the call screen over the lock screen; older versions always allow it.
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            ExpressiveSegmentedActionRow(
                                icon = WuppGlyphs.Padlock,
                                title = stringResource(R.string.call_full_screen_title),
                                subtitle = stringResource(
                                    if (isFullScreenCallsAllowed) R.string.call_full_screen_on else R.string.call_full_screen_off
                                ),
                                badgeText = stringResource(
                                    if (isFullScreenCallsAllowed) R.string.call_full_screen_badge_on else R.string.call_full_screen_allow
                                ),
                                position = ExpressiveSegmentPosition.MIDDLE,
                                onClick = { com.wa.beastclient.core.calling.FullScreenCallAccess.openSettings(context) }
                            )
                        }
                        val orderedModes = listOf(CallBackendMode.ALWAYS_READY, CallBackendMode.SMART_WARM, CallBackendMode.OFF)
                        orderedModes.forEach { mode ->
                            val selected = stealth.callBackendMode == mode
                            ExpressiveSegmentedSwitchRow(
                                icon = WuppGlyphs.Switches,
                                title = mode.title,
                                subtitle = mode.subtitle,
                                checked = selected,
                                position = ExpressiveSegmentPosition.MIDDLE,
                                onCheckedChange = { checked ->
                                    if (checked) {
                                        viewModel.updateGlobalStealth { c -> c.copy(callBackendMode = mode) }
                                    } else if (selected && mode != CallBackendMode.OFF) {
                                        viewModel.updateGlobalStealth { c -> c.copy(callBackendMode = CallBackendMode.OFF) }
                                    }
                                }
                            )
                        }
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.RingHandoff,
                            title = appString(R.string.home_let_official_whatsapp_ring_instead),
                            checked = stealth.suppressIncomingRingWhenOfficialInstalled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_let_official_whatsapp_ring_instead) to
                                    appString(R.string.home_silences_wupp_s_incoming_ringtone_and)
                            },
                            onCheckedChange = { enabled ->
                                viewModel.updateGlobalStealth { c ->
                                    c.copy(
                                        suppressIncomingRingWhenOfficialInstalled = enabled,
                                        officialCallMuteConfirmed = if (enabled) false else c.officialCallMuteConfirmed
                                    )
                                }
                                com.wa.beastclient.core.calling.CallStateManager.onConfigChanged(
                                    com.wa.beastclient.domain.stealth.StealthMatrixManager.config.value
                                )
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.PhoneQuestion,
                            title = appString(R.string.ui_whats_app_settings_silence_unknown_callers),
                            subtitle = appString(R.string.home_quietly_silence_unsaved_numbers_without_declining),
                            checked = stealth.antiCallMode == AntiCallMode.SILENCE_UNSAVED,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.ui_whats_app_settings_silence_unknown_callers) to
                                    appString(R.string.home_enables_whatsapp_s_official_silence_unknown)
                            },
                            onCheckedChange = { enabled ->
                                viewModel.setSilenceUnknownCallers(enabled)
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.PhoneShield,
                            title = appString(R.string.ui_home_anti_call_protection),
                            subtitle = stealth.antiCallMode.subtitle,
                            badgeText = stealth.antiCallMode.badgeLabel.ifBlank { null },
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showAntiCallDialog = true }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.PipTap,
                            title = appString(R.string.home_video_preview_tap_action),
                            subtitle = stealth.callPipTapAction.title,
                            badgeText = if (stealth.callPipTapAction == CallPipTapAction.SWAP_LAYOUT) appString(R.string.home_swap) else appString(R.string.home_flip),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = {
                                val next = if (stealth.callPipTapAction == CallPipTapAction.SWAP_LAYOUT) {
                                    CallPipTapAction.FLIP_CAMERA
                                } else {
                                    CallPipTapAction.SWAP_LAYOUT
                                }
                                viewModel.updateGlobalStealth { c -> c.copy(callPipTapAction = next) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Record,
                            title = appString(R.string.home_auto_record_in_app_calls),
                            checked = stealth.autoRecordCalls,
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_auto_record_in_app_calls) to
                                    appString(R.string.home_automatically_saves_dual_sided_call_audio)
                            },
                            onCheckedChange = { on ->
                                val key = com.wa.beastclient.ui.components.ExperimentalFeatures.CALL_RECORDING
                                if (on && !com.wa.beastclient.ui.components.ExperimentalFeatures.hasSeen(context, key)) {
                                    pendingExperimental = Triple(key, appString(R.string.home_auto_record_in_app_calls)) {
                                        viewModel.setAutoRecordCalls(true)
                                    }
                                } else {
                                    viewModel.setAutoRecordCalls(on)
                                }
                            }
                        )
                    }
                }
            }

            if (showVaultsSection) {
                item(key = "patch_section_vaults_studios") {
                    ExpressiveSegmentedGroup(title = appString(R.string.home_saved_items)) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.HistoryDoc,
                            title = appString(R.string.home_deleted_amp_edited_message_history),
                            subtitle = appString(R.string.home_recovered_deleted_messages_and_edit_timelines),
                            badgeText = if (savedHistoryCount > 0) "$savedHistoryCount" else null,
                            position = ExpressiveSegmentPosition.TOP,
                            onClick = onOpenMessageHistory
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Sticker,
                            title = appString(R.string.ui_sticker_studio_sticker_studio),
                            subtitle = appString(R.string.home_create_transparent_webp_stickers),
                            badgeText = if (customStickerCount > 0) "$customStickerCount" else null,
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = onOpenStickerStudio
                        )
                    }
                }
            }

            if (showMediaSection) {
                item(key = "patch_section_storage_media") {
                    ExpressiveSegmentedGroup(title = appString(R.string.home_storage_amp_media)) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Database,
                            title = stringResource(R.string.settings_manage_storage_title),
                            subtitle = stringResource(R.string.settings_manage_storage_subtitle),
                            position = ExpressiveSegmentPosition.TOP,
                            onClick = { showStorageUsageDialog = true }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.AttachCamera,
                            title = stringResource(R.string.settings_in_app_camera_title),
                            checked = stealth.useInAppCamera,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.settings_in_app_camera_title) to
                                    appString(R.string.settings_in_app_camera_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(useInAppCamera = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.DownloadTray,
                            title = appString(R.string.ui_contact_info_media_auto_download),
                            checked = stealth.autoDownloadEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.ui_contact_info_media_auto_download) to
                                    appString(R.string.home_automatically_downloads_incoming_photos_audio_videos)
                            },
                            onCheckedChange = { viewModel.setAutoDownloadEnabled(it) }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Signal,
                            title = appString(R.string.home_when_using_mobile_data),
                            subtitle = if (stealth.autoDownloadEnabled) {
                                StealthMatrixManager.formatAutoDownloadSummary(stealth.autoDownloadMobileMask)
                            } else {
                                appString(R.string.home_turn_on_media_auto_download_to)
                            },
                            enabled = stealth.autoDownloadEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { editingAutoDlNetwork = AutoDownloadNetwork.MOBILE }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Wifi,
                            title = appString(R.string.home_when_connected_on_wi_fi),
                            subtitle = if (stealth.autoDownloadEnabled) {
                                StealthMatrixManager.formatAutoDownloadSummary(stealth.autoDownloadWifiMask)
                            } else {
                                appString(R.string.home_turn_on_media_auto_download_to)
                            },
                            enabled = stealth.autoDownloadEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { editingAutoDlNetwork = AutoDownloadNetwork.WIFI }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Globe,
                            title = appString(R.string.home_when_roaming),
                            subtitle = if (stealth.autoDownloadEnabled) {
                                StealthMatrixManager.formatAutoDownloadSummary(stealth.autoDownloadRoamingMask)
                            } else {
                                appString(R.string.home_turn_on_media_auto_download_to)
                            },
                            enabled = stealth.autoDownloadEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { editingAutoDlNetwork = AutoDownloadNetwork.ROAMING }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.PhotoStack,
                            title = appString(R.string.ui_contact_info_media_visibility),
                            checked = stealth.mediaVisibilityInGallery,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.ui_contact_info_media_visibility) to
                                    appString(R.string.home_shows_newly_downloaded_media_in_your)
                            },
                            onCheckedChange = { viewModel.setMediaVisibilityInGallery(it) }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.ImageSlash,
                            title = appString(R.string.home_hide_contact_media_from_gallery),
                            subtitle = if (!stealth.mediaVisibilityInGallery) {
                                appString(R.string.home_all_media_is_already_hidden_from)
                            } else if (stealth.hiddenGalleryJids.isEmpty()) {
                                appString(R.string.home_keep_specific_contacts_or_groups_out)
                            } else {
                                if (stealth.hiddenGalleryJids.size == 1) appString(R.string.home_one_chat_hidden) else appString(R.string.home_chats_hidden, stealth.hiddenGalleryJids.size)
                            },
                            enabled = stealth.mediaVisibilityInGallery,
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = { showGalleryContactsDialog = true }
                        )
                    }
                }
            }

            if (showAppearanceSection) {
                item(key = "patch_section_appearance") {
                    ExpressiveSegmentedGroup(title = stringResource(R.string.settings_section_appearance)) {
                        val langSubtitle = when (stealth.appLanguage) {
                            LocaleHelper.LANG_TR -> stringResource(R.string.language_turkish)
                            LocaleHelper.LANG_PT_BR -> stringResource(R.string.language_portuguese_brazil)
                            LocaleHelper.LANG_EN -> stringResource(R.string.language_english)
                            LocaleHelper.LANG_ES -> stringResource(R.string.language_spanish)
                            LocaleHelper.LANG_FR -> stringResource(R.string.language_french)
                            LocaleHelper.LANG_IT -> stringResource(R.string.language_italian)
                            LocaleHelper.LANG_AR -> stringResource(R.string.language_arabic)
                            else -> stringResource(R.string.language_system)
                        }
                        val reactionPreview = stealth.quickReactionEmojis
                            .ifEmpty { StealthMatrixManager.DEFAULT_QUICK_REACTIONS }
                            .joinToString("  ")

                        ExpressiveSegmentedActionRow(
                            icon = Icons.Rounded.Tune,
                            title = appString(R.string.home_home_appearance, HomeAppearanceManager.config.collectAsStateWithLifecycle().value.layoutPreset.label),
                            position = ExpressiveSegmentPosition.TOP,
                            onClick = onOpenHomeAppearance
                        )
                        ExpressiveSegmentedContainer(position = ExpressiveSegmentPosition.MIDDLE) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 15.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    ExpressiveIconBadge(
                                        icon = WuppGlyphs.CatAppearance,
                                        contentDescription = stringResource(R.string.settings_theme_title),
                                        active = true
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.settings_theme_title),
                                            color = colors.textPrimary,
                                            fontSize = WuppTextSize.BodyLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = buildString {
                                                append(stealth.themeMode.label)
                                                append(" — ")
                                                append(stealth.themeMode.tagline)
                                                if (stealth.dynamicMaterialYou) append(" · Material You")
                                            },
                                            color = colors.textSecondary,
                                            fontSize = WuppTextSize.Label
                                        )
                                    }
                                }
                                ThemeSelectorGrid(
                                    selectedTheme = stealth.themeMode,
                                    onSelectTheme = { viewModel.setThemeMode(it) },
                                    extraContent = {
                                        com.wa.beastclient.ui.components.StyleStudioSection(
                                            iconPack = stealth.iconPack,
                                            onSelectIconPack = { viewModel.setIconPack(it) },
                                            tickStyle = stealth.tickStyle,
                                            onSelectTickStyle = { viewModel.setTickStyle(it) },
                                            bubbleStyle = stealth.bubbleStyle,
                                            onSelectBubbleStyle = { viewModel.setBubbleStyle(it) },
                                            themeMode = stealth.themeMode
                                        )
                                    },
                                    selectedAccent = stealth.accentColor,
                                    onSelectAccent = { viewModel.setAccentColor(it) },
                                    pureBlackOled = stealth.pureBlackOled,
                                    onTogglePureBlackOled = { viewModel.setPureBlackOled(it) },
                                    dynamicMaterialYou = stealth.dynamicMaterialYou,
                                    onToggleDynamicMaterialYou = { viewModel.setDynamicMaterialYou(it) },
                                    bubbleCornerRadiusDp = stealth.bubbleCornerRadiusDp,
                                    onBubbleCornerRadiusChange = { viewModel.setBubbleCornerRadiusDp(it) },
                                    bubbleTails = stealth.bubbleTails,
                                    onToggleBubbleTails = { viewModel.setBubbleTails(it) },
                                    bubbleTailOnTop = stealth.bubbleTailOnTop,
                                    onToggleBubbleTailOnTop = { on -> viewModel.updateGlobalStealth { c -> c.copy(bubbleTailOnTop = on) } },
                                    customOutgoingBubbleArgb = stealth.customOutgoingBubbleArgb,
                                    customIncomingBubbleArgb = stealth.customIncomingBubbleArgb,
                                    onCustomBubbleColorsChange = { outArgb, inArgb -> viewModel.setCustomBubbleColors(outArgb, inArgb) },
                                    selectedFontStyle = stealth.fontStyle,
                                    hasImportedFont = stealth.customFontPath.isNotBlank(),
                                    onSelectFontStyle = { viewModel.setFontStyle(it) },
                                    onImportCustomFontUri = { viewModel.importCustomFontFromUri(it) }
                                )
                            }
                        }
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Wallpaper,
                            title = stringResource(R.string.settings_wallpaper_title),
                            subtitle = describeChatWallpaper(stealth.chatWallpaperUri),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showWallpaperDialog = true }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Wallpaper,
                            title = stringResource(R.string.home_wallpaper_title),
                            subtitle = stringResource(
                                if (stealth.homeWallpaperUri.startsWith("file:")) R.string.home_wallpaper_on else R.string.home_wallpaper_none
                            ),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showHomeWallpaperDialog = true }
                        )
                        ExpressiveSegmentedSliderRow(
                            icon = WuppGlyphs.FontSize,
                            title = stringResource(R.string.settings_font_size_title),
                            valueLabel = formatFontScaleLabel(stealth.chatFontScale),
                            // Same range the setting is saved with; values past it did nothing.
                            value = stealth.chatFontScale.coerceIn(0.85f, 1.25f),
                            valueRange = 0.85f..1.25f,
                            steps = 7,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onValueChange = { scale ->
                                viewModel.updateGlobalStealth { c -> c.copy(chatFontScale = scale) }
                            },
                            onClick = { showFontSizeDialog = true }
                        )
                        // #499: stickers can be made smaller (or a bit bigger) than the default.
                        ExpressiveSegmentedSliderRow(
                            icon = WuppGlyphs.AttachSticker,
                            title = stringResource(R.string.settings_sticker_size_title),
                            valueLabel = stringResource(
                                R.string.settings_sticker_size_value,
                                stealth.stickerSizeDp * 100 / com.wa.beastclient.domain.stealth.STICKER_SIZE_DEFAULT_DP
                            ),
                            value = stealth.stickerSizeDp.toFloat(),
                            valueRange = com.wa.beastclient.domain.stealth.STICKER_SIZE_MIN_DP.toFloat()..
                                com.wa.beastclient.domain.stealth.STICKER_SIZE_MAX_DP.toFloat(),
                            steps = (com.wa.beastclient.domain.stealth.STICKER_SIZE_MAX_DP -
                                com.wa.beastclient.domain.stealth.STICKER_SIZE_MIN_DP) / 10 - 1,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onValueChange = { dp ->
                                viewModel.updateGlobalStealth { c -> c.copy(stickerSizeDp = dp.roundToInt()) }
                            },
                            onClick = {
                                viewModel.updateGlobalStealth { c ->
                                    c.copy(stickerSizeDp = com.wa.beastclient.domain.stealth.STICKER_SIZE_DEFAULT_DP)
                                }
                            }
                        )
                        // #497: emoji look in chats.
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.ReactionAdd,
                            title = stringResource(R.string.emoji_style_title),
                            subtitle = stringResource(com.wa.beastclient.data.emoji.EmojiStyle.fromKey(stealth.emojiStyle).labelRes),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showEmojiStyleDialog = true }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Typeface,
                            title = stringResource(R.string.settings_system_font_title),
                            checked = stealth.useSystemFont,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_system_font_title) to
                                    context.getString(R.string.settings_system_font_subtitle)
                            },
                            onCheckedChange = { viewModel.setUseSystemFont(it) }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.EnterKey,
                            title = stringResource(R.string.settings_enter_sends_title),
                            checked = stealth.enterIsSend,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_enter_sends_title) to
                                    context.getString(R.string.settings_enter_sends_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(enterIsSend = it) }
                            }
                        )
                        // #483: rearrange the message bar buttons.
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.AttachCamera,
                            title = stringResource(R.string.settings_composer_swap_camera_title),
                            checked = stealth.composerSwapCameraAndAttach,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_composer_swap_camera_title) to
                                    context.getString(R.string.settings_composer_swap_camera_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(composerSwapCameraAndAttach = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.AttachGallery,
                            title = stringResource(R.string.settings_composer_attach_inside_title),
                            checked = stealth.composerAttachInsideField,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_composer_attach_inside_title) to
                                    context.getString(R.string.settings_composer_attach_inside_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(composerAttachInsideField = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.StickerCheck,
                            title = stringResource(R.string.settings_confirm_sticker_title),
                            checked = stealth.confirmStickerSend,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_confirm_sticker_title) to
                                    context.getString(R.string.settings_confirm_sticker_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(confirmStickerSend = it) }
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.ReactionAdd,
                            title = stringResource(R.string.settings_reactions_title),
                            subtitle = reactionPreview,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showReactionDialog = true }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Language,
                            title = stringResource(R.string.settings_language_title),
                            subtitle = langSubtitle,
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = { showLanguageDialog = true }
                        )
                    }
                }
            }

            if (showLooksSection) {
                item(key = "patch_section_looks") {
                    ExpressiveSegmentedGroup(title = stringResource(R.string.settings_section_looks)) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Columns,
                            title = stringResource(R.string.settings_look_vertical_status_title),
                            checked = stealth.statusVerticalLayout,
                            position = ExpressiveSegmentPosition.TOP,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_vertical_status_title) to
                                    context.getString(R.string.settings_look_vertical_status_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(statusVerticalLayout = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.StatusHold,
                            title = stringResource(R.string.settings_status_auto_advance_title),
                            checked = stealth.statusAutoAdvance,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_status_auto_advance_title) to
                                    context.getString(R.string.settings_status_auto_advance_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(statusAutoAdvance = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.IdCard,
                            title = stringResource(R.string.settings_look_always_bio_title),
                            checked = stealth.alwaysShowContactBio,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_always_bio_title) to
                                    context.getString(R.string.settings_look_always_bio_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(alwaysShowContactBio = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Layout,
                            title = stringResource(R.string.settings_look_classic_ui_title),
                            checked = stealth.classicFlatLook,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_classic_ui_title) to
                                    context.getString(R.string.settings_look_classic_ui_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(classicFlatLook = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Gauge,
                            title = stringResource(R.string.settings_look_smooth_mode_title),
                            checked = remember(stealth.smoothMode) {
                                com.wa.beastclient.core.perf.DevicePerformance.smoothModeActive(context, stealth.smoothMode)
                            },
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_smooth_mode_title) to
                                    context.getString(R.string.settings_look_smooth_mode_subtitle)
                            },
                            onCheckedChange = {
                                val pref = if (it) {
                                    com.wa.beastclient.core.perf.DevicePerformance.SMOOTH_ON
                                } else {
                                    com.wa.beastclient.core.perf.DevicePerformance.SMOOTH_OFF
                                }
                                viewModel.updateGlobalStealth { c -> c.copy(smoothMode = pref) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Rows,
                            title = stringResource(R.string.settings_look_compact_rows_title),
                            checked = stealth.compactChatRows,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_compact_rows_title) to
                                    context.getString(R.string.settings_look_compact_rows_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(compactChatRows = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Peek,
                            title = appString(R.string.home_chat_preview_on_long_press),
                            checked = stealth.chatPreviewOnLongPress,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_chat_preview_on_long_press) to
                                    appString(R.string.home_long_pressing_a_chat_opens_a)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(chatPreviewOnLongPress = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Stopwatch,
                            title = stringResource(R.string.settings_look_seconds_title),
                            checked = stealth.showSecondsInTimestamps,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_seconds_title) to
                                    context.getString(R.string.settings_look_seconds_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(showSecondsInTimestamps = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.RefreshWave,
                            title = stringResource(R.string.settings_look_refresh_title),
                            checked = stealth.highRefreshRate,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_refresh_title) to
                                    context.getString(R.string.settings_look_refresh_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(highRefreshRate = it) }
                            }
                        )
                        val clockFormatSubtitle = when (stealth.clockFormat) {
                            WuppClockFormat.SYSTEM -> appString(R.string.home_follow_device_clock, if (LocalWuppUse24Hour.current) WuppClockFormat.HOUR_24.label else WuppClockFormat.HOUR_12.label)
                            WuppClockFormat.HOUR_24 -> appString(R.string.home_24_hour_14_30)
                            WuppClockFormat.HOUR_12 -> appString(R.string.home_12_hour_2_30_pm)
                        }
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Clock24,
                            title = appString(R.string.ui_home_time_format),
                            subtitle = clockFormatSubtitle,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showClockFormatDialog = true }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.CameraSlash,
                            title = stringResource(R.string.settings_look_hide_camera_title),
                            checked = stealth.hideHomeCameraShortcut,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_hide_camera_title) to
                                    context.getString(R.string.settings_look_hide_camera_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideHomeCameraShortcut = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.BadgeSlash,
                            title = stringResource(R.string.settings_look_hide_badges_title),
                            checked = stealth.hideStealthStatusBadges,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_hide_badges_title) to
                                    context.getString(R.string.settings_look_hide_badges_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideStealthStatusBadges = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.ChannelSplit,
                            title = stringResource(R.string.settings_look_separate_channels_title),
                            checked = stealth.separateChannelsTab,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_separate_channels_title) to
                                    context.getString(R.string.settings_look_separate_channels_subtitle)
                            },
                            onCheckedChange = { enabled ->
                                viewModel.updateGlobalStealth { c ->
                                    c.copy(
                                        separateChannelsTab = enabled,
                                        hideChannels = if (enabled) false else c.hideChannels
                                    )
                                }
                            }
                        )
                        val fallbackActive = stealth.localContactFallbackEnabled && hasContactsPermission
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.AddressBook,
                            title = appString(R.string.home_local_contact_names_fallback),
                            checked = fallbackActive,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_local_contact_names_fallback) to
                                    appString(R.string.home_reads_your_phone_s_contacts_locally)
                            },
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    if (DeviceContactFallbackResolver.hasReadContactsPermission(context)) {
                                        hasContactsPermission = true
                                        viewModel.setLocalContactFallbackEnabled(true)
                                    } else {
                                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    }
                                } else {
                                    viewModel.setLocalContactFallbackEnabled(false)
                                }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.PhonebookStar,
                            title = appString(R.string.home_prefer_phonebook_contact_names),
                            checked = stealth.preferPhonebookContactNames,
                            enabled = fallbackActive,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_prefer_phonebook_contact_names) to
                                    appString(R.string.home_shows_the_saved_name_from_your)
                            },
                            onCheckedChange = { prefer ->
                                viewModel.setPreferPhonebookContactNames(prefer)
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.BookRefresh,
                            title = appString(R.string.home_refresh_phonebook_contacts),
                            subtitle = if (fallbackActive) {
                                appString(R.string.home_re_scan_your_device_contacts_and)
                            } else {
                                appString(R.string.home_turn_on_local_contact_names_fallback)
                            },
                            enabled = fallbackActive,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = {
                                viewModel.syncDeviceContactFallbacks(forceRefresh = true, notifyUser = true)
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.MegaphoneSlash,
                            title = stringResource(R.string.settings_look_hide_channels_title),
                            checked = stealth.hideChannels,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_look_hide_channels_title) to
                                    context.getString(R.string.settings_look_hide_channels_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(hideChannels = it) }
                            }
                        )
                        val navAppearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
                        val navOrderAll = resolveHomeTabOrder(
                            separateGroupsAndChats = stealth.separateGroupsAndChats,
                            separateChannelsTab = stealth.separateChannelsTab && !stealth.hideChannels,
                            hiddenNavTabs = emptySet()
                        )
                        val navOrderVisible = resolveHomeTabOrder(
                            separateGroupsAndChats = stealth.separateGroupsAndChats,
                            separateChannelsTab = stealth.separateChannelsTab && !stealth.hideChannels,
                            hiddenNavTabs = navAppearance.hiddenNavTabs
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.NavBar,
                            title = appString(R.string.nav_edit_title),
                            subtitle = appString(R.string.home_of_tabs_visible, navOrderVisible.size, navOrderAll.size),
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = { onOpenNavBarEditor() }
                        )
                    }
                }
            }

            if (showAlertsSection) {
                item(key = "patch_section_notifications_sync") {
                    ExpressiveSegmentedGroup(title = appString(R.string.home_notifications_amp_background_sync)) {
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.BellDot,
                            title = stringResource(R.string.settings_notify_dm_title),
                            checked = stealth.notifyDmEnabled,
                            position = ExpressiveSegmentPosition.TOP,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_notify_dm_title) to
                                    context.getString(R.string.settings_notify_dm_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(notifyDmEnabled = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.BellRinging,
                            title = stringResource(R.string.settings_notify_group_title),
                            checked = stealth.notifyGroupEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_notify_group_title) to
                                    context.getString(R.string.settings_notify_group_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(notifyGroupEnabled = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.PreviewBanner,
                            title = stringResource(R.string.settings_notify_preview_title),
                            checked = stealth.notifyShowPreview,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_notify_preview_title) to
                                    context.getString(R.string.settings_notify_preview_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(notifyShowPreview = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.NotifyStack,
                            title = stringResource(R.string.settings_notify_group_bundle_title),
                            checked = stealth.groupMessageNotifications,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_notify_group_bundle_title) to
                                    context.getString(R.string.settings_notify_group_bundle_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(groupMessageNotifications = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Vibrate,
                            title = stringResource(R.string.settings_notify_vibrate_title),
                            checked = stealth.notifyVibrateEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_notify_vibrate_title) to
                                    context.getString(R.string.settings_notify_vibrate_subtitle)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(notifyVibrateEnabled = it) }
                            }
                        )
                        ExpressiveSegmentedSwitchRow(
                            icon = WuppGlyphs.Speaker,
                            title = appString(R.string.home_conversation_sounds),
                            subtitle = appString(R.string.home_play_audio_effects_for_incoming_and_2),
                            checked = stealth.chatSoundsEnabled,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = appString(R.string.home_conversation_sounds) to
                                    appString(R.string.home_play_audio_effects_for_incoming_and)
                            },
                            onCheckedChange = {
                                viewModel.updateGlobalStealth { c -> c.copy(chatSoundsEnabled = it) }
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = Icons.Rounded.DoneAll,
                            title = stringResource(R.string.settings_read_popup_title),
                            subtitle = stealth.readPopupScope.title,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_read_popup_title) to
                                    context.getString(R.string.settings_read_popup_subtitle)
                            },
                            onClick = { showReadPopupScopeDialog = true }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = Icons.Rounded.SwapVert,
                            title = stringResource(R.string.settings_read_popup_position_title),
                            subtitle = stealth.readPopupPosition.title,
                            enabled = stealth.readPopupScope != ReadPopupScope.OFF,
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onInfoClick = {
                                infoDialogContent = context.getString(R.string.settings_read_popup_position_title) to
                                    context.getString(R.string.settings_read_popup_position_subtitle)
                            },
                            onClick = { showReadPopupPositionDialog = true }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = if (isSyncNotifHidden) WuppGlyphs.BannerOff else WuppGlyphs.BannerOn,
                            title = if (isSyncNotifHidden) appString(R.string.home_persistent_sync_banner) else appString(R.string.home_hide_persistent_sync_banner),
                            subtitle = if (isSyncNotifHidden) {
                                appString(R.string.home_hidden_24_7_sync_amp_alerts)
                            } else {
                                appString(R.string.home_hide_constant_notification_without_breaking_sync)
                            },
                            badgeText = if (isSyncNotifHidden) "HIDDEN" else appString(R.string.home_1_tap_guide),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = {
                                if (isSyncNotifHidden) {
                                    WaRealtimeService.openNotificationChannelSettings(
                                        context = context,
                                        channelId = WaRealtimeService.CHANNEL_ID
                                    )
                                } else {
                                    showHideNotifGuide = true
                                }
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.BatteryBolt,
                            title = appString(R.string.home_unrestricted_battery_24_7_sync),
                            subtitle = if (isBatteryUnrestricted) {
                                appString(R.string.home_allowed_android_won_t_kill_background)
                            } else {
                                appString(R.string.home_allow_unrestricted_background_use)
                            },
                            badgeText = if (isBatteryUnrestricted) "ACTIVE" else "ALLOW",
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = {
                                WaRealtimeService.openBatteryOptimizationSettings(context)
                            }
                        )
                    }
                }
            }

            if (showUpdatesSection) {
                item(key = "patch_section_updates_support") {
                    val updateSubtitle = when (val st = updateState) {
                        is UpdateUiState.Checking -> appString(R.string.home_checking_github_releases)
                        is UpdateUiState.UpToDate -> appString(R.string.home_up_to_date_v, st.currentVersion)
                        is UpdateUiState.UpdateAvailable -> appString(R.string.home_new_update_available, st.release.tagName)
                        is UpdateUiState.Downloading -> {
                            if (st.progressPercent >= 0) appString(R.string.home_downloading_2, st.release.tagName, st.progressPercent)
                            else appString(R.string.home_downloading, st.release.tagName)
                        }
                        is UpdateUiState.ReadyToInstall -> appString(R.string.home_ready_tap_to_install, st.release.tagName)
                        is UpdateUiState.Error -> if (!st.silent) st.message else appString(R.string.home_installed_v, BuildConfig.VERSION_NAME)
                        UpdateUiState.Idle -> appString(R.string.home_installed_v, BuildConfig.VERSION_NAME)
                    }
                    val updateBadge = when (updateState) {
                        is UpdateUiState.UpdateAvailable -> "NEW"
                        is UpdateUiState.ReadyToInstall -> "INSTALL"
                        else -> null
                    }

                    ExpressiveSegmentedGroup(title = appString(R.string.home_updates_amp_github_support)) {
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.UpdateArrow,
                            title = appString(R.string.home_check_for_updates),
                            subtitle = updateSubtitle,
                            badgeText = updateBadge,
                            position = ExpressiveSegmentPosition.TOP,
                            onClick = {
                                when (updateState) {
                                    is UpdateUiState.UpdateAvailable,
                                    is UpdateUiState.Downloading,
                                    is UpdateUiState.ReadyToInstall -> viewModel.openUpdatePrompt()
                                    else -> viewModel.checkForUpdates(silent = false)
                                }
                            }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.CloudUp,
                            title = stringResource(R.string.settings_backup_row_title),
                            subtitle = stringResource(R.string.settings_backup_row_subtitle),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { settingsBackupMode = SettingsBackupMode.BACKUP }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.CloudDown,
                            title = stringResource(R.string.settings_restore_row_title),
                            subtitle = stringResource(R.string.settings_restore_row_subtitle),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { settingsBackupMode = SettingsBackupMode.RESTORE }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.FeedbackStar,
                            title = appString(R.string.home_give_feedback),
                            subtitle = appString(R.string.home_share_thoughts_on_github),
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { onOpenFeedback(GitHubFeedbackType.FEEDBACK) }
                        )
                        val hasPendingCrash = AppLogManager.hasCrashLog(context)
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.Terminal,
                            title = appString(R.string.ui_diagnostics_logs_diagnostics_crash_logs),
                            subtitle = if (hasPendingCrash) {
                                appString(R.string.home_crash_report_available_save_or_share)
                            } else if (bridgeStatus.isAndroidCompanion) {
                                appString(R.string.home_view_once_mode_active_save_logs)
                            } else {
                                appString(R.string.home_save_or_share_app_and_runtime)
                            },
                            badgeText = when {
                                hasPendingCrash -> appString(R.string.home_crash_log)
                                bridgeStatus.isAndroidCompanion -> appString(R.string.ui_full_screen_media_viewer_view_once)
                                else -> null
                            },
                            position = ExpressiveSegmentPosition.MIDDLE,
                            onClick = { showDiagnosticsLogsDialog = true }
                        )
                        ExpressiveSegmentedActionRow(
                            icon = WuppGlyphs.CodeBranch,
                            title = stringResource(R.string.cajuz_profile_upstream),
                            subtitle = "Wupp · hanzalaramz/Wupp",
                            position = ExpressiveSegmentPosition.BOTTOM,
                            onClick = { openCajuzProfileLink(context, "https://github.com/hanzalaramz/Wupp") }
                        )
                    }
                }
            }

            if (!isSearching && selectedCategory == SettingsCategory.ALL) {
                item(key = "cajuz_profile_signature") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = { openCajuzProfileLink(context, "https://instagram.com/icarluz") }) {
                            Text(
                                text = "CajuzWA ${BuildConfig.VERSION_NAME}",
                                color = colors.textSecondary,
                                fontSize = WuppTextSize.BodySmall
                            )
                        }
                    }
                }
            }
        }
    }

    infoDialogContent?.let { (infoTitle, infoBody) ->
        AlertDialog(
            onDismissRequest = { infoDialogContent = null },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = infoTitle,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.Title
                )
            },
            text = {
                Text(
                    text = infoBody,
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.Body,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { infoDialogContent = null }) {
                    Text(stringResource(R.string.ui_whats_app_settings_got_it), color = colors.accentGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    editingAutoDlNetwork?.let { net ->
        val mask = when (net) {
            AutoDownloadNetwork.MOBILE -> stealth.autoDownloadMobileMask
            AutoDownloadNetwork.WIFI -> stealth.autoDownloadWifiMask
            AutoDownloadNetwork.ROAMING -> stealth.autoDownloadRoamingMask
        }
        AutoDownloadNetworkDialog(
            network = net,
            initialMask = mask,
            onDismiss = { editingAutoDlNetwork = null },
            onConfirmMask = { updatedMask ->
                viewModel.setAutoDownloadMask(net, updatedMask)
            }
        )
    }

    if (showGalleryContactsDialog) {
        GalleryVisibilityContactsDialog(
            chats = allChats,
            hiddenJids = stealth.hiddenGalleryJids,
            onToggleHideContact = { jid, hide ->
                viewModel.setChatMediaVisibility(jid, if (hide) false else null)
            },
            onDismiss = { showGalleryContactsDialog = false }
        )
    }

    if (showProfileEditorDialog) {
        ProfileEditorDialog(
            initialProfile = ownProfile,
            onSaveName = { viewModel.saveOwnPushName(it) },
            onSaveAbout = { viewModel.saveOwnAbout(it) },
            onDismiss = {
                showProfileEditorDialog = false
                tabScope.launch { viewModel.fetchOwnProfile().onSuccess { ownProfile = it } }
            }
        )
    }

    if (showAccountPrivacyDialog) {
        WhatsAppAccountPrivacyDialog(
            initialTimerSec = stealth.defaultDisappearingSec,
            onLoadPrivacy = { viewModel.fetchAccountPrivacy() },
            onUpdateCategory = { cat, valStr -> viewModel.setAccountPrivacy(cat, valStr) },
            onUpdateDefaultTimer = { sec -> viewModel.setDefaultDisappearingTimer(sec) },
            onOpenBlockedContacts = { showBlockedContactsDialog = true },
            onDismiss = { showAccountPrivacyDialog = false }
        )
    }

    if (showBlockedContactsDialog) {
        BlockedContactsDialog(
            dmCandidates = allChats,
            onLoadBlocked = { viewModel.fetchBlockedContacts() },
            onSetBlocked = { jid, blk -> viewModel.setContactBlocked(jid, blk) },
            onDismiss = { showBlockedContactsDialog = false }
        )
    }

    if (showStorageUsageDialog) {
        StorageUsageDialog(
            onLoadStats = { viewModel.loadStorageStats() },
            onClearTempCache = { viewModel.clearTempCache() },
            onDismiss = { showStorageUsageDialog = false },
            onLoadDownloadedMediaBytes = { viewModel.downloadedMediaBytes() },
            onDeleteDownloadedMedia = { viewModel.deleteDownloadedMedia() }
        )
    }

    if (showFontSizeDialog) {
        ChatFontSizeDialog(
            currentScale = stealth.chatFontScale,
            onSelectScale = { scale -> viewModel.updateGlobalStealth { c -> c.copy(chatFontScale = scale) } },
            onDismiss = { showFontSizeDialog = false }
        )
    }

    if (showReadPopupScopeDialog) {
        SettingsChoiceDialog(
            title = stringResource(R.string.settings_read_popup_title),
            options = ReadPopupScope.entries.map { it to it.title },
            selected = stealth.readPopupScope,
            onSelect = { choice -> viewModel.updateGlobalStealth { c -> c.copy(readPopupScope = choice) } },
            onDismiss = { showReadPopupScopeDialog = false }
        )
    }

    if (showReadPopupPositionDialog) {
        SettingsChoiceDialog(
            title = stringResource(R.string.settings_read_popup_position_title),
            options = ReadPopupPosition.entries.map { it to it.title },
            selected = stealth.readPopupPosition,
            onSelect = { choice -> viewModel.updateGlobalStealth { c -> c.copy(readPopupPosition = choice) } },
            onDismiss = { showReadPopupPositionDialog = false }
        )
    }

    if (showAntiCallDialog) {
        val colors = LocalWaColors.current
        AlertDialog(
            onDismissRequest = { showAntiCallDialog = false },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = stringResource(R.string.ui_home_anti_call_protection),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AntiCallMode.entries.forEach { mode ->
                        val selected = stealth.antiCallMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .clickable {
                                    viewModel.setAntiCallMode(mode)
                                    showAntiCallDialog = false
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    viewModel.setAntiCallMode(mode)
                                    showAntiCallDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = colors.brightGreen)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.title,
                                    color = colors.textPrimary,
                                    fontSize = WuppTextSize.Body,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Text(
                                    text = mode.subtitle,
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Label,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAntiCallDialog = false }) {
                    Text(stringResource(R.string.common_close), color = colors.brightGreen)
                }
            }
        )
    }

    if (showCompanionScopeDialog) {
        CompanionScopeInfoDialog(onDismiss = { showCompanionScopeDialog = false })
    }

    if (showDiagnosticsLogsDialog) {
        DiagnosticsLogsDialog(
            onDismiss = { showDiagnosticsLogsDialog = false }
        )
    }

    pendingExperimental?.let { (key, name, proceed) ->
        com.wa.beastclient.ui.components.ExperimentalFeatureDialog(
            featureName = name,
            onContinue = {
                com.wa.beastclient.ui.components.ExperimentalFeatures.markSeen(context, key)
                pendingExperimental = null
                proceed()
            },
            onCancel = { pendingExperimental = null }
        )
    }

    pendingViewOnceModeToggle?.let { enableViewOnce ->
        AlertDialog(
            onDismissRequest = { pendingViewOnceModeToggle = null },
            containerColor = colors.elevatedBar,
            title = {
                Text(
                    text = if (enableViewOnce) appString(R.string.home_enable_view_once_media) else appString(R.string.home_turn_off_view_once_media),
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (enableViewOnce) {
                        appString(R.string.home_to_receive_and_save_view_once) +
                            appString(R.string.home_wupp_will_sign_out_this_session_2) +
                            appString(R.string.home_re_linking_uses_qr_code_only) +
                            appString(R.string.home_your_local_chats_and_saved_media) +
                            appString(R.string.home_experimental_linking_as_android_can_carry)
                    } else {
                        appString(R.string.home_turning_off_view_once_media_switches) +
                            appString(R.string.home_wupp_will_sign_out_this_session) +
                            appString(R.string.home_both_qr_code_and_phone_number)
                    },
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingViewOnceModeToggle = null
                        viewModel.relinkForViewOnceMode(enableViewOnce)
                    }
                ) {
                    Text(
                        text = if (enableViewOnce) appString(R.string.home_re_link_as_android) else appString(R.string.home_re_link_as_standard),
                        color = colors.brightGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingViewOnceModeToggle = null }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    settingsBackupMode?.let { backupMode ->
        SettingsBackupDialog(
            mode = backupMode,
            // bridgeStatus.ownJid is empty while logged out, so fall back to the account's stored JID.
            ownJid = bridgeStatus.ownJid.ifBlank {
                accounts.firstOrNull { it.id == activeAccountId }?.ownJid.orEmpty()
            },
            onDismiss = { settingsBackupMode = null },
            onLanguageChanged = {
                settingsBackupMode = null
                context.findFragmentActivity()?.recreate()
            }
        )
    }

    if (showAccountSwitcherSheet) {
        AccountSwitcherSheet(
            accounts = accounts,
            activeAccountId = activeAccountId,
            isSwitching = isSwitchingAccount,
            onSelectAccount = { viewModel.switchAccount(it) },
            onAddAccount = { viewModel.addAndSwitchAccount(it) },
            onRenameAccount = { id, label -> viewModel.renameAccount(id, label) },
            onRemoveAccount = { viewModel.removeInactiveAccount(it) },
            onDismiss = { showAccountSwitcherSheet = false }
        )
    }

    if (showEmojiStyleDialog) {
        com.wa.beastclient.ui.components.EmojiStyleDialog(
            selectedKey = stealth.emojiStyle,
            onSelect = { key -> viewModel.updateGlobalStealth { c -> c.copy(emojiStyle = key) } },
            onDismiss = { showEmojiStyleDialog = false }
        )
    }
    if (showHomeWallpaperDialog) {
        com.wa.beastclient.ui.components.HomeWallpaperDialog(
            currentUri = stealth.homeWallpaperUri,
            dim = stealth.homeWallpaperDim,
            blurDp = stealth.homeWallpaperBlur,
            onPick = { viewModel.importHomeWallpaperFromUri(it) },
            onRemove = { viewModel.clearHomeWallpaper() },
            onDimChange = { viewModel.setHomeWallpaperDim(it) },
            onBlurChange = { viewModel.setHomeWallpaperBlur(it) },
            onDismiss = { showHomeWallpaperDialog = false }
        )
    }

    if (showWallpaperDialog) {
        WallpaperPickerDialog(
            currentUri = stealth.chatWallpaperUri,
            currentDim = stealth.chatWallpaperDim,
            showDoodleOnPresets = stealth.chatWallpaperShowDoodle,
            currentScale = stealth.chatWallpaperScale,
            currentOffsetX = stealth.chatWallpaperOffsetX,
            currentOffsetY = stealth.chatWallpaperOffsetY,
            onSelectUri = { viewModel.setChatWallpaper(it) },
            onPickCustomImage = { viewModel.importChatWallpaperFromUri(it) },
            onDimChange = { viewModel.setChatWallpaperDim(it) },
            onToggleDoodle = { viewModel.setChatWallpaperShowDoodle(it) },
            onPositionChange = { scale, ox, oy -> viewModel.setChatWallpaperPosition(scale, ox, oy) },
            onDismiss = { showWallpaperDialog = false }
        )
    }

    if (showReactionDialog) {
        ReactionEmojiCustomizerDialog(
            currentEmojis = stealth.quickReactionEmojis,
            onSave = { viewModel.setQuickReactionEmojis(it) },
            onReset = { viewModel.resetQuickReactionEmojis() },
            onDismiss = { showReactionDialog = false }
        )
    }

    if (showAppLockDialog) {
        AppLockConfigDialog(
            config = appLockConfig,
            onDismiss = { showAppLockDialog = false }
        )
    }

    if (showLanguageDialog) {
        AppLanguageDialog(
            currentLanguage = stealth.appLanguage,
            onSelectLanguage = { chosen ->
                val changed = chosen != stealth.appLanguage
                viewModel.setAppLanguage(chosen)
                if (changed) {
                    context.findFragmentActivity()?.recreate()
                }
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showClockFormatDialog) {
        val colors = LocalWaColors.current
        AlertDialog(
            onDismissRequest = { showClockFormatDialog = false },
            containerColor = colors.elevatedBar,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textPrimary,
            title = {
                Text(
                    text = stringResource(R.string.ui_home_time_format),
                    fontWeight = FontWeight.Bold,
                    fontSize = WuppTextSize.TitleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WuppClockFormat.entries.forEach { option ->
                        val selected = option == stealth.clockFormat
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WuppRadius.Medium))
                                .background(if (selected) colors.pillActiveBg else Color.Transparent)
                                .clickable {
                                    viewModel.updateGlobalStealth { c -> c.copy(clockFormat = option) }
                                    showClockFormatDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.label,
                                    color = if (selected) colors.pillActiveText else colors.textPrimary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    fontSize = WuppTextSize.BodyLarge
                                )
                                Text(
                                    text = option.subtitle,
                                    color = colors.textSecondary,
                                    fontSize = WuppTextSize.Label
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = appString(R.string.home_appearance_selected),
                                    tint = colors.accentGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showClockFormatDialog = false }) {
                    Text(stringResource(R.string.common_close), color = colors.accentGreen)
                }
            }
        )
    }

    if (showHideNotifGuide) {
        val colors = LocalWaColors.current
        AlertDialog(
            onDismissRequest = { showHideNotifGuide = false },
            containerColor = colors.elevatedBar,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsOff,
                        contentDescription = null,
                        tint = colors.accentGreen,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.ui_home_hide_constant_banner),
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = WuppTextSize.TitleLarge
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.ui_home_android_requires_a_background_service),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.Body,
                        lineHeight = 19.sp
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .background(colors.appSurface)
                            .border(0.8.dp, colors.accentGreen.copy(alpha = 0.35f), RoundedCornerShape(WuppRadius.Medium))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ui_home_on_the_next_screen_1),
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.ui_home_switch_show_notifications_off_at),
                            color = colors.accentGreen,
                            fontSize = WuppTextSize.BodySmall,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 18.sp
                        )
                    }
                    Text(
                        text = stringResource(R.string.ui_home_real_time_sync_stays_100),
                        color = colors.textSecondary,
                        fontSize = WuppTextSize.BodySmall,
                        lineHeight = 18.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showHideNotifGuide = false
                        WaRealtimeService.openNotificationChannelSettings(
                            context = context,
                            channelId = WaRealtimeService.CHANNEL_ID
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accentGreen,
                        contentColor = colors.accentGreen.contrastingContentColor()
                    )
                ) {
                    Text(stringResource(R.string.ui_home_open_setting), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showHideNotifGuide = false }) {
                    Text(stringResource(R.string.common_cancel), color = colors.textSecondary)
                }
            }
        )
    }

    if (showCallingSetupDialog) {
        CallingSetupDialog(
            ownJid = bridgeStatus.ownJid,
            stealth = stealth,
            onDismiss = { showCallingSetupDialog = false }
        )
    }
}

@Composable
private fun NewChatPickerDialog(
    ownJid: String = "",
    chats: List<ChatEntity>,
    contacts: List<ContactEntity>,
    onDismiss: () -> Unit,
    onSelectChat: (String) -> Unit,
    onOpenLinkedDevices: () -> Unit,
    onFindUsername: (String) -> Unit = {}
) {
    val colors = LocalWaColors.current
    val pickerContext = LocalContext.current
    var query by remember { mutableStateOf("") }
    val selfChatJid = remember(ownJid) { StealthMatrixManager.canonicalSelfChatJid(ownJid) }
    val selfChatEntry = remember(selfChatJid, ownJid, chats, contacts) {
        if (selfChatJid.isBlank()) null
        else {
            val existingChat = chats.firstOrNull { StealthMatrixManager.isSelfChatJid(it.jid, ownJid) }
            val existingContact = contacts.firstOrNull { StealthMatrixManager.isSelfChatJid(it.jid, ownJid) }
            val resolvedName = existingChat?.name?.takeIf { it.isNotBlank() }
                ?: existingContact?.name?.takeIf { it.isNotBlank() }
                ?: "+${selfChatJid.substringBefore("@")}"
            val formattedTitle = if (resolvedName.contains("(You)", ignoreCase = true)) {
                resolvedName
            } else {
                "$resolvedName (You)"
            }
            ChatEntity(
                jid = existingChat?.jid?.takeIf { it.isNotBlank() } ?: selfChatJid,
                name = formattedTitle,
                avatarPath = existingChat?.avatarPath?.takeIf { it.isNotBlank() } ?: existingContact?.avatarPath,
                aboutText = appString(R.string.home_message_yourself)
            )
        }
    }
    // One entry per person (hidden-number and phone records joined). With no search, only people
    // the user knows are offered; strangers from groups show up only when searched.
    val mergedContacts = remember(chats, contacts, ownJid) {
        ContactDirectory.build(
            contacts = contacts,
            chats = chats,
            ownJid = ownJid,
            lidToPn = HashMap(WaRealtimeService.persistedLidToPn)
        ).sortedWith(contactPickerOrder)
    }
    val digitsQuery = remember(query) { query.filter { it.isDigit() } }
    val filtered = remember(mergedContacts, query) {
        val q = query.trim().lowercase()
        val qDigits = q.filter { it.isDigit() }
        val matches = if (q.isEmpty()) mergedContacts.filter { it.isKnown }
        else mergedContacts.filter { it.matchesPickerQuery(q, qDigits) }
        matches.take(60).map { it.toPickerChat() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = { Text(stringResource(R.string.ui_home_select_contact), color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.ui_in_app_contact_picker_search_name_or_number)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val showSelfEntry = remember(selfChatEntry, query) {
                    val entry = selfChatEntry ?: return@remember false
                    val q = query.trim().lowercase()
                    q.isEmpty() ||
                        "message yourself".contains(q) ||
                        "you".contains(q) ||
                        entry.name.lowercase().contains(q) ||
                        entry.jid.lowercase().contains(q)
                }
                LazyColumn(modifier = Modifier.height(260.dp)) {
                    item(key = "new_contact_qr_row") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val insertIntent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                                        type = ContactsContract.RawContacts.CONTENT_TYPE
                                    }
                                    runCatching { pickerContext.startActivity(insertIntent) }.onFailure {
                                        Toast.makeText(pickerContext, appString(R.string.chat_no_contacts_app_available), Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(colors.accentGreen),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PersonAdd,
                                    contentDescription = appString(R.string.ui_home_new_contact),
                                    tint = colors.accentGreen.contrastingContentColor(),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.ui_home_new_contact),
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    // Find someone by their WhatsApp @username (#98).
                    item(key = "find_username_row") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onFindUsername(if (query.trim().startsWith("@")) query.trim() else "")
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(colors.accentGreen.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AlternateEmail,
                                    contentDescription = null,
                                    tint = colors.accentGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.username_find_title),
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (showSelfEntry && selfChatEntry != null) {
                        item(key = "self_${selfChatEntry.jid}") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectChat(selfChatEntry.jid) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ContactAvatar(
                                    jid = selfChatEntry.jid,
                                    avatarPath = selfChatEntry.avatarPath,
                                    isGroup = false,
                                    size = 36.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = selfChatEntry.name,
                                        color = colors.accentGreen,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = selfChatEntry.aboutText,
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.Label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (digitsQuery.length >= 6 &&
                        !StealthMatrixManager.isSelfChatJid("$digitsQuery@s.whatsapp.net", ownJid) &&
                        filtered.none { it.jid.substringBefore("@") == digitsQuery }
                    ) {
                        val directJid = "$digitsQuery@s.whatsapp.net"
                        item(key = "direct_$directJid") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectChat(directJid) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(colors.accentGreen.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ChatBubbleOutline,
                                        contentDescription = null,
                                        tint = colors.accentGreen,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = appString(R.string.home_start_chat_with, digitsQuery),
                                    color = colors.accentGreen,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    items(filtered, key = { it.jid }) { c ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectChat(c.jid) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ContactAvatar(
                                jid = c.jid,
                                avatarPath = c.avatarPath,
                                isGroup = false,
                                size = 36.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = c.name.ifBlank { c.jid.substringBefore("@") },
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (c.aboutText.isNotBlank()) {
                                    Text(
                                        text = c.aboutText,
                                        color = colors.textSecondary,
                                        fontSize = WuppTextSize.Label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenLinkedDevices) {
                Text(stringResource(R.string.ui_home_linked_devices), color = colors.accentGreen)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
        }
    )
}

@Composable
private fun LinkCompanionDialog(
    bridgeStatus: com.wa.beastclient.core.service.BridgeStatus,
    onDismiss: () -> Unit,
    onPairPhone: (String, (String) -> Unit) -> Unit,
    onReconnect: () -> Unit
) {
    val colors = LocalWaColors.current
    val mono = LocalWaMonoFamily.current
    var phoneInput by remember { mutableStateOf("") }
    var generatedCode by remember(bridgeStatus.latestPairCode) { mutableStateOf(bridgeStatus.latestPairCode) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.cajuz_brand_mark),
                    contentDescription = stringResource(R.string.app_name),
                    modifier = Modifier.size(28.dp)
                )
                Text(stringResource(R.string.ui_home_link_companion_device), color = colors.textPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = appString(R.string.home_engine, bridgeStatus.connectionState) +
                        if (bridgeStatus.ownJid.isNotBlank()) " (${bridgeStatus.ownJid})" else "",
                    color = colors.accentGreen,
                    fontFamily = mono,
                    fontSize = WuppTextSize.Label
                )
                Text(
                    text = stringResource(R.string.ui_home_enter_your_full_phone_number),
                    color = colors.textSecondary,
                    fontSize = WuppTextSize.BodySmall
                )
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it },
                    label = { Text(stringResource(R.string.link_mode_phone)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!generatedCode.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.pillActiveBg, RoundedCornerShape(WuppRadius.Medium))
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = appString(R.string.home_pair_code, generatedCode),
                            fontFamily = mono,
                            fontSize = WuppTextSize.TitleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.pillActiveText
                        )
                    }
                }
                if (!bridgeStatus.latestQrCode.isNullOrBlank()) {
                    Text(
                        text = appString(R.string.home_qr_token_ready, bridgeStatus.latestQrCode.take(28)),
                        fontFamily = mono,
                        fontSize = WuppTextSize.Caption,
                        color = colors.textSecondary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onPairPhone(phoneInput) { generatedCode = it } },
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
            ) {
                Text(stringResource(R.string.ui_home_get_pair_code), color = colors.accentGreen.contrastingContentColor())
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onReconnect) { Text(stringResource(R.string.ui_home_reconnect)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
            }
        }
    )
}

@Composable
private fun VaultMediaPreviewDialog(
    title: String,
    subtitle: String,
    localPath: String?,
    onDismiss: () -> Unit,
    onExport: () -> Unit
) {
    val colors = LocalWaColors.current
    val bmp = remember(localPath) {
        localPath?.let { path ->
            File(path).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath)?.asImageBitmap() }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = { Text(title, color = colors.textPrimary, fontSize = WuppTextSize.Title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                    )
                }
                if (subtitle.isNotBlank()) {
                    Text(subtitle, color = colors.textSecondary, fontSize = WuppTextSize.BodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onExport,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accentGreen)
            ) {
                Text(stringResource(R.string.ui_media_vault_save_to_gallery), color = colors.accentGreen.contrastingContentColor())
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) }
        }
    )
}

fun formatFullDateTime(
    epochMs: Long,
    use24Hour: Boolean = StealthMatrixManager.defaultUse24Hour()
): String {
    if (epochMs <= 0L) return ""
    val pattern = if (use24Hour) "MMM d · HH:mm" else "MMM d · h:mm a"
    return com.wa.beastclient.core.i18n.DateFormatCache.format(pattern, epochMs)
}

internal enum class TopBarStatusTone {
    LIVE,
    SYNCING,
    OFFLINE,
    IDLE
}

internal data class TopBarConnectionBadge(
    val label: String,
    val tone: TopBarStatusTone
)

internal fun resolveTopBarConnectionBadge(
    connectionState: String,
    offlineMode: Boolean
): TopBarConnectionBadge {
    if (offlineMode || connectionState == "OFFLINE_PAUSED") {
        return TopBarConnectionBadge(label = appString(R.string.home_offline), tone = TopBarStatusTone.OFFLINE)
    }
    return when (connectionState) {
        "CONNECTED" -> TopBarConnectionBadge(label = appString(R.string.home_live), tone = TopBarStatusTone.LIVE)
        "SYNCING" -> TopBarConnectionBadge(label = appString(R.string.home_syncing), tone = TopBarStatusTone.SYNCING)
        "CONNECTING", "PAIRING" -> TopBarConnectionBadge(label = appString(R.string.home_linking), tone = TopBarStatusTone.SYNCING)
        else -> TopBarConnectionBadge(label = appString(R.string.home_idle), tone = TopBarStatusTone.IDLE)
    }
}

/** A small dialog with one radio choice per option, same look as the anti-call mode picker. */
@Composable
private fun <T> SettingsChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        title = {
            Text(text = title, color = colors.textPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { (value, label) ->
                    val isSelected = value == selected
                    val choose = {
                        onSelect(value)
                        onDismiss()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WuppRadius.Medium))
                            .clickable { choose() }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { choose() },
                            colors = RadioButtonDefaults.colors(selectedColor = colors.brightGreen)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = label,
                            color = colors.textPrimary,
                            fontSize = WuppTextSize.Body,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close), color = colors.brightGreen)
            }
        }
    )
}

/**
 * Title for a chat row. Unsaved people whose name is just their number show it formatted for
 * their country ("+91 98765 43210") instead of a raw run of digits (#395).
 */
/** Who "you" are, so the Home list can show your own chat as "Name (You)" like WhatsApp. */
internal data class SelfChatIdentity(val ownJid: String = "", val ownLid: String = "", val pushName: String = "") {
    fun isSelfChat(jid: String): Boolean =
        StealthMatrixManager.isSelfChatJid(jid, ownJid) ||
            (ownLid.isNotBlank() && StealthMatrixManager.isSelfChatJid(jid, ownLid))
}

internal val LocalSelfChatIdentity = androidx.compose.runtime.compositionLocalOf { SelfChatIdentity() }

/** "Hanzala (You)". Uses your WhatsApp name when Wupp knows it, else the chat's own title. */
internal fun selfChatTitle(chat: ChatEntity, self: SelfChatIdentity): String {
    val suffix = appString(R.string.home_self_chat_title, "").trim()
    val base = self.pushName.trim().ifBlank { chatListTitle(chat) }
        .removeSuffix("(You)").let { if (suffix.isNotBlank()) it.removeSuffix(suffix) else it }.trim()
    return appString(R.string.home_self_chat_title, base)
}

/**
 * Messages to yourself never get a read receipt, so WhatsApp shows them as read once sent.
 * Still-sending messages keep their clock.
 */
internal fun selfChatTickStatus(status: String): String =
    if (com.wa.beastclient.data.db.WaDao.deliveryRank(status) >= 1) "READ" else status

internal fun chatListTitle(chat: ChatEntity): String {
    val raw = chat.name.ifBlank { chat.jid.substringBefore("@") }
    if (chat.isGroup || chat.jid.endsWith("@lid")) return raw
    val looksLikeNumber = raw.isNotEmpty() && raw.all { it.isDigit() || it == '+' || it == ' ' || it == '-' }
    if (!looksLikeNumber) return raw
    return com.wa.beastclient.domain.contacts.DeviceContactFallbackResolver
        .formatIntlPhoneCompact(raw)
        .ifBlank { raw }
}

/** Saved contacts first, then people with a chat, then named before bare numbers, then by name. */
private val contactPickerOrder: Comparator<DirectoryPerson> =
    compareByDescending<DirectoryPerson> { it.isSaved }
        .thenByDescending { it.hasChat }
        .thenBy { ContactDirectory.looksLikeNumber(it.name) }
        .thenBy { it.displayName.lowercase() }

/** [query] is already trimmed and lowercased; [queryDigits] holds its digits. */
private fun DirectoryPerson.matchesPickerQuery(query: String, queryDigits: String): Boolean =
    displayName.lowercase().contains(query) ||
        jid.lowercase().contains(query) ||
        (queryDigits.length >= 3 && (
            phone.filter { it.isDigit() }.contains(queryDigits) ||
                jid.substringBefore("@").contains(queryDigits)
            ))

/** Row model for the pickers, which draw chat rows. */
private fun DirectoryPerson.toPickerChat(): ChatEntity = ChatEntity(
    jid = jid,
    name = displayName,
    avatarPath = avatarPath,
    aboutText = aboutText,
    isFavorite = isSaved,
    lastMessageTimestamp = lastMessageTimestamp
)

