package io.github.lovislog.lexi

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * Two-tier non-recursive live GPU backdrop layers:
 * - [ambient]: records background + subtle ambient atmosphere behind in-page surfaces.
 * - [scene]: records ambient + full-bleed scrolling page content behind floating chrome (dock, sheet, dialog).
 */
internal data class BackdropState(
    val ambient: GraphicsLayer? = null,
    val scene: GraphicsLayer? = null,
)

internal val LocalBackdrop = staticCompositionLocalOf { BackdropState() }
internal val LocalDockBottomInset = staticCompositionLocalOf { 0.dp }

// Liquid Glass AGSL shader with curved edge refraction, subtle chromatic dispersion at the lens rim,
// directional Fresnel caustic highlight, and perceptual vibrancy boost.
private const val LiquidGlassAgsl = """
uniform shader content;
uniform float2 extent;
uniform float radius;
uniform float bevel;

half4 main(float2 xy) {
    float2 p = xy - extent;
    float2 q = abs(p) - extent + radius;
    float2 v = max(q, 0.0);
    float len = length(v);
    float depth = radius - (len + min(max(q.x, q.y), 0.0));
    float rim = 1.0 - smoothstep(0.0, bevel, depth);
    float2 n = sign(p) * v / max(len, 0.001);
    float refractMag = bevel * 1.55 * rim * rim;
    float2 uvBase = xy - n * refractMag;
    float dispersion = bevel * 0.16 * rim * rim;
    half r = content.eval(uvBase - n * dispersion).r;
    half g = content.eval(uvBase).g;
    half b = content.eval(uvBase + n * dispersion).b;
    half3 rgb = half3(r, g, b);
    half luma = dot(rgb, half3(0.2126, 0.7152, 0.0722));
    rgb = mix(half3(luma), rgb, 1.28);
    float light = dot(n, float2(-0.52, -0.854));
    float specular = max(light, -0.52 * light) * rim * rim;
    float fresnel = pow(rim, 2.2) * 0.14;
    rgb += half3(specular * 0.40 + fresnel - rim * 0.04);
    return half4(clamp(rgb, 0.0, 1.0), 1.0);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun opticalEffect(blur: AndroidRenderEffect, size: IntSize, radius: Float, bevel: Float): RenderEffect {
    val shader = RuntimeShader(LiquidGlassAgsl).apply {
        setFloatUniform("extent", size.width / 2f, size.height / 2f)
        setFloatUniform("radius", minOf(radius, minOf(size.width, size.height) / 2f))
        setFloatUniform("bevel", bevel)
    }
    val lens = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
    return AndroidRenderEffect.createChainEffect(lens, blur).asComposeRenderEffect()
}

@Composable
internal fun LiquidGlassBackdrop(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    cornerRadius: Dp = 18.dp,
    variant: GlassVariant = GlassVariant.CARD,
    useSceneBackdrop: Boolean = variant != GlassVariant.CARD,
    customBackdrop: GraphicsLayer? = null,
    customBackdropOrigin: (() -> Offset)? = null,
    elevation: Dp = when (variant) {
        GlassVariant.CARD -> 0.dp
        GlassVariant.CHROME -> if (useSceneBackdrop || customBackdrop != null) 10.dp else 4.dp
        GlassVariant.SHEET -> 16.dp
    },
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalLexiGlass.current
    val backdrop = LocalBackdrop.current
    val source = when {
        variant == GlassVariant.CARD || Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> null
        customBackdrop != null -> customBackdrop
        useSceneBackdrop -> backdrop.scene
        else -> backdrop.ambient
    }
    val fill = when (variant) {
        GlassVariant.CARD -> glass.cardFillTop
        GlassVariant.CHROME -> when {
            customBackdrop != null -> glass.chrome.copy(alpha = if (glass.isDark) 0.62f else 0.66f)
            source != null -> glass.chrome
            else -> glass.chrome.copy(alpha = 0.96f)
        }
        GlassVariant.SHEET -> if (source != null) glass.sheet else glass.sheet.copy(alpha = 0.98f)
    }
    val surface = if (variant == GlassVariant.CARD) {
        modifier
            .clip(shape)
            .border(0.6.dp, glass.insetBorder, shape)
    } else {
        val edge = remember(glass) {
            Brush.linearGradient(
                0f to glass.rimTopLeft,
                0.24f to glass.rimMiddle,
                0.70f to glass.rimMiddle,
                1f to glass.rimBottomRight,
            )
        }
        modifier
            .shadow(elevation, shape, clip = false, ambientColor = glass.shadow, spotColor = glass.shadow)
            .clip(shape)
            .border(0.9.dp, edge, shape)
    }
    Box(surface) {
        if (source != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BlurredBackdrop(
                source = source,
                cornerRadius = cornerRadius,
                variant = variant,
                highBlur = useSceneBackdrop || customBackdrop != null,
                sourceOrigin = customBackdropOrigin,
                ambientFallback = if (customBackdrop != null) backdrop.ambient else null,
            )
        }
        Box(Modifier.matchParentSize().background(fill))
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
@Composable
private fun BoxScope.BlurredBackdrop(
    source: GraphicsLayer,
    cornerRadius: Dp,
    variant: GlassVariant,
    highBlur: Boolean,
    sourceOrigin: (() -> Offset)? = null,
    ambientFallback: GraphicsLayer? = null,
) {
    val density = LocalDensity.current
    val radius = with(density) { cornerRadius.toPx() }
    val bevel = with(density) { 8.5.dp.toPx() }
    val blur = with(density) { (if (highBlur) 16.dp else 6.dp).toPx() }
    val optical = variant == GlassVariant.CHROME && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    // Read position strictly inside drawWithContent so moving chrome invalidates draw only, never recomposes.
    val position = remember { mutableStateOf(Offset.Zero) }
    val effect = remember(blur, bounds, radius, bevel, optical) {
        val frost = AndroidRenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        if (optical && bounds != IntSize.Zero) {
            opticalEffect(frost, bounds, radius, bevel)
        } else frost.asComposeRenderEffect()
    }
    Box(
        Modifier.matchParentSize()
            .onGloballyPositioned { position.value = it.positionInRoot() }
            .onSizeChanged { if (optical) bounds = it }
            .graphicsLayer {
                clip = true
                renderEffect = effect
            }
            .drawWithContent {
                val pos = position.value
                // When sampling a transparent-padded LazyColumn layer, paint the sibling ambient
                // background first so empty list areas stay luminous instead of turning opaque black
                // through the AGSL refraction shader.
                if (ambientFallback != null) {
                    withTransform({ translate(-pos.x, -pos.y) }) { drawLayer(ambientFallback) }
                }
                val origin = sourceOrigin?.invoke() ?: Offset.Zero
                val offset = pos - origin
                withTransform({ translate(-offset.x, -offset.y) }) { drawLayer(source) }
            },
    )
}

/**
 * Masks the top (and optionally bottom) of a scrolling list/column so sharp cards dissolve smoothly
 * before reaching floating chrome or viewport edges, keeping the underlying AtmosphereLayer clouds
 * 100% seamless with zero dividing line.
 */
internal fun Modifier.edgeListFadeMask(
    topSolidHeight: Dp,
    topFadeHeight: Dp = 30.dp,
    bottomSolidHeight: Dp = 0.dp,
    bottomFadeHeight: Dp = 0.dp,
    topMinAlpha: Float = 0f,
    bottomMinAlpha: Float = 0f,
): Modifier = composed {
    val density = LocalDensity.current
    val hasTop = topSolidHeight > 0.dp || topFadeHeight > 0.dp
    val topClearPx = with(density) { (topSolidHeight - 6.dp).coerceAtLeast(0.dp).toPx() }
    val topEndPx = with(density) { (topSolidHeight + topFadeHeight).toPx() }
    val hasBottom = bottomSolidHeight > 0.dp || bottomFadeHeight > 0.dp
    val botClearPx = with(density) { (bottomSolidHeight - 6.dp).coerceAtLeast(0.dp).toPx() }
    val botEndPx = with(density) { (bottomSolidHeight + bottomFadeHeight).toPx() }
    val clampedTopMin = topMinAlpha.coerceIn(0f, 0.9f)
    val clampedBotMin = bottomMinAlpha.coerceIn(0f, 0.9f)
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (size.height > 1f && (hasTop || hasBottom)) {
                val h = size.height
                val stops = ArrayList<Pair<Float, Color>>(8)
                var topBound = 0f
                if (hasTop) {
                    val topStart = (topClearPx / h).coerceIn(0f, 0.44f)
                    val topEnd = (topEndPx / h).coerceIn(topStart + 0.01f, 0.48f)
                    val topMid = (topStart + topEnd) * 0.5f
                    val midAlpha = clampedTopMin + (1f - clampedTopMin) * 0.54f
                    stops.add(0f to Color.Black.copy(alpha = clampedTopMin))
                    if (topStart > 0.001f) {
                        stops.add(topStart to Color.Black.copy(alpha = clampedTopMin))
                    }
                    stops.add(topMid to Color.Black.copy(alpha = midAlpha))
                    stops.add(topEnd to Color.Black)
                    topBound = topEnd
                } else {
                    stops.add(0f to Color.Black)
                }
                if (hasBottom) {
                    val botStart = ((h - botEndPx) / h).coerceIn((topBound + 0.01f).coerceAtMost(0.97f), 0.98f)
                    val botClear = ((h - botClearPx) / h).coerceIn((botStart + 0.01f).coerceAtMost(0.995f), 1f)
                    val botMid = (botStart + botClear) * 0.5f
                    val midAlpha = clampedBotMin + (1f - clampedBotMin) * 0.54f
                    stops.add(botStart to Color.Black)
                    stops.add(botMid to Color.Black.copy(alpha = midAlpha))
                    if (botClear < 0.999f) {
                        stops.add(botClear to Color.Black.copy(alpha = clampedBotMin))
                    }
                    stops.add(1f to Color.Black.copy(alpha = clampedBotMin))
                } else {
                    stops.add(1f to Color.Black)
                }
                drawRect(
                    brush = Brush.verticalGradient(*stops.toTypedArray()),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
}

/**
 * Pure optical blur veil over the top zone using ONLY the sibling [listLayer] (no flat background tint!),
 * so scrolled cards melt softly into frosted glass while the status bar & cloud background remain completely seamless.
 */
@Composable
internal fun TopEdgeFadeOverlay(
    listLayer: GraphicsLayer,
    solidHeight: Dp,
    fadeHeight: Dp = 28.dp,
    modifier: Modifier = Modifier,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val totalHeight = solidHeight + fadeHeight
    if (totalHeight <= 0.dp) return
    val density = LocalDensity.current
    val blurPx = with(density) { (if (solidHeight > 0.dp) 20.dp else 14.dp).toPx() }
    val blurEffect = remember(blurPx) {
        AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
    }
    // Feather alpha cleanly so no seam can ever appear under the status bar or floating header.
    val maskBrush = remember(solidHeight, fadeHeight) {
        if (solidHeight <= 0.dp) {
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.28f),
                0.22f to Color.Black.copy(alpha = 0.68f),
                0.60f to Color.Black.copy(alpha = 0.44f),
                1f to Color.Transparent,
            )
        } else {
            val solidRatio = (solidHeight / totalHeight).coerceIn(0.15f, 0.90f)
            val peakStop = (solidRatio * 0.85f).coerceIn(0.14f, solidRatio)
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.10f to Color.Black.copy(alpha = 0.55f),
                peakStop to Color.Black.copy(alpha = 0.82f),
                solidRatio to Color.Black.copy(alpha = 0.58f),
                1f to Color.Transparent,
            )
        }
    }
    Box(
        modifier.fillMaxWidth().height(totalHeight)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(brush = maskBrush, blendMode = BlendMode.DstIn)
            },
    ) {
        Box(
            Modifier.matchParentSize()
                .graphicsLayer {
                    clip = true
                    renderEffect = blurEffect
                }
                .drawWithContent {
                    drawLayer(listLayer)
                },
        )
    }
}

/**
 * Exact symmetric mirror of [TopEdgeFadeOverlay] for the bottom floating bar or IME keyboard edge:
 * translates [listLayer] by the overlay's offset relative to [listOrigin] so the blurred cards
 * align pixel-perfectly beneath floating bottom chrome (manage bar or dock) or softly dissolve
 * above an open keyboard with zero dead blank gap.
 */
@Composable
internal fun BottomEdgeFadeOverlay(
    listLayer: GraphicsLayer,
    listOrigin: () -> Offset,
    solidHeight: Dp,
    fadeHeight: Dp = 30.dp,
    modifier: Modifier = Modifier,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val totalHeight = solidHeight + fadeHeight
    if (totalHeight <= 0.dp) return
    val density = LocalDensity.current
    val blurPx = with(density) { (if (solidHeight > 0.dp) 20.dp else 12.dp).toPx() }
    val blurEffect = remember(blurPx) {
        AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
    }
    val position = remember { mutableStateOf(Offset.Zero) }
    val maskBrush = remember(solidHeight, fadeHeight) {
        if (solidHeight <= 0.dp) {
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.42f to Color.Black.copy(alpha = 0.42f),
                0.82f to Color.Black.copy(alpha = 0.68f),
                1f to Color.Black.copy(alpha = 0.36f),
            )
        } else {
            val fadeRatio = (fadeHeight / totalHeight).coerceIn(0.12f, 0.78f)
            val peakStop = (fadeRatio + (1f - fadeRatio) * 0.25f).coerceIn(fadeRatio + 0.02f, 0.88f)
            Brush.verticalGradient(
                0f to Color.Transparent,
                fadeRatio to Color.Black.copy(alpha = 0.56f),
                peakStop to Color.Black.copy(alpha = 0.82f),
                0.92f to Color.Black.copy(alpha = 0.55f),
                1f to Color.Transparent,
            )
        }
    }
    Box(
        modifier.fillMaxWidth().height(totalHeight)
            .onGloballyPositioned { position.value = it.positionInRoot() }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(brush = maskBrush, blendMode = BlendMode.DstIn)
            },
    ) {
        Box(
            Modifier.matchParentSize()
                .graphicsLayer {
                    clip = true
                    renderEffect = blurEffect
                }
                .drawWithContent {
                    val offset = position.value - listOrigin()
                    withTransform({ translate(-offset.x, -offset.y) }) { drawLayer(listLayer) }
                },
        )
    }
}

internal fun Modifier.liquidPress(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.955f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val pressure by animateFloatAsState(
        if (pressed) 1f else 0f,
        spring(
            dampingRatio = if (pressed) 0.78f else 0.46f,
            stiffness = if (pressed) 1200f else 440f,
        ),
        label = "Liquid tactile press",
    )
    graphicsLayer {
        val compression = (1f - pressedScale) * pressure
        scaleX = 1f - compression * 0.82f
        scaleY = 1f - compression
    }
}
