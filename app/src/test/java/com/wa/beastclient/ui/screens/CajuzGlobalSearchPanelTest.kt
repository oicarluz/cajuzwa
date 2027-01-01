package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.core.i18n.AppStrings
import com.wa.beastclient.domain.appearance.*
import com.wa.beastclient.ui.components.WuppGlassNavBar
import com.wa.beastclient.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],application=Application::class,qualifiers="pt-rBR-w411dp-h860dp-xxhdpi")
class CajuzGlobalSearchPanelTest(private val dark:Boolean,private val largeFont:Boolean) {
    @get:Rule val ui=createComposeRule()
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name="dark={0}_large={1}")
        fun modes():List<Array<Any>> = listOf(arrayOf<Any>(false,false),arrayOf<Any>(true,false),arrayOf<Any>(false,true))
    }
    private val mode get()=if(largeFont)"large_font" else if(dark)"dark" else "light"
    @Test fun globalActionIsIndependentOfPagerAndOpensExactTarget() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        if(largeFont)RuntimeEnvironment.setFontScale(1.3f)
        var opened by mutableStateOf(false)
        var query by mutableStateOf("")
        var route:GlobalSearchTarget?=null
        var selectedTab by mutableIntStateOf(0)
        val note=GlobalSearchTarget(GlobalSearchModule.NOTES,"note-1","note","owner")
        ui.setContent {
            WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                accentColor=WuppAccentColor.EMERALD,useSystemFont=true,assetManager=LocalContext.current.assets) {
                Surface(Modifier.fillMaxSize()) {
                    Column {
                        Spacer(Modifier.weight(1f))
                        WuppGlassNavBar(currentTab=selectedTab,unreadChatsCount=2,onSelectTab={selectedTab=it},
                            pagerTabOrder=listOf(0,CAJUZ_AGENDA_TAB_ID,CAJUZ_NOTES_TAB_ID,CAJUZ_FINANCE_TAB_ID),
                            activeLabelOnly=true,includeProfile=false,reducedMotion=true,
                            trailingActionIcon=Icons.Rounded.Search,trailingActionDescription="Busca global",
                            onTrailingActionClick={opened=true})
                        if(opened)CajuzGlobalSearchPanel("",1L,query,{query=it},
                            listOf(GlobalSearchHit(note,"Reunião de projeto","Nota de teste")),
                            canUnlock=false,isUnlocked=false,onUnlock={},onDismiss={opened=false},
                            onOpen={route=it;opened=false})
                    }
                }
            }
        }
        ui.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_global_search_nav_${mode}.png")
        ui.onNodeWithTag("global-search-button").performClick()
        ui.onNodeWithText("Pesquisar").assertExists()
        ui.onNodeWithTag("global-search-screen").assertExists()
        ui.onNodeWithTag("cajuz-expanded-sheet").assertDoesNotExist()
        ui.onNodeWithTag("global-search-input").performClick().performTextInput("reuniao")
        ui.waitUntil(10000){ui.onAllNodesWithText("Reunião de projeto").fetchSemanticsNodes().isNotEmpty()}
        ui.onNodeWithTag("global-search-screen").captureRoboImage("build/outputs/roborazzi/cajuz_global_search_panel_${mode}.png")
        ui.onNodeWithText("Reunião de projeto").performClick()
        ui.runOnIdle{assertEquals(note,route);assertEquals(0,selectedTab);assertFalse(opened)}
    }

    @Test fun showsRecentSearchAndRemovesOnlyTheChosenItem() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        val memory=CajuzRecentSearches().apply {
            activate("fixture",1L)
            use("fixture",1L,"Escuro",GlobalSearchModule.SETTINGS,
                GlobalSearchTarget(GlobalSearchModule.SETTINGS,"APPEARANCE"),false,emptySet())
            use("fixture",1L,"Notificações",GlobalSearchModule.SETTINGS,
                GlobalSearchTarget(GlobalSearchModule.SETTINGS,"ALERTS"),false,emptySet())
        }
        var query by mutableStateOf("")
        ui.setContent {
            WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                accentColor=WuppAccentColor.EMERALD,useSystemFont=true,assetManager=LocalContext.current.assets) {
                CajuzGlobalSearchPanel("fixture",1L,query,{query=it},emptyList(),false,false,{}, {}, {},
                    recents=memory)
            }
        }
        ui.onNodeWithText("Buscas recentes").assertExists()
        ui.onNodeWithText("Notificações").assertExists()
        ui.onNodeWithText("Escuro").assertExists()
        ui.onNodeWithContentDescription("Remover Notificações das buscas recentes").performClick()
        ui.onNodeWithText("Notificações").assertDoesNotExist()
        ui.onNodeWithText("Escuro").performClick()
        ui.runOnIdle{assertEquals("Escuro",query)}
    }

    @Test fun detachedDiscoveryOpensFeedThenSearchWithoutTimedDoubleTap() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        if (largeFont) RuntimeEnvironment.setFontScale(1.3f)
        var selectedTab by mutableIntStateOf(CAJUZ_AGENDA_TAB_ID)
        var opened = false
        val dockIds=listOf(0,CAJUZ_AGENDA_TAB_ID,CAJUZ_FINANCE_TAB_ID,CAJUZ_NOTES_TAB_ID,CAJUZ_SEARCH_ACTION_ID)
        ui.setContent {
            WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
                accentColor=WuppAccentColor.EMERALD,useSystemFont=true,assetManager=LocalContext.current.assets) {
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.weight(1f))
                    WuppGlassNavBar(currentTab=selectedTab,unreadChatsCount=2,onSelectTab={selectedTab=it},
                        pagerTabOrder=dockIds.dropLast(1),navItemOrder=dockIds,
                        activeLabelOnly=true,includeProfile=false,reducedMotion=true,detachedSearchAction=true,
                        onSearchActionClick={
                            if (shouldOpenDiscoverySearch(selectedTab,true)) opened=true
                            else selectedTab=CAJUZ_FEED_TAB_ID
                        })
                }
            }
        }
        val dock=ui.onNodeWithTag("cajuz-module-dock")
        val button=ui.onNodeWithTag("global-search-button")
        ui.waitForIdle()
        val d=dock.fetchSemanticsNode().boundsInRoot
        val a=button.fetchSemanticsNode().boundsInRoot
        assertTrue(a.left > d.right)
        button.performClick()
        ui.runOnIdle { assertEquals(CAJUZ_FEED_TAB_ID,selectedTab);assertFalse(opened) }
        button.performClick()
        ui.runOnIdle { assertTrue(opened);assertEquals(CAJUZ_FEED_TAB_ID,selectedTab) }
        ui.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_detached_feed_search_${mode}.png")
    }
}
