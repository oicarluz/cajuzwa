package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.domain.appearance.HomeAppearanceConfig
import com.wa.beastclient.domain.appearance.withCajuzDefaults
import com.wa.beastclient.domain.lists.ChatList
import com.wa.beastclient.ui.components.WuppGlassNavBar
import com.wa.beastclient.ui.theme.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** No account, network, or personal data. Real production rows, tabs, nav, call group, bubble and composer layout. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class CajuzExpressiveScreensScreenshotTest(private val dark: Boolean, private val largeFont: Boolean) {
    @get:Rule val composeRule = createComposeRule()
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}_largeFont={1}")
        fun modes(): List<Array<Any>> = listOf(arrayOf<Any>(false, false), arrayOf<Any>(true, false), arrayOf<Any>(false, true))
    }
    private val modeName get() = if (largeFont) "large_font" else if (dark) "dark" else "light"
    private val timestamp = System.currentTimeMillis()
    private fun configure() {
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
        if (largeFont) RuntimeEnvironment.setFontScale(1.3f)
    }
    @Composable
    private fun Theme(content: @Composable () -> Unit) {
        WuppTheme(
            themeMode = if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
            accentColor = WuppAccentColor.EMERALD,
            bubbleStyle = WuppBubbleStyle.STACK,
            use24HourFormat = true,
            assetManager = LocalContext.current.assets,
            content = content
        )
    }

    @Test fun agendaEventEditor() {
        configure()
        composeRule.setContent {
            Theme {
                GoogleCalendarEditor(null, java.time.LocalDate.of(2026,12,30),
                    java.time.ZoneId.of("America/Maceio"), false, close = {}, commit = { _, _, _ -> })
            }
        }
        composeRule.onNodeWithTag("agenda-event-title").performTextReplacement("Reunião de planejamento")
        composeRule.onNodeWithTag("agenda-event-location").performTextReplacement("Escritório")
        composeRule.onNodeWithTag("agenda-event-description").performTextReplacement("Revisar o calendário e organizar as próximas entregas.")
        composeRule.onNodeWithTag("agenda-event-editor").assertIsDisplayed()
        val date = composeRule.onNodeWithTag("agenda-event-start-date").assertHasClickAction()
        val endDate = composeRule.onNodeWithTag("agenda-event-end-date").assertHasClickAction()
        val label = composeRule.onNodeWithTag("agenda-event-start-label").getBoundsInRoot()
        val allDayDate = date.getBoundsInRoot()
        val allDayEnd = endDate.getBoundsInRoot()
        assertTrue(label.right <= allDayDate.left && label.top < allDayDate.bottom && allDayDate.top < label.bottom)
        assertTrue(allDayDate.bottom <= allDayEnd.top)
        assertTrue(allDayDate.bottom - allDayDate.top >= 48.dp)
        composeRule.onNodeWithTag("agenda-event-start-time").assertDoesNotExist()
        composeRule.onNodeWithTag("agenda-event-editor").captureRoboImage("build/outputs/roborazzi/cajuz_agenda_event_editor_all_day_$modeName.png")
        composeRule.onNodeWithTag("agenda-event-all-day").performClick()
        val time = composeRule.onNodeWithTag("agenda-event-start-time").assertHasClickAction().getBoundsInRoot()
        val timedDate = date.getBoundsInRoot()
        assertTrue(timedDate.right <= time.left || timedDate.bottom <= time.top)
        assertTrue(time.bottom - time.top >= 48.dp)
        composeRule.onNodeWithTag("agenda-event-editor").captureRoboImage("build/outputs/roborazzi/cajuz_agenda_event_editor_$modeName.png")
    }

    @Test fun conversationList() {
        configure()
        val names = listOf("Marina Campos", "Rafael Mendes", "Trilha do sábado", "Camila Rocha", "Lucas Araújo", "Férias 2027", "Ana Martins", "Família", "Pedro Almeida")
        val previews = listOf("Te mando as fotos já!", "Fechou! Nos vemos amanhã.", "Levo uns lanches também!", "Que bom! Depois me conta.", "Conseguiu resolver?", "Já comprei as passagens!", "Obrigada pela ajuda!", "Almoço no domingo?", "Até mais!")
        val rows = names.mapIndexed { index, name ->
            val group = index in listOf(2, 5, 7)
            ChatEntity(jid = "${1000 + index}@" + if (group) "g.us" else "s.whatsapp.net",
                name = name, isGroup = group, unreadCount = if (index < 3) index + 1 else 0,
                lastMessageType = "TEXT", lastMessagePreview = previews[index], lastMessageTimestamp = timestamp - index * 3600_000L)
        }
        var destination: ConversationDestination? by mutableStateOf(ConversationDestination.Inbox)
        var searchClicks = 0
        composeRule.setContent {
            Theme {
                val colors = LocalWaColors.current
                Column(Modifier.fillMaxSize().background(colors.appSurface).padding(top = 12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Text("Conversas", fontSize = 30.sp, color = colors.textPrimary, modifier = Modifier.weight(1f))
                        CajuzConversationOverflow(listOf(CajuzConversationAction("Arquivadas") {}))
                        Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Person, "Perfil") }
                    }
                    CajuzConversationHeader(emptyList()) { modifier ->
                        CajuzConversationTabs(destination, listOf(ChatList("test", "Trabalho e compromissos", emptyList())),
                            emptyMap(), colors.accentGreen, true, { destination = it }, {}, modifier, onOpenLocked = {})
                    }
                    val appearance = HomeAppearanceConfig().withCajuzDefaults()
                    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                        itemsIndexed(rows, key = { _, chat -> chat.jid }) { index, chat ->
                            ChatListRow(chat, homeAppearance = appearance, reducedMotion = true,
                                connectedTop = index > 0, connectedBottom = index < rows.lastIndex,
                                onAvatarClick = {}, onRowClick = {})
                        }
                    }
                    Box(Modifier.fillMaxWidth().padding(end = 16.dp, bottom = 8.dp), contentAlignment = Alignment.CenterEnd) {
                        CajuzHomeSearchFab(colors.accentGreen, true) { searchClicks++ }
                    }
                    WuppGlassNavBar(0, 3, {}, includeProfile = false, showLabels = true,
                        pagerTabOrder = listOf(0, 5, 2, 10, 11, 12),
                        activeLabelOnly = true, reducedMotion = true)
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_conversation_list_$modeName.png")
        composeRule.onNodeWithText("Marina Campos").assertExists()
        composeRule.onNodeWithTag("cajuz-conversations-search-fab").performClick()
        assertEquals(1, searchClicks)
        composeRule.onNodeWithTag("cajuz-label-strip").assertExists()
        composeRule.onNodeWithText("Entrada").assertIsDisplayed()
    }

    @Test fun expressiveModuleNavigationShowsOnlyTheActiveTitle() {
        configure()
        var selectedModule by mutableStateOf(0)
        composeRule.setContent {
            Theme {
                Box(Modifier.fillMaxWidth().background(LocalWaColors.current.appSurface)) {
                    WuppGlassNavBar(
                        currentTab = selectedModule, unreadChatsCount = 56,
                        onSelectTab = { selectedModule = it }, includeProfile = false,
                        chatsLabel = "Conversas", callsLabel = "Chamadas", agendaLabel = "Agenda",
                        pagerTabOrder = listOf(0, 5, 2, 10, 11, 12),
                        activeLabelOnly = true, reducedMotion = false
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Conversas", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Chamadas", useUnmergedTree = true).assertDoesNotExist()
        val oldActive = composeRule.onNodeWithContentDescription("Conversas").getBoundsInRoot()
        composeRule.onNodeWithContentDescription("Chamadas").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Chamadas", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Conversas", useUnmergedTree = true).assertDoesNotExist()
        val oldInactive = composeRule.onNodeWithContentDescription("Conversas").getBoundsInRoot()
        val newActive = composeRule.onNodeWithContentDescription("Chamadas").getBoundsInRoot()
        assertTrue(oldInactive.right - oldInactive.left < oldActive.right - oldActive.left)
        assertTrue(newActive.right - newActive.left > oldInactive.right - oldInactive.left)
        composeRule.onNodeWithContentDescription("Agenda").assertHasClickAction()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_conversation_nav_$modeName.png")
    }

    @Test fun globalSearchBarItemMovesHidesAndKeepsPagerSelection() {
        configure()
        val searchId = com.wa.beastclient.domain.appearance.CAJUZ_SEARCH_ACTION_ID
        val defaults = com.wa.beastclient.domain.appearance.DEFAULT_NAV_TAB_ORDER
        var hidden by mutableStateOf(emptySet<Int>())
        var order by mutableStateOf(defaults)
        var selectedModule by mutableIntStateOf(0)
        var searchClicks = 0
        var editorClicks = 0
        composeRule.setContent {
            Theme {
                val items = resolveHomeTabOrder(false, hiddenNavTabs = hidden, navTabOrder = order,
                    mergeStatus = true, mergeFeed = true, mergeCalls = true, includeSearchAction = true)
                Box(Modifier.fillMaxWidth()) {
                    WuppGlassNavBar(
                        currentTab = selectedModule, unreadChatsCount = 0, onSelectTab = { selectedModule = it },
                        includeProfile = false, activeLabelOnly = true, reducedMotion = true,
                        pagerTabOrder = items.filterNot { it == searchId }, navItemOrder = items,
                        hiddenNavTabs = hidden, navTabOrder = order,
                        onSearchActionClick = { searchClicks++ },
                        onMoveTab = { id, step -> order = com.wa.beastclient.domain.appearance.moveNavTab(order, items.filterNot { it == 3 }, id, step) },
                        onHideTab = { hidden = hidden + it }, onEditTabs = { editorClicks++ }
                    )
                }
            }
        }
        val search = composeRule.onNodeWithTag("global-search-button")
        search.assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, searchClicks); assertEquals(0, selectedModule) }
        val original = search.getBoundsInRoot()
        search.performTouchInput { longClick() }
        val resources = RuntimeEnvironment.getApplication()
        composeRule.onNodeWithText(resources.getString(com.wa.beastclient.R.string.nav_tab_move_left)).performClick()
        composeRule.waitForIdle()
        assertTrue(search.getBoundsInRoot().left < original.left)
        search.performTouchInput { longClick() }
        composeRule.onNodeWithText(resources.getString(com.wa.beastclient.R.string.nav_tab_hide)).performClick()
        search.assertDoesNotExist()
        composeRule.runOnIdle { hidden = emptySet() }
        search.assertIsDisplayed()
        search.performClick()
        composeRule.runOnIdle { assertEquals(2, searchClicks); assertEquals(0, selectedModule) }
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_search_nav_$modeName.png")
    }

    @Test fun searchVisibilityCanBeRestoredFromRealEditor() {
        configure()
        val manager = com.wa.beastclient.domain.appearance.HomeAppearanceManager
        val searchId = com.wa.beastclient.domain.appearance.CAJUZ_SEARCH_ACTION_ID
        val before = manager.config.value
        try {
            manager.update { it.copy(hiddenNavTabs = setOf(searchId), navTabOrder = com.wa.beastclient.domain.appearance.DEFAULT_NAV_TAB_ORDER) }
            composeRule.setContent {
                Theme { com.wa.beastclient.ui.components.NavBarEditorDialog(false, false, {}, {},
                    mergeStatus = true, mergeFeed = true, mergeCalls = true) }
            }
            val title = RuntimeEnvironment.getApplication().getString(com.wa.beastclient.R.string.carluz_search_title)
            composeRule.onNodeWithText(title).assertIsDisplayed().performClick()
            composeRule.runOnIdle { assertTrue(searchId !in manager.config.value.hiddenNavTabs) }
            composeRule.onNodeWithText(title).performClick()
            composeRule.runOnIdle { assertTrue(searchId in manager.config.value.hiddenNavTabs) }
            composeRule.onNodeWithText(RuntimeEnvironment.getApplication().getString(com.wa.beastclient.R.string.nav_edit_restore)).performClick()
            composeRule.runOnIdle {
                assertEquals(emptySet<Int>(), manager.config.value.hiddenNavTabs)
                assertEquals(com.wa.beastclient.domain.appearance.DEFAULT_NAV_TAB_ORDER, manager.config.value.navTabOrder)
            }
        } finally {
            manager.update { before }
        }
    }

    @Test fun inverseActionToastMatchesThemeAndHasNoAppLogo() {
        configure()
        composeRule.setContent {
            Theme {
                val context = LocalContext.current
                val palette = cajuzToastPalette(context, if (dark) WuppThemeMode.AMOLED else WuppThemeMode.LIGHT)
                Box(Modifier.fillMaxWidth().height(200.dp).background(LocalWaColors.current.appSurface).padding(12.dp),
                    contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        androidx.compose.ui.viewinterop.AndroidView(factory = {
                            createCajuzToastView(it, "Alteração salva", palette, CajuzToastTone.SUCCESS)
                        })
                        androidx.compose.ui.viewinterop.AndroidView(factory = {
                            createCajuzToastView(it, "Sincronização pendente", palette, CajuzToastTone.PENDING)
                        })
                        androidx.compose.ui.viewinterop.AndroidView(factory = {
                            createCajuzToastView(it, "Não foi possível salvar", palette, CajuzToastTone.WARNING)
                        })
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_toast_$modeName.png")
    }

    @Test fun conversationOpen() {
        configure()
        val messages = listOf(
            "Bom dia, Marina!" to true, "Bom dia!" to false, "Oi! Tudo bem?" to false,
            "Conseguiu ver a programação da viagem?" to false,
            "Oi, Mari! Vi sim. Ficou ótima!" to true, "A gente pode reservar o passeio." to true,
            "Perfeito! Vou confirmar com o pessoal." to false, "Combinado! Me manda as fotos depois!" to true,
            "Te mando as fotos já!" to false
        )
        var attachClicks = 0
        var cameraClicks = 0
        var voiceCalls = 0
        var videoCalls = 0
        composeRule.setContent {
            Theme {
                val colors = LocalWaColors.current
                Column(Modifier.fillMaxSize().background(colors.chatCanvas)) {
                    Row(Modifier.fillMaxWidth().background(colors.appSurface).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar")
                        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center) { Text("M", fontWeight = FontWeight.Bold) }
                        Column(Modifier.weight(1f)) {
                            Text("Marina Campos", color = colors.textPrimary, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text("Online", color = colors.textSecondary, fontSize = 12.sp)
                        }
                        CajuzCallActionGroup(onVideo = { videoCalls++ }, onVoice = { voiceCalls++ })
                    }
                    HorizontalDivider(color = colors.divider)
                    Column(Modifier.weight(1f).fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                        DateHeaderPill(timestamp)
                        val rendered = if (largeFont) messages.take(6) else messages
                        rendered.forEachIndexed { i, (body, mine) ->
                            val first = i == 0 || rendered[i-1].second != mine
                            val last = i == rendered.lastIndex || rendered[i+1].second != mine
                            if (i == 3) UnreadMessagesDividerPill(3)
                            Spacer(Modifier.height(cajuzMessageClusterSpacing(first)))
                            MessageBubbleRow(msg = MessageEntity(
                                id = "fixture-$i", chatJid = "1000@s.whatsapp.net", senderJid = if (mine) "me" else "1000@s.whatsapp.net",
                                isFromMe = mine, timestamp = timestamp - (rendered.size - i) * 60_000L,
                                body = body, msgType = "TEXT", deliveryStatus = if (mine) "READ" else "DELIVERED"
                            ), isGroup = false, showTail = last, isFirstInCluster = first, isLastInCluster = last,
                                ghostPlayedActive = false, onClickEditBadge = {}, onManualSendPlayedReceipt = {},
                                onOpenMedia = {}, onRequestDownload = {}, onLongPress = {})
                        }
                    }
                    CajuzFloatingComposer {
                        CajuzComposerRow {
                            CajuzComposerLeadingActions(false, false,
                                attach = { pos -> Box(Modifier.size(44.dp).then(cajuzActionSurface(pos)).testTag("fixture-attach")
                                    .clickable { attachClicks++ }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, "Anexar") } },
                                camera = { pos -> Box(Modifier.size(44.dp).then(cajuzActionSurface(pos)).testTag("fixture-camera")
                                    .clickable { cameraClicks++ }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PhotoCamera, "Câmera") } })
                            Box(Modifier.weight(1f).heightIn(min = 48.dp).then(cajuzComposerInputSurface()).testTag("fixture-input")
                                .padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Mensagem", color = colors.textSecondary, fontSize = 16.sp, modifier = Modifier.weight(1f))
                                    Icon(Icons.Rounded.EmojiEmotions, "Emoji", tint = colors.textSecondary, modifier = Modifier.size(22.dp))
                                }
                            }
                            Box(Modifier.size(48.dp).clip(RoundedCornerShape(17.dp)).background(MaterialTheme.colorScheme.primary)
                                .testTag("fixture-mic"), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Mic, "Gravar", tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("build/outputs/roborazzi/cajuz_conversation_open_$modeName.png")
        val attach = composeRule.onNodeWithTag("fixture-attach").getBoundsInRoot()
        val camera = composeRule.onNodeWithTag("fixture-camera").getBoundsInRoot()
        val input = composeRule.onNodeWithTag("fixture-input").getBoundsInRoot()
        val mic = composeRule.onNodeWithTag("fixture-mic").getBoundsInRoot()
        assertTrue(attach.right <= camera.left && camera.right <= input.left && input.right <= mic.left)
        assertTrue(input.right - input.left > 90.dp)
        composeRule.onNodeWithTag("fixture-attach").performClick()
        composeRule.onNodeWithTag("fixture-camera").performClick()
        assertEquals(1, attachClicks)
        assertEquals(1, cameraClicks)
    }

    // Exercise the production viewport/padding and composer wrapper together, not a mock
    // with its own solid bottom bar. Paint test rows edge-to-edge so underlap is measurable.
    @Test fun floatingComposerShowsWallpaperAndAllowsMessagesToScrollUnderControls() {
        configure()
        val wallpaper = if (dark) Color(0xFF131D29) else Color(0xFFD4E4F4)
        val messageColor = Color(0xFFE53935)
        var attachClicks = 0
        var cameraClicks = 0
        var expanded by mutableStateOf(false)
        var keyboardOpen by mutableStateOf(false)
        composeRule.setContent {
            Theme {
                val density = LocalDensity.current
                var overlayHeight by remember { mutableIntStateOf(-1) }
                val overlayInset = if (overlayHeight >= 0) with(density) { overlayHeight.toDp() } else 58.dp
                val state = rememberLazyListState()
                // Synthetic 3-button navigation and IME insets exercise the same
                // production modifier even on a headless device with zero real insets.
                val navigationDp = 48.dp
                // Model OEM-reported bottom IME equal to navigation height after closing.
                val imeDp = if (keyboardOpen) 260.dp else navigationDp
                val effectiveImeDp = if (keyboardOpen) imeDp else 0.dp
                val navigationInsets = WindowInsets(bottom = with(density) { navigationDp.roundToPx() })
                val imeInsets = WindowInsets(bottom = with(density) { imeDp.roundToPx() })
                Box(Modifier.fillMaxSize().background(wallpaper).testTag("floating-chat")) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().cajuzChatMessageInsets(imeInsets, navigationInsets, imeVisible = keyboardOpen)
                            .cajuzChatMessageViewport({ 0.dp }, softEdges = !dark)
                            .testTag("floating-list"),
                        reverseLayout = true,
                        contentPadding = cajuzChatMessagePadding(0.dp, overlayInset,
                            cajuzChatNavigationReserve(navigationDp, effectiveImeDp)),
                        state = state
                    ) {
                        items(50) { index ->
                            Box(Modifier.fillMaxWidth().height(46.dp).background(messageColor)
                                .testTag("floating-message-$index"), contentAlignment = Alignment.Center) {
                                Text("Mensagem $index", color = Color.White)
                            }
                        }
                    }
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .windowInsetsPadding(imeInsets).windowInsetsPadding(navigationInsets)
                        .testTag("floating-overlay")
                        .onSizeChanged { overlayHeight = it.height }) {
                        CajuzFloatingComposer {
                            CajuzComposerRow {
                                CajuzComposerLeadingActions(false, false,
                                    attach = { pos -> Box(Modifier.size(44.dp).then(cajuzActionSurface(pos))
                                        .testTag("floating-attach").clickable { attachClicks++; expanded = !expanded }) },
                                    camera = { pos -> Box(Modifier.size(44.dp).then(cajuzActionSurface(pos))
                                        .testTag("floating-camera").clickable { cameraClicks++ }) })
                                Box(Modifier.weight(1f).height(48.dp).then(cajuzComposerInputSurface())
                                    .testTag("floating-input"))
                                Box(Modifier.size(48.dp).clip(RoundedCornerShape(17.dp))
                                    .background(MaterialTheme.colorScheme.primary))
                            }
                        }
                        if (expanded) Box(Modifier.fillMaxWidth().height(112.dp)
                            .background(LocalWaColors.current.appSurface).testTag("floating-tray"))
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val root = composeRule.onNodeWithTag("floating-chat")
        fun assertNewestClearsComposer() {
            val newest = composeRule.onNodeWithTag("floating-message-0", useUnmergedTree = true).getBoundsInRoot()
            val overlay = composeRule.onNodeWithTag("floating-overlay").getBoundsInRoot()
            assertTrue("Latest message must clear the entire measured overlay", newest.bottom <= overlay.top - 6.dp)
        }
        fun colorBetweenControls(): Int {
            val canvas = root.getBoundsInRoot()
            val camera = composeRule.onNodeWithTag("floating-camera").getBoundsInRoot()
            val input = composeRule.onNodeWithTag("floating-input").getBoundsInRoot()
            val bmp = root.captureToImage().asAndroidBitmap()
            val x = ((camera.right.value + input.left.value) / 2f - canvas.left.value) / (canvas.right.value - canvas.left.value)
            val y = ((camera.top.value + camera.bottom.value) / 2f - canvas.top.value) / (canvas.bottom.value - canvas.top.value)
            return bmp.getPixel((x * bmp.width).toInt().coerceIn(0, bmp.width - 1),
                (y * bmp.height).toInt().coerceIn(0, bmp.height - 1))
        }
        assertNewestClearsComposer()
        val canvas = root.getBoundsInRoot()
        val list = composeRule.onNodeWithTag("floating-list").getBoundsInRoot()
        val safeControls = composeRule.onNodeWithTag("floating-overlay").getBoundsInRoot()
        assertTrue("List extends into navigation bar", kotlin.math.abs((canvas.bottom - list.bottom).value) < 2f)
        assertTrue("Composer avoids three-button bar", kotlin.math.abs((canvas.bottom - safeControls.bottom).value - 48f) < 2f)
        assertEquals(24.dp, cajuzChatNavigationReserve(24.dp, 0.dp))
        assertEquals(0.dp, cajuzChatNavigationReserve(48.dp, 260.dp))
        composeRule.runOnIdle { keyboardOpen = true }
        composeRule.waitForIdle()
        val keyboardList = composeRule.onNodeWithTag("floating-list").getBoundsInRoot()
        val keyboardControls = composeRule.onNodeWithTag("floating-overlay").getBoundsInRoot()
        assertTrue("List stops above IME", kotlin.math.abs((canvas.bottom - keyboardList.bottom).value - 260f) < 2f)
        assertTrue("Composer stops above IME without double navigation padding", kotlin.math.abs((canvas.bottom - keyboardControls.bottom).value - 260f) < 2f)
        assertNewestClearsComposer()
        composeRule.runOnIdle { keyboardOpen = false }
        composeRule.waitForIdle()
        assertNewestClearsComposer()
        val gapAtRest = colorBetweenControls()
        assertTrue("Wallpaper visible between controls", android.graphics.Color.blue(gapAtRest) > android.graphics.Color.red(gapAtRest))
        // The tray changes the actual overlay height; the newest message remains accessible.
        composeRule.onNodeWithTag("floating-attach").performClick()
        composeRule.onNodeWithTag("floating-tray").assertIsDisplayed()
        assertNewestClearsComposer()
        composeRule.onNodeWithTag("floating-attach").performClick()
        composeRule.onNodeWithTag("floating-tray").assertDoesNotExist()
        assertNewestClearsComposer()

        composeRule.onNodeWithTag("floating-list").performTouchInput { swipeDown() }
        composeRule.waitForIdle()
        val gapWhileScrolled = colorBetweenControls()
        assertTrue("Scrolled message rows should be visible in the transparent gap behind the composer",
            android.graphics.Color.red(gapWhileScrolled) > 160 &&
                android.graphics.Color.red(gapWhileScrolled) > android.graphics.Color.blue(gapWhileScrolled) + 50)
        val image = root.captureToImage().asAndroidBitmap()
        val canvasHeightDp = canvas.bottom.value - canvas.top.value
        val navigationTop = ((canvasHeightDp - 48f) / canvasHeightDp * image.height).toInt()
        val navHasMessage = (navigationTop until image.height).any { y ->
            val pixel = image.getPixel(image.width / 2, y)
            android.graphics.Color.red(pixel) > 160 &&
                android.graphics.Color.red(pixel) > android.graphics.Color.blue(pixel) + 50
        }
        assertTrue("Scrolled rows paint behind the navigation area", navHasMessage)
        val veryBottom = image.getPixel(image.width / 2, image.height - 2)
        assertTrue("Bottom edge does not fade message content to transparent",
            android.graphics.Color.red(veryBottom) > 160 &&
                android.graphics.Color.red(veryBottom) > android.graphics.Color.blue(veryBottom) + 50)
        root.captureRoboImage("build/outputs/roborazzi/cajuz_floating_composer_$modeName.png")
        composeRule.onNodeWithTag("floating-camera").performClick()
        assertEquals(2, attachClicks)
        assertEquals(1, cameraClicks)
    }
}
