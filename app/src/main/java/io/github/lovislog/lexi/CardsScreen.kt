package io.github.lovislog.lexi

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun ReviewPage(

    modifier: Modifier, cards: List<SavedCard>, working: Boolean, session: ReviewSession,
    onSync: (ReviewDay, Set<String>, List<SavedCard>) -> Unit, onFocus: (String) -> Unit,
    onRate: (SavedCard, Rating) -> Unit, onLookup: (LookupInput) -> Unit, pageActive: Boolean,
) {
    var showDue by rememberSaveable { mutableStateOf(false) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val limit = LocalAppearance.current.dailyLimit
    val day = remember(now) { reviewDay(now) }
    val active = remember(cards) { cards.filterNot { it.archived }.associateBy { it.id } }
    val nextUpcomingBoundary = remember(active, day, now) {
        val nextDue = active.values.asSequence()
            .map { it.schedule.dueAt }
            .filter { it > now }
            .minOrNull()
        if (nextDue != null) minOf(nextDue, day.end) else day.end
    }
    LaunchedEffect(pageActive, nextUpcomingBoundary) {
        if (!pageActive) return@LaunchedEffect
        now = System.currentTimeMillis()
        while (true) {
            val wait = (nextUpcomingBoundary - System.currentTimeMillis()).coerceIn(1_000L, 60_000L)
            delay(wait)
            now = System.currentTimeMillis()
            if (now >= nextUpcomingBoundary) break
        }
    }
    val reviewedWords = remember(cards, day) {
        cards.filter { day.includes(it.schedule.lastReviewAt) }.mapTo(mutableSetOf()) { it.result.reviewWordKey }
    }
    val reviewed = cards.count { day.includes(it.lastCompletedAt) }
    val remaining = (limit - reviewedWords.size).coerceAtLeast(0)
    val newDue = remember(active, remaining, now, reviewedWords) {
        buildReviewQueue(active.values.toList(), remaining, now, reviewedWords)
    }
    LaunchedEffect(pageActive, day, active.keys, newDue) {
        if (pageActive) onSync(day, active.keys, newDue)
    }

    val eligible = active.values
    val admissible = newDue.mapTo(mutableSetOf()) { it.id }
    val queue = session.sessionQueue.takeIf { session.dayStart == day.start }.orEmpty().mapNotNull { entry ->
        val item = active[entry.id] ?: return@mapNotNull null
        if (entry.requeueCount == 0 && entry.id !in admissible) return@mapNotNull null
        entry to item
    }
    val due = queue.map { it.second }
    val head = queue.firstOrNull()
    val card = head?.second

    val dockBottom = LocalDockBottomInset.current
    Column(
        modifier.verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = dockBottom + 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PageTitle(tr("复习", "Review"), Page.REVIEW)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(tr("待复习 ${due.size}", "Due ${due.size}"), style = MaterialTheme.typography.titleMedium)
            FilledTonalButton(
                onClick = { showDue = true },
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
            ) { Text(tr("查看全部", "View all")) }
        }
        Text(tr("今日已复习 $reviewed 张", "Reviewed today: $reviewed"),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (card == null) {
            val next = eligible.minOfOrNull {
                if (remaining == 0 && it.result.reviewWordKey !in reviewedWords) maxOf(it.schedule.dueAt, day.end)
                else it.schedule.dueAt
            }
            FrostedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val reachedLimit = remaining == 0 && eligible.any { it.result.reviewWordKey !in reviewedWords && it.schedule.dueAt <= now }
                    Text(
                        if (reachedLimit) tr("已达到今日复习上限", "Daily review limit reached")
                        else tr("当前没有待复习卡片", "No cards due"),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (next != null) {
                        Text(tr("下次复习  ", "Next review  ") + formatDate(next),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(tr("加入词库的词句会出现在这里。", "Saved vocabulary will appear here."),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            key(card.id, head.first.expectedReviews) {
                ReviewCard(card, now, due.size, working || (card.schedule.reviews < head.first.expectedReviews),
                    card.usesExpression, head.first.requeueCount > 0, onRate, onLookup) {
                    detailId = card.id
                }
            }
        }
    }

    cards.firstOrNull { pageActive && it.id == detailId }?.let { detail ->
        LibraryDetail(detail, onLookup, fullExplanation = true) { detailId = null }
    }

    if (pageActive && showDue) LexiSheet(tr("待复习清单", "Due cards"), expandable = true, onDismiss = { showDue = false }) { close ->
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (due.isEmpty()) item { Text(tr("当前没有待复习卡片", "No cards due")) }
            items(due, key = SavedCard::id) { item ->
                Surface(
                    onClick = {
                        onFocus(item.id)
                        close()
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(item.result.input.text, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Tag(if (item.usesExpression) tr("表达", "Expression") else tr("认读", "Recognition"))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewCard(

    card: SavedCard, now: Long, count: Int, working: Boolean, expression: Boolean, relearning: Boolean,
    onRate: (SavedCard, Rating) -> Unit, onLookup: (LookupInput) -> Unit, onDetails: () -> Unit,
) {
    var flipped by rememberSaveable { mutableStateOf(false) }
    var showHints by rememberSaveable { mutableStateOf(false) }
    val angle by animateFloatAsState(
        if (flipped) 180f else 0f,
        spring(dampingRatio = 0.84f, stiffness = 260f),
        label = "Card flip",
    )
    val back = angle > 90f
    val glass = LocalLexiGlass.current
    val flipInteraction = remember { MutableInteractionSource() }
    val glareAlpha = (1f - abs(angle - 90f) / 90f).coerceIn(0f, 1f) * if (glass.isDark) 0.14f else 0.28f
    val answer = card.result.explanation
    val faces = remember(card.result, expression) { card.result.reviewFaces(expression) }
    val face = if (back) faces.back else faces.front
    val mode = if (expression) tr("表达", "Expression") else tr("认读", "Recognition")
    val status = when {
        relearning -> tr("本轮再学", "Relearning")
        card.schedule.phase == ReviewPhase.NEW -> tr("新卡", "New")
        else -> tr("待复习", "Due")
    }
    val badge = if (back) tr("答案解析", "Answer") else "$mode · $status"
    val flipLabel = if (flipped) tr("翻回题面", "Flip to prompt") else tr("翻到答案", "Flip to answer")
    val flipHint = tr("轻触卡片翻转", "Tap card to flip")
    val shape = RoundedCornerShape(26.dp)
    val goodDueAt = remember(card.id, card.schedule, now / 60_000L) {
        ReviewScheduler.rate(card.schedule, Rating.GOOD, now).dueAt
    }

    Box(Modifier.fillMaxWidth().padding(bottom = if (count > 1) 14.dp else 0.dp)) {
        if (count > 2) {
            Box(Modifier.matchParentSize().offset(y = 14.dp).padding(horizontal = 24.dp)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f), shape)
                .border(1.dp, glass.insetBorder, shape))
        }
        if (count > 1) {
            Box(Modifier.matchParentSize().offset(y = 7.dp).padding(horizontal = 12.dp)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f), shape)
                .border(1.dp, glass.insetBorder, shape))
        }
        FrostedCard(
            Modifier.fillMaxWidth()
                .liquidPress(flipInteraction, pressedScale = 0.985f)
                .graphicsLayer {
                    rotationY = if (angle <= 90f) angle else angle - 180f
                    cameraDistance = 16f * density
                }
                .drawWithContent {
                    drawContent()
                    if (glareAlpha > 0.005f) {
                        val sweep = (angle / 180f) * size.width
                        drawRect(
                            Brush.linearGradient(
                                colors = listOf(Color.Transparent, Color.White.copy(alpha = glareAlpha), Color.Transparent),
                                start = Offset(sweep - size.width * 0.45f, 0f),
                                end = Offset(sweep + size.width * 0.45f, size.height),
                            ),
                        )
                    }
                },
            radius = 26,
            variant = GlassVariant.CHROME,
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = 286.dp)
                    .clickable(
                        interactionSource = flipInteraction,
                        indication = LocalIndication.current,
                        onClickLabel = flipLabel,
                    ) { flipped = !flipped }
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Tag(badge)

                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InteractiveEnglishText(face.titleSegments, face.title, onLookup,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                    if (answer.kind != ContentKind.SENTENCE && back == expression) ResultPhonetics(answer)
                    if (face.supportingText.isNotBlank()) {
                        InteractiveEnglishText(face.supportingSegments, face.supportingText, onLookup,
                            style = MaterialTheme.typography.bodyMedium, highlightDifficult = true)
                    }
                    face.notes.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (face.hints.isNotEmpty()) {
                        TextButton(onClick = { showHints = !showHints }) {
                            Text(if (showHints) tr("收起提示", "Hide hints") else tr("显示提示", "Show hints"))
                        }
                        if (showHints) Text(face.hints.joinToString(" · "), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(flipHint, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (back && flipped) {
                        TextButton(onClick = onDetails) { Text(tr("查看详情", "View details")) }
                    }
                }
            }
        }
    }
    AnimatedVisibility(flipped && back) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Rating.entries.forEach { rating ->
                val interaction = remember { MutableInteractionSource() }
                val (label, bg, ink) = when (rating) {
                    Rating.AGAIN -> Triple(tr("忘了", "Forgot"), glass.dangerBg, glass.dangerInk)
                    Rating.HARD -> Triple(tr("模糊", "Unsure"), glass.warningBg, glass.warningInk)
                    Rating.GOOD -> Triple(tr("掌握", "Got it"), glass.positiveBg, glass.positiveInk)
                }
                Surface(
                    onClick = { if (flipped) onRate(card, rating) },
                    enabled = !working,
                    interactionSource = interaction,
                    modifier = Modifier.weight(1f).liquidPress(interaction, pressedScale = 0.95f),
                    shape = RoundedCornerShape(18.dp),
                    color = bg,
                    border = BorderStroke(1.dp, ink.copy(alpha = if (glass.isDark) 0.28f else 0.16f)),
                ) {
                    Column(Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, style = MaterialTheme.typography.labelLarge, color = ink, fontWeight = FontWeight.SemiBold)
                        val interval = when (rating) {
                            Rating.AGAIN -> tr("隔 2–3 张", "After 2–3 cards")
                            Rating.HARD -> tr("隔 5–6 张", "After 5–6 cards")
                            Rating.GOOD -> formatInterval(goodDueAt - now)
                        }
                        Text(interval, style = MaterialTheme.typography.labelMedium,
                            color = ink.copy(alpha = 0.82f))
                    }
                }
            }
        }
    }
}

private fun formatInterval(milliseconds: Long): String {
    val minute = 60_000
    val hour = 60 * minute
    val day = 24 * hour
    return when {
        milliseconds >= day -> "${milliseconds / day}d"
        milliseconds >= hour -> "${milliseconds / hour}h"
        else -> "${milliseconds / minute}m"
    }
}

private enum class LibraryFilter(val language: LibraryLanguage?, val zh: String, val en: String) {
    ALL(null, "全部", "All"),
    ENGLISH(LibraryLanguage.EN, "英文词库", "English"),
    CHINESE(LibraryLanguage.ZH, "中文词库", "Chinese"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryPage(
    modifier: Modifier, cards: List<SavedCard>, working: Boolean,
    managing: Boolean, active: Boolean, onManage: (Boolean) -> Unit,
    onPause: (List<String>, Boolean) -> Unit, onDelete: (List<String>) -> Unit,
    onLookup: (LookupInput) -> Unit, onSaveNote: (String, String) -> Unit,
    onRefresh: (List<String>) -> Unit,
    refreshProgress: Pair<Int, Int>?,
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.ALL) }
    var kind by rememberSaveable { mutableStateOf<ContentKind?>(null) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var pausedOnly by rememberSaveable(managing) { mutableStateOf(false) }
    var selectedIds by rememberSaveable(managing) { mutableStateOf(arrayListOf<String>()) }
    var confirmDelete by rememberSaveable(managing) { mutableStateOf(false) }
    val accordion = rememberDateAccordion()
    val libraryScroll = rememberLazyListState()
    val managementScroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val direction = LocalLayoutDirection.current
    AnimatedContent(
        targetState = managing,
        modifier = modifier.fillMaxHeight().clipToBounds(),
        transitionSpec = { screenSlide(targetState, direction).using(null) },
        label = "Vocabulary management",
    ) { shownManaging ->
        val visible = remember(cards, filter, kind, shownManaging, pausedOnly) {
            cards.filter { card ->
                (!shownManaging || !pausedOnly || card.archived) &&
                    (shownManaging || filter.language == null || card.result.langGroup == filter.language) &&
                    (shownManaging || kind == null || card.result.subType.libraryKind == kind)
            }
        }
        val selection = remember(selectedIds) { selectedIds.toSet() }
        val selectedCards = remember(cards, selection) { cards.filter { it.id in selection } }
        val visibleIds = remember(visible) { visible.mapTo(mutableSetOf()) { it.id } }
        val allVisibleSelected = visibleIds.isNotEmpty() && selection.containsAll(visibleIds)
        val pausedCount = cards.count { it.archived }
        val groups = remember(visible) { visible.groupBy { localDay(it.savedAt) } }
        val olderSelection = selectedCards.filter { it.result.explanation.analysisVersion < LookupSchemaVersion }

        val header: @Composable () -> Unit = {
            Column(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    FlowRow(
                        Modifier.padding(end = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        PageTitle(tr("词库", "Library"), Page.LIBRARY)
                        if (shownManaging) Tag(tr("管理模式", "Manage mode"))
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (shownManaging) {
                            TextButton(onClick = { onManage(false) }) { Text(tr("← 返回", "← Back")) }
                            TextButton(
                                onClick = {
                                    val ids = if (allVisibleSelected) selection - visibleIds else selection + visibleIds
                                    selectedIds = ArrayList(ids)
                                },
                                enabled = visibleIds.isNotEmpty() && !working,
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) { Text(if (allVisibleSelected) tr("取消全选", "Deselect all") else tr("全选", "Select all")) }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    focus.clearFocus()
                                    keyboard?.hide()
                                    onManage(true)
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                border = BorderStroke(1.dp, glass.rimTopLeft),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = glass.cardFillTop,
                                    contentColor = colors.onSurface,
                                ),
                            ) { Text(tr("管理", "Manage")) }
                        }
                    }
                }
                if (shownManaging) {
                    LibraryOverview(cards, pausedCount)
                } else {
                    LibraryFilters(filter, {
                        filter = it
                        libraryScroll.requestScrollToItem(0)
                    }, kind, {
                        kind = it
                        libraryScroll.requestScrollToItem(0)
                    })
                }
                if (shownManaging) {
                    HorizontalDivider(color = glass.divider)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("已选 ${selectedCards.size} 张 · 共 ${cards.size} 张", "${selectedCards.size} selected · ${cards.size} total"),
                            Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ChoicePill(tr("仅看已暂停 ($pausedCount)", "Paused only ($pausedCount)"), pausedOnly) {
                            pausedOnly = !pausedOnly
                        }
                    }
                    if (olderSelection.isNotEmpty()) {
                        OutlinedButton(enabled = !working, onClick = { onRefresh(olderSelection.map(SavedCard::id)) }) {
                            Text(tr("更新所选旧解析 (${olderSelection.size})", "Update selected analyses (${olderSelection.size})"))
                        }
                    }
                }
            }
        }
        val dockBottom = LocalDockBottomInset.current
        Column(Modifier.fillMaxSize()) {
            if (!shownManaging) header()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = if (shownManaging) 88.dp else dockBottom + 20.dp),
                    state = if (shownManaging) managementScroll else libraryScroll,
                ) {
                    if (shownManaging) item(key = "manage-header") { header() }
                    if (visible.isEmpty()) item {
                        Text(if (cards.isEmpty()) tr("加入词库的词句会出现在这里。", "Saved vocabulary will appear here.")
                            else tr("当前筛选下暂无词句", "No cards match these filters"),
                            modifier = Modifier.padding(horizontal = 18.dp),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    groups.forEach { (day, entries) ->
                        dateGroup(day, entries, accordion, 10.dp, SavedCard::id, horizontalPadding = 18.dp) { card ->
                            LibraryRow(card, checked = if (shownManaging) card.id in selection else null, enabled = !shownManaging || !working) {
                                if (shownManaging) {
                                    val ids = if (card.id in selection) selection - card.id else selection + card.id
                                    selectedIds = ArrayList(ids)
                                } else {
                                    detailId = card.id
                                }
                            }
                        }
                    }
                }
                if (shownManaging && managementScroll.canScrollBackward) {
                    val label = tr("回到顶部", "Back to top")
                    SmallFloatingActionButton(
                        onClick = { scope.launch { managementScroll.animateScrollToItem(0) } },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).semantics { contentDescription = label },
                    ) { Text("↑", style = MaterialTheme.typography.titleLarge) }
                }
            }
            if (shownManaging && refreshProgress != null) {
                val (current, total) = refreshProgress
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 5.dp)) {
                    Text(tr("正在更新 $current / $total", "Updating $current / $total"))
                    LinearProgressIndicator(progress = { (current - 1f) / total }, modifier = Modifier.fillMaxWidth())
                }
            }
            if (shownManaging) FrostedCard(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp), radius = 24) {
                Row(Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilledTonalButton(
                        onClick = { onPause(selectedCards.map { it.id }, true); selectedIds = arrayListOf() },
                        modifier = Modifier.weight(1f), enabled = !working && selectedCards.any { !it.archived },
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text(tr("暂停复习", "Pause")) }
                    FilledTonalButton(
                        onClick = { onPause(selectedCards.map { it.id }, false); selectedIds = arrayListOf() },
                        modifier = Modifier.weight(1f), enabled = !working && selectedCards.any { it.archived },
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text(tr("恢复复习", "Resume")) }
                    FilledTonalButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.weight(1f), enabled = !working && selectedCards.isNotEmpty(),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) { Text(tr("删除", "Delete")) }
                }
            }
        }
        cards.firstOrNull { active && !shownManaging && it.id == detailId }?.let { card ->
            key(card.id) {
                LibraryDetail(card, { input -> detailId = null; onLookup(input) },
                    working = working, onSaveNote = { onSaveNote(card.id, it) },
                    onRefresh = { onRefresh(listOf(card.id)) }) { detailId = null }
            }
        }
        if (active && shownManaging && confirmDelete) AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("删除选中的卡片？", "Delete selected cards?")) },
            text = { Text(tr("确定删除选中的 ${selectedCards.size} 张复习卡？这些卡片的学习进度将一并删除。",
                "Delete ${selectedCards.size} selected cards and their review progress?")) },
            confirmButton = {
                TextButton(enabled = !working && selectedCards.isNotEmpty(), onClick = {
                    onDelete(selectedCards.map { it.id })
                    selectedIds = arrayListOf()
                    confirmDelete = false
                }) { Text(tr("删除", "Delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("取消", "Cancel")) } },
        )
    }
}

private val LibrarySubType.libraryKind: ContentKind
    get() = when (this) {
        LibrarySubType.WORD, LibrarySubType.ZH_VOCAB -> ContentKind.WORD
        LibrarySubType.PHRASE, LibrarySubType.ZH_IDIOM -> ContentKind.PHRASE
        LibrarySubType.SENTENCE, LibrarySubType.ZH_SENTENCE -> ContentKind.SENTENCE
    }

@Composable
private fun LibraryFilters(
    filter: LibraryFilter, onFilter: (LibraryFilter) -> Unit, kind: ContentKind?, onKind: (ContentKind?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    FrostedCard(Modifier.fillMaxWidth(), radius = 26, variant = GlassVariant.CHROME) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(4.dp).selectableGroup()) {
            val gap = 4.dp
            val choices = LibraryFilter.entries
            val tabWidth = (maxWidth - gap * (choices.size - 1)) / choices.size
            val offset = animateDpAsState(
                (tabWidth + gap) * filter.ordinal,
                spring(dampingRatio = 0.80f, stiffness = 420f),
                label = "Library language indicator",
            )
            Box(Modifier.matchParentSize()) {
                LiquidGlassLens(
                    modifier = Modifier.offset { IntOffset(offset.value.roundToPx(), 0) }
                        .width(tabWidth).fillMaxHeight(),
                    cornerRadius = 22.dp,
                    activeLift = 0f,
                    useSceneBackdrop = false,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                choices.forEach { choice ->
                    val selected = choice == filter
                    val interaction = remember { MutableInteractionSource() }
                    val textColor by animateColorAsState(
                        if (selected) colors.primary else colors.onSurfaceVariant,
                        label = "Library language text color",
                    )
                    Box(
                        Modifier.weight(1f).heightIn(min = 42.dp)
                            .liquidPress(interaction, pressedScale = 0.94f)
                            .clip(CircleShape)
                            .selectable(
                                selected = selected,
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Tab,
                                onClick = { onFilter(choice) },
                            )
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            tr(choice.zh, choice.en),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = textColor,
                        )
                    }
                }
            }
        }
    }
    LibraryTypeFilters(kind, onKind)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryTypeFilters(kind: ContentKind?, onKind: (ContentKind?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    val chipBounds = remember { mutableStateMapOf<ContentKind?, Rect>() }
    val target = chipBounds[kind]
    val indicator = if (target != null) animateRectAsState(
        target,
        spring(dampingRatio = 0.78f, stiffness = 360f),
        label = "Library type indicator",
    ) else null
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup().drawBehind {
            chipBounds.values.forEach { chip ->
                val corner = CornerRadius(chip.height / 2f)
                drawRoundRect(glass.cardFillTop, chip.topLeft, chip.size, corner)
                drawRoundRect(glass.insetBorder, chip.topLeft, chip.size, corner, style = Stroke(1.dp.toPx()))
            }
            indicator?.value?.let { pill ->
                val corner = CornerRadius(pill.height / 2f)
                drawRoundRect(colors.primaryContainer, pill.topLeft, pill.size, corner)
                drawRoundRect(glass.lensRimTop, pill.topLeft, pill.size, corner, style = Stroke(1.dp.toPx()))
            }
        },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        (listOf(null) + ContentKind.entries).forEach { type ->
            val selected = kind == type
            val textColor by animateColorAsState(
                if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                label = "Library type text color",
            )
            Box(
                Modifier.onGloballyPositioned { coordinates ->
                    chipBounds[type] = Rect(coordinates.positionInParent(), coordinates.size.toSize())
                }.heightIn(min = 36.dp).clip(CircleShape)
                    .selectable(selected, role = Role.Tab, onClick = { onKind(type) })
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(type?.display() ?: tr("全部类型", "All types"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = textColor,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryOverview(cards: List<SavedCard>, paused: Int) {
    val colors = MaterialTheme.colorScheme
    val kinds = remember(cards) { cards.groupingBy { it.result.subType.libraryKind }.eachCount() }
    FoldingCard(tr("词库概况", "Library overview"), radius = 18) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Tag(tr("复习中 ${cards.size - paused}", "Active ${cards.size - paused}"))
                Tag(tr("已暂停 $paused", "Paused $paused"))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ContentKind.entries.forEach { kind ->
                    Text("${kind.display(plural = true)} ${kinds[kind] ?: 0}", style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun LibraryRow(card: SavedCard, checked: Boolean?, enabled: Boolean, onClick: () -> Unit) {
    val answer = card.result.explanation
    val chinese = card.result.langGroup == LibraryLanguage.ZH
    val colors = MaterialTheme.colorScheme
    val meaning = remember(card.result) { card.result.listMeaning }
    val dot = when (card.result.subType.libraryKind) {
        ContentKind.WORD -> Color(0xFF1A73E8)
        ContentKind.PHRASE -> Color(0xFF8B5CF6)
        ContentKind.SENTENCE -> Color(0xFF10B981)
    }
    val interaction = if (checked == null) Modifier.clickable(onClickLabel = tr("查看详情", "Open details"), onClick = onClick)
    else Modifier.toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
    FrostedCard(Modifier.fillMaxWidth(), radius = 18) {
        Row(Modifier.fillMaxWidth().then(interaction).background(when {
            checked == true -> colors.primaryContainer.copy(alpha = 0.6f)
            card.archived -> colors.surfaceVariant.copy(alpha = 0.43f)
            else -> Color.Transparent
        }).padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (checked != null) RadioButton(selected = checked, onClick = null, enabled = enabled)
            Box(Modifier.size(8.dp).background(if (card.archived) colors.outline else dot, CircleShape))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (chinese) card.result.chineseHeadword else answer.answerEn,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(meaning, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (card.archived) Tag(tr("已暂停", "Paused"))
        }
    }
}

@Composable
private fun LibraryDetail(
    card: SavedCard, onLookup: (LookupInput) -> Unit,
    fullExplanation: Boolean = false, working: Boolean = false,
    onSaveNote: ((String) -> Unit)? = null, onRefresh: (() -> Unit)? = null, onDismiss: () -> Unit,
) {
    val answer = card.result.explanation
    val schedule = card.schedule
    val english = LocalAppearance.current.english
    val stability = String.format(if (english) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE, "%.2f", schedule.stability)
    val difficulty = String.format(Locale.ROOT, "%.1f", schedule.difficulty)
    var editNote by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf("") }
    LexiSheet(
        when {
            fullExplanation -> tr("词句详情", "Vocabulary details")
            card.result.langGroup == LibraryLanguage.ZH -> card.result.chineseHeadword
            else -> answer.answerEn
        },
        expandable = true, initiallyExpanded = fullExplanation, onDismiss = onDismiss,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (fullExplanation || answer.hasAnalysis || card.result.langGroup == LibraryLanguage.ZH) {
                LookupExplanation(card.result, onLookup)
                LookupReading {
                    if (!answer.hasAnalysis) Note(tr("用法解析", "Usage"), answer.usageEn)
                    Note(tr("原句", "Source context"), card.result.input.context)
                }
            } else {
                LookupReading {
                    Tag(card.result.subType.label(english))
                    ResultPhonetics(answer)
                    CoreMeaning(answer)
                    Examples(answer.examples, onLookup)
                    LinkedNotes(tr("常见搭配", "Common collocations"), answer.collocations, onLookup)
                    Note(tr("用法解析", "Usage"), answer.usageEn)
                    Note(tr("语法骨架", "Grammar pattern"), answer.grammar)
                }
            }
            if (onSaveNote != null) {
                card.note?.let { Note(tr("个人备注", "Personal note"), it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !working, onClick = {
                        draft = card.note.orEmpty()
                        editNote = true
                    }) { Text(if (card.note == null) tr("添加备注", "Add note") else tr("编辑备注", "Edit note")) }
                    if (onRefresh != null && answer.analysisVersion < LookupSchemaVersion) {
                        OutlinedButton(onClick = onRefresh, enabled = !working) { Text(tr("更新解析", "Update analysis")) }
                    }
                }
            }
            HorizontalDivider()
            SectionTitle(tr("FSRS 记忆状态", "FSRS memory state"))
            val phase = when (schedule.phase) {
                ReviewPhase.NEW -> tr("新卡", "New")
                ReviewPhase.LEARNING -> tr("学习中", "Learning")
                ReviewPhase.REVIEW -> tr("复习中", "Review")
                ReviewPhase.RELEARNING -> tr("重新学习", "Relearning")
            }
            Text(phase + if (card.archived) tr(" · 已暂停", " · Paused") else "")
            Text(tr("复习 ${schedule.reviews} 次 · 遗忘 ${schedule.lapses} 次",
                "${schedule.reviews} reviews · ${schedule.lapses} lapses"))
            if (schedule.phase != ReviewPhase.NEW) {
                Text(tr("稳定度 $stability 天 · 难度 $difficulty", "Stability $stability days · Difficulty $difficulty"))
            }
            schedule.lastReviewAt?.let { Text(tr("上次复习  ", "Last review  ") + formatDate(it)) }
            if (fullExplanation) Text(tr("到期时间  ", "Due  ") + formatDate(schedule.dueAt))
            Spacer(Modifier.height(8.dp))
        }
    }
    if (editNote && onSaveNote != null) Dialog(onDismissRequest = { editNote = false }) {
        val colors = MaterialTheme.colorScheme
        Surface(shape = RoundedCornerShape(24.dp), color = colors.surface) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle(tr("个人备注", "Personal note"))
                OutlinedTextField(
                    draft, { if (it.length <= MaxCardNoteLength) draft = it },
                    modifier = Modifier.fillMaxWidth(), minLines = 3, maxLines = 5,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = { Text(tr("写下备注", "Write a note")) },
                )
                if (card.note != null) {
                    TextButton(
                        enabled = !working,
                        onClick = { onSaveNote(""); editNote = false },
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    ) { Text(tr("删除备注", "Delete note")) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = { editNote = false }) { Text(tr("取消", "Cancel")) }
                    FilledTonalButton(enabled = !working && draft.isNotBlank(), onClick = {
                        onSaveNote(draft)
                        editNote = false
                    }) { Text(tr("保存", "Save")) }
                }
            }
        }
    }
}

@Composable
internal fun ChoicePill(label: String, selected: Boolean, onClick: () -> Unit) {
    val glass = LocalLexiGlass.current
    val interaction = remember { MutableInteractionSource() }
    FilterChip(
        selected = selected,
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier.liquidPress(interaction, pressedScale = 0.96f),
        label = { Text(label) },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = glass.insetFill,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = BorderStroke(1.dp, if (selected) glass.lensRimTop else glass.insetBorder),
    )
}

private val SavedCard.usesExpression: Boolean
    get() = when {
        result.explanation.intent == LookupIntent.EXPRESS -> true
        result.langGroup == LibraryLanguage.ZH -> true
        result.explanation.englishSentence != null -> schedule.reviews % 2 == 1
        result.explanation.wordAnalysis != null -> {
            val cloze = result.explanation.wordAnalysis.reviewCardSummary.expressionClozeEn
            schedule.reviews % 2 == 1 && cloze.isNotBlank()
        }
        else -> false
    }
