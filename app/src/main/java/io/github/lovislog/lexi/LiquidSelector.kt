package io.github.lovislog.lexi

import androidx.compose.animation.animateColorAsState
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
                            lookup || active -> if (glass.isDark) lerp(colors.primary, Color.White, 0.17f)
                                else lerp(colors.primary, Color.Black, 0.09f)
                            dock -> colors.onSurface
                            else -> colors.onSurfaceVariant
                        },
                        spring(stiffness = 950f),
                        label = "Selection tint",
                    )
                    val scale by animateFloatAsState(
                        if (pressed && !lookup) (if (dock) 1.11f else 1.055f) else 1f,
                        spring(dampingRatio = 0.62f, stiffness = 740f),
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
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = if (dock) 1 else 2, overflow = TextOverflow.Ellipsis,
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
            Accent.BLUE -> Color(0xFF0C71DE)
            Accent.VIOLET -> Color(0xFF7944DD)
            Accent.MINT -> Color(0xFF008479)
        }
    } else colors.primary
    val neutral = if (glass.isDark) Color(0xFF38383D) else Color(0xFFFAFAFC)
    val strength by animateFloatAsState(
        if (active) 1f else 0f, spring(0.72f, 800f), label = "Lookup highlight",
    )
    val width by animateFloatAsState(
        if (pressed) 1.115f else 1f, spring(0.51f, 735f), label = "Lookup width",
    )
    val height by animateFloatAsState(
        if (pressed) 1.10f else 1f, spring(0.56f, 415f), label = "Lookup height",
    )
    val edge = remember(glass) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.8f), glass.rimMiddle, glass.rimBottomRight))
    }
    Box(
        Modifier.requiredSize(62.dp).semantics { contentDescription = label }
            .graphicsLayer {
                val scale = 0.915f + 0.085f * strength
                scaleX = scale * width
                scaleY = scale * height
                shape = CircleShape
                shadowElevation = 8.dp.toPx()
                ambientShadowColor = glass.shadow
                spotShadowColor = glass.shadow
            }
            .drawBehind {
                val base = lerp(neutral, accent, strength.coerceIn(0f, 1f))
                drawCircle(
                    Brush.radialGradient(
                        colors = listOf(lerp(base, Color.White, 0.20f), base, lerp(base, Color.Black, 0.055f)),
                        center = Offset(size.width * 0.35f, 0f),
                        radius = size.height,
                    ),
                )
                val light = ((width - 1f) * 7.5f).coerceIn(0f, 1f)
                if (light > 0f) {
                    drawCircle(
                        Brush.radialGradient(listOf(Color.White, Color.Transparent), center * 0.6f, size.width * 0.7f),
                        alpha = light * 0.24f,
                    )
                }
                val stroke = (0.95f + light * 0.45f).dp.toPx()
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
    val touch = position()
    val target = touch ?: selected.toFloat()
    // One continuous spring for the leading edge, a slower spring for the trailing
    // edge. Reversals inherit velocity, and a stationary finger relaxes the stretch.
    val lead by animateFloatAsState(
        target, spring(0.79f, if (touch != null) 2050f else 720f, 0.001f), label = "Lens centre",
    )
    val tail by animateFloatAsState(
        target, spring(0.73f, if (touch != null) 780f else 405f, 0.001f), label = "Lens trail",
    )
    val lift by animateFloatAsState(
        if (touch != null) 1f else 0f,
        spring(if (touch != null) 0.7f else 0.53f, if (touch != null) 1100f else 475f),
        label = "Lens lift",
    )
    val edge = remember(glass) {
        Brush.linearGradient(
            0f to Color.White, 0.3f to glass.rimMiddle, 0.55f to glass.rimTopLeft,
            0.72f to glass.rimMiddle, 1f to Color.White,
        )
    }
    val base = if (dock || glass.isDark) glass.selection else Color.White
    Box(
        Modifier.fillMaxWidth(1f / count).fillMaxHeight()
            .graphicsLayer {
                val delta = (lead - tail).coerceIn(-0.60f, 0.60f)
                val stretch = abs(delta) * 0.44f
                val rise = lift + abs(delta) * 0.35f
                val x = (lead - delta * 0.22f).coerceIn(-0.028f, count - 0.972f)
                if (dock) {
                    val distance = abs(x - count / 2)
                    alpha = (distance * 1.75f).coerceIn(0f, 1f)
                }
                translationX = (if (rtl) -1 else 1) * x * size.width
                scaleX = 1f + stretch + rise * (if (dock) 0.12f else 0.066f)
                scaleY = 1f - stretch * 0.38f + rise * (if (dock) 0.20f else 0.14f)
                shadowElevation = ((if (dock) 0f else 1.5f) + 7f * rise.coerceAtLeast(0f)).dp.toPx()
                shape = CircleShape
                ambientShadowColor = glass.shadow
                spotShadowColor = glass.shadow
            }
            .drawBehind {
                val light = (lift + abs(lead - tail)).coerceIn(0f, 1f)
                val corner = CornerRadius(size.minDimension / 2)
                drawRoundRect(base, cornerRadius = corner, alpha = 1f - light * 0.46f)
                if (light > 0f) {
                    val focus = 0.5f + (lead - tail).coerceIn(-0.4f, 0.4f) * if (rtl) -1f else 1f
                    drawRoundRect(
                        Brush.radialGradient(
                            listOf(Color.White, Color.Transparent),
                            Offset(size.width * focus, 0f), size.width * 0.78f,
                        ),
                        cornerRadius = corner, alpha = light * if (glass.isDark) 0.21f else 0.85f,
                    )
                    val stroke = 1.dp.toPx()
                    drawRoundRect(
                        edge, Offset(stroke / 2, stroke / 2),
                        Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f)),
                        corner, alpha = light, style = Stroke(stroke),
                    )
                }
            },
    )
}
