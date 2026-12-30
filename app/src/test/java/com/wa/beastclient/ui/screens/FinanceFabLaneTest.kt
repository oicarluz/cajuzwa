package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.ui.components.cajuzFabInset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class,qualifiers="pt-rBR-w411dp-h860dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FinanceFabLaneTest {
    @get:Rule val ui=createComposeRule()
    @Test fun listFillsViewportAndLastRowScrollsAboveFloatingButton(){
        ui.setContent { MaterialTheme {Surface(Modifier.fillMaxSize()){
            Box(Modifier.fillMaxSize().testTag("finance-scroll-container")){
                FinanceScrollableBody(rememberLazyListState(),64.dp,true,Modifier.fillMaxSize()){
                    items(20){index->Surface(color=MaterialTheme.colorScheme.surfaceContainer,
                        modifier=Modifier.fillMaxWidth().height(76.dp).testTag("finance-fixture-row-$index")){
                        Text("Conta fictícia $index",Modifier.padding(12.dp))
                    }}
                }
                Box(Modifier.align(Alignment.BottomEnd).cajuzFabInset(64.dp)){FinanceLaunchFab(true){}}
            }
        }} }
        val viewport=ui.onNodeWithTag("finance-scroll-body").fetchSemanticsNode().boundsInRoot
        val container=ui.onNodeWithTag("finance-scroll-container").fetchSemanticsNode().boundsInRoot
        assertEquals(container.bottom,viewport.bottom,1f)
        ui.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_finance_fab_overlay.png")
        ui.onNodeWithTag("finance-scroll-body").performScrollToIndex(19)
        val last=ui.onNodeWithTag("finance-fixture-row-19").fetchSemanticsNode().boundsInRoot
        val fab=ui.onNodeWithTag("finance-launch-fab").fetchSemanticsNode().boundsInRoot
        assertTrue(last.bottom<=fab.top)
        ui.onNodeWithTag("finance-fixture-row-19").assertIsDisplayed()
    }
}
