package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
        composeRule.setContent {
            WuppTheme(themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                assetManager = LocalContext.current.assets) {
                Box(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface)) {
                    CajuzUpdatesFeed(posts = listOf(story, post), listState = rememberLazyListState(),
                        bottomPadding = 72.dp, ready = true, failed = false, ownJid = "me",
                        hideAvatars = false, hideChannels = false, playbackAllowed = false,
                        onOpenStatus = { opened += it.key }, onOpenChannel = { opened += it.key })
                }
            }
        }
        composeRule.waitForIdle()
        val media = composeRule.onNodeWithTag("carluz-feed-media-status:daily", useUnmergedTree = true).getBoundsInRoot()
        val list = composeRule.onNodeWithTag("carluz-feed-list", useUnmergedTree = true).getBoundsInRoot()
        assertTrue(kotlin.math.abs((media.right - media.left - (list.right - list.left)).value) < 1f)
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_feed_${if (dark) "dark" else "light"}.png")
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
        composeRule.onNodeWithTag("carluz-feed-status:daily").performClick()
        assertEquals(listOf(story.key), opened)
    }
}
