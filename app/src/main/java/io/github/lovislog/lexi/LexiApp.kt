package io.github.lovislog.lexi

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class Page(val label: LocalizedText) {
    LOOKUP(LocalizedText("查词", "Lookup")),
    REVIEW(LocalizedText("复习", "Review")),
    LIBRARY(LocalizedText("词库", "Library")),
    SETTINGS(LocalizedText("设置", "Settings")),
}

private data class PageContent(
    val page: Page,
    val history: Boolean,
    val resultVisit: Int?,
    val photo: Boolean,
    val stateKey: String,
)

internal fun screenSlide(forward: Boolean, layoutDirection: LayoutDirection): ContentTransform {
    val direction = if (forward == (layoutDirection == LayoutDirection.Ltr)) 1 else -1
    val motion = spring<IntOffset>(dampingRatio = 0.94f, stiffness = 460f)
    return (slideInHorizontally(motion) { it * direction / 3 } + fadeIn(tween(180))) togetherWith
        (slideOutHorizontally(motion) { -it * direction / 5 } + fadeOut(tween(130)))
}

private fun tabCrossfade(): ContentTransform =
    fadeIn(tween(170, easing = FastOutSlowInEasing)) togetherWith
        fadeOut(tween(120, easing = FastOutSlowInEasing))

internal data class AppLocation(
    val page: Page,
    val historyOpen: Boolean,
    val openAi: Boolean,
    val query: String,
    val context: String,
    val lookup: LookupState,
    val resultOpen: Boolean = lookup != LookupState.Idle,
    val checkSpelling: Boolean = false,
    val spelling: SearchSpelling? = null,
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
    var navigationForward by remember { mutableStateOf(true) }
    var lastTransitionWasTab by remember { mutableStateOf(false) }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    var managingHistory by rememberSaveable { mutableStateOf(false) }
    var openAi by rememberSaveable { mutableStateOf(openSettings) }
    var query by rememberSaveable { mutableStateOf("") }
    var context by rememberSaveable { mutableStateOf("") }
    var contextVersion by rememberSaveable { mutableIntStateOf(0) }
    var resultOpen by rememberSaveable { mutableStateOf(false) }
    var checkSpelling by rememberSaveable { mutableStateOf(false) }
    var composerAtTop by rememberSaveable { mutableStateOf(false) }
    var recentExpanded by rememberSaveable { mutableStateOf(false) }
    var managingLibrary by rememberSaveable { mutableStateOf(false) }
    var showPhotos by rememberSaveable { mutableStateOf(false) }
    var photoSubmitted by rememberSaveable { mutableStateOf(false) }
    var confirmExit by rememberSaveable { mutableStateOf(false) }
    val backStack = model.backStack
    var lookupVisit by rememberSaveable { mutableIntStateOf(0) }
    var resultQuery by rememberSaveable(lookupVisit) { mutableStateOf(query) }
    var resultContext by rememberSaveable(lookupVisit) { mutableStateOf(context) }
    var resultQueryFocused by remember { mutableStateOf(false) }
    var resultEditing by remember { mutableStateOf(false) }
    val lookupScroll = rememberSaveable(lookupVisit, saver = ScrollState.Saver) { ScrollState(0) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val lookup by model.lookup.collectAsStateWithLifecycle()
    val spelling by model.spelling.collectAsStateWithLifecycle()
    val personalSearch by model.personalSearch.collectAsStateWithLifecycle()
    val cards by model.cards.collectAsStateWithLifecycle()
    val history by model.history.collectAsStateWithLifecycle()
    val reviewSession by model.reviewSession.collectAsStateWithLifecycle()
    val working by model.working.collectAsStateWithLifecycle()
    val refreshProgress by model.refreshProgress.collectAsStateWithLifecycle()
    val notice by model.notice.collectAsStateWithLifecycle()
    val appearance = LocalAppearance.current
    val snackbar = remember { SnackbarHostState() }
    val pageState = rememberSaveableStateHolder()
    var pageVisits by rememberSaveable { mutableStateOf(IntArray(Page.entries.size + 1)) }
    val layoutDirection = LocalLayoutDirection.current

    fun pageKey(destination: Page, history: Boolean = false): String {
        val index = if (history) Page.entries.size else destination.ordinal
        return "$index:${pageVisits[index]}"
    }

    fun resetPage(destination: Page, history: Boolean = false) {
        pageState.removeState(pageKey(destination, history))
        val index = if (history) Page.entries.size else destination.ordinal
        pageVisits = pageVisits.copyOf().also { it[index]++ }
    }


    fun runLookup() {
        if (checkSpelling) model.searchFromHome(LookupInput(query, context))
        else model.search(query, context)
    }

    LaunchedEffect(Unit) {
        model.loadProvider()
        if (resultOpen && lookup == LookupState.Idle && query.isNotBlank()) runLookup()
    }
    LaunchedEffect(notice, appearance.english) {
        notice?.let {
            snackbar.showSnackbar(it.inLanguage(appearance.english))
            model.clearNotice()
        }
    }
    fun location() = AppLocation(page, historyOpen, openAi, query, context, lookup, resultOpen,
        checkSpelling, spelling)

    fun rememberLocation(from: AppLocation = location()) {
        if (backStack.lastOrNull() == from) return
        if (backStack.size >= 20) backStack.removeAt(0)
        backStack.add(from)
    }

    fun resetResultFocus() {
        resultQueryFocused = false
        resultEditing = false
    }

    fun resetLookupScroll() {
        resetResultFocus()
        lookupVisit++
    }

    fun centerLookupHome() {
        composerAtTop = false
        recentExpanded = false
    }

    fun closeHistory() {
        if (historyOpen) resetPage(Page.LOOKUP, history = true)
        navigationForward = false
        historyOpen = false
        managingHistory = false
        centerLookupHome()
    }

    fun navigateTo(destination: Page, fromTab: Boolean = false, back: Boolean = false) {
        lastTransitionWasTab = fromTab
        navigationForward = if (fromTab) destination.ordinal > page.ordinal else !back
        if (page != destination) resetResultFocus()
        page = destination
    }

    fun restoreLocation(previous: AppLocation) {
        val current = location()
        navigateTo(if (previous.page == Page.REVIEW && !appearance.reviewEnabled) Page.LOOKUP else previous.page, back = true)
        resetPage(page, previous.historyOpen)
        historyOpen = previous.historyOpen
        openAi = previous.openAi
        query = previous.query.takeIf { previous.resultOpen }.orEmpty()
        context = previous.context.takeIf { previous.resultOpen }.orEmpty()
        contextVersion++
        resultOpen = previous.resultOpen
        checkSpelling = previous.checkSpelling
        managingHistory = false
        managingLibrary = false
        resetLookupScroll()
        if (resultOpen) {
            val sameRequest = current.resultOpen && current.query == query && current.context == context
            if (!sameRequest) {
                if (previous.lookup == LookupState.Loading || previous.lookup is LookupState.Streaming) runLookup()
                else model.restoreLookup(previous.lookup, previous.spelling)
            }
        } else if (!historyOpen) {
            centerLookupHome()
        }
    }

    fun closeResult() {
        navigationForward = false
        resultOpen = false
        checkSpelling = false
        query = ""
        context = ""
        contextVersion++
        resetLookupScroll()
        centerLookupHome()
    }

    fun goBack() {
        if (page == Page.LOOKUP && resultOpen && !historyOpen && resultEditing) {
            if (ime.getBottom(density) > 0) {
                keyboard?.hide()
            } else {
                resultEditing = false
                focus.clearFocus(force = true)
            }
            return
        }
        if (page == Page.LIBRARY && managingLibrary) {
            managingLibrary = false
            resetPage(Page.LIBRARY)
            return
        }
        if (historyOpen) {
            if (managingHistory) managingHistory = false else {
                closeHistory()
                resetPage(Page.LOOKUP)
                closeResult()
            }
            return
        }
        if (page != Page.LOOKUP && !openAi) {
            backStack.clear()
            navigateTo(Page.LOOKUP, back = true)
            resetPage(Page.LOOKUP)
            closeResult()
            return
        }
        val previous = backStack.removeLastOrNull()
        if (previous != null) {
            restoreLocation(previous)
        } else if (page != Page.LOOKUP) {
            navigateTo(Page.LOOKUP, back = true)
            resetPage(Page.LOOKUP)
            openAi = false
            closeResult()
        } else if (resultOpen) {
            closeResult()
        } else if (composerAtTop) {
            closeResult()
        } else {
            confirmExit = true
        }
    }

    BackHandler(enabled = !showPhotos && !confirmExit) { goBack() }

    fun openAiSettings(from: AppLocation = location()) {
        rememberLocation(from)
        historyOpen = false
        openAi = true
        navigateTo(Page.SETTINGS)
    }

    fun openResult(input: LookupInput, checkOriginalSpelling: Boolean = false) {
        navigateTo(Page.LOOKUP)
        query = input.text
        context = input.context
        historyOpen = false
        resultOpen = true
        checkSpelling = checkOriginalSpelling
        resetLookupScroll()
        runLookup()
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

    fun clearPhotoRequest() {
        if (photoSubmitted) model.restoreLookup(model.photoOrigin?.lookup ?: LookupState.Idle, model.photoOrigin?.spelling)
        photoSubmitted = false
        model.photoOrigin = null
    }

    fun openPhotos() {
        resetResultFocus()
        navigationForward = true
        showPhotos = true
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
    val ambientLayer = rememberGraphicsLayer()
    val sceneLayer = rememberGraphicsLayer()
    val dockVisible = !showPhotos && (page != Page.LIBRARY || !managingLibrary)
    val dockBottomInset = if (dockVisible) 98.dp else 0.dp

    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
        LocalBackdrop provides BackdropState(ambient = ambientLayer, scene = sceneLayer),
        LocalDockBottomInset provides dockBottomInset,
    ) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).then(trackPointer)) {
            // Tier-1 + Tier-2 live GPU backdrop capture:
            // - ambientLayer records background + aurora for in-page glass cards
            // - sceneLayer records full-bleed scrolling pages so the floating Liquid Glass dock blurs & refracts live content!
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    sceneLayer.record { this@drawWithContent.drawContent() }
                    drawLayer(sceneLayer)
                },
            ) {
                Box(
                    Modifier.matchParentSize().drawWithContent {
                        ambientLayer.record { this@drawWithContent.drawContent() }
                        drawLayer(ambientLayer)
                    },
                ) {
                    Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.background))
                    AtmosphereLayer(Modifier.matchParentSize()) { pointer }
                }

                val content = PageContent(
                    page, history = page == Page.LOOKUP && historyOpen,
                    resultVisit = lookupVisit.takeIf { page == Page.LOOKUP && resultOpen && !historyOpen && !showPhotos },
                    photo = showPhotos,
                    stateKey = pageKey(page, page == Page.LOOKUP && historyOpen),
                )
                AnimatedContent(
                    targetState = content,
                    modifier = Modifier.fillMaxSize().statusBarsPadding().clipToBounds(),
                    contentAlignment = Alignment.TopCenter,
                    transitionSpec = {
                        val isTopLevelTabSwitch = lastTransitionWasTab &&
                            initialState.resultVisit == null && targetState.resultVisit == null &&
                            !initialState.history && !targetState.history &&
                            !initialState.photo && !targetState.photo
                        if (isTopLevelTabSwitch) tabCrossfade()
                        else screenSlide(navigationForward, layoutDirection)
                    },
                    label = "Page content",
                ) { shown ->
                    val modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()
                    when {
                        shown.photo -> PhotoLookup(
                            active = showPhotos,
                            sending = photoSubmitted && lookup is LookupState.Loading,
                            completed = photoSubmitted && lookup is LookupState.Ready,
                            failure = (lookup as? LookupState.Failed)?.takeIf { photoSubmitted },
                            onDismiss = {
                                clearPhotoRequest()
                                navigationForward = false
                                showPhotos = false
                            },
                            onComplete = {
                                model.photoOrigin?.let { origin ->
                                    rememberLocation(if (origin.resultOpen) origin else origin.copy(query = "", context = "",
                                        lookup = LookupState.Idle, resultOpen = false))
                                }
                                (lookup as? LookupState.Ready)?.result?.input?.let { input ->
                                    query = input.text
                                    context = input.context
                                }
                                contextVersion++
                                resultOpen = true
                                checkSpelling = false
                                photoSubmitted = false
                                model.photoOrigin = null
                                navigationForward = true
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
                                model.searchImage(image, if (resultOpen) resultContext else context)
                            },
                        )
                        shown.resultVisit != null -> {
                            val scroll = remember { lookupScroll }
                            var lastLookup by remember { mutableStateOf(lookup) }
                            var lastSpelling by remember { mutableStateOf(spelling) }
                            var lastInput by remember { mutableStateOf(LookupInput(resultQuery, resultContext)) }
                            val active = shown == content
                            if (active) SideEffect {
                                lastLookup = lookup
                                lastSpelling = spelling
                                lastInput = LookupInput(resultQuery, resultContext)
                            }
                            val displayedLookup = if (active) lookup else lastLookup
                            val input = if (active) LookupInput(resultQuery, resultContext) else lastInput
                            val keyboardVisible = ime.getBottom(density) > 0
                            val queryFocus = remember { FocusRequester() }
                            val contextFocus = remember { FocusRequester() }
                            var pendingFocus by remember { mutableStateOf<FocusRequester?>(null) }
                            LaunchedEffect(active, pendingFocus) {
                                val target = pendingFocus?.takeIf { active } ?: return@LaunchedEffect
                                withFrameNanos {}
                                if (target.requestFocus()) keyboard?.show()
                                pendingFocus = null
                            }
                            Column(modifier.fillMaxHeight().imePadding().padding(horizontal = 18.dp)) {
                                TextButton(onClick = ::goBack, enabled = active) { Text(tr("← 返回", "← Back")) }
                                Column(
                                    Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)
                                        .padding(bottom = dockBottomInset + 20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    val showSuggestions = active && resultQueryFocused && keyboardVisible && input.text.isNotBlank()
                                    LookupSearchBar(
                                        Modifier.fillMaxWidth(), input.text, input.context, active, shown.resultVisit,
                                        queryFocus, contextFocus,
                                        onQuery = { resultQuery = it }, onContext = { resultContext = it },
                                        onFocusQuery = { if (active) pendingFocus = queryFocus },
                                        onFocusContext = { if (active) pendingFocus = contextFocus },
                                        onQueryFocused = { focused ->
                                            if (active) {
                                                resultQueryFocused = focused
                                                if (focused) resultEditing = true
                                            }
                                        },
                                        onContextFocused = { if (active && it) resultEditing = true },
                                        suggestions = lookupSuggestions(input.text, showSuggestions, personalSearch, model::suggest),
                                        onSearch = { candidate ->
                                            if (active) {
                                                val edited = LookupInput(candidate?.text ?: input.text, input.context).normalized()
                                                openResult(edited, checkOriginalSpelling = candidate == null)
                                            }
                                        },
                                        onCamera = { if (active) openPhotos() },
                                    )
                                    (if (active) spelling else lastSpelling)?.let { hint ->
                                        SearchSpellingNotice(
                                            hint,
                                            displayedLookup == LookupState.Loading || displayedLookup is LookupState.Streaming,
                                        ) {
                                            if (active) lookupAgain(it)
                                        }
                                    }
                                    LookupResultContent(
                                        displayedLookup, cards, working || !active, model::save, model::removeSaved,
                                        onSettings = { if (active) openAiSettings() },
                                        onLinkedLookup = { if (active) lookupAgain(it) },
                                        onRetry = { if (active) runLookup() },
                                    )
                                }
                            }
                        }
                        shown.history -> pageState.SaveableStateProvider(shown.stateKey) {
                            HistoryPage(modifier, history, working, managingHistory, { managingHistory = it },
                                ::goBack, ::lookupAgain, model::deleteHistory, model::clearHistory)
                        }
                        else -> pageState.SaveableStateProvider(shown.stateKey) {
                            when (shown.page) {
                                Page.LOOKUP ->
                                    LookupHome(
                                        modifier.padding(bottom = dockBottomInset),
                                        query, context, contextVersion, history, composerAtTop, recentExpanded,
                                        personalSearch, model::suggest,
                                        onMoveToTop = {
                                            recentExpanded = false
                                            composerAtTop = true
                                        },
                                        onRecentExpanded = { expanded ->
                                            recentExpanded = expanded
                                            composerAtTop = expanded
                                        },
                                        onQuery = { query = it },
                                        onContext = { context = it },
                                        onSearch = { candidate ->
                                            val input = LookupInput(candidate?.text ?: query, context).normalized()
                                            rememberLocation(location().copy(query = "", context = "", lookup = LookupState.Idle, resultOpen = false))
                                            contextVersion++
                                            openResult(input, checkOriginalSpelling = candidate == null)
                                        },
                                        onCamera = ::openPhotos,
                                        onRecentLookup = ::lookupAgain,
                                        onHistory = {
                                            navigationForward = true
                                            managingHistory = false
                                            historyOpen = true
                                        },
                                    )
                                Page.REVIEW -> ReviewPage(modifier, cards, working, reviewSession,
                                    model::syncReviewSession, model::focusReviewCard, model::rate, ::lookupAgain,
                                    pageActive = shown == content)
                                Page.LIBRARY -> LibraryPage(
                                    modifier, cards, working, managingLibrary, shown == content, { if (it) managingLibrary = true else goBack() },
                                    model::setPaused, model::deleteCards, ::lookupAgain, model::saveCardNote, model::refreshCards,
                                    refreshProgress,
                                )
                                Page.SETTINGS -> SettingsPage(modifier, model, openAi)
                            }
                        }
                    }
                }
            }

            // Floating overlay chrome: sits ABOVE sceneLayer so it refracts & blurs live scrolling content!
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (page == Page.LIBRARY && managingLibrary) 86.dp else dockBottomInset + 8.dp),
            )

            AnimatedVisibility(
                visible = dockVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = expandVertically(
                    spring(dampingRatio = 0.78f, stiffness = 360f),
                    expandFrom = Alignment.Bottom,
                ) + fadeIn(tween(200)),
                exit = shrinkVertically(tween(200), shrinkTowards = Alignment.Bottom) + fadeOut(tween(160)),
            ) {
                FloatingNavigation(page, appearance.reviewEnabled) { selected ->
                    if (selected == Page.LOOKUP) {
                        if (page == Page.LOOKUP || !resultOpen) {
                            backStack.clear()
                            resetPage(Page.LOOKUP)
                            closeResult()
                        }
                        closeHistory()
                        openAi = false
                        navigateTo(Page.LOOKUP, fromTab = true)
                    } else if (selected != page || historyOpen) {
                        if (!resultOpen) backStack.clear()
                        closeHistory()
                        openAi = false
                        navigateTo(selected, fromTab = true)
                    }
                }
            }
        }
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
private fun lookupSuggestions(
    query: String, visible: Boolean, personal: List<SearchSuggestion>,
    suggest: suspend (String, List<SearchSuggestion>) -> List<SearchSuggestion>,
): List<SearchSuggestion> {
    var matches by remember(visible, query) { mutableStateOf(emptyList<SearchSuggestion>()) }
    LaunchedEffect(visible, query, personal) {
        if (visible) matches = suggest(query, personal)
    }
    return matches
}

@Composable
private fun LookupHome(
    modifier: Modifier, query: String, context: String, contextVersion: Int, history: List<HistoryEntry>,
    atTop: Boolean, recentExpanded: Boolean,
    personal: List<SearchSuggestion>, suggest: suspend (String, List<SearchSuggestion>) -> List<SearchSuggestion>,
    onMoveToTop: () -> Unit, onRecentExpanded: (Boolean) -> Unit,
    onQuery: (String) -> Unit, onContext: (String) -> Unit, onSearch: (SearchSuggestion?) -> Unit,
    onCamera: () -> Unit, onRecentLookup: (LookupInput) -> Unit, onHistory: () -> Unit,
) {
    val queryFocus = remember { FocusRequester() }
    val contextFocus = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var queryFocused by remember { mutableStateOf(false) }
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val showSuggestions = queryFocused && keyboardVisible && query.isNotBlank()
    val matches = lookupSuggestions(query, showSuggestions, personal, suggest)
    val position = remember { Animatable(if (atTop) 0f else 1f) }
    var focusAfterMotion by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(atTop, focusAfterMotion) {
        val anchor = if (atTop) 0f else 1f
        val moved = position.value != anchor
        if (moved) position.animateTo(
            anchor,
            spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
        )
        if (atTop) focusAfterMotion?.let { target ->
            if (!moved && target == contextFocus) delay(100)
            withFrameNanos {}
            if (target.requestFocus()) keyboard?.show()
            focusAfterMotion = null
        }
    }

    Box(modifier.fillMaxHeight().imePadding().padding(horizontal = 18.dp)) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val freeSpace = (constraints.maxHeight - placeable.height).coerceAtLeast(0)
                    val centeredY = (freeSpace * 0.26f).roundToInt()
                    val y = (centeredY * position.value).roundToInt()
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        val x = ((constraints.maxWidth - placeable.width) / 2f).roundToInt().coerceAtLeast(0)
                        placeable.placeRelative(x, y)
                    }
                }
                .padding(top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(
                visible = !atTop,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
            ) {
                LookupWordmark(Modifier.padding(bottom = 10.dp))
            }
            LookupSearchBar(
                Modifier.fillMaxWidth(),
                query, context, atTop, contextVersion, queryFocus, contextFocus, onQuery, onContext,
                onFocusQuery = {
                    focusAfterMotion = queryFocus
                    onMoveToTop()
                },
                onFocusContext = {
                    focusAfterMotion = contextFocus
                    onMoveToTop()
                },
                onQueryFocused = { focused ->
                    queryFocused = focused
                    if (focused && recentExpanded) onMoveToTop()
                },
                suggestions = matches,
                onSearch = onSearch,
                onCamera = onCamera,
            )
            if (!showSuggestions) Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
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
private fun LookupWordmark(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.semantics { heading() },
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            "Lexi",
            style = MaterialTheme.typography.displayLarge.copy(
                color = colors.onBackground,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.6).sp,
            ),
        )
        Box(
            Modifier.padding(bottom = 14.dp).size(9.dp)
                .background(colors.primary, CircleShape),
        )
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
    var resultVisit by rememberSaveable { mutableIntStateOf(0) }
    var returning by remember { mutableStateOf(false) }
    val layoutDirection = LocalLayoutDirection.current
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
        returning = true
        resultVisit++
        model.restoreLookup(state)
    }
    BackHandler(enabled = previous.isNotEmpty()) {
        previous.removeLastOrNull()?.let(::restoreLookup)
    }

    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth().heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.78f),
        shape = RoundedCornerShape(28.dp),
        cornerRadius = 28.dp,
        variant = GlassVariant.SHEET,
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
                query, context, loading = lookup is LookupState.Loading || lookup is LookupState.Streaming,
                onQuery = {
                    query = it
                    if (submitted) {
                        returning = true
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
                    if (!submitted) resultVisit++
                    returning = false
                    submitted = true
                    model.search(query, context)
                },
                contextVersion = contextVersion,
            )
            val visit = resultVisit.takeIf { submitted }
            AnimatedContent(
                targetState = visit,
                modifier = Modifier.fillMaxWidth().clipToBounds(),
                transitionSpec = { screenSlide(!returning, layoutDirection) },
                label = "Selected text result",
            ) { shownVisit ->
                val active = shownVisit == visit
                var lastLookup by remember { mutableStateOf(lookup) }
                if (active) SideEffect { lastLookup = lookup }
                LookupResultContent(
                    if (active) lookup else lastLookup, cards, working || !active,
                    onSave = model::save,
                    onRemove = model::removeSaved,
                    onSettings = { if (active) onOpenApp() },
                    onLinkedLookup = { input ->
                        val destination = input.normalized()
                        if (active && !lookup.readyFor(destination)) {
                            val earlier = previous.popThrough { it.second.readyFor(destination) }
                            if (earlier != null) {
                                restoreLookup(earlier)
                            } else {
                                if (previous.size >= 20) previous.removeAt(0)
                                previous.add(LookupInput(query, context) to lookup)
                                query = destination.text
                                context = destination.context
                                returning = false
                                resultVisit++
                                submitted = true
                                model.search(query, context)
                            }
                        }
                    },
                    showIdleHint = true,
                )
            }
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
internal fun PageTitle(name: String, page: Page? = null) {
    Row(
        Modifier.heightIn(min = 48.dp).semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (page != null) PageIcon(page, MaterialTheme.colorScheme.primary, Modifier.size(27.dp))
        Text(name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun FloatingNavigation(page: Page, reviewEnabled: Boolean, select: (Page) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val tabs = remember(reviewEnabled) {
        if (reviewEnabled) Page.entries else Page.entries.filter { it != Page.REVIEW }
    }
    val selectedIndex = tabs.indexOf(page).coerceAtLeast(0)

    // Locked-120fps iOS 26 interactive dock: synchronous 1:1 finger tracking + taut spring settle.
    val settledIndex = remember { Animatable(selectedIndex.toFloat()) }
    var dragIndex by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var touching by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var smoothedVel by remember { mutableFloatStateOf(0f) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }
    val currentSelect by rememberUpdatedState(select)

    LaunchedEffect(selectedIndex, dragging) {
        if (!dragging) {
            hoveredIndex = selectedIndex
            settledIndex.snapTo(dragIndex)
            settledIndex.animateTo(
                selectedIndex.toFloat(),
                spring(dampingRatio = 0.80f, stiffness = 420f),
            )
            dragIndex = selectedIndex.toFloat()
        }
    }

    val lift by animateFloatAsState(
        targetValue = when {
            dragging -> 1f
            touching -> 0.55f
            else -> 0f
        },
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 500f),
        label = "Dock lens lift",
    )
    val stretch by animateFloatAsState(
        targetValue = if (dragging) (abs(smoothedVel) / 70f).coerceIn(0f, 0.065f) else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
        label = "Dock velocity stretch",
    )

    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        LiquidGlassBackdrop(
            modifier = Modifier.widthIn(max = 500.dp).fillMaxWidth(),
            shape = CircleShape,
            cornerRadius = 34.dp,
            variant = GlassVariant.CHROME,
            useSceneBackdrop = true,
            blurRadius = 22.dp,
            refraction = 7.dp,
            dispersion = 1.1.dp,
        ) {
            BoxWithConstraints(
                Modifier.padding(5.dp).selectableGroup()
                    .pointerInput(tabs) {
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val tabPx = widthPx / tabs.size
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            touching = true
                            smoothedVel = 0f
                            val startX = down.position.x
                            val downTab = (startX / tabPx).toInt().coerceIn(0, tabs.lastIndex)
                            hoveredIndex = downTab
                            var totalMove = 0f
                            var movedIntoDrag = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.changedToUpIgnoreConsumed()) {
                                    val target = if (movedIntoDrag) hoveredIndex else downTab
                                    if (!movedIntoDrag) dragIndex = settledIndex.value
                                    dragging = false
                                    touching = false
                                    smoothedVel = 0f
                                    if (target != selectedIndex || tabs[target] == Page.LOOKUP) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    currentSelect(tabs[target])
                                    break
                                }
                                val delta = change.positionChange()
                                totalMove += abs(delta.x)
                                if (!movedIntoDrag && totalMove > slop * 0.45f) {
                                    movedIntoDrag = true
                                    dragging = true
                                    dragIndex = ((change.position.x / tabPx) - 0.5f)
                                        .coerceIn(0f, (tabs.size - 1).toFloat())
                                }
                                if (movedIntoDrag) {
                                    change.consume()
                                    smoothedVel = smoothedVel * 0.72f + delta.x * 0.28f
                                    val targetPos = ((change.position.x / tabPx) - 0.5f)
                                        .coerceIn(0f, (tabs.size - 1).toFloat())
                                    val nextHover = targetPos.roundToInt().coerceIn(0, tabs.lastIndex)
                                    if (nextHover != hoveredIndex) {
                                        hoveredIndex = nextHover
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    dragIndex = targetPos
                                }
                            }
                            dragging = false
                            touching = false
                            smoothedVel = 0f
                        }
                    },
            ) {
                val tabWidth = maxWidth / tabs.size
                val tabWidthPx = with(density) { tabWidth.toPx() }
                LiquidGlassLens(
                    modifier = Modifier
                        .offset {
                            val pos = if (dragging) dragIndex else settledIndex.value
                            IntOffset((pos * tabWidthPx).roundToInt(), 0)
                        }
                        .width(tabWidth)
                        .height(54.dp)
                        .graphicsLayer {
                            scaleX = 1f + 0.04f * lift + stretch
                            scaleY = 1f + 0.05f * lift - stretch * 0.45f
                        },
                    cornerRadius = 27.dp,
                    activeLift = lift,
                    useSceneBackdrop = true,
                )
                Row(Modifier.fillMaxWidth()) {
                    tabs.forEachIndexed { idx, tab ->
                        val active = if (dragging) idx == hoveredIndex else tab == page
                        val iconScale by animateFloatAsState(
                            targetValue = if (active && dragging) 1.09f else if (active) 1.03f else 1f,
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 500f),
                            label = "Tab icon scale",
                        )
                        val color = if (active) colors.primary else colors.onSurfaceVariant
                        Column(
                            Modifier.weight(1f).height(54.dp)
                                .clip(CircleShape)
                                .semantics(mergeDescendants = true) {
                                    role = Role.Tab
                                    selected = active
                                },
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale }) {
                                PageIcon(tab, color)
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                tab.label.display(),
                                style = MaterialTheme.typography.labelMedium,
                                color = color,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageIcon(page: Page, color: Color, modifier: Modifier = Modifier.size(22.dp)) {
    Canvas(modifier) {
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
