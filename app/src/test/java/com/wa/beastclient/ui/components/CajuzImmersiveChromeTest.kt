package com.wa.beastclient.ui.components

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp")
class CajuzImmersiveChromeTest {
    @get:Rule val ui = createComposeRule()

    @Test fun masksStayAtTheirHorizontalEdges() {
        val t = cajuzImmersiveMask(true)
        val b = cajuzImmersiveMask(false)
        assertEquals(0f to 1f, t.first())
        assertEquals(1f to 0f, t.last())
        assertEquals(0f to 0f, b.first())
        assertEquals(1f to 1f, b.last())
        assertTrue(t.zipWithNext().all { (a,c) -> a.first < c.first && a.second >= c.second })
        assertTrue(b.zipWithNext().all { (a,c) -> a.first < c.first && a.second <= c.second })
    }

    @Test fun flairIsAccentAwareButPredominantlyNeutral() {
        val neutral = Color(0xfff9f9f9)
        val green = cajuzImmersiveTint(neutral, Color.Green)
        val blue = cajuzImmersiveTint(neutral, Color.Blue)
        assertTrue(green.green > green.blue)
        assertTrue(blue.blue > blue.green)
        assertTrue(green.red > .85f && blue.red > .85f)
    }

    @Test fun scrollStartsBelowPinnedControlsButCanTravelUnderThem() {
        ui.setContent {
            WuppTheme(themeMode=WuppThemeMode.LIGHT,assetManager=LocalContext.current.assets) {
                CompositionLocalProvider(LocalCajuzScrollTop provides 52.dp) {
                    CajuzPinnedChrome(fixed = {
                        Box(Modifier.fillMaxWidth().height(44.dp).testTag("pinned-filter")) { Text("Filtro") }
                    }, body = {
                        LazyColumn(
                            Modifier.fillMaxSize().testTag("immersive-list"),
                            state=rememberLazyListState(),
                            contentPadding = PaddingValues(top=LocalCajuzScrollTop.current)
                        ) {
                            items(25) { index ->
                                Box(Modifier.fillMaxWidth().height(42.dp).testTag("row-$index")) { Text("$index") }
                            }
                        }
                    })
                }
            }
        }
        ui.waitForIdle()
        val list=ui.onNodeWithTag("immersive-list")
        val filter=ui.onNodeWithTag("pinned-filter")
        val start=ui.onNodeWithTag("row-0").fetchSemanticsNode().boundsInRoot.top
        val fixedBottom=filter.fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(start >= fixedBottom - 2f)
        list.performScrollToIndex(6)
        ui.waitForIdle()
        val listTop=list.fetchSemanticsNode().boundsInRoot.top
        assertTrue(listTop < filter.fetchSemanticsNode().boundsInRoot.top)
        // The scrolling viewport, unlike an outer top padding, includes all of the header region.
        assertEquals(fixedBottom,filter.fetchSemanticsNode().boundsInRoot.bottom,1f)
    }
}
