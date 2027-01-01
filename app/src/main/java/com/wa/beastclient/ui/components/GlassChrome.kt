package com.wa.beastclient.ui.components

import com.wa.beastclient.core.i18n.appString

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import com.wa.beastclient.ui.icons.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import com.wa.beastclient.core.perf.DevicePerformance
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.wa.beastclient.ui.theme.contrastingContentColor
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.isRenderEffectSupported
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppClassicUi
import com.wa.beastclient.ui.theme.LocalWuppSmoothMode
import com.wa.beastclient.ui.theme.WaColors
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import com.wa.beastclient.ui.theme.WuppTextSize
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Tune
import com.wa.beastclient.domain.appearance.CAJUZ_PROFILE_TAB_ID
import com.wa.beastclient.domain.appearance.DEFAULT_NAV_TAB_ORDER
import com.wa.beastclient.domain.appearance.CAJUZ_FINANCE_TAB_ID
import com.wa.beastclient.domain.appearance.CAJUZ_NOTES_TAB_ID
import com.wa.beastclient.domain.appearance.CAJUZ_FEED_TAB_ID
import com.wa.beastclient.domain.appearance.CAJUZ_SEARCH_ACTION_ID
import com.wa.beastclient.domain.appearance.sanitizeNavTabOrder

internal enum class ChromeSurfaceStyle {
    LIQUID_GLASS,
    CLASSIC_FLAT
}

internal fun resolveChromeSurfaceStyle(classicMode: Boolean): ChromeSurfaceStyle =
    if (classicMode) ChromeSurfaceStyle.CLASSIC_FLAT else ChromeSurfaceStyle.LIQUID_GLASS

internal fun resolveLiquidGlassSurfaceAlpha(
    isDark: Boolean,
    renderEffectSupported: Boolean
): Float = if (renderEffectSupported) {
    if (isDark) 0.44f else 0.56f
} else {
    if (isDark) 0.88f else 0.94f
}

internal fun resolveChromeBarTintColor(colors: WaColors): Color = colors.appSurface

/** Popup opacity when nothing is blurred under it: solid enough that no text shows through. */
internal const val POPUP_SOLID_ALPHA_DARK = 0.97f
internal const val POPUP_SOLID_ALPHA_LIGHT = 0.98f

/**
 * How solid a floating popup is: the message menu, the reaction bar, the extra-emoji panel and
 * the long-press chat menu on Home.
 *
 * [liveBlur] must come from [WuppBackdropState.live], not from the Android version. With live blur
 * the blurred chat is drawn under the popup, so it can stay see-through. Without it (Smooth mode,
 * which turns on by itself on lower-end phones, or phones without blur) only the sharp messages
 * are under it, and a see-through popup over sharp text can't be read (#485). Then it's solid.
 *
 * [dense] is for bigger panels full of small items (the emoji grid), which need a bit more body.
 */
internal fun resolvePopupGlassAlpha(isDark: Boolean, liveBlur: Boolean, dense: Boolean = false): Float = when {
    !liveBlur -> if (isDark) POPUP_SOLID_ALPHA_DARK else POPUP_SOLID_ALPHA_LIGHT
    dense -> if (isDark) 0.62f else 0.76f
    else -> if (isDark) 0.52f else 0.68f
}

/** Dim over the chat behind a long-press menu, so the menu stands out from busy messages. */
internal fun resolvePopupScrimAlpha(isDark: Boolean): Float = if (isDark) 0.32f else 0.18f

/**
 * Dims everything except [hole] (the message or chat the menu belongs to), so that one stays in
 * focus. Only draws: taps and scrolls still reach the chat, so more items can be selected.
 * [hole] is read at draw time and is in this element's own coordinates.
 */
internal fun Modifier.popupFocusScrim(
    color: Color,
    holeCornerRadiusPx: Float,
    hole: () -> androidx.compose.ui.geometry.Rect?
): Modifier = drawBehind {
    val h = hole()
    if (h == null || h.width <= 0f || h.height <= 0f) {
        drawRect(color)
        return@drawBehind
    }
    val cutout = androidx.compose.ui.graphics.Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                rect = h,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(holeCornerRadiusPx)
            )
        )
    }
    clipPath(cutout, clipOp = androidx.compose.ui.graphics.ClipOp.Difference) {
        drawRect(color)
    }
}

internal fun resolveChromeBarSurfaceAlpha(
    isDark: Boolean,
    renderEffectSupported: Boolean,
    classicMode: Boolean
): Float = when {
    classicMode -> 1f
    renderEffectSupported -> if (isDark) 0.56f else 0.72f
    else -> if (isDark) 0.88f else 0.94f
}

/**
 * Shared live backdrop state powered by Kyant0/AndroidLiquidGlass ([LayerBackdrop]) so floating
 * glass surfaces capture, blur, and refract scrolled content directly beneath them.
 */
@Stable
class WuppBackdropState internal constructor(
    val backdrop: LayerBackdrop,
    /**
     * True when glass over this backdrop really blurs and refracts it live. False on phones
     * without RenderEffect and in Smooth mode: then the content isn't recorded at all and the
     * glass shows the frosted (more opaque) look instead.
     */
    val live: Boolean
)

@Composable
fun rememberWuppBackdropState(immersiveChrome: Boolean = false): WuppBackdropState {
    val layerBackdrop = rememberLayerBackdrop()
    val context = LocalContext.current
    val tier = remember(context) { DevicePerformance.tier(context) }
    // Personal WA locks the old general Smooth setting to ON. Honor it for
    // unrelated surfaces, but allow a single shared backdrop for the requested
    // edge/dock effect on modern capable GPUs. Keep low-end Android on fallback.
    val live = canRenderCajuzBackdrop(
        supported = isRenderEffectSupported(), smooth = LocalWuppSmoothMode.current,
        immersiveChrome = immersiveChrome, tier = tier
    )
    return remember(layerBackdrop, live) { WuppBackdropState(layerBackdrop, live) }
}

internal fun canRenderCajuzBackdrop(
    supported: Boolean, smooth: Boolean, immersiveChrome: Boolean, tier: DevicePerformance.Tier
): Boolean = supported && (!smooth || (immersiveChrome && tier != DevicePerformance.Tier.LOW))

/** The live backdrop to sample, or an empty one when [state] isn't live. */
internal fun liveBackdropOrEmpty(state: WuppBackdropState?): Backdrop =
    state?.takeIf { it.live }?.backdrop ?: emptyBackdrop()

/**
 * Records this content so glass above it can blur it. Skipped when the backdrop isn't live:
 * recording re-draws the whole content into an extra layer on every frame, which is wasted
 * work when nothing samples it.
 */
fun Modifier.wuppBackdropSource(state: WuppBackdropState): Modifier =
    if (state.live) this.layerBackdrop(state.backdrop) else this

/**
 * Where a scrolling list fades out under a header ([topEdgePx] from the top) and above a
 * bottom bar ([bottomEdgePx] from the bottom), as gradient stops over [heightPx]. The list is
 * fully visible between the two edges plus [fadePx], and gone past them. Stops are clamped and
 * kept in order so a tiny or keyboard-squashed list still gets a valid gradient.
 */
internal fun scrollEdgeFadeStops(
    heightPx: Float,
    topEdgePx: Float,
    bottomEdgePx: Float,
    fadePx: Float,
    fadeBottom: Boolean = true
): List<Pair<Float, Float>> {
    if (heightPx <= 0f) return listOf(0f to 1f, 1f to 1f)
    fun frac(y: Float) = (y / heightPx).coerceIn(0f, 1f)
    val topClear = frac(topEdgePx - fadePx * 0.15f)
    val topSolid = frac(topEdgePx + fadePx).coerceAtLeast(topClear)
    if (!fadeBottom) return listOf(0f to 0f, topClear to 0f, topSolid to 1f, 1f to 1f)
    val bottomSolid = frac(heightPx - bottomEdgePx - fadePx * 0.15f).coerceAtLeast(topSolid)
    val bottomClear = frac(heightPx - bottomEdgePx + fadePx).coerceAtLeast(bottomSolid)
    return listOf(
        0f to 0f,
        topClear to 0f,
        topSolid to 1f,
        bottomSolid to 1f,
        bottomClear to 0f,
        1f to 0f
    )
}

/**
 * Keeps scrolling content from showing through a see-through header and bottom bar: the content
 * fades out right at [topEdge] (the header's bottom) and [bottomEdge] (the bottom bar's top,
 * measured from this element's bottom). With [softEdges] off (Smooth mode) it's a plain clip,
 * which costs nothing; the fade needs one extra offscreen layer.
 */
fun Modifier.scrollEdgeFade(
    topEdge: () -> Dp,
    bottomEdge: () -> Dp,
    softEdges: Boolean,
    fade: Dp = 14.dp,
    fadeBottom: Boolean = true
): Modifier = if (!softEdges) {
    drawWithContent {
        val top = topEdge().toPx().coerceIn(0f, size.height)
        val bottom = (size.height - bottomEdge().toPx()).coerceIn(top, size.height)
        clipRect(top = top, bottom = bottom) { this@drawWithContent.drawContent() }
    }
} else {
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val stops = scrollEdgeFadeStops(
                heightPx = size.height,
                topEdgePx = topEdge().toPx(),
                bottomEdgePx = bottomEdge().toPx(),
                fadePx = fade.toPx(),
                fadeBottom = fadeBottom
            ).map { (at, alpha) -> at to Color.Black.copy(alpha = alpha) }.toTypedArray()
            drawRect(brush = Brush.verticalGradient(*stops), blendMode = BlendMode.DstIn)
        }
}

/**
 * Fades a sideways-scrolling row out at whichever edge has more to scroll to, so its items
 * aren't cut mid-word against whatever sits next to it. Mirrors for right-to-left languages.
 */
fun Modifier.horizontalScrollEdgeFade(state: androidx.compose.foundation.ScrollState, fade: Dp = 24.dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val towardStart = state.canScrollBackward
            val towardEnd = state.canScrollForward
            if (!towardStart && !towardEnd) return@drawWithContent
            val width = fade.toPx().coerceAtMost(size.width / 3f)
            val rtl = layoutDirection == LayoutDirection.Rtl
            val fadeLeft = if (rtl) towardEnd else towardStart
            val fadeRight = if (rtl) towardStart else towardEnd
            if (fadeLeft) {
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = width),
                    size = androidx.compose.ui.geometry.Size(width, size.height),
                    blendMode = BlendMode.DstIn
                )
            }
            if (fadeRight) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Black, Color.Transparent),
                        startX = size.width - width,
                        endX = size.width
                    ),
                    topLeft = androidx.compose.ui.geometry.Offset(size.width - width, 0f),
                    size = androidx.compose.ui.geometry.Size(width, size.height),
                    blendMode = BlendMode.DstIn
                )
            }
        }

/**
 * Apple-inspired Liquid Glass container backed by Kyant0/AndroidLiquidGlass (`drawBackdrop`)
 * with vibrancy, RenderEffect blur, AGSL edge refraction lens + specular highlight on Android 12+/13+,
 * clean high-contrast frosted fallback on Android 8–11, and flat Classic mode when enabled.
 */
@Composable
fun WuppGlassContainer(
    modifier: Modifier = Modifier,
    colors: WaColors = LocalWaColors.current,
    shape: Shape = CircleShape,
    elevation: Dp = 16.dp,
    backdropState: WuppBackdropState? = null,
    blurRadius: Dp = 9.dp,
    refractionHeight: Dp = 12.dp,
    refractionAmount: Dp = 22.dp,
    chromaticAberration: Boolean = false,
    surfaceTintOverride: Color? = null,
    surfaceAlphaOverride: Float? = null,
    showHighlight: Boolean = true,
    classicMode: Boolean = LocalWuppClassicUi.current,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    if (resolveChromeSurfaceStyle(classicMode) == ChromeSurfaceStyle.CLASSIC_FLAT) {
        Box(
            modifier = modifier
                .shadow(
                    elevation = 1.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.08f),
                    spotColor = Color.Black.copy(alpha = 0.08f)
                )
                .clip(shape)
                .background(colors.elevatedBar)
                .border(
                    width = 0.75.dp,
                    color = colors.divider,
                    shape = shape
                ),
            contentAlignment = contentAlignment
        ) {
            content()
        }
        return
    }

    val backdrop: Backdrop = liveBackdropOrEmpty(backdropState)
    val hasLiveBackdrop = backdropState?.live == true
    val surfaceAlpha = surfaceAlphaOverride ?: resolveLiquidGlassSurfaceAlpha(
        isDark = colors.isDark,
        renderEffectSupported = hasLiveBackdrop
    )
    val surfaceTint = surfaceTintOverride ?: colors.elevatedBar

    Box(
        modifier = modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    if (hasLiveBackdrop) {
                        vibrancy()
                        blur(blurRadius.toPx())
                        if (refractionHeight > 0.dp && refractionAmount > 0.dp) {
                            lens(
                                refractionHeight = refractionHeight.toPx(),
                                refractionAmount = refractionAmount.toPx(),
                                depthEffect = true,
                                chromaticAberration = chromaticAberration
                            )
                        }
                    }
                },
                highlight = {
                    if (showHighlight) {
                        Highlight(
                            width = 0.45.dp,
                            alpha = if (colors.isDark) 0.10f else 0.55f,
                            style = HighlightStyle.Default
                        )
                    } else {
                        Highlight(
                            width = 0.dp,
                            alpha = 0f,
                            style = HighlightStyle.Default
                        )
                    }
                },
                shadow = {
                    Shadow(
                        radius = elevation,
                        color = Color.Black.copy(alpha = if (colors.isDark) 0.22f else 0.12f)
                    )
                },
                innerShadow = {
                    InnerShadow(
                        radius = 6.dp,
                        alpha = if (showHighlight) (if (colors.isDark) 0.08f else 0.06f) else 0f
                    )
                },
                onDrawSurface = {
                    drawRect(surfaceTint.copy(alpha = surfaceAlpha))
                }
            )
            .then(
                if (!hasLiveBackdrop && showHighlight) {
                    Modifier.border(
                        width = 0.5.dp,
                        color = if (colors.isDark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.36f),
                        shape = shape
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = contentAlignment
    ) {
        content()
    }
}

/**
 * Circular Liquid Glass icon button with spring press feedback and subtle specular rim,
 * used in floating headers, chat actions, scroll-to-bottom orb, and companion nav buttons.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WuppGlassCircleButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    imageVector: ImageVector? = null,
    drawableRes: Int? = null,
    size: Dp = 38.dp,
    iconSize: Dp = 20.dp,
    tint: Color? = null,
    accentFill: Boolean = false,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    enabled: Boolean = true
) {
    val colors = LocalWaColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val resolvedTint = tint ?: if (accentFill) {
        colors.brightGreen.contrastingContentColor()
    } else {
        colors.textPrimary
    }

    if (accentFill) {
        Box(
            modifier = modifier
                .size(size)
                .expressivePressScale(interactionSource, pressedScale = 0.90f)
                .shadow(
                    elevation = if (classicMode) 3.dp else 10.dp,
                    shape = CircleShape,
                    ambientColor = colors.brightGreen.copy(alpha = 0.32f),
                    spotColor = colors.brightGreen.copy(alpha = 0.36f)
                )
                .clip(CircleShape)
                .background(colors.brightGreen)
                .border(
                    width = 0.65.dp,
                    color = Color.White.copy(alpha = 0.28f),
                    shape = CircleShape
                )
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            if (drawableRes != null) {
                Icon(
                    painter = painterResource(drawableRes),
                    contentDescription = contentDescription,
                    tint = resolvedTint,
                    modifier = Modifier.size(iconSize)
                )
            } else if (imageVector != null) {
                Icon(
                    imageVector = imageVector,
                    contentDescription = contentDescription,
                    tint = resolvedTint,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
        return
    }

    WuppGlassContainer(
        modifier = modifier
            .size(size)
            .expressivePressScale(interactionSource, pressedScale = 0.90f)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        colors = colors,
        shape = CircleShape,
        elevation = if (size >= 48.dp) 10.dp else 4.dp,
        backdropState = backdropState,
        blurRadius = if (size >= 48.dp) 9.dp else 7.dp,
        refractionHeight = if (size >= 48.dp) 12.dp else 8.dp,
        refractionAmount = if (size >= 48.dp) 22.dp else 14.dp,
        classicMode = classicMode,
        contentAlignment = Alignment.Center
    ) {
        if (drawableRes != null) {
            Icon(
                painter = painterResource(drawableRes),
                contentDescription = contentDescription,
                tint = resolvedTint,
                modifier = Modifier.size(iconSize)
            )
        } else if (imageVector != null) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                tint = resolvedTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Floating translucent Liquid Glass top bar with live backdrop blur and a razor-thin bottom hairline.
 * Falls back cleanly to a flat elevated bar in Classic mode.
 */
@Composable
fun WuppGlassTopBar(
    modifier: Modifier = Modifier,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    showBottomDivider: Boolean = true,
    height: Dp = 54.dp,
    leading: @Composable RowScope.() -> Unit = {},
    center: @Composable BoxScope.() -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {}
) {
    val colors = LocalWaColors.current
    val glassBgModifier = Modifier.cajuzImmersiveBand(backdropState, top = true)

    Box(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.matchParentSize().then(glassBgModifier))
        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterStart),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    content = leading
                )
                Box(
                    modifier = Modifier.align(Alignment.Center),
                    contentAlignment = Alignment.Center,
                    content = center
                )
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = trailing
                )
            }
            if (showBottomDivider) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(
                            if (colors.isDark) Color.White.copy(alpha = 0.08f)
                            else colors.divider
                        )
                )
            }
        }
    }
}

/**
 * Unified translucent frosted glass bottom bar (e.g. chat composer dock) with smooth live backdrop
 * blur and soft top-edge feathering so there is no border line or boxy cutoff.
 */
@Composable
fun WuppGlassBottomBar(
    modifier: Modifier = Modifier,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = LocalWuppClassicUi.current,
    fadeBottom: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalWaColors.current
    val hasLiveBackdrop = !classicMode && backdropState?.live == true
    val backdrop: Backdrop = liveBackdropOrEmpty(backdropState)
    val barTint = resolveChromeBarTintColor(colors)
    val barAlpha = resolveChromeBarSurfaceAlpha(
        isDark = colors.isDark,
        renderEffectSupported = hasLiveBackdrop,
        classicMode = classicMode
    )
    // A plain full-width gradient scrim. No blur here: a blurred rectangle behind the floating pill
    // showed up as a hard-edged dark band, so the fade goes smoothly to transparent instead.
    val glassBgModifier = if (classicMode) {
        Modifier.background(colors.appSurface)
    } else {
        val scrimAlpha = if (hasLiveBackdrop) barAlpha * 0.78f else barAlpha
        Modifier.drawBehind {
            val brush = if (fadeBottom) {
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.30f to barTint.copy(alpha = scrimAlpha * 0.6f),
                    0.55f to barTint.copy(alpha = scrimAlpha),
                    0.80f to barTint.copy(alpha = scrimAlpha * 0.6f),
                    1.0f to Color.Transparent
                )
            } else {
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.30f to barTint.copy(alpha = scrimAlpha * 0.6f),
                    0.60f to barTint.copy(alpha = scrimAlpha),
                    1.0f to barTint.copy(alpha = scrimAlpha)
                )
            }
            drawRect(brush = brush)
        }
    }
    Box(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.matchParentSize().then(glassBgModifier))
        Box(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

private data class GlassNavTab(
    val index: Int,
    val label: String,
    val drawableRes: Int? = null,
    val imageVector: ImageVector? = null,
    val badgeCount: Int = 0
)

/**
 * Turns a pager position (page index + offset fraction, pages in [pagerTabOrder]) into a position
 * in the nav bar's slots ([navTabIds]). Both lists are normally the same order; mapping through
 * the tab ids keeps the pill right even if they differ. Null when a page has no slot.
 */
internal fun mapPagerPositionToNavPosition(
    pagerPosition: Float,
    pagerTabOrder: List<Int>,
    navTabIds: List<Int>
): Float? {
    if (pagerTabOrder.isEmpty() || navTabIds.isEmpty()) return null
    val clamped = pagerPosition.coerceIn(0f, (pagerTabOrder.size - 1).toFloat())
    val lower = kotlin.math.floor(clamped).toInt()
    val upper = (lower + 1).coerceAtMost(pagerTabOrder.lastIndex)
    val fraction = clamped - lower
    val lowerSlot = navTabIds.indexOf(pagerTabOrder[lower])
    val upperSlot = navTabIds.indexOf(pagerTabOrder[upper])
    if (lowerSlot < 0 || upperSlot < 0) return null
    return lowerSlot + (upperSlot - lowerSlot) * fraction
}

internal const val NAV_PILL_BLUR_DP = 14f
internal const val NAV_SCRIM_MID_ALPHA = 0.5f
internal const val NAV_SCRIM_LOW_ALPHA = 0.88f
internal const val NAV_SCRIM_EDGE_ALPHA = 0.94f

/**
 * How solid the floating tab pill is. More solid than other glass, because its small labels sit
 * over whatever list is scrolling past. Without live blur (Smooth mode, older phones) the list
 * under it is sharp, so it's nearly opaque.
 */
internal fun resolveNavPillSurfaceAlpha(isDark: Boolean, liveBlur: Boolean): Float = when {
    liveBlur -> if (isDark) 0.70f else 0.80f
    else -> if (isDark) 0.95f else 0.97f
}

internal fun computeLiquidNavSpan(left: Float, right: Float): Float {
    return (right - left).coerceIn(0.85f, 2.5f)
}

internal fun computeLiquidNavSquash(span: Float): Float {
    val stretchFraction = (span - 1f).coerceIn(0f, 0.7f)
    return 1f - (stretchFraction * 0.16f)
}

/**
 * Widest a tab label can be and still sit inside the capsule-shaped active pill. With 5+ tabs
 * the pill is almost a circle, so a label as wide as the tab poked out of its round ends in
 * languages with long words. [distanceFromCenter] is how far below the pill's middle the label sits.
 */
internal fun computeLiquidNavLabelMaxWidth(tabWidth: Dp, tabHeight: Dp, distanceFromCenter: Dp, sidePadding: Dp = 3.dp): Dp {
    if (tabWidth <= 0.dp || tabHeight <= 0.dp) return 0.dp
    // Capsule = rounded ends of radius min(w, h) / 2 joined by straight sides: horizontal ones
    // on a wide pill, vertical ones on a tall pill (7 tabs).
    val radius = minOf(tabWidth.value, tabHeight.value) / 2f
    val straightX = (tabWidth.value / 2f - radius).coerceAtLeast(0f)
    val straightY = (tabHeight.value / 2f - radius).coerceAtLeast(0f)
    val d = (distanceFromCenter.value - straightY).coerceIn(0f, radius)
    val halfChord = straightX + kotlin.math.sqrt(radius * radius - d * d)
    return ((halfChord - sidePadding.value) * 2f).coerceIn(0f, tabWidth.value).dp
}

internal fun computeLiquidNavBounds(tabWidth: Dp, left: Float, right: Float, maxWidth: Dp): Pair<Dp, Dp> {
    val indicatorOffset = (tabWidth * left).coerceAtLeast(0.dp)
    val span = computeLiquidNavSpan(left, right)
    val indicatorWidth = (tabWidth * span).coerceAtMost(maxWidth - indicatorOffset)
    return Pair(indicatorOffset, indicatorWidth)
}

/**
 * Floating Liquid Glass bottom navigation pill inspired by Kyant0's LiquidBottomTabs:
 * - Outer refractive Capsule bar over live scrolled content
 * - Optical sliding active capsule with spring dynamics and velocity squeeze
 * - Automatic flat Classic mode when requested
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WuppGlassNavBar(
    currentTab: Int,
    unreadChatsCount: Int,
    onSelectTab: (Int) -> Unit,
    backdropState: WuppBackdropState? = null,
    classicMode: Boolean = false,
    separateGroupsAndChats: Boolean = false,
    unreadGroupsCount: Int = 0,
    separateChannelsTab: Boolean = false,
    chatsLabel: String = appString(R.string.nav_chats),
    groupsLabel: String = appString(R.string.nav_groups),
    updatesLabel: String = appString(R.string.nav_updates),
    channelsLabel: String = appString(R.string.nav_channels),
    agendaLabel: String = appString(R.string.cajuz_nav_agenda),
    callsLabel: String = appString(R.string.nav_calls),
    youLabel: String = appString(R.string.cajuz_nav_profile),
    trailingActionIcon: ImageVector? = null,
    trailingActionDrawableRes: Int? = null,
    trailingActionDescription: String = "",
    trailingActionAccentFill: Boolean = false,
    onTrailingActionClick: (() -> Unit)? = null,
    showLabels: Boolean = true,
    compactIcons: Boolean = false,
    hiddenNavTabs: Set<Int> = emptySet(),
    navTabOrder: List<Int> = DEFAULT_NAV_TAB_ORDER,
    onMoveTab: ((tabId: Int, step: Int) -> Unit)? = null,
    onHideTab: ((tabId: Int) -> Unit)? = null,
    onEditTabs: (() -> Unit)? = null,
    /**
     * Where a finger swipe of the home pager is right now (page + offset fraction, in
     * [pagerTabOrder] order), or null when no swipe is running. The active pill follows it
     * frame by frame instead of jumping after the page settles.
     */
    livePagerPosition: (() -> Float?)? = null,
    pagerTabOrder: List<Int> = emptyList(),
    modifier: Modifier = Modifier,
    profileIcon: (@Composable (Modifier) -> Unit)? = null,
    includeProfile: Boolean = true,
    activeLabelOnly: Boolean = false,
    reducedMotion: Boolean = false,
    navItemOrder: List<Int> = emptyList(),
    onSearchActionClick: (() -> Unit)? = null,
    detachedSearchAction: Boolean = false
) {
    val colors = LocalWaColors.current
    val navIsLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val tabEditingEnabled = onMoveTab != null || onHideTab != null || onEditTabs != null
    var menuTabId by remember { mutableStateOf<Int?>(null) }
    val financeLabel = stringResource(R.string.carluz_finance)
    val notesLabel = stringResource(R.string.cajuz_notes)
    val feedLabel = stringResource(R.string.carluz_feed)
    val searchLabel = stringResource(R.string.carluz_search_title)
    val onNavItemClick: (Int) -> Unit = { id ->
        if (id == CAJUZ_SEARCH_ACTION_ID) onSearchActionClick?.invoke() else onSelectTab(id)
    }
    val editBarLabel = stringResource(R.string.nav_tab_edit_bar)
    val tabs = remember(
        separateGroupsAndChats,
        separateChannelsTab,
        hiddenNavTabs,
        navTabOrder,
        unreadChatsCount,
        unreadGroupsCount,
        chatsLabel,
        groupsLabel,
        updatesLabel,
        channelsLabel,
        agendaLabel,
        financeLabel,
        notesLabel,
        feedLabel,
        pagerTabOrder,
        callsLabel,
        youLabel,
        includeProfile,
        navItemOrder,
        onSearchActionClick != null,
        searchLabel
    ) {
        val visible = navItemOrder.ifEmpty { pagerTabOrder.ifEmpty { sanitizeNavTabOrder(navTabOrder) } }.filter { it != 9 }.mapNotNull { id ->
            val available = when (id) {
                CAJUZ_SEARCH_ACTION_ID -> onSearchActionClick != null
                4 -> separateGroupsAndChats
                6 -> separateChannelsTab
                else -> true
            }
            if (!available || (!includeProfile && id == CAJUZ_PROFILE_TAB_ID) || id != CAJUZ_PROFILE_TAB_ID && id in hiddenNavTabs) return@mapNotNull null
            val label = when (id) {
                4 -> groupsLabel
                1 -> updatesLabel
                6 -> channelsLabel
                2 -> agendaLabel
                CAJUZ_FINANCE_TAB_ID -> financeLabel
                CAJUZ_NOTES_TAB_ID -> notesLabel
                CAJUZ_FEED_TAB_ID -> feedLabel
                CAJUZ_SEARCH_ACTION_ID -> searchLabel
                5 -> callsLabel
                CAJUZ_PROFILE_TAB_ID -> youLabel
                else -> chatsLabel
            }
            val badge = when (id) {
                0 -> unreadChatsCount
                4 -> unreadGroupsCount
                else -> 0
            }
            GlassNavTab(id, label, imageVector = navTabIcon(id), badgeCount = badge)
        }
        if (visible.none { it.index != CAJUZ_SEARCH_ACTION_ID }) {
            listOf(GlassNavTab(0, chatsLabel, imageVector = Icons.Rounded.ChatBubble, badgeCount = unreadChatsCount)) + visible
        } else visible
    }
    if (activeLabelOnly && (showLabels || detachedSearchAction)) {
        CajuzExpressiveModuleNav(
            tabs = tabs,
            currentTab = currentTab,
            onSelectTab = onNavItemClick,
            classicMode = classicMode,
            reducedMotion = reducedMotion,
            livePagerPosition = livePagerPosition,
            pagerTabOrder = pagerTabOrder,
            onMoveTab = onMoveTab,
            onHideTab = onHideTab,
            onEditTabs = onEditTabs,
            modifier = modifier,
            profileIcon = profileIcon,
            backdropState = backdropState,
            detachedSearchAction = detachedSearchAction,
            showActiveLabel = showLabels,
            trailingIcon = trailingActionIcon,
            trailingDrawable = trailingActionDrawableRes,
            trailingDescription = trailingActionDescription,
            onTrailingClick = onTrailingActionClick
        )
        return
    }
    val fiveTabs = tabs.size >= 5
    val sixTabs = tabs.size >= 6
    val sevenTabs = tabs.size >= 7
    val labelFontSize = when {
        sevenTabs -> 9.sp
        sixTabs -> 9.5.sp
        fiveTabs -> 10.sp
        else -> 11.sp
    }
    val classicLabelFontSize = when {
        sevenTabs -> 9.sp
        sixTabs -> 9.5.sp
        fiveTabs -> 10.sp
        else -> 11.sp
    }

    if (classicMode) {
        androidx.compose.material3.Surface(
            color = colors.elevatedBar,
            tonalElevation = 0.dp,
            modifier = modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                androidx.compose.material3.HorizontalDivider(color = colors.divider, thickness = 0.6.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compactIcons) 54.dp else 64.dp)
                        .padding(horizontal = if (sevenTabs) 0.dp else if (sixTabs) 1.dp else if (fiveTabs) 2.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEach { tab ->
                        val selected = tab.index == currentTab
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .then(if (tab.index == CAJUZ_SEARCH_ACTION_ID) Modifier.testTag("global-search-button") else Modifier)
                                .semantics { contentDescription = tab.label; if (tab.index != CAJUZ_SEARCH_ACTION_ID) this.selected = selected }
                                .combinedClickable(
                                    onClick = { onNavItemClick(tab.index) },
                                    onLongClick = if (tabEditingEnabled) {
                                        {
                                            menuTabId = tab.index
                                        }
                                    } else null,
                                    onLongClickLabel = if (tabEditingEnabled) editBarLabel else null
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            NavTabLongPressMenu(
                                expanded = menuTabId == tab.index,
                                tabId = tab.index,
                                visibleIds = tabs.map { it.index },
                                isLtr = navIsLtr,
                                onDismiss = { menuTabId = null },
                                onMoveTab = onMoveTab,
                                onHideTab = onHideTab,
                                onEditTabs = onEditTabs
                            )
                            Box(
                                modifier = Modifier
                                    // Shaped background, not clip(): a clip cut off the unread badge.
                                    .background(if (selected) colors.pillActiveBg else Color.Transparent, CircleShape)
                                    .padding(horizontal = if (sixTabs) 10.dp else if (fiveTabs) 12.dp else 16.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (tab.index == CAJUZ_PROFILE_TAB_ID && profileIcon != null) {
                                    profileIcon(Modifier)
                                } else if (tab.drawableRes != null) {
                                    Icon(
                                        painter = painterResource(tab.drawableRes),
                                        contentDescription = null,
                                        tint = if (selected) colors.pillActiveText else colors.textSecondary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                } else if (tab.imageVector != null) {
                                    Icon(
                                        imageVector = tab.imageVector,
                                        contentDescription = null,
                                        tint = if (selected) colors.pillActiveText else colors.textSecondary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                if (tab.badgeCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 8.dp, y = (-3).dp)
                                            .clip(CircleShape)
                                            .background(colors.brightGreen)
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = if (tab.badgeCount > 99) "99+" else tab.badgeCount.toString(),
                                            color = colors.brightGreen.contrastingContentColor(),
                                            fontSize = WuppTextSize.Micro,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            if (showLabels) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = tab.label,
                                    color = if (selected) colors.textPrimary else colors.textSecondary,
                                    fontSize = classicLabelFontSize,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if(onTrailingActionClick!=null) IconButton(onClick=onTrailingActionClick,modifier=Modifier.width(48.dp).fillMaxHeight().testTag("global-search-button")) {
                        if(trailingActionDrawableRes!=null)Icon(painterResource(trailingActionDrawableRes),trailingActionDescription,tint=colors.textPrimary)
                        else trailingActionIcon?.let{Icon(it,trailingActionDescription,tint=colors.textPrimary)}
                    }
                }
            }
        }
        return
    }

    val homeWallpaperOn = LocalHomeWallpaperOn.current
    val barSurfaceTint = colors.elevatedBar

    val activePosition = tabs.indexOfFirst { it.index == currentTab }.coerceAtLeast(0)
    val scope = rememberCoroutineScope()
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val density = LocalDensity.current

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(activePosition.toFloat()) }
    val leftEdge = remember { Animatable(activePosition.toFloat()) }
    val rightEdge = remember { Animatable((activePosition + 1).toFloat()) }

    // Liquid stretch-and-settle animation (#67):
    // When moving forward, the leading right edge springs ahead quickly while the trailing left edge follows with a softer spring.
    // When moving backward, the leading left edge springs ahead first while the trailing right edge follows.
    // This creates an organic jelly stretch in transit that cleanly contracts and settles back at the destination.
    LaunchedEffect(activePosition, isScrubbing) {
        // Mid-swipe the active tab flips as soon as the swipe passes halfway. The pill is already
        // following the finger then (below), so springing ahead to the new tab would pull it away
        // from a finger that's holding still. The swipe follower settles it when the swipe ends.
        if (!isScrubbing && livePagerPosition?.invoke() != null) {
            scrubFraction = activePosition.toFloat()
            return@LaunchedEffect
        }
        if (!isScrubbing) {
            scrubFraction = activePosition.toFloat()
            val targetLeft = activePosition.toFloat()
            val targetRight = (activePosition + 1).toFloat()
            val currentLeft = leftEdge.value

            if (targetLeft > currentLeft + 0.001f) {
                // Moving forward: right edge leads with brisk spring, left edge follows with softer spring
                launch {
                    rightEdge.animateTo(
                        targetValue = targetRight,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 440f)
                    )
                }
                launch {
                    leftEdge.animateTo(
                        targetValue = targetLeft,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 300f)
                    )
                }
            } else if (targetLeft < currentLeft - 0.001f) {
                // Moving backward: left edge leads with brisk spring, right edge follows with softer spring
                launch {
                    leftEdge.animateTo(
                        targetValue = targetLeft,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 440f)
                    )
                }
                launch {
                    rightEdge.animateTo(
                        targetValue = targetRight,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 300f)
                    )
                }
            } else {
                // Settle / rest at exact target
                launch {
                    leftEdge.animateTo(
                        targetValue = targetLeft,
                        animationSpec = spring(dampingRatio = 0.75f, stiffness = 400f)
                    )
                }
                launch {
                    rightEdge.animateTo(
                        targetValue = targetRight,
                        animationSpec = spring(dampingRatio = 0.75f, stiffness = 400f)
                    )
                }
            }
        }
    }

    // Follow a page swipe finger for finger. snapTo() also stops any spring that's running, and
    // the swipe always ends exactly on a whole page, so the pill lands on the right tab.
    if (livePagerPosition != null) {
        val latestNavIds by rememberUpdatedState(tabs.map { it.index })
        val latestPagerOrder by rememberUpdatedState(pagerTabOrder)
        val latestActivePosition by rememberUpdatedState(activePosition)
        LaunchedEffect(livePagerPosition) {
            var following = false
            snapshotFlow { livePagerPosition() }.collect { pagerPos ->
                if (isScrubbing) return@collect
                if (pagerPos == null) {
                    // The swipe ended. If its last frame wasn't seen, ease onto the tab it chose.
                    if (following) {
                        following = false
                        val target = latestActivePosition.toFloat()
                        launch { leftEdge.animateTo(target, spring(dampingRatio = 0.8f, stiffness = 500f)) }
                        launch { rightEdge.animateTo(target + 1f, spring(dampingRatio = 0.8f, stiffness = 500f)) }
                    }
                    return@collect
                }
                // Set before mapping: whatever happens, the end of this swipe settles the pill.
                following = true
                val navPos = mapPagerPositionToNavPosition(pagerPos, latestPagerOrder, latestNavIds)
                    ?: return@collect
                leftEdge.snapTo(navPos)
                rightEdge.snapTo(navPos + 1f)
            }
        }
    }

    val panelOffsetPx by remember(density, isScrubbing) {
        derivedStateOf {
            if (!isScrubbing) 0f
            else {
                val maxIdx = (tabs.size - 1).coerceAtLeast(1).toFloat()
                val delta = ((leftEdge.value - activePosition.toFloat()) / maxIdx).coerceIn(-1f, 1f)
                with(density) { 4.dp.toPx() * delta.sign * EaseOut.transform(abs(delta)) }
            }
        }
    }

    val hasTrailingOrb = !classicMode && onTrailingActionClick != null && (trailingActionIcon != null || trailingActionDrawableRes != null)
    Box(
        modifier = modifier
            .fillMaxWidth()
            // Fades the list out behind and below the pill, down through the gesture bar, so
            // half-hidden rows don't peek out around the pill's edges.
            .background(
                if (homeWallpaperOn) {
                    // A Home wallpaper runs to the bottom edge (#461): only a light shade there,
                    // so the picture isn't covered by a dark band.
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.65f to Color.Transparent,
                        1.0f to colors.appSurface.copy(alpha = if (colors.isDark) 0.24f else 0.32f)
                    )
                } else {
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.4f to colors.appSurface.copy(alpha = NAV_SCRIM_MID_ALPHA),
                        0.8f to colors.appSurface.copy(alpha = NAV_SCRIM_LOW_ALPHA),
                        1.0f to colors.appSurface.copy(alpha = NAV_SCRIM_EDGE_ALPHA)
                    )
                }
            )
            .navigationBarsPadding()
            .padding(
                horizontal = when {
                    sevenTabs -> 4.dp
                    sixTabs -> 6.dp
                    fiveTabs -> 10.dp
                    else -> 12.dp
                },
                vertical = 10.dp
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .height(if (compactIcons) 52.dp else 62.dp)
                .graphicsLayer { translationX = panelOffsetPx }
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(26.dp))
                .background(barSurfaceTint)
                .padding(4.dp)
        ) {
            val tabWidth = maxWidth / tabs.size
            val currentLeft = leftEdge.value
            val currentRight = rightEdge.value
            val (indicatorOffset, indicatorWidth) = computeLiquidNavBounds(
                tabWidth = tabWidth,
                left = currentLeft,
                right = currentRight,
                maxWidth = maxWidth
            )
            val span = computeLiquidNavSpan(currentLeft, currentRight)
            val verticalSquash = computeLiquidNavSquash(span)
            // Icon box (24dp) + gap (2dp) + one label line, centred in the tab. Measure at the
            // label's lower glyph edge rather than the empty bottom of its line box.
            val labelLineHeight = with(density) { 12.sp.toDp() }
            val labelDistance = (24.dp + 2.dp + labelLineHeight) / 2 - labelLineHeight * 0.3f
            val labelMaxWidth = computeLiquidNavLabelMaxWidth(tabWidth, maxHeight, labelDistance)
            // One size for every tab: shrink all labels together (at most 1.5sp) until the
            // longest fits, then any still too long end in "…". Measured in bold, the widest weight.
            val labelBaseStyle = androidx.compose.material3.LocalTextStyle.current.merge(
                androidx.compose.ui.text.TextStyle(lineHeight = 12.sp, fontWeight = FontWeight.Bold)
            )
            val labelMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
            val sharedLabelFontSize = remember(tabs, labelMaxWidth, labelFontSize, labelBaseStyle, density) {
                val maxPx = with(density) { labelMaxWidth.toPx() }
                val floor = (labelFontSize.value - 1.5f).coerceAtLeast(8f)
                var size = labelFontSize.value
                while (size > floor && tabs.any { tab ->
                        labelMeasurer.measure(
                            text = tab.label,
                            style = labelBaseStyle.copy(fontSize = size.sp),
                            maxLines = 1,
                            softWrap = false
                        ).size.width > maxPx
                    }
                ) {
                    size -= 0.25f
                }
                size.coerceAtLeast(floor).sp
            }

            // The expressive indicator sits behind the icons, rather than refracting their pixels.
            if (tabs.any { it.index == currentTab } || isScrubbing) Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(indicatorWidth)
                    .fillMaxHeight()
                    .padding(horizontal = 1.dp, vertical = 2.dp)
                    .graphicsLayer { scaleY = verticalSquash }
                    .background(colors.pillActiveBg, androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            )
            Row(
                modifier = Modifier
                    .fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val selected = tab.index == currentTab
                    val tintColor by animateColorAsState(
                        targetValue = if (selected) colors.pillActiveText else colors.textSecondary,
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "glass_nav_tint_${tab.index}"
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.09f else 1f,
                        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                        label = "glass_nav_scale_${tab.index}"
                    )
                    val interactionSource = remember { MutableInteractionSource() }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .then(if (tab.index == CAJUZ_SEARCH_ACTION_ID) Modifier.testTag("global-search-button") else Modifier)
                                .semantics { contentDescription = tab.label; if (tab.index != CAJUZ_SEARCH_ACTION_ID) this.selected = selected }
                            .combinedClickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onNavItemClick(tab.index) },
                                onLongClick = if (tabEditingEnabled) {
                                    {
                                        menuTabId = tab.index
                                    }
                                } else null,
                                onLongClickLabel = if (tabEditingEnabled) editBarLabel else null
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        NavTabLongPressMenu(
                            expanded = menuTabId == tab.index,
                            tabId = tab.index,
                            visibleIds = tabs.map { it.index },
                            isLtr = navIsLtr,
                            onDismiss = { menuTabId = null },
                            onMoveTab = onMoveTab,
                            onHideTab = onHideTab,
                            onEditTabs = onEditTabs
                        )
                        Box(
                            modifier = Modifier.size(width = 40.dp, height = 24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (tab.index == CAJUZ_PROFILE_TAB_ID && profileIcon != null) {
                                profileIcon(Modifier.graphicsLayer(scaleX = iconScale, scaleY = iconScale))
                            } else if (tab.drawableRes != null) {
                                Icon(
                                    painter = painterResource(tab.drawableRes),
                                    contentDescription = null,
                                    tint = tintColor,
                                    modifier = Modifier
                                        .size(21.dp)
                                        .graphicsLayer(scaleX = iconScale, scaleY = iconScale)
                                )
                            } else if (tab.imageVector != null) {
                                Icon(
                                    imageVector = tab.imageVector,
                                    contentDescription = null,
                                    tint = tintColor,
                                    modifier = Modifier
                                        .size(21.dp)
                                        .graphicsLayer(scaleX = iconScale, scaleY = iconScale)
                                )
                            }

                            if (tab.badgeCount > 0) {
                                val badgeRing = if (colors.isDark) Color(0xFF1A2226) else Color.White
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 8.dp, y = (-3).dp)
                                        .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                                        .clip(CircleShape)
                                        .background(colors.brightGreen)
                                        .border(1.5.dp, badgeRing, CircleShape)
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (tab.badgeCount > 99) "99+" else tab.badgeCount.toString(),
                                        color = colors.brightGreen.contrastingContentColor(),
                                        fontSize = WuppTextSize.Micro,
                                        lineHeight = 10.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }

                        if (showLabels) {
                            Spacer(modifier = Modifier.height(2.dp))

                            // Capped so the label always stays inside the rounded pill.
                            Text(
                                text = tab.label,
                                modifier = Modifier.widthIn(max = labelMaxWidth),
                                color = tintColor,
                                fontSize = sharedLabelFontSize,
                                lineHeight = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }


        }
        if (hasTrailingOrb) {
            WuppGlassCircleButton(
                onClick = { onTrailingActionClick?.invoke() },
                contentDescription = trailingActionDescription.ifBlank { appString(R.string.glass_chrome_quick_action) },
                imageVector = trailingActionIcon,
                drawableRes = trailingActionDrawableRes,
                size = 56.dp,
                iconSize = 23.dp,
                accentFill = trailingActionAccentFill,
                backdropState = backdropState,
                classicMode = false
            )
        }
        }
    }
}


/** The extra width travels between destinations. All the remaining icon slots stay present. */
internal fun computeExpressiveNavSlotWidths(
    availableWidth: Dp,
    count: Int,
    position: Float,
    selected: Boolean = true,
    selectionFraction: Float = 1f
): List<Dp> {
    if (count <= 0 || availableWidth <= 0.dp) return emptyList()
    val extra = if (selected && count > 1)
        minOf(64.dp, (availableWidth - 40.dp * count).coerceAtLeast(0.dp)) * selectionFraction.coerceIn(0f, 1f) else 0.dp
    val base = (availableWidth - extra) / count
    val at = position.coerceIn(0f, (count - 1).toFloat())
    return List(count) { index ->
        base + extra * (1f - abs(index - at)).coerceIn(0f, 1f)
    }
}

/** One filled, fluid destination; inactive destinations retain their labeled accessibility actions. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CajuzExpressiveModuleNav(
    tabs: List<GlassNavTab>,
    currentTab: Int,
    onSelectTab: (Int) -> Unit,
    classicMode: Boolean,
    reducedMotion: Boolean,
    livePagerPosition: (() -> Float?)?,
    pagerTabOrder: List<Int>,
    onMoveTab: ((tabId: Int, step: Int) -> Unit)?,
    onHideTab: ((tabId: Int) -> Unit)?,
    onEditTabs: (() -> Unit)?,
    modifier: Modifier,
    profileIcon: (@Composable (Modifier) -> Unit)?,
    trailingIcon: ImageVector? = null,
    trailingDrawable: Int? = null,
    trailingDescription: String = "",
    onTrailingClick: (() -> Unit)? = null,
    backdropState: WuppBackdropState? = null,
    detachedSearchAction: Boolean = false,
    showActiveLabel: Boolean = true
) {
    val colors = LocalWaColors.current
    val detachedSearch = if (detachedSearchAction) tabs.firstOrNull { it.index == CAJUZ_SEARCH_ACTION_ID } else null
    val dockTabs = if (detachedSearch != null) tabs.filterNot { it.index == CAJUZ_SEARCH_ACTION_ID } else tabs
    val ids = dockTabs.map { it.index }
    val selectedIndex = ids.indexOf(currentTab)
    var lastDockIndex by remember { mutableStateOf(selectedIndex.coerceAtLeast(0)) }
    androidx.compose.runtime.SideEffect { if (selectedIndex >= 0) lastDockIndex = selectedIndex }
    val target = if (selectedIndex >= 0) selectedIndex.toFloat() else lastDockIndex.coerceIn(0, dockTabs.lastIndex).toFloat()
    val presence by animateFloatAsState(
        targetValue = if (selectedIndex >= 0) 1f else 0f,
        animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.88f, stiffness = 420f),
        label = "dock-selection-presence"
    )
    val movingPosition = remember { Animatable(target) }
    LaunchedEffect(target, ids, pagerTabOrder, livePagerPosition, reducedMotion, selectedIndex >= 0) {
        snapshotFlow {
            if (selectedIndex < 0) null else livePagerPosition?.invoke()?.let { mapPagerPositionToNavPosition(it, pagerTabOrder, ids) }
        }.collectLatest { live ->
            if (live != null || reducedMotion) movingPosition.snapTo(live ?: target)
            else movingPosition.animateTo(target, spring(dampingRatio = 0.82f, stiffness = 380f))
        }
    }
    val at = movingPosition.value.coerceIn(0f, dockTabs.lastIndex.toFloat())
    val editEnabled = onMoveTab != null || onHideTab != null || onEditTabs != null
    val editLabel = stringResource(R.string.nav_tab_edit_bar)
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    var menuId by remember { mutableStateOf<Int?>(null) }
    val density = LocalDensity.current
    val textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold)
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
    val shape = if (classicMode) RectangleShape else androidx.compose.foundation.shape.RoundedCornerShape(28.dp)
    Row(
        modifier.fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = if (classicMode) 6.dp else 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The dock and magnifier are independent surfaces sampling the same scrolling scene.
        WuppGlassContainer(
            modifier = Modifier.weight(1f).height(56.dp).testTag("cajuz-module-dock"),
            shape = shape, backdropState = backdropState, classicMode = classicMode,
            elevation = 3.dp, blurRadius = 16.dp, refractionHeight = 6.dp, refractionAmount = 8.dp
        ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp)) {
            val actionWidth = if (onTrailingClick != null && (trailingIcon != null || trailingDrawable != null)) 48.dp else 0.dp
            val widths = computeExpressiveNavSlotWidths((maxWidth-actionWidth).coerceAtLeast(0.dp), dockTabs.size, at, selected = showActiveLabel, selectionFraction = presence)
            if (widths.isNotEmpty()) {
                if (presence > 0.01f) {
                    val lower = kotlin.math.floor(at).toInt()
                    val upper = (lower + 1).coerceAtMost(dockTabs.lastIndex)
                    val fraction = at - lower
                    val start = widths.take(lower).fold(0.dp) { a, b -> a + b }
                    val nextStart = widths.take(upper).fold(0.dp) { a, b -> a + b }
                    val offset = start + (nextStart - start) * fraction
                    val width = widths[lower] + (widths[upper] - widths[lower]) * fraction
                    Box(Modifier.offset(x = offset).width(width).fillMaxHeight()
                        .padding(horizontal = 1.dp).alpha(presence)
                        .background(colors.pillActiveBg, androidx.compose.foundation.shape.RoundedCornerShape(24.dp)))
                }
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    dockTabs.forEachIndexed { index, tab ->
                        val isSelected = index == selectedIndex
                        val showTitle = showActiveLabel && isSelected && abs(at - index) < 0.16f
                        val targetTint = if (isSelected) colors.pillActiveText else colors.textPrimary
                        val tint by animateColorAsState(targetTint,
                            animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
                            label = "expressive-module-tint-${tab.index}")
                        val titleWidth = with(density) {
                            textMeasurer.measure(tab.label, style = textStyle, maxLines = 1, softWrap = false).size.width.toDp()
                        }
                        val horizontal = showTitle && widths[index] >= titleWidth + 48.dp
                        val icon: @Composable () -> Unit = {
                            Box(Modifier.size(width = if (horizontal) 32.dp else 30.dp, height = 24.dp), contentAlignment = Alignment.Center) {
                                if (tab.index == CAJUZ_PROFILE_TAB_ID && profileIcon != null) {
                                    profileIcon(Modifier)
                                } else if (tab.drawableRes != null) {
                                    Icon(painter = painterResource(tab.drawableRes), contentDescription = null,
                                        tint = tint, modifier = Modifier.size(21.dp))
                                } else if (tab.imageVector != null) {
                                    Icon(imageVector = tab.imageVector, contentDescription = null,
                                        tint = tint, modifier = Modifier.size(21.dp))
                                }
                                if (tab.badgeCount > 0) {
                                    Box(
                                        Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp)
                                            .defaultMinSize(minWidth = 15.dp, minHeight = 15.dp)
                                            .background(colors.brightGreen, CircleShape)
                                            .border(1.dp, colors.elevatedBar, CircleShape)
                                            .padding(horizontal = 3.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(if (tab.badgeCount > 99) "99+" else tab.badgeCount.toString(),
                                            color = colors.brightGreen.contrastingContentColor(),
                                            fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        val title: @Composable (Modifier) -> Unit = { titleModifier ->
                            Text(tab.label, modifier = titleModifier, style = textStyle,
                                color = tint, maxLines = 1, softWrap = false,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                overflow = TextOverflow.Ellipsis)
                        }
                        Box(
                            Modifier.weight(widths[index].value.coerceAtLeast(0.1f)).fillMaxHeight()
                                .then(if (tab.index == CAJUZ_SEARCH_ACTION_ID) Modifier.testTag("global-search-button") else Modifier)
                                .semantics { contentDescription = tab.label; if (tab.index != CAJUZ_SEARCH_ACTION_ID) this.selected = isSelected }
                                .combinedClickable(
                                    role = if (tab.index == CAJUZ_SEARCH_ACTION_ID) androidx.compose.ui.semantics.Role.Button else androidx.compose.ui.semantics.Role.Tab,
                                    onClick = { onSelectTab(tab.index) },
                                    onLongClick = if (editEnabled) { { menuId = tab.index } } else null,
                                    onLongClickLabel = if (editEnabled) editLabel else null
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            NavTabLongPressMenu(
                                expanded = menuId == tab.index,
                                tabId = tab.index,
                                visibleIds = ids,
                                isLtr = isLtr,
                                onDismiss = { menuId = null },
                                onMoveTab = onMoveTab,
                                onHideTab = onHideTab,
                                onEditTabs = onEditTabs
                            )
                            if (horizontal) {
                                Row(Modifier.padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    icon()
                                    title(Modifier.weight(1f, fill = false))
                                }
                            } else if (showTitle) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center) {
                                    icon()
                                    title(Modifier.fillMaxWidth().padding(horizontal = 2.dp))
                                }
                            } else icon()
                        }
                    }
                    if(actionWidth>0.dp && onTrailingClick!=null) {
                        IconButton(onClick=onTrailingClick,modifier=Modifier.width(actionWidth).fillMaxHeight().testTag("global-search-button")) {
                            if(trailingDrawable!=null)Icon(painterResource(trailingDrawable),trailingDescription,tint=colors.textPrimary)
                            else trailingIcon?.let{Icon(it,trailingDescription,tint=colors.textPrimary)}
                        }
                    }
                }
            }
        }
        }
        if (detachedSearch != null) {
            val atFeed = currentTab == CAJUZ_FEED_TAB_ID
            val accessibleLabel = if (atFeed) detachedSearch.label else stringResource(R.string.carluz_feed)
            val actionPresence by animateFloatAsState(if (atFeed) 1f else 0f,
                animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.86f, stiffness = 420f),
                label = "discovery-circle-presence")
            val actionTint by animateColorAsState(
                if (atFeed) colors.accentGreen else colors.textPrimary,
                animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "discovery-circle-tint"
            )
            WuppGlassContainer(
                modifier = Modifier.size(56.dp).testTag("global-search-button")
                    .semantics { contentDescription = accessibleLabel; selected = atFeed }
                    .combinedClickable(
                        role = androidx.compose.ui.semantics.Role.Button,
                        onClick = { onSelectTab(CAJUZ_SEARCH_ACTION_ID) },
                        onLongClick = if (onHideTab != null || onEditTabs != null) ({ menuId = CAJUZ_SEARCH_ACTION_ID }) else null,
                        onLongClickLabel = if (onHideTab != null || onEditTabs != null) editLabel else null
                    ),
                shape = CircleShape, backdropState = backdropState, classicMode = classicMode,
                elevation = 3.dp, blurRadius = 16.dp, refractionHeight = 6.dp, refractionAmount = 8.dp,
                contentAlignment = Alignment.Center
            ) {
                if (actionPresence > 0.01f) Box(Modifier.matchParentSize().padding(4.dp)
                    .background(colors.pillActiveBg.copy(alpha = .55f * actionPresence), CircleShape))
                Icon(navTabIcon(CAJUZ_SEARCH_ACTION_ID), contentDescription = null, tint = actionTint,
                    modifier = Modifier.size(25.dp))
                NavTabLongPressMenu(
                    expanded = menuId == CAJUZ_SEARCH_ACTION_ID, tabId = CAJUZ_SEARCH_ACTION_ID,
                    visibleIds = listOf(CAJUZ_SEARCH_ACTION_ID), isLtr = isLtr,
                    onDismiss = { menuId = null }, onMoveTab = null, onHideTab = onHideTab, onEditTabs = onEditTabs
                )
            }
        }
    }
}


/** Long-press menu on a bottom bar tab: move it, hide it, or open the full editor. */
@Composable
private fun NavTabLongPressMenu(
    expanded: Boolean,
    tabId: Int,
    visibleIds: List<Int>,
    isLtr: Boolean,
    onDismiss: () -> Unit,
    onMoveTab: ((tabId: Int, step: Int) -> Unit)?,
    onHideTab: ((tabId: Int) -> Unit)?,
    onEditTabs: (() -> Unit)?
) {
    val position = visibleIds.indexOf(tabId)
    // Steps are in tab-list order; on right-to-left layouts the first tab sits on the right.
    val leftStep = if (isLtr) -1 else 1
    val canMoveLeft = position >= 0 && (position + leftStep) in visibleIds.indices
    val canMoveRight = position >= 0 && (position - leftStep) in visibleIds.indices
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (onMoveTab != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.nav_tab_move_left)) },
                leadingIcon = { Icon(Icons.Rounded.ChevronLeft, contentDescription = null) },
                enabled = canMoveLeft,
                onClick = {
                    onDismiss()
                    onMoveTab(tabId, leftStep)
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.nav_tab_move_right)) },
                leadingIcon = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                enabled = canMoveRight,
                onClick = {
                    onDismiss()
                    onMoveTab(tabId, -leftStep)
                }
            )
        }
        if (onHideTab != null && tabId != CAJUZ_PROFILE_TAB_ID) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.nav_tab_hide)) },
                leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
                enabled = tabId == CAJUZ_SEARCH_ACTION_ID || visibleIds.count { it != CAJUZ_SEARCH_ACTION_ID } > 1,
                onClick = {
                    onDismiss()
                    onHideTab(tabId)
                }
            )
        }
        if (onEditTabs != null) {
            if (onMoveTab != null || onHideTab != null) HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.nav_tab_edit_bar)) },
                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onEditTabs()
                }
            )
        }
    }
}

