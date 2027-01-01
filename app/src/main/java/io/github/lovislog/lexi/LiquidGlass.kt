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

// Apple iOS 26–grade Liquid Glass AGSL surface shader:
// - Analytical C1-continuous SDF gradient on BOTH straight edges and rounded corners (never zero on flats).
// - Adaptive thin bevel scaled to surface geometry so compact 40dp pills/circles stay sleek and distortion-free.
// - Crisp hairline specular rim & dark-mode-aware optical absorption (no chunky foggy white inner halo).
private const val LiquidGlassSurfaceAgsl = """
uniform shader content;
uniform float2 extent;
uniform float radius;
uniform float bevel;
uniform float isDark;

half4 main(float2 xy) {
    float2 p = xy - extent;
    float2 b = max(extent - radius, 0.0);
    float2 q = abs(p) - b;
    float2 outside = max(q, 0.0);
    float outLen = length(outside);
    float sdf = outLen + min(max(q.x, q.y), 0.0) - radius;
    float depth = max(-sdf, 0.0);
    float2 gradAbs = (outLen > 0.0001)
        ? (outside / outLen)
        : ((q.x > q.y) ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 n = sign(p) * gradAbs;

    float rim = 1.0 - smoothstep(0.0, bevel, depth);
    float2 refractDir = float2(n.x * 0.85, n.y * 0.30);
    float refractMag = bevel * 0.32 * rim * rim;
    float2 boundsMax = max(extent * 2.0 - float2(0.5), float2(0.5));
    float2 uvBase = clamp(xy - refractDir * refractMag, float2(0.5), boundsMax);
    half3 rgb = content.eval(uvBase).rgb;

    half luma = dot(rgb, half3(0.2126, 0.7152, 0.0722));
    rgb = mix(half3(luma), rgb, mix(1.16, 1.10, isDark));

    float light = dot(n, float2(-0.56, -0.828));
    float edgeLine = 1.0 - smoothstep(0.0, max(bevel * 0.22, 1.6), depth);
    float specDirectional = max(light, 0.0) * 0.78 + 0.14;
    float darkScale = mix(1.0, 0.32, isDark);
    float highlight = (specDirectional * edgeLine * 0.20 + pow(rim, 3.2) * 0.03) * darkScale;
    float edgeShadow = rim * (1.0 - edgeLine) * mix(0.02, 0.035, isDark);
    rgb += half3(highlight - edgeShadow);
    return half4(clamp(rgb, 0.0, 1.0), 1.0);
}
"""

// Interactive crystal Liquid Glass droplet lens shader (for sliding/held LiquidSelector lens):
// - Slight optical dome magnification at the interior when lifted/gliding.
// - Vivid curved glass edge refraction with subtle RGB chromatic prism dispersion along the lip.
// - Razor-thin diagonal specular rim matching iOS 26 Liquid Glass tab bar droplets.
internal const val LiquidDropletLensAgsl = """
uniform shader content;
uniform float2 extent;
uniform float radius;
uniform float bevel;
uniform float motion;
uniform float isDark;

half4 main(float2 xy) {
    float2 p = xy - extent;
    float2 b = max(extent - radius, 0.0);
    float2 q = abs(p) - b;
    float2 outside = max(q, 0.0);
    float outLen = length(outside);
    float sdf = outLen + min(max(q.x, q.y), 0.0) - radius;
    float depth = max(-sdf, 0.0);
    float2 gradAbs = (outLen > 0.0001)
        ? (outside / outLen)
        : ((q.x > q.y) ? float2(1.0, 0.0) : float2(0.0, 1.0));
    float2 n = sign(p) * gradAbs;

    float rim = 1.0 - smoothstep(0.0, bevel, depth);
    float rimPow = pow(rim, 2.4);
    float2 domeUv = extent + p * (1.0 - 0.035 * motion * (1.0 - rim * 0.4));
    // Keep horizontal curved caps gently refractive while suppressing vertical inward pull
    // so text strokes never reflect or duplicate along the top and bottom rims.
    float2 refractDir = float2(n.x * 0.90, n.y * 0.14);
    float refractMag = bevel * 0.24 * rimPow * motion;
    float2 boundsMax = max(extent * 2.0 - float2(0.5), float2(0.5));
    float2 uvBase = clamp(domeUv - refractDir * refractMag, float2(0.5), boundsMax);
    half3 rgb = content.eval(uvBase).rgb;

    half luma = dot(rgb, half3(0.2126, 0.7152, 0.0722));
    rgb = mix(half3(luma), rgb, 1.0 + 0.08 * motion);

    float edgeLine = 1.0 - smoothstep(0.0, max(bevel * 0.15, 1.8), depth);
    float crystalLift = mix(0.02, 0.025, isDark) * motion;
    rgb += half3(edgeLine * mix(0.18, 0.20, isDark) * motion + crystalLift);
    return half4(clamp(rgb, 0.0, 1.0), 1.0);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun opticalEffect(
    blur: AndroidRenderEffect,
    size: IntSize,
    radius: Float,
    bevel: Float,
    isDark: Boolean,
): RenderEffect {
    val shader = RuntimeShader(LiquidGlassSurfaceAgsl).apply {
        setFloatUniform("extent", size.width / 2f, size.height / 2f)
        setFloatUniform("radius", minOf(radius, minOf(size.width, size.height) / 2f))
        setFloatUniform("bevel", bevel)
        setFloatUniform("isDark", if (isDark) 1f else 0f)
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
    tintOverlay: Color? = null,
    elevation: Dp = when (variant) {
        GlassVariant.CARD -> 0.dp
        GlassVariant.CHROME -> if (useSceneBackdrop || customBackdrop != null) 6.dp else 3.dp
        GlassVariant.SHEET -> 14.dp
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
    val fill = when {
        tintOverlay != null -> tintOverlay
        variant == GlassVariant.CARD -> glass.cardFillTop
        variant == GlassVariant.CHROME -> when {
            customBackdrop != null -> glass.chrome.copy(alpha = if (glass.isDark) 0.44f else 0.50f)
            source != null -> glass.chrome
            else -> glass.chrome.copy(alpha = 0.94f)
        }
        else -> if (source != null) glass.sheet else glass.sheet.copy(alpha = 0.98f)
    }
    val rimWidth = if (glass.isDark) 0.55.dp else 0.65.dp
    val surface = if (variant == GlassVariant.CARD) {
        modifier
            .clip(shape)
            .border(0.6.dp, glass.insetBorder, shape)
    } else {
        val edge = remember(glass) {
            Brush.linearGradient(
                0f to glass.rimTopLeft,
                0.28f to glass.rimMiddle,
                0.72f to glass.rimMiddle,
                1f to glass.rimBottomRight,
            )
        }
        val effectiveElevation = if (glass.isDark) elevation * 0.65f else elevation
        modifier
            .shadow(effectiveElevation, shape, clip = false, ambientColor = glass.shadow, spotColor = glass.shadow)
            .clip(shape)
            .border(rimWidth, edge, shape)
    }
    val topSheen = remember(glass, variant) {
        if (variant == GlassVariant.CHROME) {
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (glass.isDark) 0.06f else 0.24f),
                0.42f to Color.Transparent,
                1f to Color.Black.copy(alpha = if (glass.isDark) 0.08f else 0.02f),
            )
        } else null
    }
    Box(surface) {
        if (source != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BlurredBackdrop(
                source = source,
                cornerRadius = cornerRadius,
                variant = variant,
                highBlur = useSceneBackdrop || customBackdrop != null,
                isDark = glass.isDark,
                sourceOrigin = customBackdropOrigin,
                ambientFallback = if (customBackdrop != null) backdrop.ambient else null,
            )
        }
        Box(Modifier.matchParentSize().background(fill))
        if (topSheen != null) {
            Box(Modifier.matchParentSize().background(topSheen))
        }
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
    isDark: Boolean,
    sourceOrigin: (() -> Offset)? = null,
    ambientFallback: GraphicsLayer? = null,
) {
    val density = LocalDensity.current
    val radius = with(density) { cornerRadius.toPx() }
    val maxBevel = with(density) { 5.5.dp.toPx() }
    val blur = with(density) { (if (highBlur) 19.dp else 8.dp).toPx() }
    val optical = variant == GlassVariant.CHROME && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    // Read position strictly inside drawWithContent so moving chrome invalidates draw only, never recomposes.
    val position = remember { mutableStateOf(Offset.Zero) }
    val effect = remember(blur, bounds, radius, maxBevel, optical, isDark) {
        val frost = AndroidRenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        if (optical && bounds.width > 0 && bounds.height > 0) {
            val minDim = minOf(bounds.width, bounds.height).toFloat()
            val adaptiveBevel = minOf(minDim * 0.20f, maxBevel).coerceAtLeast(2.5f)
            opticalEffect(frost, bounds, radius, adaptiveBevel, isDark)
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
    isotropic: Boolean = true,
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
        scaleX = 1f - compression * (if (isotropic) 1f else 0.88f)
        scaleY = 1f - compression
    }
}
