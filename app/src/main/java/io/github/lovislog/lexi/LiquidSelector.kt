package io.github.lovislog.lexi

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class SelectorStyle { DOCK, SECTION, INLINE }

// All positions are measured in slots, independent of device density and refresh rate.
internal fun slotPosition(x: Float, width: Int, count: Int, rtl: Boolean): Float {
    val fraction = x / width.coerceAtLeast(1)
    return ((if (rtl) 1f - fraction else fraction) * count - 0.5f)
        .coerceIn(0f, count - 1f)
}

@Composable
internal fun LiquidSelector(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    style: SelectorStyle = SelectorStyle.INLINE,
    backdropLayer: GraphicsLayer? = null,
    backdropOrigin: (() -> Offset)? = null,
    icon: (@Composable (Int, Color) -> Unit)? = null,
) {
    val count = labels.size
    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current
    val commit by rememberUpdatedState(onSelect)
    val currentIndex by rememberUpdatedState(selectedIndex)
    val dock = style == SelectorStyle.DOCK
    val inline = style == SelectorStyle.INLINE
    val inset = if (dock) 5.dp else 4.dp
    var held by remember(count, rtl) { mutableStateOf<Float?>(null) }
    val hovered by remember(count, rtl) { derivedStateOf { held?.roundToInt() } }

    Box(modifier) {
        if (inline) {
            Box(Modifier.matchParentSize().background(glass.insetFill, CircleShape))
        } else {
            LiquidGlassBackdrop(
                modifier = Modifier.matchParentSize().padding(top = if (dock) 14.dp else 0.dp),
                shape = CircleShape,
                cornerRadius = 64.dp,
                variant = GlassVariant.CHROME,
                useSceneBackdrop = dock,
                customBackdrop = if (dock) null else backdropLayer,
                customBackdropOrigin = if (dock) null else backdropOrigin,
            ) {}
        }

        Box(
            Modifier.padding(horizontal = inset, vertical = if (dock) 0.dp else inset).selectableGroup().pointerInput(count, rtl) {
                // Children handle taps, keyboard and accessibility. Intercept only deliberate
                // horizontal scrubs, leaving vertical scrolling to the containing screen.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val start = slotPosition(down.position.x, size.width, count, rtl).roundToInt()
                    val slop = viewConfiguration.touchSlop
                    var dragging = false
                    var last = start
                    held = start.toFloat()
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            val delta = change.position - down.position
                            if (change.isConsumed || event.changes.size > 1) break
                            if (!dragging) {
                                if (abs(delta.y) > slop && abs(delta.y) > abs(delta.x)) break
                                if (abs(delta.x) > slop) dragging = true
                            }
                            if (dragging) {
                                change.consume()
                                if (change.position.y !in -size.height.toFloat()..size.height * 2f) break
                                val pos = slotPosition(change.position.x, size.width, count, rtl)
                                held = pos
                                if (last != pos.roundToInt()) {
                                    last = pos.roundToInt()
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            if (change.changedToUpIgnoreConsumed()) {
                                if (dragging && last != currentIndex) commit(last)
                                break
                            }
                        }
                    } finally {
                        held = null
                    }
                }
            },
        ) {
            Box(Modifier.matchParentSize().padding(top = if (dock) 19.dp else 0.dp, bottom = if (dock) inset else 0.dp)) {
                key(count) { SelectorLens(count, selectedIndex, style, rtl, position = { held }) }
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                labels.forEachIndexed { index, label ->
                    val lookup = dock && index == count / 2
                    val active = index == (hovered ?: selectedIndex)
                    val source = remember { MutableInteractionSource() }
                    val down by source.collectIsPressedAsState()
                    val pressed = hovered == index || (hovered == null && down)
                    val focused by source.collectIsFocusedAsState()
                    val color by animateColorAsState(
                        when {
                            lookup && active -> Color.White
                            lookup || active -> if (glass.isDark) lerp(colors.primary, Color.White, 0.14f)
                                else lerp(colors.primary, Color.Black, 0.06f)
                            dock -> colors.onSurface
                            else -> colors.onSurfaceVariant
                        },
                        spring(stiffness = 380f),
                        label = "Selection tint",
                    )
                    val scale by animateFloatAsState(
                        if (pressed && !lookup) (if (dock) 1.15f else 1.08f) else 1f,
                        spring(
                            dampingRatio = if (dock) 0.44f else 0.50f,
                            stiffness = if (dock) 260f else 320f,
                        ),
                        label = "Selection magnification",
                    )
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .heightIn(min = if (dock) 76.dp else 40.dp)
                            .then(if (focused) Modifier.border(2.dp, colors.primary, CircleShape) else Modifier)
                            .selectable(
                                selected = index == selectedIndex,
                                role = if (inline) Role.RadioButton else Role.Tab,
                                interactionSource = source,
                                indication = null,
                                onClick = {
                                    if (index != selectedIndex) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    commit(index)
                                },
                            )
                            .padding(
                                start = 2.dp, end = 2.dp,
                                top = if (dock && !lookup) 18.dp else 4.dp,
                                bottom = if (lookup) 10.dp else 4.dp,
                            )
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    ) {
                        if (lookup) {
                            LookupOrb(label, active, pressed) { icon?.invoke(index, color) }
                        } else {
                            icon?.invoke(index, color)
                            Text(
                                label, color = color,
                                style = if (dock) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LookupOrb(label: String, active: Boolean, pressed: Boolean, icon: @Composable () -> Unit) {
    val glass = LocalLexiGlass.current
    val colors = MaterialTheme.colorScheme
    val accent = if (glass.isDark) {
        when (LocalAppearance.current.accent) {
            Accent.BLUE -> Color(0xFF0A74E6)
            Accent.VIOLET -> Color(0xFF7944DD)
            Accent.MINT -> Color(0xFF008479)
        }
    } else colors.primary
    val neutral = if (glass.isDark) Color(0xFF343438) else Color(0xFFFAFAFC)
    val strength by animateFloatAsState(
        if (active) 1f else 0f,
        spring(dampingRatio = 0.56f, stiffness = 300f),
        label = "Lookup highlight",
    )
    // Keep center search orb strictly circular (isotropic X == Y scale) so the magnifying glass never looks squashed.
    val pressScale by animateFloatAsState(
        if (pressed) 1.10f else 1f,
        spring(dampingRatio = 0.50f, stiffness = 240f),
        label = "Lookup press scale",
    )
    val orbBounce = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        if (active) {
            orbBounce.snapTo(1f)
            orbBounce.animateTo(0f, spring(dampingRatio = 0.44f, stiffness = 210f))
        }
    }
    val edge = remember(glass) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.85f), glass.rimMiddle, glass.rimBottomRight))
    }
    Box(
        Modifier.requiredSize(62.dp).semantics { contentDescription = label }
            .graphicsLayer {
                val baseScale = 0.92f + 0.08f * strength
                val impulse = orbBounce.value
                val uniformScale = baseScale * pressScale * (1f + impulse * 0.07f)
                scaleX = uniformScale
                scaleY = uniformScale
                shape = CircleShape
                shadowElevation = (7f + impulse * 4.5f).dp.toPx()
                ambientShadowColor = glass.shadow
                spotShadowColor = glass.shadow
            }
            .drawBehind {
                val base = lerp(neutral, accent, strength.coerceIn(0f, 1f))
                drawCircle(
                    Brush.radialGradient(
                        colors = listOf(lerp(base, Color.White, 0.24f), base, lerp(base, Color.Black, 0.06f)),
                        center = Offset(size.width * 0.34f, size.height * 0.08f),
                        radius = size.height,
                    ),
                )
                val light = ((pressScale - 1f) * 8f + abs(orbBounce.value)).coerceIn(0f, 1f)
                if (light > 0f) {
                    drawCircle(
                        Brush.radialGradient(listOf(Color.White, Color.Transparent), center * 0.6f, size.width * 0.72f),
                        alpha = light * 0.30f,
                    )
                }
                val stroke = (0.95f + light * 0.55f).dp.toPx()
                drawCircle(edge, radius = (size.minDimension - stroke) / 2, style = Stroke(stroke))
            },
        contentAlignment = Alignment.Center,
    ) { icon() }
}

@Composable
private fun SelectorLens(
    count: Int, selected: Int, style: SelectorStyle, rtl: Boolean, position: () -> Float?,
) {
    val glass = LocalLexiGlass.current
    val dock = style == SelectorStyle.DOCK
    val section = style == SelectorStyle.SECTION
    val touch = position()
    val target = touch ?: selected.toFloat()

    // Slow, lush Apple Liquid Glass jelly physics across dock AND toggle bars:
    // wide lead/tail separation stretches the droplet across its flight, and underdamped
    // spring parameters give an unmistakable glossy jelly wobble on landing.
    val lead by animateFloatAsState(
        target,
        when {
            dock -> spring(
                dampingRatio = if (touch != null) 0.56f else 0.44f,
                stiffness = if (touch != null) 700f else 135f,
                visibilityThreshold = 0.0004f,
            )
            section -> spring(
                dampingRatio = if (touch != null) 0.56f else 0.46f,
                stiffness = if (touch != null) 540f else 78f,
                visibilityThreshold = 0.0003f,
            )
            else -> spring(
                dampingRatio = if (touch != null) 0.58f else 0.48f,
                stiffness = if (touch != null) 600f else 92f,
                visibilityThreshold = 0.0004f,
            )
        },
        label = "Lens centre",
    )
    val tail by animateFloatAsState(
        target,
        when {
            dock -> spring(
                dampingRatio = if (touch != null) 0.50f else 0.48f,
                stiffness = if (touch != null) 220f else 62f,
                visibilityThreshold = 0.0004f,
            )
            section -> spring(
                dampingRatio = if (touch != null) 0.54f else 0.52f,
                stiffness = if (touch != null) 180f else 36f,
                visibilityThreshold = 0.0003f,
            )
            else -> spring(
                dampingRatio = if (touch != null) 0.56f else 0.54f,
                stiffness = if (touch != null) 210f else 44f,
                visibilityThreshold = 0.0004f,
            )
        },
        label = "Lens trail",
    )
    val lift by animateFloatAsState(
        if (touch != null) 1f else 0f,
        spring(
            dampingRatio = if (touch != null) 0.46f else 0.34f,
            stiffness = if (touch != null) 380f else 110f,
        ),
        label = "Lens lift",
    )

    val jellyImpulse = remember { Animatable(0f) }
    var lastSelected by remember { mutableIntStateOf(selected) }
    LaunchedEffect(selected) {
        if (selected != lastSelected) {
            lastSelected = selected
            jellyImpulse.snapTo(1f)
            jellyImpulse.animateTo(
                0f,
                spring(
                    dampingRatio = if (dock) 0.28f else 0.28f,
                    stiffness = if (dock) 118f else 92f,
                ),
            )
        }
    }

    val edge = remember(glass) {
        Brush.linearGradient(
            0f to Color.White,
            0.28f to glass.rimMiddle,
            0.55f to glass.rimTopLeft,
            0.74f to glass.rimMiddle,
            1f to Color.White,
        )
    }
    // Luminous crystal glass lens sliding inside translucent Liquid Glass track.
    val base = when {
        dock -> glass.selection
        section -> if (glass.isDark) Color(0x46FFFFFF) else Color(0xE8FFFFFF)
        glass.isDark -> glass.selection
        else -> Color(0xE8FFFFFF)
    }
    Box(
        Modifier.fillMaxWidth(1f / count).fillMaxHeight()
            .graphicsLayer {
                val delta = (lead - tail).coerceIn(-1.15f, 1.15f)
                val absDelta = abs(delta)
                val stretch = absDelta * (if (dock) 0.72f else if (section) 0.78f else 0.64f)
                val pulse = jellyImpulse.value
                val rise = lift + absDelta * (if (dock) 0.68f else 0.72f) + abs(pulse) * (if (dock) 0.48f else 0.44f)
                val x = (lead - delta * 0.28f).coerceIn(-0.055f, count - 0.945f)
                if (dock) {
                    val distance = abs(x - count / 2)
                    alpha = (distance * 1.65f).coerceIn(0f, 1f)
                }
                translationX = (if (rtl) -1 else 1) * x * size.width
                val impulseX = pulse * (if (dock) 0.18f else 0.18f)
                val impulseY = -pulse * (if (dock) 0.13f else 0.13f)
                scaleX = (1f + stretch + impulseX + rise * (if (dock) 0.14f else 0.12f)).coerceIn(0.84f, 1.68f)
                scaleY = (1f - stretch * 0.30f + impulseY + rise * (if (dock) 0.24f else 0.22f)).coerceIn(0.76f, 1.44f)
                shadowElevation = ((if (dock) 0.5f else 2.5f) + 10.5f * rise.coerceAtLeast(0f)).dp.toPx()
                shape = CircleShape
                ambientShadowColor = glass.shadow
                spotShadowColor = glass.shadow
            }
            .drawBehind {
                val motionLight = (lift + abs(lead - tail) * 1.45f + abs(jellyImpulse.value) * 0.85f).coerceIn(0f, 1f)
                val restingRim = if (section) 0.68f else 0f
                val corner = CornerRadius(size.minDimension / 2)
                // Glass droplet turns clearer and more refractive while gliding, then settles frosted.
                drawRoundRect(base, cornerRadius = corner, alpha = 1f - motionLight * (if (section) 0.56f else 0.38f))
                val specularAlpha = maxOf(motionLight, if (section) 0.48f else 0f)
                if (specularAlpha > 0f) {
                    val focus = 0.5f + (lead - tail).coerceIn(-0.48f, 0.48f) * if (rtl) -1f else 1f
                    drawRoundRect(
                        Brush.radialGradient(
                            listOf(Color.White, Color.Transparent),
                            Offset(size.width * focus, 0f),
                            size.width * 0.92f,
                        ),
                        cornerRadius = corner,
                        alpha = specularAlpha * if (glass.isDark) 0.34f else 0.92f,
                    )
                }
                val rimAlpha = maxOf(motionLight, restingRim)
                if (rimAlpha > 0f) {
                    val stroke = (1.0f + motionLight * 0.55f).dp.toPx()
                    drawRoundRect(
                        edge,
                        Offset(stroke / 2, stroke / 2),
                        Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f)),
                        corner,
                        alpha = rimAlpha,
                        style = Stroke(stroke),
                    )
                }
            },
    )
}
