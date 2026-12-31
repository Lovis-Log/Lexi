package io.github.lovislog.lexi

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay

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
    val listLayer = rememberGraphicsLayer()
    val listOrigin = remember { mutableStateOf(Offset.Zero) }
    val bottomSolid = (dockBottom - 44.dp).coerceAtLeast(0.dp)
    Box(
        modifier.fillMaxHeight()
            .onGloballyPositioned { listOrigin.value = it.positionInRoot() },
    ) {
        Column(
            Modifier.fillMaxSize()
                .drawWithContent {
                    listLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(listLayer)
                }
                .edgeListFadeMask(
                    topSolidHeight = 0.dp,
                    topFadeHeight = 20.dp,
                    bottomSolidHeight = bottomSolid,
                    bottomFadeHeight = 36.dp,
                    bottomMinAlpha = 0.08f,
                )
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = dockBottom + 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PageTitle(tr("复习", "Review"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(tr("待复习 ${due.size}", "Due ${due.size}"), style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(
                    onClick = { showDue = true },
                    shape = CircleShape,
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
        TopEdgeFadeOverlay(
            listLayer = listLayer,
            solidHeight = 0.dp,
            fadeHeight = 20.dp,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        BottomEdgeFadeOverlay(
            listLayer = listLayer,
            listOrigin = { listOrigin.value },
            solidHeight = bottomSolid,
            fadeHeight = 36.dp,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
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
        spring(dampingRatio = 0.76f, stiffness = 295f),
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
    val shape = RoundedCornerShape(24.dp)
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
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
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
            radius = 24,
        ) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = 286.dp)
                    .clickable(
                        interactionSource = flipInteraction,
                        indication = null,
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
    ENGLISH(LibraryLanguage.EN, "英文", "English"),
    CHINESE(LibraryLanguage.ZH, "中文", "Chinese"),
}

/**
 * Minimalist Library screen:
 * - Single clean language toggle (`All | English | Chinese`) + placeholder-free Liquid Glass search bar.
 * - Both Manage button and card long-press enter in-place multi-select management with fluid zero-jump transitions.
 * - Pure double-chevron icon button for Collapse/Expand all.
 * - Seamless top edge fade (zero status-bar horizontal seam).
 */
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
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.ALL) }
    var search by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var pausedOnly by rememberSaveable(managing) { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf<List<String>>(arrayListOf()) }
    var confirmDelete by rememberSaveable(managing) { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(managing) {
        if (!managing) selectedIds = arrayListOf()
    }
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
    val accordion = rememberDateAccordion()
    val libraryScroll = rememberLazyListState()
    val listLayer = rememberGraphicsLayer()
    val listOrigin = remember { mutableStateOf(Offset.Zero) }
    var headerHeightDp by remember { mutableStateOf(128.dp) }
    var manageBarHeightDp by remember { mutableStateOf(88.dp) }
    val smoothHeaderHeight by animateDpAsState(
        headerHeightDp,
        spring(dampingRatio = 0.88f, stiffness = 420f),
        label = "Library header height",
    )
    val reviewEnabled = LocalAppearance.current.reviewEnabled
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val dockBottom = LocalDockBottomInset.current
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
        label = "Library bottom chrome height",
    )

    val visible = remember(cards, filter, search, managing, pausedOnly, reviewEnabled) {
        val query = search.trim()
        cards.filter { card ->
            (!reviewEnabled || !managing || !pausedOnly || card.archived) &&
                (filter.language == null || card.result.langGroup == filter.language) &&
                (query.isEmpty() ||
                    card.result.input.text.contains(query, ignoreCase = true) ||
                    card.result.explanation.answerEn.contains(query, ignoreCase = true) ||
                    card.result.listMeaning.contains(query, ignoreCase = true) ||
                    card.note.orEmpty().contains(query, ignoreCase = true))
        }
    }
    val selection = remember(selectedIds) { selectedIds.toSet() }
    val selectedCards = remember(cards, selection) { cards.filter { it.id in selection } }
    val visibleIds = remember(visible) { visible.mapTo(mutableSetOf()) { it.id } }
    val allVisibleSelected = visibleIds.isNotEmpty() && selection.containsAll(visibleIds)
    val pausedCount = cards.count { it.archived }
    val groups = remember(visible) { visible.groupBy { localDay(it.savedAt) } }
    val allCollapsed = accordion.areAllCollapsed(groups.keys)
    val olderSelection = selectedCards.filter { it.result.explanation.analysisVersion < LookupSchemaVersion }

    Box(
        modifier.fillMaxHeight().imePadding()
            .onGloballyPositioned { listOrigin.value = it.positionInRoot() },
    ) {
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
            contentPadding = PaddingValues(
                top = smoothHeaderHeight + 6.dp,
                bottom = when {
                    managing -> manageBarHeightDp + 18.dp
                    imeVisible -> 18.dp
                    else -> dockBottom + 20.dp
                },
            ),
            state = libraryScroll,
        ) {
                if (visible.isEmpty()) item {
                    Text(
                        if (cards.isEmpty()) tr("加入词库的词句会出现在这里。", "Saved vocabulary will appear here.")
                        else tr("当前筛选下暂无词句", "No cards match these filters"),
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                groups.forEach { (day, entries) ->
                    dateGroup(day, entries, accordion, SavedCard::id, horizontalPadding = 18.dp) { card ->
                        LibraryRow(
                            card = card,
                            managing = managing,
                            checked = card.id in selection,
                            enabled = !managing || !working,
                            onClick = {
                                if (managing) {
                                    val ids = if (card.id in selection) selection - card.id else selection + card.id
                                    selectedIds = ArrayList(ids)
                                } else {
                                    detailId = card.id
                                }
                            },
                            onLongClick = {
                                if (!managing && !working) {
                                    focus.clearFocus()
                                    keyboard?.hide()
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    selectedIds = arrayListOf(card.id)
                                    onManage(true)
                                }
                            },
                        )
                    }
                }
            }

            // Pure optical blur over scrolling cards — zero opaque overlay band, zero status-bar seam.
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
                    .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedContent(
                        targetState = managing,
                        modifier = Modifier.weight(1f),
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically(tween(220)) { if (targetState) -it / 5 else it / 5 }) togetherWith
                                (fadeOut(tween(150)) + slideOutVertically(tween(150)) { if (targetState) it / 5 else -it / 5 })
                        },
                        label = "Library header bar",
                    ) { isManaging ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isManaging) {
                                Text(
                                    tr("已选 ${selectedCards.size}", "${selectedCards.size} selected"),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                PageTitle(tr("词库", "Library"))
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isManaging) {
                                    TextButton(
                                        onClick = {
                                            val ids = if (allVisibleSelected) selection - visibleIds else selection + visibleIds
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
                                } else {
                                    if (cards.isNotEmpty()) {
                                        SearchIconGlassButton(
                                            active = searchOpen || search.isNotBlank(),
                                            label = tr("搜索词库", "Search library"),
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
                        }
                    }
                    // Keep Collapse/Expand all permanently anchored in BOTH normal & manage modes!
                    if (groups.isNotEmpty()) {
                        FoldAllGlassButton(
                            allCollapsed = allCollapsed,
                            backdropLayer = listLayer,
                            backdropOrigin = { listOrigin.value },
                            onClick = { accordion.toggleAll(groups.keys) },
                        )
                    }
                }

                // Keep language filter steady across normal/manage transitions so cards stay pinned under thumb on long-press.
                LibraryLanguageFilter(
                    filter = filter,
                    onFilter = {
                        filter = it
                        libraryScroll.requestScrollToItem(0)
                    },
                    backdropLayer = listLayer,
                    backdropOrigin = { listOrigin.value },
                )

                // Compact search expands smoothly only when tapping the magnifying glass icon.
                AnimatedVisibility(
                    visible = searchOpen,
                    enter = expandVertically(spring(dampingRatio = 0.84f, stiffness = 360f)) + fadeIn(tween(200)),
                    exit = shrinkVertically(spring(dampingRatio = 0.88f, stiffness = 420f)) + fadeOut(tween(150)),
                ) {
                    SearchField(
                        value = search,
                        onChange = { search = it },
                        label = tr("搜索词库", "Search library"),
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

                val showPausedFilter = reviewEnabled && pausedCount > 0
                AnimatedVisibility(
                    visible = managing && (showPausedFilter || olderSelection.isNotEmpty()),
                    enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) + fadeIn(tween(180)),
                    exit = shrinkVertically(spring(dampingRatio = 0.88f, stiffness = 460f)) + fadeOut(tween(140)),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showPausedFilter) {
                            ChoicePill(tr("已暂停 ($pausedCount)", "Paused ($pausedCount)"), pausedOnly) {
                                pausedOnly = !pausedOnly
                            }
                        }
                        if (olderSelection.isNotEmpty()) {
                            OutlinedButton(
                                enabled = !working,
                                shape = CircleShape,
                                onClick = { onRefresh(olderSelection.map(SavedCard::id)) },
                            ) {
                                Text(tr("更新所选旧解析 (${olderSelection.size})", "Update older (${olderSelection.size})"))
                            }
                        }
                    }
                }
            }

        // Symmetric bottom progressive optical blur veil so cards dissolve smoothly beneath the bottom bar/dock or keyboard.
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
            Column(
                Modifier.fillMaxWidth()
                    .onSizeChanged { size ->
                        val measured = with(density) { size.height.toDp() }
                        if (measured > 0.dp) manageBarHeightDp = measured
                    }
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (refreshProgress != null) {
                    val (current, total) = refreshProgress
                    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                        Text(tr("正在更新 $current / $total", "Updating $current / $total"))
                        LinearProgressIndicator(progress = { (current - 1f) / total }, modifier = Modifier.fillMaxWidth())
                    }
                }
                val deleteEnabled = !working && selectedCards.isNotEmpty()
                val deleteLabel = tr("删除所选", "Delete selected")
                if (reviewEnabled) {
                    LiquidGlassBackdrop(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        cornerRadius = 24.dp,
                        variant = GlassVariant.CHROME,
                        useSceneBackdrop = false,
                        customBackdrop = listLayer,
                        customBackdropOrigin = { listOrigin.value },
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilledTonalButton(
                                onClick = { onPause(selectedCards.map { it.id }, true); selectedIds = arrayListOf() },
                                modifier = Modifier.weight(1f), enabled = !working && selectedCards.any { !it.archived },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 4.dp),
                            ) { Text(tr("暂停", "Pause")) }
                            FilledTonalButton(
                                onClick = { onPause(selectedCards.map { it.id }, false); selectedIds = arrayListOf() },
                                modifier = Modifier.weight(1f), enabled = !working && selectedCards.any { it.archived },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 4.dp),
                            ) { Text(tr("恢复", "Resume")) }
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
                } else {
                    LiquidGlassBackdrop(
                        shape = CircleShape,
                        cornerRadius = 40.dp,
                        variant = GlassVariant.CHROME,
                        useSceneBackdrop = false,
                        customBackdrop = listLayer,
                        customBackdropOrigin = { listOrigin.value },
                    ) {
                        Box(Modifier.padding(6.dp)) {
                            FilledTonalButton(
                                onClick = { confirmDelete = true },
                                modifier = Modifier.width(64.dp).height(44.dp)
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
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    cards.firstOrNull { active && !managing && it.id == detailId }?.let { card ->
        key(card.id) {
            LibraryDetail(card, { input -> detailId = null; onLookup(input) },
                working = working, onSaveNote = { onSaveNote(card.id, it) },
                onRefresh = { onRefresh(listOf(card.id)) }) { detailId = null }
        }
    }

    if (active && managing && confirmDelete) {
        LexiGlassDialog(
            title = if (reviewEnabled) tr("删除选中的 ${selectedCards.size} 张词卡？", "Delete ${selectedCards.size} selected cards?")
            else tr("删除选中的 ${selectedCards.size} 条词句？", "Delete ${selectedCards.size} selected entries?"),
            subtitle = if (reviewEnabled) tr("学习进度将一并移除。", "Review progress will also be removed.") else null,
            onDismiss = { confirmDelete = false },
            actions = { close ->
                GlassSecondaryPillButton(tr("取消", "Cancel"), onClick = close)
                GlassDangerPillButton(
                    label = tr("删除", "Delete"),
                    enabled = !working && selectedCards.isNotEmpty(),
                    onClick = {
                        onDelete(selectedCards.map { it.id })
                        selectedIds = arrayListOf()
                        close()
                    },
                )
            },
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
private fun LibraryLanguageFilter(
    filter: LibraryFilter,
    onFilter: (LibraryFilter) -> Unit,
    backdropLayer: GraphicsLayer,
    backdropOrigin: () -> Offset,
) {
    val choices = LibraryFilter.entries
    LiquidSelector(
        labels = choices.map { tr(it.zh, it.en) },
        selectedIndex = filter.ordinal,
        onSelect = { onFilter(choices[it]) },
        style = SelectorStyle.SECTION,
        backdropLayer = backdropLayer,
        backdropOrigin = backdropOrigin,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryRow(
    card: SavedCard,
    managing: Boolean,
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val answer = card.result.explanation
    val chinese = card.result.langGroup == LibraryLanguage.ZH
    val colors = MaterialTheme.colorScheme
    val meaning = remember(card.result) { card.result.listMeaning }
    val dot = when (card.result.subType.libraryKind) {
        ContentKind.WORD -> Color(0xFF0066CC)
        ContentKind.PHRASE -> Color(0xFF8B5CF6)
        ContentKind.SENTENCE -> Color(0xFF10B981)
    }
    val reviewEnabled = LocalAppearance.current.reviewEnabled
    val showPausedState = reviewEnabled && card.archived
    val rowBg by animateColorAsState(
        when {
            managing && checked -> colors.primaryContainer.copy(alpha = 0.56f)
            showPausedState -> colors.surfaceVariant.copy(alpha = 0.43f)
            else -> Color.Transparent
        },
        tween(200),
        label = "Library row selection tint",
    )
    val interaction = if (!managing) {
        Modifier.combinedClickable(
            onClickLabel = tr("查看详情", "Open details"),
            onClick = onClick,
            onLongClick = onLongClick,
        )
    } else {
        Modifier.toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
    }
    Row(
        Modifier.fillMaxWidth()
            .then(interaction)
            .background(rowBg)
            .padding(horizontal = 14.dp, vertical = 11.dp),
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
                Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
                Spacer(Modifier.width(10.dp))
            }
        }
        Box(Modifier.size(8.dp).background(if (showPausedState) colors.outline else dot, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (chinese) card.result.chineseHeadword else answer.answerEn,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(meaning, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (showPausedState) {
            Spacer(Modifier.width(8.dp))
            Tag(tr("已暂停", "Paused"))
        }
    }
}

@Composable
internal fun NoteEditorGlassDialog(
    initialNote: String?,
    working: Boolean,
    willAutoSaveToLibrary: Boolean = false,
    onSave: (String) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var field by remember(initialNote) {
        val text = initialNote.orEmpty()
        mutableStateOf(TextFieldValue(text, TextRange(text.length)))
    }
    LexiGlassDialog(
        title = if (initialNote.isNullOrBlank()) tr("批注", "Note") else tr("编辑批注", "Edit note"),
        subtitle = if (willAutoSaveToLibrary) tr("保存时同步加入词库", "Saved with this entry to your library") else null,
        onDismiss = onDismiss,
        content = { close ->
            OutlinedTextField(
                value = field,
                onValueChange = { next ->
                    if (next.text.length <= MaxCardNoteLength || next.text.length < field.text.length) {
                        field = next
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(16.dp),
            )
            if (!initialNote.isNullOrBlank() && onDelete != null) {
                TextButton(
                    enabled = !working,
                    onClick = {
                        onDelete()
                        close()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(tr("删除批注", "Delete note")) }
            }
        },
        actions = { close ->
            GlassSecondaryPillButton(tr("取消", "Cancel"), onClick = close)
            GlassPrimaryPillButton(
                label = tr("保存", "Save"),
                enabled = !working && field.text.isNotBlank(),
                onClick = {
                    onSave(field.text)
                    close()
                },
            )
        },
    )
}

@Composable
private fun LibraryDetail(
    card: SavedCard, onLookup: (LookupInput) -> Unit,
    fullExplanation: Boolean = false, working: Boolean = false,
    onSaveNote: ((String) -> Unit)? = null, onRefresh: (() -> Unit)? = null, onDismiss: () -> Unit,
) {
    val answer = card.result.explanation
    val schedule = card.schedule
    val appearance = LocalAppearance.current
    val english = appearance.english
    val reviewEnabled = appearance.reviewEnabled
    val stability = String.format(if (english) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE, "%.2f", schedule.stability)
    val difficulty = String.format(Locale.ROOT, "%.1f", schedule.difficulty)
    var editNote by rememberSaveable { mutableStateOf(false) }
    LexiSheet(
        title = when {
            fullExplanation -> tr("词句详情", "Vocabulary details")
            card.result.langGroup == LibraryLanguage.ZH -> card.result.chineseHeadword
            else -> answer.answerEn
        },
        expandable = true,
        initiallyExpanded = true,
        headerActions = if (onSaveNote != null) {
            {
                val interaction = remember { MutableInteractionSource() }
                val hasNote = !card.note.isNullOrBlank()
                val noteLabel = if (hasNote) tr("编辑批注", "Edit note") else tr("添加批注", "Add note")
                val colors = MaterialTheme.colorScheme
                val glass = LocalLexiGlass.current
                Row(
                    Modifier.height(32.dp)
                        .liquidPress(interaction, pressedScale = 0.94f)
                        .clip(CircleShape)
                        .background(if (hasNote) colors.primaryContainer.copy(alpha = 0.72f) else glass.insetFill)
                        .border(0.8.dp, glass.insetBorder, CircleShape)
                        .clickable(
                            enabled = !working,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Button,
                            onClickLabel = noteLabel,
                            onClick = { editNote = true },
                        )
                        .padding(horizontal = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NoteMark(
                        color = if (hasNote) colors.onPrimaryContainer else colors.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        noteLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hasNote) colors.onPrimaryContainer else colors.onSurface,
                        maxLines = 1,
                    )
                }
            }
        } else null,
        onDismiss = onDismiss,
    ) {
        Column(
            Modifier.weight(1f)
                .fillMaxWidth()
                .edgeListFadeMask(
                    topSolidHeight = 0.dp,
                    topFadeHeight = 14.dp,
                    bottomSolidHeight = 0.dp,
                    bottomFadeHeight = 16.dp,
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                card.note?.let { Note(tr("个人批注", "Personal note"), it) }
                if (onRefresh != null && answer.analysisVersion < LookupSchemaVersion) {
                    GlassSecondaryPillButton(
                        label = tr("更新解析", "Update analysis"),
                        enabled = !working,
                        onClick = onRefresh,
                    )
                }
            }
            if (reviewEnabled) {
                HorizontalDivider(color = LocalLexiGlass.current.divider)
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
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (editNote && onSaveNote != null) {
        NoteEditorGlassDialog(
            initialNote = card.note,
            working = working,
            onSave = { onSaveNote(it) },
            onDelete = { onSaveNote("") },
            onDismiss = { editNote = false },
        )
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
        border = null,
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
