package io.github.lovislog.lexi

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun RecentLookups(
    history: List<HistoryEntry>, expanded: Boolean, onExpand: (Boolean) -> Unit,
    onOpen: (LookupInput) -> Unit, showHistory: () -> Unit,
) {
    FoldingCard(tr("最近查询", "Recent lookups"), tr("${history.size} 条", "${history.size}"),
        expandedOverride = expanded, onExpandedChange = onExpand) {
        if (history.isEmpty()) Text(tr("暂无查询记录", "No recent lookups"), style = MaterialTheme.typography.bodySmall)
        if (history.isNotEmpty()) {
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
                history.take(30).forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider(thickness = 0.5.dp, color = LocalLexiGlass.current.divider)
                    HistoryEntryText(
                        entry,
                        Modifier.fillMaxWidth().clickable { onOpen(entry.row.input) }
                            .heightIn(min = 48.dp).padding(vertical = 10.dp),
                        titleLines = 1,
                    )
                }
            }
        }
        FilledTonalButton(onClick = showHistory, shape = CircleShape, modifier = Modifier.fillMaxWidth()) {
            Text(tr("显示更多  →", "Show more  →"))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HistoryPage(
    modifier: Modifier, history: List<HistoryEntry>, working: Boolean,
    managing: Boolean, onManage: (Boolean) -> Unit, onBack: () -> Unit,
    onOpen: (LookupInput) -> Unit, onDelete: (List<String>) -> Unit, onClear: () -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf<List<String>>(arrayListOf()) }
    var confirmDelete by rememberSaveable(managing) { mutableStateOf(false) }
    var confirmClear by rememberSaveable(managing) { mutableStateOf(false) }
    LaunchedEffect(managing) {
        if (!managing) selectedIds = arrayListOf()
    }
    val haptics = LocalHapticFeedback.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searchOpen) {
        if (searchOpen) {
            withFrameNanos {}
            searchFocus.requestFocus()
            keyboard?.show()
        }
    }
    BackHandler(enabled = searchOpen) {
        search = ""
        searchOpen = false
        focus.clearFocus()
        keyboard?.hide()
    }
    val selected = remember(selectedIds) { selectedIds.toSet() }
    val visible = remember(history, search) {
        val query = search.trim()
        history.filter { (row, meaning) ->
            row.text.contains(query, ignoreCase = true) || row.context.contains(query, ignoreCase = true) ||
                meaning.contains(query, ignoreCase = true)
        }
    }
    val visibleIds = remember(visible) { visible.mapTo(mutableSetOf()) { it.row.id } }
    val allVisibleSelected = visibleIds.isNotEmpty() && selected.containsAll(visibleIds)
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val dockBottom = LocalDockBottomInset.current
    var headerHeightDp by remember { mutableStateOf(102.dp) }
    var manageBarHeightDp by remember { mutableStateOf(88.dp) }
    val smoothHeaderHeight by animateDpAsState(
        headerHeightDp,
        spring(dampingRatio = 0.88f, stiffness = 420f),
        label = "History header height",
    )
    val bottomSolidTarget = when {
        managing -> (manageBarHeightDp - 24.dp).coerceAtLeast(0.dp)
        imeVisible -> 0.dp
        else -> (dockBottom - 44.dp).coerceAtLeast(0.dp)
    }
    val bottomFadeHeight = if (imeVisible && !managing) 28.dp else 36.dp
    val bottomMinAlpha = if (imeVisible && !managing) 0.14f else 0.08f
    val bottomChromeHeight by animateDpAsState(
        bottomSolidTarget,
        spring(dampingRatio = 0.88f, stiffness = 420f),
        label = "History bottom chrome height",
    )
    val listLayer = rememberGraphicsLayer()
    val listOrigin = remember { mutableStateOf(Offset.Zero) }
    val colors = MaterialTheme.colorScheme

    Box(
        modifier.fillMaxHeight().imePadding()
            .onGloballyPositioned { listOrigin.value = it.positionInRoot() },
    ) {
        // Keep the exact same flat list structure across normal & manage states so long-pressing
        // never teleports rows — checkboxes glide in fluidly right in place.
        LazyColumn(
            Modifier.fillMaxSize()
                .drawWithContent {
                    listLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(listLayer)
                }
                .edgeListFadeMask(
                    topSolidHeight = smoothHeaderHeight,
                    topFadeHeight = 28.dp,
                    bottomSolidHeight = bottomChromeHeight,
                    bottomFadeHeight = bottomFadeHeight,
                    bottomMinAlpha = bottomMinAlpha,
                ),
            state = listState,
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = smoothHeaderHeight + 6.dp,
                bottom = when {
                    managing -> manageBarHeightDp + 18.dp
                    imeVisible -> 18.dp
                    else -> dockBottom + 20.dp
                },
            ),
        ) {
                if (visible.isEmpty()) item {
                    Text(
                        if (history.isEmpty()) tr("暂无查询记录", "No history")
                        else tr("没有匹配的记录", "No matches"),
                        modifier = Modifier.padding(top = 12.dp),
                        color = colors.onSurfaceVariant,
                    )
                }
                itemsIndexed(visible, key = { _, entry -> entry.row.id }) { index, entry ->
                    GroupedRow(index, visible.lastIndex) {
                        val id = entry.row.id
                        val checked = id in selected
                        val rowBg by animateColorAsState(
                            if (managing && checked) colors.primaryContainer.copy(alpha = 0.56f) else Color.Transparent,
                            tween(200),
                            label = "History row tint",
                        )
                        val interaction = if (managing) {
                            Modifier.toggleable(checked, enabled = !working, role = Role.Checkbox) {
                                selectedIds = ArrayList(if (checked) selected - id else selected + id)
                            }
                        } else {
                            Modifier.combinedClickable(
                                onClick = { onOpen(entry.row.input) },
                                onLongClick = {
                                    if (!working) {
                                        focus.clearFocus()
                                        keyboard?.hide()
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        selectedIds = arrayListOf(id)
                                        onManage(true)
                                    }
                                },
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth()
                                .then(interaction)
                                .background(rowBg)
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AnimatedVisibility(
                                visible = managing,
                                enter = expandHorizontally(spring(dampingRatio = 0.84f, stiffness = 400f), expandFrom = Alignment.Start) +
                                    fadeIn(tween(200)),
                                exit = shrinkHorizontally(spring(dampingRatio = 0.88f, stiffness = 440f), shrinkTowards = Alignment.Start) +
                                    fadeOut(tween(150)),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked, onCheckedChange = null, enabled = !working)
                                    Spacer(Modifier.width(10.dp))
                                }
                            }
                            HistoryEntryText(entry, Modifier.weight(1f))
                        }
                    }
                }
            }

            // Pure optical blur veil with zero flat background seam under the status bar.
            TopEdgeFadeOverlay(
                listLayer = listLayer,
                solidHeight = smoothHeaderHeight,
                fadeHeight = 28.dp,
                modifier = Modifier.align(Alignment.TopCenter),
            )

            Column(
                Modifier.align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        val measured = with(density) { size.height.toDp() }
                        if (measured > 0.dp) headerHeightDp = measured
                    }
                    .padding(horizontal = 18.dp)
                    .padding(top = 12.dp, bottom = 10.dp),
            ) {
                if (!LocalAppearance.current.reviewEnabled) {
                    TextButton(
                        onClick = { if (managing) onManage(false) else onBack() },
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        Text(if (managing) tr("← 退出管理", "← Cancel") else tr("← 返回", "← Back"))
                    }
                }
                AnimatedContent(
                    targetState = managing,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically(tween(220)) { if (targetState) -it / 5 else it / 5 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically(tween(150)) { if (targetState) it / 5 else -it / 5 })
                    },
                    label = "History header bar",
                ) { isManaging ->
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = if (searchOpen) 10.dp else 2.dp).heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            if (isManaging) {
                                Text(
                                    tr("已选 ${selected.size}", "${selected.size} selected"),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            } else {
                                PageTitle(tr("历史", "History"))
                            }
                        }
                        if (history.isNotEmpty()) {
                            SearchIconGlassButton(
                                active = searchOpen || search.isNotBlank(),
                                label = tr("搜索历史", "Search history"),
                                backdropLayer = listLayer,
                                backdropOrigin = { listOrigin.value },
                                onClick = {
                                    if (searchOpen) {
                                        search = ""
                                        searchOpen = false
                                        focus.clearFocus()
                                        keyboard?.hide()
                                    } else {
                                        searchOpen = true
                                    }
                                },
                            )
                        }
                        if (isManaging) {
                            TextButton(
                                onClick = {
                                    val ids = if (allVisibleSelected) selected - visibleIds else selected + visibleIds
                                    selectedIds = ArrayList(ids)
                                },
                                enabled = visibleIds.isNotEmpty() && !working,
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) { Text(if (allVisibleSelected) tr("取消全选", "Clear") else tr("全选", "All")) }
                            HeaderGlassPillButton(
                                label = tr("完成", "Done"),
                                backdropLayer = listLayer,
                                backdropOrigin = { listOrigin.value },
                                onClick = { onManage(false) },
                            )
                        } else if (history.isNotEmpty()) {
                            HeaderGlassPillButton(
                                label = tr("管理", "Manage"),
                                backdropLayer = listLayer,
                                backdropOrigin = { listOrigin.value },
                                onClick = {
                                    focus.clearFocus()
                                    keyboard?.hide()
                                    onManage(true)
                                },
                            )
                        }
                    }
                }
                AnimatedVisibility(
                    visible = searchOpen,
                    enter = expandVertically(spring(dampingRatio = 0.84f, stiffness = 360f)) + fadeIn(tween(200)),
                    exit = shrinkVertically(spring(dampingRatio = 0.88f, stiffness = 420f)) + fadeOut(tween(150)),
                ) {
                    SearchField(
                        value = search,
                        onChange = { search = it },
                        label = tr("搜索历史", "Search history"),
                        clearable = true,
                        focusRequester = searchFocus,
                        onClose = {
                            search = ""
                            searchOpen = false
                            focus.clearFocus()
                            keyboard?.hide()
                        },
                        backdropLayer = listLayer,
                        backdropOrigin = { listOrigin.value },
                    )
                }
            }

        // Symmetric bottom progressive optical blur veil matching the top header fade.
        BottomEdgeFadeOverlay(
            listLayer = listLayer,
            listOrigin = { listOrigin.value },
            solidHeight = bottomChromeHeight,
            fadeHeight = bottomFadeHeight,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        AnimatedVisibility(
            visible = managing,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            enter = slideInVertically(spring(dampingRatio = 0.84f, stiffness = 360f)) { it / 2 } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(180)) { it / 2 } + fadeOut(tween(150)),
        ) {
            Box(
                Modifier.fillMaxWidth()
                    .onSizeChanged { size ->
                        val measured = with(density) { size.height.toDp() }
                        if (measured > 0.dp) manageBarHeightDp = measured
                    }
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                LiquidGlassBackdrop(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    cornerRadius = 24.dp,
                    variant = GlassVariant.CHROME,
                    useSceneBackdrop = false,
                    customBackdrop = listLayer,
                    customBackdropOrigin = { listOrigin.value },
                ) {
                    val deleteEnabled = selected.isNotEmpty() && !working
                    val deleteLabel = tr("删除所选", "Delete selected")
                    Row(
                        Modifier.fillMaxWidth().padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { confirmClear = true }, enabled = history.isNotEmpty() && !working) {
                            Text(tr("清空全部", "Clear all"))
                        }
                        FilledTonalButton(
                            onClick = { confirmDelete = true },
                            modifier = Modifier.width(56.dp).height(42.dp)
                                .semantics { contentDescription = deleteLabel },
                            enabled = deleteEnabled,
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            TrashMark(
                                color = if (deleteEnabled) MaterialTheme.colorScheme.onErrorContainer
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.36f),
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmClear || confirmDelete) {
        val title = if (confirmClear) tr("清空查询历史？", "Clear history?")
        else tr("删除选中的 ${selected.size} 条记录？", "Delete ${selected.size} selected records?")
        val subtitle = if (confirmClear) tr("词库中已保存的词句不受影响。", "Saved library entries are unaffected.") else null
        LexiGlassDialog(
            title = title,
            subtitle = subtitle,
            onDismiss = { confirmClear = false; confirmDelete = false },
            actions = { close ->
                GlassSecondaryPillButton(tr("取消", "Cancel"), onClick = close)
                GlassDangerPillButton(
                    label = if (confirmClear) tr("清空", "Clear") else tr("删除", "Delete"),
                    enabled = !working,
                    onClick = {
                        if (confirmClear) onClear() else onDelete(selectedIds)
                        selectedIds = arrayListOf()
                        close()
                    },
                )
            },
        )
    }
}

/**
 * Compact circular Apple Liquid Glass magnifying-glass trigger that expands the search field only on tap.
 */
@Composable
internal fun SearchIconGlassButton(
    active: Boolean,
    label: String,
    onClick: () -> Unit,
    backdropLayer: GraphicsLayer? = null,
    backdropOrigin: (() -> Offset)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (active) colors.primary else colors.onSurface
    val interaction = remember { MutableInteractionSource() }
    LiquidGlassBackdrop(
        modifier = Modifier.size(40.dp)
            .liquidPress(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        shape = CircleShape,
        cornerRadius = 40.dp,
        variant = GlassVariant.CHROME,
        useSceneBackdrop = false,
        customBackdrop = backdropLayer,
        customBackdropOrigin = backdropOrigin,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(19.dp)) { drawLookupMark(tint) }
        }
    }
}

/**
 * Luminous Apple Liquid Glass header pill button (Manage / Done) matching the FoldAllGlassButton height and optics.
 */
@Composable
internal fun HeaderGlassPillButton(
    label: String,
    onClick: () -> Unit,
    backdropLayer: GraphicsLayer? = null,
    backdropOrigin: (() -> Offset)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    LiquidGlassBackdrop(
        modifier = Modifier.height(40.dp)
            .liquidPress(interaction, pressedScale = 0.94f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            ),
        shape = CircleShape,
        cornerRadius = 40.dp,
        variant = GlassVariant.CHROME,
        useSceneBackdrop = false,
        customBackdrop = backdropLayer,
        customBackdropOrigin = backdropOrigin,
    ) {
        Box(
            Modifier.fillMaxHeight().padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
            )
        }
    }
}

/**
 * Minimalist icon-only Apple Liquid Glass button with animated up/down double chevrons
 * for collapsing/expanding all date groups without text clutter.
 */
@Composable
internal fun FoldAllGlassButton(
    allCollapsed: Boolean,
    onClick: () -> Unit,
    backdropLayer: GraphicsLayer? = null,
    backdropOrigin: (() -> Offset)? = null,
) {
    val label = if (allCollapsed) tr("展开全部", "Expand all") else tr("折叠全部", "Collapse all")
    val tint = MaterialTheme.colorScheme.onSurface
    val interaction = remember { MutableInteractionSource() }
    LiquidGlassBackdrop(
        modifier = Modifier.size(40.dp)
            .liquidPress(interaction, pressedScale = 0.92f)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        shape = CircleShape,
        cornerRadius = 40.dp,
        variant = GlassVariant.CHROME,
        useSceneBackdrop = false,
        customBackdrop = backdropLayer,
        customBackdropOrigin = backdropOrigin,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            FoldToggleMark(expandedToCollapse = !allCollapsed, color = tint)
        }
    }
}

@Composable
internal fun FoldToggleMark(expandedToCollapse: Boolean, color: Color, modifier: Modifier = Modifier) {
    // Widely spaced flatter chevrons (never resembling an '×'):
    // expanded -> chevrons point inward (collapse); collapsed -> chevrons point outward (expand).
    Canvas(modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val left = w * 0.25f
        val mid = w * 0.50f
        val right = w * 0.75f
        val topChevron = Path()
        val bottomChevron = Path()
        if (expandedToCollapse) {
            // Top chevron pointing DOWN (inward) with generous center gap (0.34..0.66)
            topChevron.moveTo(left, h * 0.17f)
            topChevron.lineTo(mid, h * 0.34f)
            topChevron.lineTo(right, h * 0.17f)
            // Bottom chevron pointing UP (inward)
            bottomChevron.moveTo(left, h * 0.83f)
            bottomChevron.lineTo(mid, h * 0.66f)
            bottomChevron.lineTo(right, h * 0.83f)
        } else {
            // Top chevron pointing UP (outward)
            topChevron.moveTo(left, h * 0.36f)
            topChevron.lineTo(mid, h * 0.18f)
            topChevron.lineTo(right, h * 0.36f)
            // Bottom chevron pointing DOWN (outward)
            bottomChevron.moveTo(left, h * 0.64f)
            bottomChevron.lineTo(mid, h * 0.82f)
            bottomChevron.lineTo(right, h * 0.64f)
        }
        drawPath(topChevron, color, style = stroke)
        drawPath(bottomChevron, color, style = stroke)
    }
}

@Composable
private fun HistoryEntryText(entry: HistoryEntry, modifier: Modifier, titleLines: Int = 2) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(entry.row.text, style = MaterialTheme.typography.titleSmall, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
        if (entry.meaning.isNotBlank()) {
            Text(entry.meaning, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal fun localDay(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()

internal class DateAccordion(
    private val collapsed: MutableState<List<String>>,
    private val scope: CoroutineScope,
) {
    private val progress = mutableStateMapOf<LocalDate, Animatable<Float, AnimationVector1D>>()

    fun isExpanded(day: LocalDate) = day.toString() !in collapsed.value
    fun hasRows(day: LocalDate) = isExpanded(day) || day in progress
    fun fraction(day: LocalDate) = progress[day]?.value ?: if (isExpanded(day)) 1f else 0f

    fun areAllCollapsed(days: Collection<LocalDate>): Boolean =
        days.isNotEmpty() && days.all { !isExpanded(it) }

    fun toggle(day: LocalDate) {
        val key = day.toString()
        val expand = !isExpanded(day)
        val animation = progress.getOrPut(day) { Animatable(if (expand) 0f else 1f) }
        collapsed.value = ArrayList(if (expand) collapsed.value - key else collapsed.value + key)
        scope.launch {
            animation.animateTo(if (expand) 1f else 0f, tween(240, easing = FastOutSlowInEasing))
            progress.remove(day)
        }
    }

    fun expandAll(days: Collection<LocalDate>) {
        val toExpand = days.filter { !isExpanded(it) }
        if (toExpand.isEmpty()) return
        val keysToRemove = toExpand.mapTo(mutableSetOf()) { it.toString() }
        collapsed.value = ArrayList(collapsed.value.filterNot { it in keysToRemove })
        toExpand.forEach { day ->
            val animation = progress.getOrPut(day) { Animatable(0f) }
            scope.launch {
                animation.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
                progress.remove(day)
            }
        }
    }

    fun collapseAll(days: Collection<LocalDate>) {
        val toCollapse = days.filter { isExpanded(it) }
        if (toCollapse.isEmpty()) return
        val existing = collapsed.value.toMutableSet()
        toCollapse.forEach { existing.add(it.toString()) }
        collapsed.value = ArrayList(existing)
        toCollapse.forEach { day ->
            val animation = progress.getOrPut(day) { Animatable(1f) }
            scope.launch {
                animation.animateTo(0f, tween(220, easing = FastOutSlowInEasing))
                progress.remove(day)
            }
        }
    }

    fun toggleAll(days: Collection<LocalDate>) {
        if (areAllCollapsed(days)) expandAll(days) else collapseAll(days)
    }
}

@Composable
internal fun rememberDateAccordion(): DateAccordion {
    val collapsed = rememberSaveable { mutableStateOf<List<String>>(arrayListOf()) }
    val scope = rememberCoroutineScope()
    return remember { DateAccordion(collapsed, scope) }
}

internal fun <T> LazyListScope.dateGroup(
    day: LocalDate,
    entries: List<T>,
    accordion: DateAccordion,
    key: (T) -> String, horizontalPadding: Dp = 0.dp,
    row: @Composable (T) -> Unit,
) {
    item(key = "date-$day") {
        Box(Modifier.padding(horizontal = horizontalPadding)) {
            DateGroupHeading(day, entries.size, expanded = accordion.isExpanded(day)) { accordion.toggle(day) }
        }
    }
    if (accordion.hasRows(day)) itemsIndexed(entries, key = { _, entry -> key(entry) }) { index, entry ->
        Box(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding).clipToBounds().layout { measurable, constraints ->
            val child = measurable.measure(constraints)
            val height = (child.height * accordion.fraction(day)).roundToInt()
            layout(child.width, height) { child.placeRelative(0, 0) }
        }) { GroupedRow(index, entries.lastIndex) { row(entry) } }
    }
}

// Keep each entry lazy while drawing one rounded background per group.
@Composable
private fun GroupedRow(index: Int, lastIndex: Int, content: @Composable () -> Unit) {
    val top = if (index == 0) 18.dp else 0.dp
    val bottom = if (index == lastIndex) 18.dp else 0.dp
    val glass = LocalLexiGlass.current
    LiquidGlassBackdrop(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(top, top, bottom, bottom),
    ) {
        content()
        if (index != lastIndex) HorizontalDivider(
            Modifier.align(Alignment.BottomStart).padding(start = 16.dp),
            thickness = 0.5.dp, color = glass.divider,
        )
    }
}

internal fun formatGroupDayLabel(day: LocalDate, english: Boolean, today: LocalDate = LocalDate.now()): Pair<String, String?> {
    val locale = if (english) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE
    return when (day) {
        today -> {
            val sub = day.format(DateTimeFormatter.ofPattern(if (english) "MMM d" else "M月d日", locale))
            (if (english) "Today" else "今天") to sub
        }
        today.minusDays(1) -> {
            val sub = day.format(DateTimeFormatter.ofPattern(if (english) "MMM d" else "M月d日", locale))
            (if (english) "Yesterday" else "昨天") to sub
        }
        else -> {
            if (day.year == today.year) {
                val primary = day.format(DateTimeFormatter.ofPattern(if (english) "MMM d" else "M月d日", locale))
                val week = day.format(DateTimeFormatter.ofPattern("EEE", locale))
                primary to week
            } else {
                val primary = day.format(DateTimeFormatter.ofPattern(if (english) "MMM d, yyyy" else "yyyy年M月d日", locale))
                primary to null
            }
        }
    }
}

@Composable
internal fun DateGroupHeading(
    day: LocalDate, count: Int, expanded: Boolean = true, onToggle: (() -> Unit)? = null,
) {
    val english = LocalAppearance.current.english
    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    val (primaryLabel, secondaryLabel) = remember(day, english) { formatGroupDayLabel(day, english) }
    val interaction = remember { MutableInteractionSource() }
    val clickModifier = if (onToggle == null) Modifier else Modifier
        .liquidPress(interaction, pressedScale = 0.985f)
        .clip(RoundedCornerShape(14.dp))
        .clickable(
            interactionSource = interaction,
            indication = null,
            onClickLabel = if (expanded) tr("收起", "Collapse") else tr("展开", "Expand"),
            role = Role.Button,
            onClick = onToggle,
        )
    Row(
        Modifier.fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp)
            .heightIn(min = 40.dp)
            .semantics { heading() }
            .then(clickModifier)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                primaryLabel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onBackground,
            )
            if (!secondaryLabel.isNullOrBlank()) {
                Text(
                    secondaryLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            Box(
                Modifier.background(glass.pillBg, CircleShape)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tr("$count 词", "$count"),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = glass.pillInk,
                )
            }
        }
        if (onToggle != null) Chevron(expanded)
    }
}

/**
 * Minimalist Liquid Glass search capsule with NO placeholder clutter (accessibility label preserved).
 */
@Composable
internal fun SearchField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    clearable: Boolean = false,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onClose: (() -> Unit)? = null,
    backdropLayer: GraphicsLayer? = null,
    backdropOrigin: (() -> Offset)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val iconColor = colors.onSurfaceVariant
    LiquidGlassBackdrop(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        cornerRadius = 48.dp,
        variant = GlassVariant.CHROME,
        useSceneBackdrop = false,
        customBackdrop = backdropLayer,
        customBackdropOrigin = backdropOrigin,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Canvas(Modifier.size(19.dp)) { drawLookupMark(iconColor) }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.weight(1f)
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .semantics { contentDescription = label },
                enabled = enabled,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.CenterStart) {
                        inner()
                    }
                },
            )
            if ((clearable && value.isNotEmpty()) || onClose != null) {
                val closeLabel = if (value.isNotEmpty()) tr("清空搜索", "Clear search") else tr("收起搜索", "Close search")
                IconButton(
                    onClick = {
                        if (value.isNotEmpty()) onChange("") else onClose?.invoke()
                    },
                    enabled = enabled,
                    modifier = Modifier.size(34.dp).semantics { contentDescription = closeLabel },
                ) {
                    Box(
                        Modifier.size(20.dp).background(LocalLexiGlass.current.insetFill, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        CrossMark(iconColor, Modifier.size(11.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun formatDate(time: Long): String {
    val english = LocalAppearance.current.english
    val pattern = if (english) "MMM d, yyyy · HH:mm" else "yyyy年M月d日 HH:mm"
    return Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(pattern, if (english) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE))
}
