package com.wa.beastclient.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.screens.beginCajuzConversationNavigation

/** The tint is deliberately neutral. The content supplies most of the visible color. */
internal fun cajuzImmersiveTint(surface: Color, accent: Color): Color =
    lerp(surface, accent, 0.085f)

/** Only the outside edge is frosted; the inner edge is completely transparent. */
internal fun cajuzImmersiveMask(top: Boolean): List<Pair<Float, Float>> =
    if (top) listOf(0f to 1f, 0.84f to 1f, 0.94f to 0.60f, 1f to 0f)
    else listOf(0f to 0f, 0.28f to 0.58f, 0.56f to 1f, 1f to 1f)

@Composable
internal fun Modifier.cajuzImmersiveBand(
    state: WuppBackdropState?,
    top: Boolean,
    fallbackSurface: Color = LocalWaColors.current.appSurface
): Modifier {
    val colors = LocalWaColors.current
    val live = state?.live == true
    val tint = cajuzImmersiveTint(fallbackSurface, colors.accentGreen)
    val alpha = if (live) (if (colors.isDark) .58f else .66f) else .98f
    val stops = remember(top) { cajuzImmersiveMask(top) }
    if (!live) {
        // No graphics-layer allocation for the performance/older-device fallback.
        val gradient = remember(stops, tint, alpha) {
            Brush.verticalGradient(*stops.map { (at, weight) -> at to tint.copy(alpha = alpha * weight) }.toTypedArray())
        }
        return this.background(gradient)
    }
    val mask = remember(stops) { stops.map { (pos, opacity) -> pos to Color.Black.copy(alpha = opacity) }.toTypedArray() }
    // The mask is applied to the background only. Never blur text, controls, or touch targets.
    return this.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(*mask), blendMode = BlendMode.DstIn)
        }.then(
            Modifier.drawBackdrop(
                backdrop = liveBackdropOrEmpty(state),
                shape = { RectangleShape },
                effects = { blur((if (top) 26.dp else 22.dp).toPx()) },
                highlight = { Highlight(width = 0.dp, alpha = 0f, style = HighlightStyle.Default) },
                shadow = { Shadow(radius = 0.dp, color = Color.Transparent) },
                innerShadow = { InnerShadow(radius = 0.dp, alpha = 0f) },
                onDrawSurface = { drawRect(tint.copy(alpha = alpha)) }
            )
        )
}

/** The system's bottom navigation area, not the app's composer or floating dock. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CajuzSystemNavigationBlur(state: WuppBackdropState?, modifier: Modifier = Modifier) {
    if (WindowInsets.isImeVisible) return
    Box(modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars)
        .cajuzImmersiveBand(state, top = false).testTag("cajuz-immersive-system-navigation"))
}

/**
 * Scrollable children reserve this distance INSIDE their scroll content. It is zero for
 * stand-alone previews, dialogs, and callers that have not opted into edge-to-edge.
 */
internal val LocalCajuzScrollTop = compositionLocalOf { 0.dp }

/** Pinned secondary controls measured at their real size, including large fonts.
 * The body still occupies the whole viewport and passes behind them while scrolling.
 * In non-immersive callers this retains the normal Column layout.
 */
@Composable
internal fun CajuzPinnedChrome(
    modifier: Modifier = Modifier.fillMaxSize(),
    fixed: @Composable ColumnScope.() -> Unit,
    body: @Composable ColumnScope.() -> Unit
) {
    val top = LocalCajuzScrollTop.current
    if (top == 0.dp) {
        Column(modifier) { fixed(); body() }
        return
    }
    val density = LocalDensity.current
    var fixedHeightPx by remember { mutableIntStateOf(0) }
    Box(modifier) {
        CompositionLocalProvider(LocalCajuzScrollTop provides top + with(density) { fixedHeightPx.toDp() }) {
            Column(Modifier.fillMaxSize(), content = body)
        }
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = top)
                // The individual controls paint their own pills; this parent must not
                // paint a rectangular row. The scrollable content remains visible in every gap.
                .onSizeChanged { fixedHeightPx = it.height },
            content = fixed
        )
    }
}

internal val LocalCajuzFormBottom = compositionLocalOf { 0.dp }

/** Apply after verticalScroll so the safe space scrolls out, not around the viewport. */
@Composable
internal fun Modifier.cajuzFormScrollPadding(): Modifier =
    padding(top = LocalCajuzScrollTop.current, bottom = LocalCajuzFormBottom.current)

/** A full-screen dialog has its own window; its real form content is the backdrop source. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CajuzImmersiveForm(
    surface: Color,
    header: @Composable () -> Unit,
    footer: @Composable () -> Unit = {},
    body: @Composable () -> Unit,
) {
    val backdrop = rememberWuppBackdropState(immersiveChrome = true)
    val density = LocalDensity.current
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val keyboard = WindowInsets.isImeVisible
    var headerPx by remember { mutableIntStateOf(-1) }
    var footerPx by remember { mutableIntStateOf(-1) }
    val top = if (headerPx < 0) status + 56.dp else with(density) { headerPx.toDp() }
    val bottom = if (footerPx < 0) if (keyboard) 0.dp else nav else with(density) { footerPx.toDp() }
    val view = androidx.compose.ui.platform.LocalView.current
    val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
    val dark = LocalWaColors.current.isDark
    DisposableEffect(window, dark) {
        val restore = window?.let { w ->
            val controller = androidx.core.view.WindowCompat.getInsetsController(w, view)
            val oldLightStatus = controller.isAppearanceLightStatusBars
            val oldLightNav = controller.isAppearanceLightNavigationBars
            val restoreBars = w.beginCajuzConversationNavigation()
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
            val restoreWindow: () -> Unit = {
                restoreBars()
                controller.isAppearanceLightStatusBars = oldLightStatus
                controller.isAppearanceLightNavigationBars = oldLightNav
            }
            restoreWindow
        }
        onDispose { restore?.invoke() }
    }
    Box(Modifier.fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .imePadding()) {
        Box(Modifier.fillMaxSize().wuppBackdropSource(backdrop).background(surface)) {
            CompositionLocalProvider(LocalCajuzScrollTop provides top, LocalCajuzFormBottom provides bottom) { body() }
        }
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { headerPx = it.height }) {
            Box(Modifier.matchParentSize().cajuzImmersiveBand(backdrop, top = true, fallbackSurface = surface))
            Box(Modifier.fillMaxWidth().statusBarsPadding()) { header() }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { footerPx = it.height }
            .navigationBarsPadding()) { Box(Modifier.fillMaxWidth().background(surface)) { footer() } }
        CajuzSystemNavigationBlur(backdrop, Modifier.align(Alignment.BottomCenter))
    }
}
