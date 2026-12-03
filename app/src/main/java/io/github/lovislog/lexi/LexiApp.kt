package io.github.lovislog.lexi

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

internal enum class Page(val label: LocalizedText) {
    LOOKUP(LocalizedText("查词", "Lookup")),
    REVIEW(LocalizedText("复习", "Review")),
    LIBRARY(LocalizedText("词库", "Library")),
    SETTINGS(LocalizedText("设置", "Settings")),
}

private data class PageContent(
    val page: Page,
    val history: Boolean,
    val result: Boolean,
    val expandAiSettings: Boolean,
)

internal data class AppLocation(
    val page: Page,
    val historyOpen: Boolean,
    val openAi: Boolean,
    val query: String,
    val context: String,
    val lookup: LookupState,
    val scroll: Int,
    val resultOpen: Boolean = lookup != LookupState.Idle,
) {
    fun showsLookup(input: LookupInput): Boolean =
        page == Page.LOOKUP && !historyOpen && resultOpen && lookup.readyFor(input)
}

private fun LookupState.readyFor(input: LookupInput) =
    (this as? LookupState.Ready)?.result?.input == input

internal fun <T> MutableList<T>.popThrough(matches: (T) -> Boolean): T? {
    val index = indexOfLast(matches)
    if (index < 0) return null
    val destination = this[index]
    subList(index, size).clear()
    return destination
}

@Composable
internal fun LexiApp(model: LexiModel, openSettings: Boolean, onExit: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(if (openSettings) Page.SETTINGS else Page.LOOKUP) }
    var slideTabs by remember { mutableStateOf(false) }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    var managingHistory by rememberSaveable { mutableStateOf(false) }
    var openAi by rememberSaveable { mutableStateOf(openSettings) }
    var query by rememberSaveable { mutableStateOf("") }
    var context by rememberSaveable { mutableStateOf("") }
    var contextVersion by rememberSaveable { mutableIntStateOf(0) }
    var resultOpen by rememberSaveable { mutableStateOf(false) }
    var composerAtTop by rememberSaveable { mutableStateOf(false) }
    var recentExpanded by rememberSaveable { mutableStateOf(false) }
    var managingLibrary by rememberSaveable { mutableStateOf(false) }
    var showPhotos by rememberSaveable { mutableStateOf(false) }
    var photoSubmitted by rememberSaveable { mutableStateOf(false) }
    var confirmExit by rememberSaveable { mutableStateOf(false) }
    val backStack = model.backStack
    var lookupVisit by rememberSaveable { mutableIntStateOf(0) }
    var scrollStart by rememberSaveable { mutableIntStateOf(0) }
    val lookupScroll = rememberSaveable(lookupVisit, saver = ScrollState.Saver) { ScrollState(scrollStart) }
    val lookup by model.lookup.collectAsStateWithLifecycle()
    val cards by model.cards.collectAsStateWithLifecycle()
    val history by model.history.collectAsStateWithLifecycle()
    val reviewSession by model.reviewSession.collectAsStateWithLifecycle()
    val working by model.working.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    val appearance = LocalAppearance.current
    val snackbar = remember { SnackbarHostState() }
    val pageState = rememberSaveableStateHolder()
    val layoutDirection = LocalLayoutDirection.current


    LaunchedEffect(Unit) {
        model.loadProvider()
        if (resultOpen && lookup == LookupState.Idle && query.isNotBlank()) model.search(query, context)
    }
    LaunchedEffect(notice, appearance.english) {
        notice?.let {
            snackbar.showSnackbar(it.inLanguage(appearance.english))
            model.clearNotice()
        }
    }
    fun location() = AppLocation(page, historyOpen, openAi, query, context, lookup, lookupScroll.value, resultOpen)

    fun rememberLocation(from: AppLocation = location()) {
        if (backStack.lastOrNull() == from) return
        if (backStack.size >= 20) backStack.removeAt(0)
        backStack.add(from)
    }

    fun resetLookupScroll(position: Int = 0) {
        scrollStart = position
        lookupVisit++
    }

    fun centerLookupHome() {
        composerAtTop = false
        recentExpanded = false
    }

    fun closeHistory() {
        historyOpen = false
        managingHistory = false
        centerLookupHome()
    }

    fun navigateTo(destination: Page, fromTab: Boolean = false) {
        slideTabs = fromTab && page != destination
        page = destination
    }

    fun restoreLocation(previous: AppLocation) {
        val current = location()
        navigateTo(if (previous.page == Page.REVIEW && !appearance.reviewEnabled) Page.LOOKUP else previous.page)
        historyOpen = previous.historyOpen
        openAi = previous.openAi
        query = previous.query
        context = previous.context
        resultOpen = previous.resultOpen
        if (page == Page.LOOKUP && !historyOpen && !resultOpen) centerLookupHome()
        if (current.lookup != previous.lookup || current.scroll != previous.scroll) {
            resetLookupScroll(previous.scroll)
        }
        model.restoreLookup(previous.lookup)
    }

    fun closeResult() {
        resultOpen = false
        query = ""
        context = ""
        contextVersion++
        resetLookupScroll()
        model.clearLookup()
        centerLookupHome()
    }

    fun goBack() {
        if (page == Page.LIBRARY && managingLibrary) {
            managingLibrary = false
            return
        }
        if (historyOpen) {
            if (managingHistory) managingHistory = false else closeHistory()
            return
        }
        val previous = backStack.removeLastOrNull()
        if (previous != null) {
            restoreLocation(previous)
        } else if (page != Page.LOOKUP) {
            navigateTo(Page.LOOKUP)
            openAi = false
            if (resultOpen) closeResult() else centerLookupHome()
        } else if (resultOpen) {
            closeResult()
        } else if (composerAtTop) {
            centerLookupHome()
        } else {
            confirmExit = true
        }
    }

    BackHandler(enabled = !showPhotos && !confirmExit, onBack = ::goBack)

    fun openAiSettings(from: AppLocation = location()) {
        rememberLocation(from)
        historyOpen = false
        openAi = true
        navigateTo(Page.SETTINGS)
    }

    fun openResult(input: LookupInput) {
        navigateTo(Page.LOOKUP)
        query = input.text
        context = input.context
        historyOpen = false
        resultOpen = true
        resetLookupScroll()
        model.search(query, context)
    }

    fun lookupAgain(input: LookupInput) {
        val destination = input.normalized()
        val current = location()
        if (current.showsLookup(destination)) return
        backStack.popThrough { it.showsLookup(destination) }?.let {
            restoreLocation(it)
            return
        }
        rememberLocation(current)
        openResult(destination)
    }

    var pointer by remember(appearance.atmosphere) { mutableStateOf(Offset.Unspecified) }
    val trackPointer = if (appearance.atmosphere == Atmosphere.GRID) Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                pointer = event.changes.firstOrNull {
                    event.type != PointerEventType.Exit && (it.pressed || it.type == PointerType.Mouse)
                }?.position ?: Offset.Unspecified
            }
        }
    } else Modifier
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).then(trackPointer)) {
        AtmosphereLayer(Modifier.matchParentSize()) { pointer }
        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            snackbarHost = {
                SnackbarHost(snackbar, Modifier.padding(bottom = if (page == Page.LIBRARY && managingLibrary) 78.dp else 0.dp))
            },
            bottomBar = {
                if (page != Page.LIBRARY || !managingLibrary) {
                    FloatingNavigation(page, appearance.reviewEnabled) { selected ->
                        if (selected == Page.LOOKUP) {
                            backStack.clear()
                            closeHistory()
                            openAi = false
                            if (resultOpen) closeResult()
                            navigateTo(Page.LOOKUP, fromTab = true)
                        } else if (selected != page || historyOpen) {
                            backStack.clear()
                            historyOpen = false
                            openAi = false
                            navigateTo(selected, fromTab = true)
                        }
                    }
                }
            },
        ) { insets ->
            val content = PageContent(
                page, history = page == Page.LOOKUP && historyOpen,
                result = page == Page.LOOKUP && resultOpen,
                expandAiSettings = page == Page.SETTINGS && openAi,
            )
            AnimatedContent(
                targetState = content,
                modifier = Modifier.fillMaxSize().padding(insets).clipToBounds(),
                contentAlignment = Alignment.TopCenter,
                contentKey = { it.page },
                transitionSpec = {
                    if (slideTabs && initialState.page != targetState.page) {
                        val forward = targetState.page.ordinal > initialState.page.ordinal
                        val direction = if (forward == (layoutDirection == LayoutDirection.Ltr)) 1 else -1
                        slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it * direction } togetherWith
                            slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it * direction }
                    } else {
                        EnterTransition.None togetherWith ExitTransition.None
                    }
                },
                label = "Tab content",
            ) { shown ->
                val modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()
                val destination = when {
                    shown.history -> "History"
                    shown.result -> "LookupResult"
                    else -> shown.page.name
                }
                pageState.SaveableStateProvider(destination) {
                    if (shown.history) {
                        HistoryPage(modifier, history, working, managingHistory, { managingHistory = it },
                            ::goBack, ::lookupAgain, model::deleteHistory, model::clearHistory)
                    } else when (shown.page) {
                        Page.LOOKUP -> if (shown.result) {
                            Column(modifier.fillMaxHeight().padding(horizontal = 18.dp)) {
                                TextButton(onClick = ::goBack) { Text(tr("← 返回", "← Back")) }
                                Column(
                                    Modifier.weight(1f).fillMaxWidth().verticalScroll(lookupScroll).padding(bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    LookupResultContent(
                                        lookup, cards, working, model::save, model::removeSaved,
                                        onSettings = { openAiSettings() },
                                        onLinkedLookup = ::lookupAgain,
                                        onRetry = { model.search(query, context) },
                                    )
                                }
                            }
                        } else {
                            LookupHome(
                                modifier, query, context, contextVersion, history, composerAtTop, recentExpanded,
                                onMoveToTop = { composerAtTop = true },
                                onRecentExpanded = { expanded ->
                                    recentExpanded = expanded
                                    composerAtTop = expanded
                                },
                                onQuery = { query = it },
                                onContext = { context = it },
                                onSearch = {
                                    val input = LookupInput(query, context).normalized()
                                    rememberLocation(location().copy(query = "", context = "", lookup = LookupState.Idle))
                                    contextVersion++
                                    openResult(input)
                                },
                                onCamera = { showPhotos = true },
                                onRecentLookup = ::lookupAgain,
                                onHistory = {
                                    managingHistory = false
                                    historyOpen = true
                                },
                            )
                        }
                        Page.REVIEW -> ReviewPage(modifier, cards, working, reviewSession,
                            model::syncReviewSession, model::focusReviewCard, model::rate, ::lookupAgain)
                        Page.LIBRARY -> LibraryPage(
                            modifier, cards, working, managingLibrary, { managingLibrary = it },
                            model::setPaused, model::deleteCards, ::lookupAgain,
                        ) {
                            rememberLocation()
                            closeResult()
                            navigateTo(Page.LOOKUP)
                        }
                        Page.SETTINGS -> SettingsPage(modifier, model, shown.expandAiSettings)
                    }
                }
            }
        }
    }

    if (showPhotos) {
        fun clearPhotoRequest() {
            if (photoSubmitted) model.restoreLookup(model.photoOrigin?.lookup ?: LookupState.Idle)
            photoSubmitted = false
            model.photoOrigin = null
        }

        PhotoLookup(
            sending = photoSubmitted && lookup is LookupState.Loading,
            completed = photoSubmitted && lookup is LookupState.Ready,
            failure = (lookup as? LookupState.Failed)?.takeIf { photoSubmitted },
            onDismiss = { clearPhotoRequest(); showPhotos = false },
            onComplete = {
                model.photoOrigin?.let {
                    rememberLocation(it.copy(query = "", context = "", lookup = LookupState.Idle))
                }
                (lookup as? LookupState.Ready)?.result?.input?.let { input ->
                    query = input.text
                    context = input.context
                }
                contextVersion++
                resultOpen = true
                photoSubmitted = false
                model.photoOrigin = null
                resetLookupScroll()
                showPhotos = false
            },
            onClearRequest = ::clearPhotoRequest,
            onSettings = {
                val origin = model.photoOrigin ?: location()
                clearPhotoRequest()
                showPhotos = false
                openAiSettings(origin)
            },
            onVision = { image ->
                if (!photoSubmitted) model.photoOrigin = location()
                photoSubmitted = true
                model.searchImage(image, context)
            },
        )
    }
    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text(tr("退出应用？", "Exit the app?")) },
            confirmButton = {
                TextButton(onClick = onExit) { Text(tr("退出应用", "Exit app")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmExit = false }) { Text(tr("取消", "Cancel")) }
            },
        )
    }
}

@Composable
private fun LookupHome(
    modifier: Modifier, query: String, context: String, contextVersion: Int, history: List<HistoryEntry>,
    atTop: Boolean, recentExpanded: Boolean, onMoveToTop: () -> Unit, onRecentExpanded: (Boolean) -> Unit,
    onQuery: (String) -> Unit, onContext: (String) -> Unit, onSearch: () -> Unit,
    onCamera: () -> Unit, onRecentLookup: (LookupInput) -> Unit, onHistory: () -> Unit,
) {
    val queryFocus = remember { FocusRequester() }
    val contextFocus = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val position = remember { Animatable(if (atTop) -1f else 0f) }
    var focusAfterMotion by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(atTop, focusAfterMotion) {
        val anchor = if (atTop) -1f else 0f
        val moved = position.value != anchor
        if (moved) position.animateTo(anchor, tween(280, easing = FastOutSlowInEasing))
        if (atTop) focusAfterMotion?.let { target ->
            if (!moved && target == contextFocus) delay(100)
            withFrameNanos {}
            if (target.requestFocus()) keyboard?.show()
            focusAfterMotion = null
        }
    }

    Box(modifier.fillMaxHeight().imePadding().padding(horizontal = 18.dp)) {
        BrandHeading(Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(top = 12.dp))
        Column(
            Modifier.fillMaxWidth().align(BiasAlignment(0f, position.value))
                .padding(top = 66.dp, bottom = if (atTop || recentExpanded) 12.dp else 66.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LookupSearchBar(
                Modifier.widthIn(max = 480.dp).fillMaxWidth(0.90f),
                query, context, atTop, contextVersion, queryFocus, contextFocus, onQuery, onContext,
                onFocusQuery = {
                    focusAfterMotion = queryFocus
                    onMoveToTop()
                },
                onFocusContext = {
                    focusAfterMotion = contextFocus
                    onMoveToTop()
                },
                onSearch = onSearch,
                onCamera = onCamera,
            )
            Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                RecentLookups(history, recentExpanded, onExpand = { expanded ->
                    focusAfterMotion = null
                    focus.clearFocus()
                    keyboard?.hide()
                    onRecentExpanded(expanded)
                }, onOpen = onRecentLookup, showHistory = onHistory)
            }
        }
    }
}

@Composable
internal fun SelectionWindow(
    model: LexiModel,
    selected: String,
    onClose: () -> Unit,
    onOpenApp: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf(selected) }
    var context by rememberSaveable { mutableStateOf("") }
    var contextVersion by rememberSaveable { mutableIntStateOf(0) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    val lookup by model.lookup.collectAsStateWithLifecycle()
    val cards by model.cards.collectAsStateWithLifecycle()
    val working by model.working.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    val previous = remember { mutableStateListOf<Pair<LookupInput, LookupState>>() }
    fun restoreLookup(entry: Pair<LookupInput, LookupState>) {
        val (input, state) = entry
        query = input.text
        context = input.context
        submitted = state != LookupState.Idle
        model.restoreLookup(state)
    }
    BackHandler(enabled = previous.isNotEmpty()) {
        previous.removeLastOrNull()?.let(::restoreLookup)
    }

    Surface(
        modifier = Modifier.fillMaxWidth().heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.78f),
        color = MaterialTheme.colorScheme.background,
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BrandHeading(Modifier.weight(1f))
                TextButton(onClick = onClose) { Text(tr("关闭", "Close")) }
            }
            SelectionLookupForm(
                query, context, loading = lookup is LookupState.Loading,
                onQuery = {
                    query = it
                    if (submitted) {
                        context = ""
                        contextVersion++
                        submitted = false
                    }
                    model.clearLookup()
                },
                onContext = {
                    context = it
                    model.clearLookup()
                },
                onSearch = {
                    submitted = true
                    model.search(query, context)
                },
                contextVersion = contextVersion,
            )
            LookupResultContent(
                lookup, cards, working,
                onSave = model::save,
                onRemove = model::removeSaved,
                onSettings = onOpenApp,
                onLinkedLookup = { input ->
                    val destination = input.normalized()
                    if (!lookup.readyFor(destination)) {
                        val earlier = previous.popThrough { it.second.readyFor(destination) }
                        if (earlier != null) {
                            restoreLookup(earlier)
                        } else {
                            if (previous.size >= 20) previous.removeAt(0)
                            previous.add(LookupInput(query, context) to lookup)
                            query = destination.text
                            context = destination.context
                            submitted = true
                            model.search(query, context)
                        }
                    }
                },
                showIdleHint = true,
            )
            notice?.let { Text(it.display(), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun BrandHeading(modifier: Modifier = Modifier) {
    val slogan = tr("一词一境，温故知新", "Every word, in its living context.")
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.lexi_icon), contentDescription = null,
                modifier = Modifier.size(40.dp), tint = androidx.compose.ui.graphics.Color.Unspecified)
        }
        Text("Lexi", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("|", color = MaterialTheme.colorScheme.outline, style = MaterialTheme.typography.bodySmall)
        Text(slogan, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun PageTitle(name: String) {
    Text(name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun FloatingNavigation(page: Page, reviewEnabled: Boolean, select: (Page) -> Unit) {
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        FrostedCard(Modifier.widthIn(max = 510.dp).fillMaxWidth(), radius = 40) {
            BoxWithConstraints(Modifier.padding(5.dp).selectableGroup()) {
                val tabs = if (reviewEnabled) Page.entries else Page.entries.filter { it != Page.REVIEW }
                val tabWidth = maxWidth / tabs.size
                val offset by animateDpAsState(
                    tabWidth * tabs.indexOf(page).coerceAtLeast(0),
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                    label = "Selected tab",
                )
                Box(
                    Modifier.offset(x = offset).width(tabWidth).height(53.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                )
                Row(Modifier.fillMaxWidth()) {
                    tabs.forEach { tab ->
                        val active = tab == page
                        val color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        Column(
                            Modifier.weight(1f).height(53.dp).clip(CircleShape)
                                .selectable(selected = active, role = Role.Tab, onClick = { select(tab) }),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            PageIcon(tab, color)
                            Text(tab.label.display(), style = MaterialTheme.typography.labelMedium,
                                color = color, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageIcon(page: Page, color: androidx.compose.ui.graphics.Color) {
    Canvas(Modifier.size(22.dp)) {
        val unit = size.width / 24f
        val stroke = Stroke(1.6f * unit)
        when (page) {
            Page.LOOKUP -> {
                drawLookupMark(color)
            }
            Page.REVIEW -> {
                drawRoundRect(color, Offset(5f * unit, 3f * unit), Size(14f * unit, 18f * unit), CornerRadius(2f * unit), style = stroke)
                drawLine(color, Offset(9f * unit, 9f * unit), Offset(15f * unit, 9f * unit), stroke.width)
                drawLine(color, Offset(9f * unit, 14f * unit), Offset(13f * unit, 14f * unit), stroke.width)
            }
            Page.LIBRARY -> {
                for (x in listOf(4f, 10f, 16f)) {
                    drawRoundRect(color, Offset(x * unit, 4f * unit), Size(4f * unit, 16f * unit), CornerRadius(unit), style = stroke)
                }
            }
            Page.SETTINGS -> {
                for (y in listOf(6f, 12f, 18f)) {
                    val center = (if (y == 12f) 15f else 9f) * unit
                    drawLine(color, Offset(4f * unit, y * unit), Offset(center - 2.5f * unit, y * unit), stroke.width)
                    drawCircle(color, 2.2f * unit, Offset(center, y * unit), style = stroke)
                    drawLine(color, Offset(center + 2.5f * unit, y * unit), Offset(20f * unit, y * unit), stroke.width)
                }
            }
        }
    }
}
