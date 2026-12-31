package io.github.lovislog.lexi

import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun LexiSheet(
    title: String,
    expandable: Boolean = false,
    initiallyExpanded: Boolean = true,
    adjustForIme: Boolean = false,
    headerActions: (@Composable RowScope.() -> Unit)? = null,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(() -> Unit) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val drag = remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    val visibility = remember { MutableTransitionState(false).apply { targetState = true } }
    val dismiss by rememberUpdatedState(onDismiss)
    val scope = rememberCoroutineScope()
    val glass = LocalLexiGlass.current
    val closeLabel = tr("关闭面板", "Close sheet")
    val toggleLabel = if (expanded) tr("缩小详情", "Collapse details") else tr("展开详情", "Expand details")
    fun close() {
        closing = true
        visibility.targetState = false
    }
    LaunchedEffect(closing, visibility.isIdle) {
        if (closing && visibility.isIdle) dismiss()
    }

    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                window.setDimAmount(0f)
                if (!adjustForIme) {
                    // Keep underlying sheet completely immovable when a stacked modal dialog opens/closes the IME.
                    window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
                }
            }
        }
        BoxWithConstraints(
            Modifier.fillMaxSize().then(if (adjustForIme) Modifier.imePadding() else Modifier),
            contentAlignment = Alignment.BottomCenter,
        ) {
            AnimatedVisibility(
                visibleState = visibility,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(180)),
            ) {
                Box(
                    Modifier.fillMaxSize().background(glass.sheetScrim)
                        .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = closeLabel) { close() },
                )
            }
            val maxSheetHeight = maxHeight * 0.92f
            val peekHeight = maxHeight * 0.56f
            val density = LocalDensity.current
            val target = if (expanded) maxSheetHeight else peekHeight
            val settled = remember { Animatable(target.value) }
            val springSpec = remember { spring<Float>(dampingRatio = 0.78f, stiffness = 420f) }
            var lastExpanded by remember { mutableStateOf(expanded) }
            LaunchedEffect(expanded, maxSheetHeight, peekHeight) {
                val goal = if (expanded) maxSheetHeight.value else peekHeight.value
                if (expanded != lastExpanded) {
                    lastExpanded = expanded
                    settled.animateTo(goal, springSpec)
                } else if (!settled.isRunning) {
                    settled.snapTo(goal)
                }
            }
            fun heightDpAt(offsetPx: Float): Float {
                val height = settled.value - with(density) { offsetPx.toDp().value }
                val upper = if (expandable || expanded) maxSheetHeight.value else peekHeight.value
                if (height > upper) {
                    val overshoot = height - upper
                    return upper + 18f * overshoot / (overshoot + 55f)
                }
                return height.coerceAtLeast((peekHeight * 0.68f).value)
            }

            AnimatedVisibility(
                visibleState = visibility,
                enter = slideInVertically(
                    spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
                ) { it } + fadeIn(tween(180)),
                exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
            ) {
                val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
                LiquidGlassBackdrop(
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()
                        .layout { measurable, constraints ->
                            val heightPx = (heightDpAt(drag.floatValue) * density.density)
                                .roundToInt().coerceIn(0, constraints.maxHeight)
                            val placeable = measurable.measure(
                                Constraints.fixed(constraints.maxWidth, heightPx),
                            )
                            layout(placeable.width, placeable.height) {
                                placeable.placeRelative(0, 0)
                            }
                        },
                    shape = shape,
                    cornerRadius = 30.dp,
                    variant = GlassVariant.SHEET,
                    useSceneBackdrop = true,
                ) {
                    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                        Column(
                            Modifier.fillMaxWidth().pointerInput(expandable, expanded, target) {
                                detectVerticalDragGestures(
                                    onDragStart = { drag.floatValue = 0f },
                                    onDragCancel = {
                                        val height = heightDpAt(drag.floatValue)
                                        scope.launch {
                                            settled.snapTo(height)
                                            drag.floatValue = 0f
                                            settled.animateTo(target.value, springSpec)
                                        }
                                    },
                                    onVerticalDrag = { change, amount ->
                                        change.consume()
                                        drag.floatValue += amount
                                    },
                                    onDragEnd = {
                                        val currentOffset = drag.floatValue
                                        val draggedDp = heightDpAt(currentOffset)
                                        val shouldClose = currentOffset > 52.dp.toPx() && !expanded
                                        val nextExpanded = when {
                                            currentOffset < -34.dp.toPx() && expandable -> true
                                            currentOffset > 40.dp.toPx() -> false
                                            else -> expanded
                                        }
                                        scope.launch {
                                            settled.snapTo(draggedDp)
                                            drag.floatValue = 0f
                                            when {
                                                shouldClose -> close()
                                                expanded != nextExpanded -> expanded = nextExpanded
                                                else -> settled.animateTo(target.value, springSpec)
                                            }
                                        }
                                    },
                                )
                            }.padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier.size(width = 40.dp, height = 4.5.dp)
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f), RoundedCornerShape(50)),
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    title,
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                headerActions?.invoke(this)
                                if (expandable) IconButton(
                                    onClick = { expanded = !expanded },
                                    modifier = Modifier.semantics { contentDescription = toggleLabel },
                                ) { Chevron(!expanded) }
                                IconButton(
                                    onClick = ::close,
                                    modifier = Modifier.semantics { contentDescription = closeLabel },
                                ) {
                                    Box(
                                        Modifier.size(32.dp).background(glass.insetFill, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CrossMark(MaterialTheme.colorScheme.onSurface, Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        content(::close)
                    }
                }
            }
        }
    }
}
