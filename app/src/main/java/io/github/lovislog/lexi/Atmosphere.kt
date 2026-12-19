package io.github.lovislog.lexi

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val Ease = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
private val EaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
private const val BlurPadding = 132

private data class Drift(val x: Float, val y: Float, val scale: Float)
private data class Cloud(
    val diameter: Int, val duration: Int, val middle: Drift, val end: Drift,
)

private val Clouds = listOf(
    Cloud(260, 7_500, Drift(145f, 80f, 1.22f), Drift(55f, 185f, 0.94f)),
    Cloud(240, 8_500, Drift(-150f, 95f, 1.18f), Drift(-70f, -85f, 0.92f)),
    Cloud(270, 9_500, Drift(130f, -135f, 1.20f), Drift(-40f, -55f, 0.95f)),
)

@Composable
private fun rememberMotionActive(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val animatorEnabled = remember(context) {
        try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        } catch (_: Exception) {
            true
        }
    }
    return resumed && animatorEnabled
}

@Composable
internal fun AtmosphereLayer(modifier: Modifier = Modifier, pointer: () -> Offset = { Offset.Unspecified }) {
    val appearance = LocalAppearance.current
    val isDark = LocalLexiGlass.current.isDark
    val motionActive = rememberMotionActive()
    val cloudOpacity by animateFloatAsState(
        when (appearance.atmosphere) {
            Atmosphere.CLOUDS -> 1f
            Atmosphere.GRID -> 0.42f
            Atmosphere.STATIC -> 0f
        }, tween(500, easing = Ease), label = "Cloud opacity",
    )
    val meshOpacity by animateFloatAsState(
        if (appearance.atmosphere == Atmosphere.GRID) 1f else 0f,
        tween(500, easing = Ease), label = "Neural mesh opacity",
    )
    if (cloudOpacity <= 0.001f && meshOpacity <= 0.001f) return

    val cloudColors = remember(appearance.accent, isDark) {
        if (isDark) {
            when (appearance.accent) {
                Accent.BLUE -> listOf(Color(0xFF2563EB), Color(0xFF8B5CF6), Color(0xFF06B6D4))
                Accent.VIOLET -> listOf(Color(0xFF8B5CF6), Color(0xFF6366F1), Color(0xFF0EA5E9))
                Accent.MINT -> listOf(Color(0xFF14B8A6), Color(0xFF10B981), Color(0xFF3B82F6))
            }
        } else {
            when (appearance.accent) {
                Accent.BLUE -> listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6), Color(0xFF14B8A6))
                Accent.VIOLET -> listOf(Color(0xFF8B5CF6), Color(0xFF6366F1), Color(0xFF38BDF8))
                Accent.MINT -> listOf(Color(0xFF14B8A6), Color(0xFF34D399), Color(0xFF3B82F6))
            }
        }
    }
    if (cloudOpacity > 0.001f) {
        CloudLayer(modifier, cloudColors, isDark, motionActive) { cloudOpacity }
    }
    if (meshOpacity > 0.001f) {
        ParticleLayer(modifier, appearance.accent, isDark, motionActive, pointer) { meshOpacity }
    }
}

@Composable
private fun CloudLayer(
    modifier: Modifier,
    colors: List<Color>,
    isDark: Boolean,
    motionActive: Boolean,
    opacity: () -> Float,
) {
    val progress = if (motionActive) {
        val transition = rememberInfiniteTransition(label = "Cloud drift")
        Clouds.map { cloud ->
            transition.animateFloat(
                0f, 1f,
                infiniteRepeatable(tween(cloud.duration, easing = LinearEasing), RepeatMode.Reverse),
                label = "Cloud movement",
            )
        }
    } else {
        null
    }
    val filters = remember(colors) { colors.map { ColorFilter.tint(it) } }
    val masks = remember {
        Clouds.map { cloud ->
            val side = cloud.diameter + BlurPadding * 2
            val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ALPHA_8)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                maskFilter = BlurMaskFilter(75.3f, BlurMaskFilter.Blur.NORMAL)
            }
            android.graphics.Canvas(bitmap).drawCircle(side / 2f, side / 2f, cloud.diameter / 2f, paint)
            bitmap.asImageBitmap()
        }
    }
    Canvas(modifier) {
        val unit = 1.dp.toPx()
        val masterAlpha = opacity()
        Clouds.forEachIndexed { index, cloud ->
            val phase = progress?.get(index)?.value ?: 0.25f
            val from = if (phase < 0.5f) Drift(0f, 0f, 1f) else cloud.middle
            val to = if (phase < 0.5f) cloud.middle else cloud.end
            val t = EaseInOut.transform(if (phase < 0.5f) phase * 2 else (phase - 0.5f) * 2)
            val dx = from.x + (to.x - from.x) * t
            val dy = from.y + (to.y - from.y) * t
            val scale = from.scale + (to.scale - from.scale) * t
            val origin = when (index) {
                0 -> Offset(-35f, -25f)
                1 -> Offset(size.width / unit - cloud.diameter + 35f, 155f)
                else -> Offset(10f, size.height / unit - cloud.diameter - 70f)
            }
            val side = (masks[index].width * unit * scale).roundToInt()
            val cx = (origin.x + dx + cloud.diameter / 2f) * unit
            val cy = (origin.y + dy + cloud.diameter / 2f) * unit
            val baseAlpha = if (isDark) {
                when (index) { 0 -> 0.24f; 1 -> 0.19f; else -> 0.16f }
            } else {
                when (index) { 0 -> 0.22f; 1 -> 0.18f; else -> 0.15f }
            }
            drawImage(
                masks[index],
                dstOffset = IntOffset((cx - side / 2f).roundToInt(), (cy - side / 2f).roundToInt()),
                dstSize = IntSize(side, side),
                alpha = baseAlpha * masterAlpha,
                colorFilter = filters[index],
            )
        }
    }
}

private class Node(var x: Float, var y: Float, var vx: Float, var vy: Float, val radius: Float)

private class Mesh {
    var width = 0f
    var height = 0f
    var lastFrame = 0L
    var tick = 0f
    val wave = Path()
    val nodes = mutableListOf<Node>()

    fun resize(w: Float, h: Float) {
        width = w
        height = h
        nodes.clear()
        repeat(18) {
            nodes += Node(
                Random.nextFloat() * w, Random.nextFloat() * h,
                (Random.nextFloat() - 0.5f) * 0.36f, (Random.nextFloat() - 0.5f) * 0.36f,
                1.6f + Random.nextFloat() * 2f,
            )
        }
    }
}

@Composable
private fun ParticleLayer(
    modifier: Modifier,
    accent: Accent,
    isDark: Boolean,
    motionActive: Boolean,
    pointer: () -> Offset,
    opacity: () -> Float,
) {
    val mesh = remember { Mesh() }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(motionActive) {
        if (!motionActive) return@LaunchedEffect
        var lastEmitted = 0L
        while (true) {
            withInfiniteAnimationFrameNanos { nanos ->
                // Cap ambient particle redraw to ~30fps to save battery while staying fluid.
                if (nanos - lastEmitted >= 32_000_000L) {
                    lastEmitted = nanos
                    frame = nanos
                }
            }
        }
    }
    val colors = remember(accent, isDark) {
        if (isDark) {
            when (accent) {
                Accent.BLUE -> listOf(Color(0xFF60A5FA), Color(0xFF93C5FD), Color(0xFF34D399))
                Accent.VIOLET -> listOf(Color(0xFFA78BFA), Color(0xFFC4B5FD), Color(0xFF38BDF8))
                Accent.MINT -> listOf(Color(0xFF2DD4BF), Color(0xFF5EEAD4), Color(0xFF60A5FA))
            }
        } else {
            when (accent) {
                Accent.BLUE -> listOf(Color(0xFF1A73E8), Color(0xFF60A5FA), Color(0xFF34D399))
                Accent.VIOLET -> listOf(Color(0xFF7C3AED), Color(0xFFA78BFA), Color(0xFF38BDF8))
                Accent.MINT -> listOf(Color(0xFF0D9488), Color(0xFF2DD4BF), Color(0xFF3B82F6))
            }
        }
    }
    val lineColor = colors.first()
    Canvas(modifier) {
        val unit = 1.dp.toPx()
        val w = size.width / unit
        val h = size.height / unit
        if (mesh.width != w || mesh.height != h) mesh.resize(w, h)
        val current = frame
        val elapsed = if (!motionActive || mesh.lastFrame == 0L) 0f
            else ((current - mesh.lastFrame) / 16_666_667f).coerceIn(0f, 3f)
        mesh.lastFrame = current
        mesh.tick += 0.015f * elapsed
        val alpha = opacity()
        mesh.wave.reset()
        var x = 0f
        while (x <= w) {
            val y = h * 0.48f + sin(x * 0.015f + mesh.tick) * 22 + cos(x * 0.008f - mesh.tick * 0.7f) * 12
            if (x == 0f) mesh.wave.moveTo(x, y * unit) else mesh.wave.lineTo(x * unit, y * unit)
            x += 12f
        }
        val waveAlpha = if (isDark) 0.14f else 0.09f
        drawPath(mesh.wave, lineColor.copy(alpha = waveAlpha * alpha), style = Stroke(1.4f * unit))

        val touch = pointer()
        if (elapsed > 0f) {
            mesh.nodes.forEach { node ->
                node.x += node.vx * elapsed
                node.y += node.vy * elapsed
                if (node.x !in 0f..w) {
                    node.x = node.x.coerceIn(0f, w)
                    node.vx = -node.vx
                }
                if (node.y !in 0f..h) {
                    node.y = node.y.coerceIn(0f, h)
                    node.vy = -node.vy
                }
                if (touch != Offset.Unspecified) {
                    val dx = touch.x / unit - node.x
                    val dy = touch.y / unit - node.y
                    if (hypot(dx, dy) in 1f..110f) {
                        node.x += dx * 0.008f * elapsed
                        node.y += dy * 0.008f * elapsed
                    }
                }
            }
        }
        val linkMaxAlpha = if (isDark) 0.24f else 0.20f
        val dotAlpha = if (isDark) 0.36f else 0.28f
        mesh.nodes.forEachIndexed { index, node ->
            val point = Offset(node.x * unit, node.y * unit)
            for (j in index + 1 until mesh.nodes.size) {
                val other = mesh.nodes[j]
                val distance = hypot(node.x - other.x, node.y - other.y)
                if (distance < 96f) drawLine(
                    lineColor.copy(alpha = (1f - distance / 96f) * linkMaxAlpha * alpha),
                    point, Offset(other.x * unit, other.y * unit), strokeWidth = unit,
                )
            }
            drawCircle(colors[index % 3].copy(alpha = dotAlpha * alpha), node.radius * unit, point)
        }
    }
}
