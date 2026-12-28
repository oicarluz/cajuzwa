package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.StatusEntity
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Offline fixtures only: real layout, no credentials, network or media decoder required. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class CajuzFeedScreenshotTest(private val dark: Boolean) {
    @get:Rule val composeRule = createComposeRule()
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun modes(): List<Array<Any>> = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
    }
    @Test fun fullWidthFeedMediaAndDetailActions() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        val now = System.currentTimeMillis()
        val story = FeedPost.Story(StatusEntity(id = "daily", senderJid = "fixture@s.whatsapp.net",
            senderName = "Marina Campos", timestamp = now, msgType = "VIDEO", mimeType = "video/mp4",
            caption = "Um dia de viagem"), null)
        val channel = ChatEntity("456@newsletter", "Notícias")
        val post = FeedPost.Channel(MessageEntity("channel-post", channel.jid, channel.jid,
            timestamp = now - 60_000, body = "Novidades da cidade", msgType = "VIDEO", mimeType = "video/mp4",
            mediaWidth = 1080, mediaHeight = 1080), channel)
        val opened = mutableListOf<String>()
        var directoryOpens = 0
        var socialOpens = 0
        composeRule.setContent {
            WuppTheme(themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                assetManager = LocalContext.current.assets) {
                Box(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface)) {
                    CajuzUpdatesFeed(posts = listOf(story, post), listState = rememberLazyListState(),
                        bottomPadding = 72.dp, ready = true, failed = false, ownJid = "me",
                        hideAvatars = false, hideChannels = false, playbackAllowed = false,
                        storiesStrip = {
                            CajuzFeedStatusStrip(listOf(story.status), emptyList(), emptyList(), emptySet(),
                                emptyMap(), "me", false, onOpen = { opened += "status:${it.id}" }, onAdd = {})
                        },
                        onOpenDirectory = { directoryOpens++ }, onOpenSocial = { socialOpens++ }, onOpenChannel = { opened += it.key })
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cajuz-feed-status-strip").assertExists()
        composeRule.onNodeWithTag("carluz-feed-status:daily").assertDoesNotExist()
        val media = composeRule.onNodeWithTag("carluz-feed-media-channel:456@newsletter:channel-post", useUnmergedTree = true).getBoundsInRoot()
        val list = composeRule.onNodeWithTag("carluz-feed-list", useUnmergedTree = true).getBoundsInRoot()
        assertTrue(kotlin.math.abs((media.right - media.left - (list.right - list.left)).value) < 1f)
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_feed_${if (dark) "dark" else "light"}.png")
        composeRule.onNodeWithTag("feed-more").performClick()
        composeRule.onNodeWithTag("feed-channel-directory").performClick()
        assertEquals(1, directoryOpens)
        composeRule.onNodeWithTag("feed-social").performClick()
        assertEquals(1, socialOpens)
        composeRule.onNodeWithTag("feed-more").performClick()
        composeRule.onNodeWithTag("feed-media-settings").performClick()
        composeRule.onNodeWithText("Mídias do Feed").assertExists()
        composeRule.onNodeWithText("Baixar mídias automaticamente").assertExists()
        composeRule.onNodeWithText("Reproduzir vídeos automaticamente").assertExists()
        val context = RuntimeEnvironment.getApplication()
        val settings = com.wa.beastclient.domain.appearance.FeedMediaSettings
        val original = settings.read(context)
        // Toggle the autoplay switch (second visible switch) and verify durable settings.
        composeRule.onAllNodes(isToggleable())[1].performClick()
        composeRule.runOnIdle { assertEquals(!original.autoplay, settings.read(context).autoplay) }
        composeRule.onAllNodes(isToggleable())[1].performClick()
        composeRule.runOnIdle { assertEquals(original, settings.read(context)) }
        composeRule.onNodeWithText("Concluir").performClick()
        composeRule.onNodeWithText("Marina Campos").performClick()
        assertEquals(listOf(story.key), opened)
    }

    @Test fun linkAndReactionInteractWithoutOpeningChannel() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        val url = "https://example.com/agenda"
        val channel = ChatEntity("456@newsletter", "Notícias")
        val post = FeedPost.Channel(MessageEntity("post", channel.jid, channel.jid, timestamp=System.currentTimeMillis(),
            body=url, newsletterServerId="15"), channel)
        val uriCalls = mutableListOf<String>()
        val reactions = mutableListOf<Pair<String,String>>()
        val mine = MutableStateFlow<String?>(null)
        var opened = 0
        composeRule.setContent {
            WuppTheme(themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                assetManager = LocalContext.current.assets) {
                CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) { uriCalls += uri }
                }) {
                    CajuzUpdatesFeed(posts=listOf(post), listState=rememberLazyListState(), bottomPadding=72.dp,
                        ready=true, failed=false, ownJid="me", hideAvatars=false, hideChannels=false, playbackAllowed=false,
                        observeMyReaction={mine}, onOpenChannel={opened++},
                        onReact={row, emoji, done ->
                            reactions += row.message.id to emoji
                            mine.value = emoji.takeIf { it.isNotBlank() && it != mine.value }
                            done(true)
                        })
                }
            }
        }
        val caption = composeRule.onNodeWithTag("feed-caption-${post.key}", useUnmergedTree=true)
        val layouts = mutableListOf<TextLayoutResult>()
        caption.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val linkPoint = layouts.single().getBoundingBox(5).center
        caption.performTouchInput { click(linkPoint) }
        composeRule.runOnIdle { assertEquals(listOf(url),uriCalls); assertEquals(0,opened) }
        composeRule.onNodeWithTag("feed-react-${post.key}").performClick()
        composeRule.onNodeWithTag("feed-emoji-👍").performClick()
        composeRule.runOnIdle { assertEquals(listOf("post" to "👍"),reactions); assertEquals(0,opened) }
        composeRule.onNodeWithTag("feed-react-${post.key}").performClick()
        composeRule.onNodeWithText("Remover reação").performClick()
        composeRule.runOnIdle { assertEquals(listOf("post" to "👍","post" to ""),reactions); assertEquals(0,opened) }
    }

    @Test fun conversationSwipeOpensAndReturnsFromFeedWithoutExtraTab() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        composeRule.setContent {
            WuppTheme(themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                assetManager = LocalContext.current.assets) {
                var page by remember { mutableIntStateOf(0) }
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxSize().testTag("conversation-swipe-body")
                        .swipeHomeSections(true) { step ->
                            conversationFeedSwipeTarget(page, step, ConversationDestination.Inbox)?.let { page = it }
                        }) { Text(if (page == 0) "Conversas" else "Feed") }
                    Text("Navegação: ${conversationModuleTab(page)}")
                }
            }
        }
        composeRule.onNodeWithText("Conversas").assertExists()
        composeRule.onNodeWithTag("conversation-swipe-body").performTouchInput { swipeRight(startX = width * 0.2f, endX = width * 0.8f) }
        composeRule.onNodeWithText("Feed").assertExists()
        composeRule.onNodeWithText("Navegação: 0").assertExists()
        composeRule.onNodeWithTag("conversation-swipe-body").performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.2f) }
        composeRule.onNodeWithText("Conversas").assertExists()
    }
}
