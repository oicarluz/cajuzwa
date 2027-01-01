package com.wa.beastclient.ui.screens

import com.wa.beastclient.domain.appearance.DEFAULT_NAV_TAB_ORDER
import com.wa.beastclient.domain.appearance.CAJUZ_SEARCH_ACTION_ID
import com.wa.beastclient.domain.appearance.HomeAppearanceConfig
import com.wa.beastclient.domain.appearance.deserializeHomeAppearance
import com.wa.beastclient.domain.appearance.homeAppearanceFromMap
import com.wa.beastclient.domain.appearance.homeAppearanceToMap
import com.wa.beastclient.domain.appearance.mergeNavTabSubset
import com.wa.beastclient.domain.appearance.moveNavTab
import com.wa.beastclient.domain.appearance.sanitizeNavTabOrder
import com.wa.beastclient.domain.appearance.sanitizeHiddenNavTabs
import com.wa.beastclient.domain.appearance.serializeHomeAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.Assert.assertTrue
import androidx.compose.ui.unit.dp

class HomeNavCustomizationTest {
    @Test fun feedIsSecondaryToConversationsEvenWithLegacyPreferences() {
        val tabs = resolveHomeTabOrder(false, true, setOf(12), listOf(12, 6, 5, 0, 2, 3), mergeStatus = true, mergeFeed = true)
        assertTrue(0 in tabs)
        assertFalse(1 in tabs)
        assertFalse(6 in tabs)
        assertFalse(12 in tabs)
        val pager = conversationFeedPagerOrder(tabs)
        assertEquals(12, pager[pager.indexOf(0) - 1])
        assertEquals(tabs, pager.filterNot { it == 12 })
        assertEquals(0, conversationModuleTab(12))
        assertEquals(12, conversationFeedSwipeTarget(0, -1, ConversationDestination.Inbox))
        assertEquals(0, conversationFeedSwipeTarget(12, 1, ConversationDestination.Inbox))
        assertEquals(null, conversationFeedSwipeTarget(12, -1, ConversationDestination.Inbox))
        assertEquals(null, conversationFeedSwipeTarget(5, 1, ConversationDestination.Inbox))
        assertEquals(null, conversationFeedSwipeTarget(0, -1, ConversationDestination.All))
        assertEquals(null, conversationFeedSwipeTarget(0, -1, ConversationDestination.Groups))
        assertEquals(null, conversationFeedSwipeTarget(0, -1, ConversationDestination.Label("wa:example")))
        assertEquals(null, conversationFeedSwipeTarget(0, -1, null))
        assertEquals(null, conversationFeedSwipeTarget(0, -1, ConversationDestination.Communities))
        assertEquals(null, conversationFeedSwipeTarget(0, 1, ConversationDestination.Inbox))
        assertEquals(null, conversationFeedSwipeTarget(4, -1, ConversationDestination.Inbox))
        assertEquals(null, conversationFeedSwipeTarget(2, -1, ConversationDestination.Inbox))
    }

    @Test fun callHistoryIsHeaderOnlyEvenWithSavedOrHiddenCallTab() {
        for (hidden in listOf(emptySet(), setOf(5), setOf(2, 5))) {
            val tabs = resolveHomeTabOrder(false, true, hidden, listOf(12, 5, 0, 6, 2, 3),
                mergeStatus = true, mergeFeed = true, mergeCalls = true)
            assertFalse(5 in tabs)
            assertTrue(0 in tabs)
            val pages = conversationFeedPagerOrder(tabs, includeCallHistory = true)
            assertEquals(listOf(12, 0, 5), pages.subList(pages.indexOf(0) - 1, pages.indexOf(0) + 2))
            assertEquals(tabs, pages.filterNot { it in listOf(5, 12) })
            assertEquals(0, conversationModuleTab(5))
            assertEquals(null, conversationFeedSwipeTarget(5, -1, ConversationDestination.Inbox))
            assertEquals(null, conversationFeedSwipeTarget(2, -1, ConversationDestination.Inbox))
            assertEquals(null, conversationFeedSwipeTarget(11, 1, ConversationDestination.Inbox))
            assertEquals(5, resolveTabIdForPagerIndex(pages, resolvePagerIndexForTab(pages, 5)))
        }
    }

    @Test
    fun expressiveNavigationSharesWidthWithoutLosingAnyDestination() {
        for (width in listOf(304, 344, 391, 600)) {
            for (count in 1..7) {
                val start = com.wa.beastclient.ui.components.computeExpressiveNavSlotWidths(width.dp, count, 0f)
                val moving = com.wa.beastclient.ui.components.computeExpressiveNavSlotWidths(width.dp, count, 0.5f)
                val end = com.wa.beastclient.ui.components.computeExpressiveNavSlotWidths(width.dp, count, (count - 1).toFloat())
                for (slots in listOf(start, moving, end)) {
                    assertEquals(count, slots.size)
                    assertEquals(width.toFloat(), slots.sumOf { it.value.toDouble() }.toFloat(), 0.01f)
                    assertTrue(slots.all { it >= 40.dp })
                }
                if (count > 1) {
                    assertTrue(start.first() > start.last())
                    assertTrue(end.last() > end.first())
                    assertTrue(moving.first() <= start.first())
                }
            }
        }
    }


    @Test
    fun statusMovesIntoCallsWithoutAddingASearchTab() {
        assertEquals(listOf(0, 5, 2, 10, 11, 12, 3), resolveHomeTabOrder(false, mergeStatus = true))
        assertEquals(listOf(3, 5, 0, 2, 10, 11, 12), resolveHomeTabOrder(false,
            navTabOrder = listOf(3, 1, 5, 0, 2), mergeStatus = true))
        assertEquals(listOf(0, 5, 6, 2, 10, 11, 12, 3), resolveHomeTabOrder(false, true, mergeStatus = true))
    }

    @Test
    fun hidingTabsRemovesThemFromTabOrder() {
        val order = resolveHomeTabOrder(
            separateGroupsAndChats = true,
            separateChannelsTab = false,
            hiddenNavTabs = setOf(2, 5) // hide Communities and Calls
        )
        assertEquals(listOf(0, 4, 1, 10, 11, 12, 3), order)
    }

    @Test
    fun oldAllHiddenConfigKeepsProfileReachable() {
        val order = resolveHomeTabOrder(
            separateGroupsAndChats = true,
            separateChannelsTab = false,
            hiddenNavTabs = setOf(0, 4, 1, 2, 5, 3, 8)
        )
        assertEquals(listOf(10, 11, 12, 3), order)
    }

    @Test
    fun sanitizeHiddenNavTabsKeepsChatsAndProfileWhenAllTabsAreHidden() {
        val sanitized = sanitizeHiddenNavTabs(setOf(0, 4, 1, 6, 2, 5, 3, 7, 8, 9, 10, 11, 12, 99))
        assertFalse(0 in sanitized)
        assertFalse(7 in sanitized)
        assertFalse(8 in sanitized)
        assertFalse(99 in sanitized)
        assertFalse(3 in sanitized)
    }

    @Test
    fun serializeAndDeserializePreservesHiddenNavTabs() {
        val cfg = HomeAppearanceConfig(hiddenNavTabs = setOf(1, 2, 5))
        val raw = serializeHomeAppearance(cfg)
        val restored = deserializeHomeAppearance(raw)
        assertEquals(setOf(1, 2, 5), restored.hiddenNavTabs)
    }

    @Test
    fun tabOrderFollowsSavedOrder() {
        val order = resolveHomeTabOrder(
            separateGroupsAndChats = true,
            separateChannelsTab = false,
            navTabOrder = listOf(3, 5, 0, 4, 1, 6, 2)
        )
        assertEquals(listOf(3, 5, 0, 4, 1, 2, 10, 11, 12), order)
    }

    @Test
    fun savedOrderSkipsGroupsWhenChatsAndGroupsAreMerged() {
        val order = resolveHomeTabOrder(
            separateGroupsAndChats = false,
            separateChannelsTab = true,
            hiddenNavTabs = setOf(5),
            navTabOrder = listOf(6, 4, 0, 1, 2, 5, 3)
        )
        assertEquals(listOf(6, 0, 1, 2, 3, 10, 11, 12), order)
    }

    @Test
    fun sanitizeNavTabOrderDropsUnknownAndDuplicateIdsAndAppendsMissingOnes() {
        assertEquals(listOf(5, 0, 4, 1, 6, 2, 10, 3, 11, 12, 13), sanitizeNavTabOrder(listOf(5, 99, 5, 0)))
        assertEquals(DEFAULT_NAV_TAB_ORDER, sanitizeNavTabOrder(emptyList()))
    }

    @Test
    fun moveNavTabSwapsWithVisibleNeighbourAndSkipsHiddenTabs() {
        // Updates (1) and Channels (6) are hidden/unavailable, so Groups (4) moving later lands past them.
        val visible = listOf(0, 4, 2, 5, 3)
        val moved = moveNavTab(DEFAULT_NAV_TAB_ORDER, visible, tabId = 4, step = 1)
        assertEquals(listOf(0, 2, 1, 6, 4, 5, 10, 11, 12, 3, 13), moved)
        assertEquals(listOf(0, 2, 4, 5, 10, 11, 12, 3), resolveHomeTabOrder(true, false, setOf(1), moved))
    }

    @Test
    fun moveNavTabAtEdgeKeepsOrder() {
        val visible = listOf(0, 1, 2, 5, 3)
        assertEquals(DEFAULT_NAV_TAB_ORDER, moveNavTab(DEFAULT_NAV_TAB_ORDER, visible, tabId = 0, step = -1))
        assertEquals(DEFAULT_NAV_TAB_ORDER, moveNavTab(DEFAULT_NAV_TAB_ORDER, visible, tabId = 3, step = 1))
    }

    @Test
    fun mergeNavTabSubsetKeepsTabsOutsideTheSubsetInPlace() {
        // Editor without Channels (6): reordering its rows must not move Channels.
        val merged = mergeNavTabSubset(DEFAULT_NAV_TAB_ORDER, listOf(3, 0, 4, 1, 2, 5))
        assertEquals(listOf(3, 0, 4, 6, 1, 2, 10, 11, 12, 5, 13), merged)
    }

    @Test
    fun navTabOrderSurvivesSaveAndSettingsExport() {
        val cfg = HomeAppearanceConfig(navTabOrder = listOf(5, 3, 0, 4, 1, 6, 2, 10, 11, 12, 13))
        assertEquals(cfg.navTabOrder, deserializeHomeAppearance(serializeHomeAppearance(cfg)).navTabOrder)
        assertEquals(cfg.navTabOrder, homeAppearanceFromMap(homeAppearanceToMap(cfg)).navTabOrder)
    }

    @Test
    fun retiredSearchSlotIsRemovedWithoutChangingSavedOrder() {
        val order = resolveHomeTabOrder(
            separateGroupsAndChats = false,
            separateChannelsTab = false,
            navTabOrder = listOf(3, 7, 0, 2, 5, 1, 4, 6)
        )
        assertEquals(listOf(3, 0, 2, 5, 1, 10, 11, 12), order)
        assertFalse(7 in sanitizeHiddenNavTabs(setOf(7)))
    }

    @Test
    fun retiredMailCannotReturnThroughSavedOrHiddenNavigation() {
        assertEquals(listOf(0, 5, 2, 10, 11, 12, 3),
            resolveHomeTabOrder(false, hiddenNavTabs = setOf(8), mergeStatus = true))
        val legacy = listOf(0, 4, 1, 6, 2, 5, 8, 3)
        assertEquals(DEFAULT_NAV_TAB_ORDER, sanitizeNavTabOrder(legacy))
        assertEquals(listOf(0, 5, 2, 10, 11, 12, 3), resolveHomeTabOrder(false, navTabOrder = legacy, mergeStatus = true))
        assertEquals(listOf(3, 5, 0, 4, 1, 6, 2, 10, 11, 12, 13),
            sanitizeNavTabOrder(listOf(8, 3, 5, 0, 8)))
    }

    @Test
    fun upgradesThePreviousDefaultWithoutMovingExistingTabs() {
        val beforeFinance = listOf(0, 4, 1, 6, 2, 5, 9, 3)
        assertEquals(DEFAULT_NAV_TAB_ORDER, sanitizeNavTabOrder(beforeFinance))
        assertEquals(listOf(0, 5, 2, 10, 11, 12, 3),
            resolveHomeTabOrder(false, navTabOrder = beforeFinance, mergeStatus = true))
    }

    @Test fun retiredTravelNeverReturnsFromLegacyNavigation() {
        val saved = listOf(5, 9, 3, 0, 4, 1, 6, 2, 10, 11, 12)
        assertEquals(saved.filterNot { it == 9 } + CAJUZ_SEARCH_ACTION_ID, sanitizeNavTabOrder(saved))
        assertFalse(9 in sanitizeHiddenNavTabs(setOf(9)))
        assertFalse(9 in resolveHomeTabOrder(false, navTabOrder = saved, mergeStatus = true, mergeFeed = true))
        assertEquals(saved.filterNot { it == 9 } + CAJUZ_SEARCH_ACTION_ID, deserializeHomeAppearance(serializeHomeAppearance(HomeAppearanceConfig(navTabOrder = saved))).navTabOrder)
    }

    @Test
    fun configsSavedBeforeReorderingUseDefaultOrder() {
        val legacy = "layoutPreset=ios_inspired\nhiddenNavTabs=2"
        val restored = deserializeHomeAppearance(legacy)
        assertEquals(DEFAULT_NAV_TAB_ORDER, restored.navTabOrder)
        assertEquals(setOf(2), restored.hiddenNavTabs)
    }

    @Test fun searchActionIsOrderedHiddenRestoredAndNeverAPagerPage() {
        val search = CAJUZ_SEARCH_ACTION_ID
        val legacy = listOf(0, 4, 1, 6, 2, 5, 10, 11, 12, 3)
        val cfg = deserializeHomeAppearance("navTabOrder=" + legacy.joinToString(","))
        assertEquals(legacy + search, cfg.navTabOrder)
        fun bar(order: List<Int>, hidden: Set<Int> = emptySet()) =
            resolveHomeTabOrder(false, hiddenNavTabs = hidden, navTabOrder = order,
                mergeStatus = true, mergeFeed = true, mergeCalls = true, includeSearchAction = true)
                .filterNot { it == 3 }
        val initial = bar(cfg.navTabOrder)
        assertEquals(listOf(0, 2, 10, 11, search), initial)
        val moved = moveNavTab(cfg.navTabOrder, initial, search, -1)
        assertEquals(listOf(0, 2, 10, search, 11), bar(moved))
        val hidden = HomeAppearanceConfig(navTabOrder = moved, hiddenNavTabs = setOf(search))
        val restored = deserializeHomeAppearance(serializeHomeAppearance(hidden))
        assertEquals(hidden.navTabOrder, restored.navTabOrder)
        assertEquals(setOf(search), restored.hiddenNavTabs)
        assertEquals(listOf(0, 2, 10, 11), bar(restored.navTabOrder, restored.hiddenNavTabs))
        assertEquals(listOf(0, 2, 10, search, 11), bar(restored.navTabOrder))
        assertFalse(search in conversationFeedPagerOrder(bar(moved), includeCallHistory = true))
        assertFalse(search in resolveHomeTabOrder(false, navTabOrder = moved, mergeStatus = true))
        assertFalse(0 in sanitizeHiddenNavTabs(setOf(0, 2, 10, 11)))
        assertEquals(setOf(search), sanitizeHiddenNavTabs(setOf(search)))
    }

    @Test fun discoveryCanReachFeedWhenConversationTabIsHidden() {
        val feed=com.wa.beastclient.domain.appearance.CAJUZ_FEED_TAB_ID
        assertFalse(feed in conversationFeedPagerOrder(listOf(2,10)))
        val pages=conversationFeedPagerOrder(listOf(2,10), independentFeed=true)
        assertEquals(listOf(feed,2,10),pages)
        assertFalse(shouldOpenDiscoverySearch(2,true))
        assertTrue(shouldOpenDiscoverySearch(feed,true))
        assertTrue(shouldOpenDiscoverySearch(2,false))
    }
}
