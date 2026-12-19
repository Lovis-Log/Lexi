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
import androidx.compose.ui.graphics.Brush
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
 * - [scene]: records ambient + full-bleed scrolling page content behind floating chrome (dock, sheet).
 */
internal data class BackdropState(
    val ambient: GraphicsLayer? = null,
    val scene: GraphicsLayer? = null,
)

internal val LocalBackdrop = staticCompositionLocalOf { BackdropState() }
internal val LocalDockBottomInset = staticCompositionLocalOf { 0.dp }

// Rounded-rectangle distance and its analytic normal. Only the curved edge of the
// lens displaces the image. The centre gets a single sample of the blurred scene.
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
    float2 uv = xy - n * (bevel * 1.35 * rim);
    half3 rgb = content.eval(uv).rgb;
    half luma = dot(rgb, half3(0.2126, 0.7152, 0.0722));
    rgb = mix(half3(luma), rgb, 1.22);
    float light = dot(n, float2(-0.55, -0.835));
    float highlight = max(light, -0.58 * light) * rim * rim;
    rgb += half3(highlight * 0.32 - rim * 0.055);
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
    shape: Shape = RoundedCornerShape(22.dp),
    cornerRadius: Dp = 22.dp,
    variant: GlassVariant = GlassVariant.CARD,
    useSceneBackdrop: Boolean = variant != GlassVariant.CARD,
    elevation: Dp = when (variant) {
        GlassVariant.CARD -> 0.dp
        GlassVariant.CHROME -> if (useSceneBackdrop) 12.dp else 5.dp
        GlassVariant.SHEET -> 18.dp
    },
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalLexiGlass.current
    val backdrop = LocalBackdrop.current
    // Content cards never sample the scene. Pre-Android 12 devices must not
    // replay sharp text through a translucent control when blur is unavailable.
    val source = when {
        variant == GlassVariant.CARD || Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> null
        useSceneBackdrop -> backdrop.scene
        else -> backdrop.ambient
    }
    val fill = when (variant) {
        GlassVariant.CARD -> glass.cardFillTop
        GlassVariant.CHROME -> if (source != null) glass.chrome else glass.chrome.copy(alpha = 0.97f)
        GlassVariant.SHEET -> if (source != null) glass.sheet else glass.sheet.copy(alpha = 0.99f)
    }
    val surface = if (variant == GlassVariant.CARD) {
        modifier.clip(shape)
    } else {
        val edge = remember(glass) {
            Brush.linearGradient(
                0f to glass.rimTopLeft, 0.26f to glass.rimMiddle,
                0.68f to glass.rimMiddle, 1f to glass.rimBottomRight,
            )
        }
        modifier.shadow(elevation, shape, clip = false, ambientColor = glass.shadow, spotColor = glass.shadow)
            .clip(shape)
            .border(0.8.dp, edge, shape)
    }
    Box(surface) {
        if (source != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BlurredBackdrop(source, cornerRadius, variant, useSceneBackdrop)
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
    source: GraphicsLayer, cornerRadius: Dp, variant: GlassVariant, useScene: Boolean,
) {
    val density = LocalDensity.current
    val radius = with(density) { cornerRadius.toPx() }
    val bevel = with(density) { 7.dp.toPx() }
    val blur = with(density) { (if (useScene) 14.dp else 4.dp).toPx() }
    // Sheets change height throughout a drag and have square lower corners.
    // Use the shape's outline for their edge and keep the blur independent of size.
    val optical = variant == GlassVariant.CHROME && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var position by remember { mutableStateOf(Offset.Zero) }
    val effect = remember(blur, bounds, radius, bevel, optical) {
        val frost = AndroidRenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        if (optical && bounds != IntSize.Zero) {
            opticalEffect(frost, bounds, radius, bevel)
        } else frost.asComposeRenderEffect()
    }
    Box(
        Modifier.matchParentSize()
            .onGloballyPositioned { position = it.positionInRoot() }
            .onSizeChanged { if (optical) bounds = it }
            .graphicsLayer {
                clip = true
                renderEffect = effect
            }
            .drawWithContent {
                withTransform({ translate(-position.x, -position.y) }) { drawLayer(source) }
            },
    )
}

internal fun Modifier.liquidPress(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.982f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val pressure by animateFloatAsState(
        if (pressed) 1f else 0f,
        spring(dampingRatio = if (pressed) 0.86f else 0.52f, stiffness = if (pressed) 1700f else 560f),
        label = "Press and release",
    )
    graphicsLayer {
        val compression = (1f - pressedScale) * pressure
        scaleX = 1f - compression * 0.68f
        scaleY = 1f - compression
    }
}
