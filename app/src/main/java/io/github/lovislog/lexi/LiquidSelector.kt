package io.github.lovislog.lexi

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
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
    val barTopInset = if (dock) 19.dp else inset
    var held by remember(count, rtl) { mutableStateOf<Float?>(null) }
    val hovered by remember(count, rtl) { derivedStateOf { held?.roundToInt() } }
    val activeItemsLayer = rememberGraphicsLayer()
    val barOrigin = remember { mutableStateOf(Offset.Zero) }

    val inactiveTint = when {
        dock -> colors.onSurface.copy(alpha = if (glass.isDark) 0.78f else 0.74f)
        else -> colors.onSurfaceVariant
    }
    val activeTint = if (glass.isDark) lerp(colors.primary, Color.White, 0.16f)
    else lerp(colors.primary, Color.Black, 0.04f)

    Box(modifier) {
        // 1. Outer glass track capsule (never clips overflowing gliding droplet).
        if (inline) {
            Box(
                Modifier.matchParentSize()
                    .background(glass.insetFill, CircleShape)
                    .border(0.55.dp, glass.insetBorder, CircleShape),
            )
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

        // 2. Interactive gesture & layered rendering container.
        Box(
            Modifier.fillMaxWidth().selectableGroup().pointerInput(count, rtl) {
                // Children handle taps, keyboard and accessibility. Intercept only deliberate
                // horizontal scrubs, leaving vertical scrolling to the containing screen.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val start = slotPosition(down.position.x, size.width, count, rtl).roundToInt()
                    val slop = viewConfiguration.touchSlop
                    var dragging = false
                    var last = start
                    if (!(dock && start == count / 2)) held = start.toFloat()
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
            // 2a. Inactive neutral tab items + hit targets + accessibility.
            Row(
                Modifier.fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(start = inset, end = inset, top = barTopInset, bottom = inset)
                    .onGloballyPositioned { barOrigin.value = it.positionInRoot() },
            ) {
                labels.forEachIndexed { index, label ->
                    val lookup = dock && index == count / 2
                    val source = remember { MutableInteractionSource() }
                    val focused by source.collectIsFocusedAsState()
                    Box(
                        Modifier.weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = if (dock) 52.dp else 36.dp)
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
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!lookup) {
                            SelectorTabItem(
                                label = label,
                                color = inactiveTint,
                                dock = dock,
                                bold = false,
                                icon = icon?.let { fn -> { fn(index, inactiveTint) } },
                            )
                        }
                    }
                }
            }

            // 2b. Offscreen sibling GraphicsLayer recording the exact same slots in vivid accent color,
            //     so the refracting Liquid Glass droplet reveals & refracts accent-colored items seamlessly.
            Row(
                Modifier.matchParentSize()
                    .padding(start = inset, end = inset, top = barTopInset, bottom = inset)
                    .clearAndSetSemantics {}
                    .drawWithContent {
                        activeItemsLayer.record { this@drawWithContent.drawContent() }
                    },
            ) {
                labels.forEachIndexed { index, label ->
                    val lookup = dock && index == count / 2
                    Box(
                        Modifier.weight(1f).fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!lookup) {
                            SelectorTabItem(
                                label = label,
                                color = activeTint,
                                dock = dock,
                                bold = true,
                                icon = icon?.let { fn -> { fn(index, activeTint) } },
                            )
                        }
                    }
                }
            }

            // 2c. Live optical refracting crystal droplet lens (drawn over inactive items, clips & refracts activeItemsLayer).
            Box(
                Modifier.matchParentSize()
                    .padding(start = inset, end = inset, top = barTopInset, bottom = inset),
            ) {
                key(count) {
                    SelectorLens(
                        count = count,
                        selected = selectedIndex,
                        style = style,
                        rtl = rtl,
                        activeItemsLayer = activeItemsLayer,
                        barOrigin = { barOrigin.value },
                        position = { held },
                    )
                }
            }

            // 2d. Center LookupOrb rendered above the droplet lens on DOCK so sliding bubbles glide cleanly beneath it.
            if (dock) {
                val centerIndex = count / 2
                val active = centerIndex == (hovered ?: selectedIndex)
                val source = remember { MutableInteractionSource() }
                val down by source.collectIsPressedAsState()
                val pressed = hovered == centerIndex || (hovered == null && down)
                val orbIconColor by animateColorAsState(
                    if (active) Color.White else activeTint,
                    spring(stiffness = 380f),
                    label = "Lookup orb icon tint",
                )
                Box(
                    Modifier.align(Alignment.TopCenter)
                        .padding(top = 4.dp, bottom = 10.dp)
                        .selectable(
                            selected = centerIndex == selectedIndex,
                            role = Role.Tab,
                            interactionSource = source,
                            indication = null,
                            onClick = {
                                if (centerIndex != selectedIndex) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                commit(centerIndex)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    LookupOrb(labels[centerIndex], active, pressed) {
                        icon?.invoke(centerIndex, orbIconColor)
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectorTabItem(
    label: String,
    color: Color,
    dock: Boolean,
    bold: Boolean,
    icon: (@Composable () -> Unit)?,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        icon?.invoke()
        Text(
            label,
            color = color,
            style = if (dock) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LookupOrb(label: String, active: Boolean, pressed: Boolean, icon: @Composable () -> Unit) {
    val glass = LocalLexiGlass.current
    val colors = MaterialTheme.colorScheme
    val accent = if (glass.isDark) {
        when (LocalAppearance.current.accent) {
            Accent.BLUE -> Color(0xFF0A78EC)
            Accent.VIOLET -> Color(0xFF7B46E2)
            Accent.MINT -> Color(0xFF008B7E)
        }
    } else colors.primary
    val strength by animateFloatAsState(
        if (active) 1f else 0f,
        spring(dampingRatio = 0.60f, stiffness = 320f),
        label = "Lookup highlight",
    )
    // Keep center search orb strictly circular (isotropic scaleX == scaleY) so the magnifying glass never squashes.
    val pressScale by animateFloatAsState(
        if (pressed) 1.09f else 1f,
        spring(dampingRatio = 0.52f, stiffness = 260f),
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
            orbBounce.animateTo(0f, spring(dampingRatio = 0.46f, stiffness = 220f))
        }
    }
    val inactiveFill = if (glass.isDark) Color(0x9627272B) else Color(0xBAFFFFFF)
    val activeFill = accent.copy(alpha = if (glass.isDark) 0.86f else 0.90f)
    val currentFill = lerp(inactiveFill, activeFill, strength.coerceIn(0f, 1f))
    val glowStrength = ((pressScale - 1f) * 7f + abs(orbBounce.value)).coerceIn(0f, 1f)

    LiquidGlassBackdrop(
        modifier = Modifier.requiredSize(60.dp)
            .semantics { contentDescription = label }
            .graphicsLayer {
                val baseScale = 0.94f + 0.06f * strength
                val impulse = orbBounce.value
                val uniformScale = baseScale * pressScale * (1f + impulse * 0.06f)
                scaleX = uniformScale
                scaleY = uniformScale
            },
        shape = CircleShape,
        cornerRadius = 60.dp,
        variant = GlassVariant.CHROME,
        useSceneBackdrop = true,
        tintOverlay = currentFill,
        elevation = if (active) 7.dp else 4.dp,
    ) {
        Box(
            Modifier.matchParentSize().drawBehind {
                val highlightAlpha = (0.14f * strength + glowStrength * 0.22f).coerceIn(0f, 0.36f)
                if (highlightAlpha > 0.005f) {
                    drawCircle(
                        Brush.radialGradient(
                            colors = listOf(Color.White, Color.Transparent),
                            center = Offset(size.width * 0.34f, size.height * 0.14f),
                            radius = size.width * 0.72f,
                        ),
                        alpha = highlightAlpha,
                    )
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
    }
}

@Composable
private fun SelectorLens(
    count: Int,
    selected: Int,
    style: SelectorStyle,
    rtl: Boolean,
    activeItemsLayer: GraphicsLayer,
    barOrigin: () -> Offset,
    position: () -> Float?,
) {
    val glass = LocalLexiGlass.current
    val backdrop = LocalBackdrop.current
    val surfaceBg = MaterialTheme.colorScheme.background
    val density = LocalDensity.current
    val dock = style == SelectorStyle.DOCK
    val section = style == SelectorStyle.SECTION
    val inline = style == SelectorStyle.INLINE
    val touch = position()
    val target = touch ?: selected.toFloat()

    // Silky, unhurried Apple iOS 26 liquid-droplet physics (matching reference video viscosity):
    // gentle liquid inertia while dragging and a lush, smooth ~450ms floating glide on tap switches.
    val lead by animateFloatAsState(
        target,
        when {
            dock -> spring(
                dampingRatio = if (touch != null) 0.64f else 0.62f,
                stiffness = if (touch != null) 250f else 74f,
                visibilityThreshold = 0.0003f,
            )
            section -> spring(
                dampingRatio = if (touch != null) 0.64f else 0.62f,
                stiffness = if (touch != null) 215f else 56f,
                visibilityThreshold = 0.0003f,
            )
            else -> spring(
                dampingRatio = if (touch != null) 0.66f else 0.64f,
                stiffness = if (touch != null) 235f else 66f,
                visibilityThreshold = 0.0003f,
            )
        },
        label = "Lens centre",
    )
    val tail by animateFloatAsState(
        target,
        when {
            dock -> spring(
                dampingRatio = if (touch != null) 0.60f else 0.66f,
                stiffness = if (touch != null) 110f else 35f,
                visibilityThreshold = 0.0003f,
            )
            section -> spring(
                dampingRatio = if (touch != null) 0.60f else 0.66f,
                stiffness = if (touch != null) 92f else 27f,
                visibilityThreshold = 0.0003f,
            )
            else -> spring(
                dampingRatio = if (touch != null) 0.62f else 0.68f,
                stiffness = if (touch != null) 102f else 32f,
                visibilityThreshold = 0.0003f,
            )
        },
        label = "Lens trail",
    )
    val lift by animateFloatAsState(
        if (touch != null) 1f else 0f,
        spring(
            dampingRatio = if (touch != null) 0.62f else 0.68f,
            stiffness = if (touch != null) 240f else 72f,
        ),
        label = "Lens lift",
    )

    val tapBloom = remember { Animatable(0f) }
    val jellyImpulse = remember { Animatable(0f) }
    var lastSelected by remember { mutableIntStateOf(selected) }
    LaunchedEffect(selected) {
        if (selected != lastSelected) {
            lastSelected = selected
            tapBloom.snapTo(1f)
            jellyImpulse.snapTo(1f)
            kotlinx.coroutines.coroutineScope {
                launch {
                    tapBloom.animateTo(
                        0f,
                        spring(dampingRatio = 0.76f, stiffness = 46f),
                    )
                }
                launch {
                    jellyImpulse.animateTo(
                        0f,
                        spring(dampingRatio = 0.44f, stiffness = 70f),
                    )
                }
            }
        }
    }

    val dropletShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RuntimeShader(LiquidDropletLensAgsl)
        } else null
    }
    val maxDropletBevel = with(density) { (if (dock) 7.dp else 5.5.dp).toPx() }

    val edge = remember(glass) {
        if (glass.isDark) {
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.52f),
                0.5f to Color.White.copy(alpha = 0.28f),
                1f to Color.White.copy(alpha = 0.42f),
            )
        } else {
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.88f),
                0.5f to Color(0x221D1D1F),
                1f to Color.White.copy(alpha = 0.78f),
            )
        }
    }

    // Calm resting pill (dark recessed pill in dark mode matching reference video; crisp white in light mode).
    val restFill = when {
        glass.isDark && inline -> Color(0x28FFFFFF)
        glass.isDark -> glass.selection
        else -> glass.selection
    }
    // Translucent glass backdrop color inside the moving crystal droplet so inactive text underneath
    // never ghosts through (surfaceBg occludes underneath) while ambient clouds & active items refract crisply.
    val crystalTrackTint = when {
        glass.isDark && inline -> Color(0x96232327)
        glass.isDark -> Color(0x6E27272B)
        inline -> Color(0x9EECECF2)
        else -> Color(0x66FFFFFF)
    }

    val delta = (lead - tail).coerceIn(-1.15f, 1.15f)
    val absDelta = abs(delta)
    val pulse = jellyImpulse.value
    val bloom = tapBloom.value
    val motion = maxOf(
        lift,
        bloom,
        (absDelta * 2.4f).coerceIn(0f, 1f),
    ).coerceIn(0f, 1f)
    val slotX = (lead - delta * 0.28f).coerceIn(-0.04f, count - 0.96f)

    Box(
        Modifier.fillMaxWidth(1f / count).fillMaxHeight()
            .graphicsLayer {
                val stretch = absDelta * (if (dock) 0.38f else 0.42f)
                val rise = maxOf(lift, bloom * 0.9f) + absDelta * 0.48f
                if (dock) {
                    val distance = abs(slotX - count / 2)
                    alpha = (distance * 1.75f).coerceIn(0f, 1f)
                }
                translationX = (if (rtl) -1 else 1) * slotX * size.width
                val impulseX = pulse * 0.08f
                val impulseY = -pulse * 0.055f
                scaleX = (1f + stretch + impulseX + motion * (if (dock) 0.11f else 0.09f)).coerceIn(0.90f, 1.44f)
                scaleY = (1f - stretch * 0.14f + impulseY + motion * (if (dock) 0.22f else 0.19f)).coerceIn(0.88f, 1.28f)
                shadowElevation = ((if (glass.isDark) 0.5f else 1.5f) + 8.5f * rise.coerceAtLeast(0f)).dp.toPx()
                shape = CircleShape
                clip = true
                ambientShadowColor = glass.shadow
                spotShadowColor = glass.shadow
                renderEffect = if (
                    dropletShader != null &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    motion > 0.008f &&
                    size.width > 1f &&
                    size.height > 1f
                ) {
                    val minDim = minOf(size.width, size.height)
                    val bevelPx = minOf(minDim * 0.28f, maxDropletBevel).coerceAtLeast(3f)
                    dropletShader.setFloatUniform("extent", size.width / 2f, size.height / 2f)
                    dropletShader.setFloatUniform("radius", minDim / 2f)
                    dropletShader.setFloatUniform("bevel", bevelPx)
                    dropletShader.setFloatUniform("motion", motion)
                    dropletShader.setFloatUniform("isDark", if (glass.isDark) 1f else 0f)
                    AndroidRenderEffect.createRuntimeShaderEffect(dropletShader, "content").asComposeRenderEffect()
                } else null
            }
            .drawWithContent {
                val txFromLeft = if (rtl) (count - 1f - slotX) * size.width else slotX * size.width
                val corner = CornerRadius(size.minDimension / 2f)

                // 1. Paint clean optical base (occludes inactive text underneath, preserves ambient color glow).
                drawRoundRect(surfaceBg, cornerRadius = corner)
                val ambient = backdrop.ambient
                if (ambient != null && !inline) {
                    val rootOrigin = barOrigin() + Offset(txFromLeft, 0f)
                    withTransform({ translate(-rootOrigin.x, -rootOrigin.y) }) {
                        drawLayer(ambient)
                    }
                }
                drawRoundRect(crystalTrackTint, cornerRadius = corner)

                // 2. Crossfade calm resting selection fill -> crystal clear glass while moving.
                val restAlpha = (1f - motion * 0.88f).coerceIn(0f, 1f)
                if (restAlpha > 0.01f) {
                    drawRoundRect(restFill, cornerRadius = corner, alpha = restAlpha)
                }

                // 3. Draw accent-colored active items aligned 1:1 with the track (refracted by AGSL when moving).
                withTransform({ translate(-txFromLeft, 0f) }) {
                    drawLayer(activeItemsLayer)
                }

                // 4. Crisp hairline crystal rim (clean and uniform, zero distracting top/bottom glare blobs).
                val restingRim = if (glass.isDark) 0.14f else if (section || inline) 0.40f else 0.24f
                val rimAlpha = maxOf(motion * 0.85f, restingRim)
                val stroke = (if (motion > 0.05f) 0.9f + motion * 0.25f else 0.55f).dp.toPx()
                drawRoundRect(
                    edge,
                    Offset(stroke / 2f, stroke / 2f),
                    Size((size.width - stroke).coerceAtLeast(0f), (size.height - stroke).coerceAtLeast(0f)),
                    corner,
                    alpha = rimAlpha,
                    style = Stroke(stroke),
                )
            },
    )
}
