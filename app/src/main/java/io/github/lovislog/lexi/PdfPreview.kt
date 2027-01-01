package io.github.lovislog.lexi

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val A4AspectRatio = 595f / 842f
private const val MinPdfZoom = 1f
private const val MaxPdfZoom = 3.5f
private const val ZoomPanThreshold = 1.02f
private const val ZoomSnapResetThreshold = 1.06f
private const val DoubleTapZoom = 2.2f
private const val HighResZoomThreshold = 1.45f
private const val HighResDebounceMs = 180L

private fun widthBucket(width: Int): Int = (((width + 100) / 200) * 200).coerceIn(800, 2400)

private class PdfPreviewDocument(
    val file: File,
    val cardCount: Int,
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) {
    val pageCount: Int = renderer.pageCount
    private val renderLock = Any()
    private val cache = object : LruCache<Pair<Int, Int>, ImageBitmap>(8) {}
    @Volatile private var closed = false

    suspend fun renderPage(index: Int, targetWidthPx: Int): ImageBitmap? {
        val width = targetWidthPx.coerceIn(720, 2400)
        val bucket = widthBucket(width)
        val key = index to bucket
        synchronized(cache) { cache.get(key) }?.let { return it }
        return withContext(Dispatchers.IO) {
            synchronized(renderLock) {
                if (closed || index !in 0 until pageCount) return@synchronized null
                synchronized(cache) { cache.get(key) }?.let { return@synchronized it }
                renderer.openPage(index).use { page ->
                    val height = ((bucket.toFloat() * page.height) / page.width.coerceAtLeast(1))
                        .roundToInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(bucket, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(AndroidColor.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap.asImageBitmap().also { rendered ->
                        synchronized(cache) { cache.put(key, rendered) }
                    }
                }
            }
        }
    }

    fun close(deleteFile: Boolean) {
        if (closed) return
        closed = true
        synchronized(cache) { cache.evictAll() }
        CoroutineScope(Dispatchers.IO).launch {
            synchronized(renderLock) {
                runCatching { renderer.close() }
                runCatching { descriptor.close() }
                if (deleteFile) runCatching { file.delete() }
            }
        }
    }
}

/**
 * Full-screen Apple Quick Look–style PDF preview before exporting selected vocabulary cards.
 * Generates the exact A4 PDF that will be exported so preview and saved output are 100% identical.
 */
@Composable
internal fun PdfPreviewDialog(
    cardIds: List<String>,
    model: LexiModel,
    working: Boolean,
    onDismiss: () -> Unit,
    onExport: (file: File, cardCount: Int) -> Unit,
    initialColorTheme: PdfColorTheme = LocalAppearance.current.accent.toPdfColorTheme(),
    generatePreview: suspend (List<String>, PdfColorTheme) -> Pair<File, Int> = { ids, theme ->
        model.generatePdfPreview(ids, theme)
    },
) {
    val glass = LocalLexiGlass.current
    val density = LocalDensity.current
    var colorTheme by rememberSaveable { mutableStateOf(initialColorTheme) }
    var document by remember { mutableStateOf<PdfPreviewDocument?>(null) }
    var exportedDocument by remember { mutableStateOf<PdfPreviewDocument?>(null) }
    var reloading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<LocalizedText?>(null) }
    var closing by remember { mutableStateOf(false) }
    val visibility = remember { MutableTransitionState(false).apply { targetState = true } }
    val dismiss by rememberUpdatedState(onDismiss)

    fun close() {
        if (closing) return
        closing = true
        visibility.targetState = false
    }
    LaunchedEffect(closing, visibility.isIdle) {
        if (closing && visibility.isIdle) dismiss()
    }

    LaunchedEffect(cardIds, colorTheme) {
        error = null
        reloading = true
        try {
            val (file, count) = generatePreview(cardIds, colorTheme)
            val opened = withContext(Dispatchers.IO) {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    PdfPreviewDocument(file, count, pfd, PdfRenderer(pfd))
                } catch (e: Exception) {
                    runCatching { pfd.close() }
                    runCatching { file.delete() }
                    throw e
                }
            }
            // Atomic swap: the previous document stays visible until the new one is ready,
            // then DisposableEffect(document) closes the old renderer/temp file.
            document = opened
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.localizedFailure()
        } finally {
            reloading = false
        }
    }

    DisposableEffect(document) {
        val activeDoc = document
        onDispose {
            activeDoc?.close(deleteFile = activeDoc !== exportedDocument)
        }
    }

    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        val isDark = glass.isDark
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                window.setDimAmount(0f)
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }
        }

        val canvasBg = if (glass.isDark) Color(0xFF0E0E11) else Color(0xFFEAEAEF)
        AnimatedVisibility(
            visibleState = visibility,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
        ) {
            val listState = rememberLazyListState()
            val listLayer = rememberGraphicsLayer()
            val listOrigin = remember { mutableStateOf(Offset.Zero) }
            var headerHeightDp by remember { mutableStateOf(64.dp) }
            val smoothHeaderHeight by animateDpAsState(
                headerHeightDp,
                spring(dampingRatio = 0.88f, stiffness = 420f),
                label = "PDF preview header height",
            )
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val bottomChromeHeight = navBottom + 56.dp
            val doc = document
            val currentPage by remember(doc) {
                derivedStateOf {
                    val total = doc?.pageCount ?: 0
                    if (total == 0) 0 else (listState.firstVisibleItemIndex + 1).coerceIn(1, total)
                }
            }

            Box(
                Modifier.fillMaxSize()
                    .background(canvasBg)
                    .statusBarsPadding()
                    .onGloballyPositioned { listOrigin.value = it.positionInRoot() },
            ) {
                when {
                    doc != null -> {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val pageWidthPx = with(density) { ((maxWidth - 28.dp).coerceAtMost(640.dp)).toPx() }
                            val baseWidthPx = (pageWidthPx * 1.45f).roundToInt().coerceIn(820, 1650)
                            val highResWidthPx = (pageWidthPx * 2.8f).roundToInt().coerceIn(1600, 2400)
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize()
                                    .drawWithContent {
                                        listLayer.record { this@drawWithContent.drawContent() }
                                        drawLayer(listLayer)
                                    }
                                    .edgeListFadeMask(
                                        topSolidHeight = smoothHeaderHeight,
                                        topFadeHeight = 24.dp,
                                        bottomSolidHeight = bottomChromeHeight,
                                        bottomFadeHeight = 22.dp,
                                        bottomMinAlpha = 0.12f,
                                    ),
                                contentPadding = PaddingValues(
                                    start = 14.dp,
                                    end = 14.dp,
                                    top = smoothHeaderHeight + 10.dp,
                                    bottom = bottomChromeHeight + 24.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                items(doc.pageCount, key = { it }) { pageIndex ->
                                    PdfPreviewPageCard(
                                        document = doc,
                                        pageIndex = pageIndex,
                                        baseWidthPx = baseWidthPx,
                                        highResWidthPx = highResWidthPx,
                                        listState = listState,
                                    )
                                }
                            }
                        }
                    }
                    error != null -> {
                        Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                            Text(
                                error!!.display(),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    else -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 2.6.dp)
                        }
                    }
                }

                if (doc != null) {
                    TopEdgeFadeOverlay(
                        listLayer = listLayer,
                        solidHeight = smoothHeaderHeight,
                        fadeHeight = 24.dp,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }

                Row(
                    Modifier.align(Alignment.TopCenter)
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .onSizeChanged { size ->
                            val measured = with(density) { size.height.toDp() }
                            if (measured > 0.dp) headerHeightDp = measured
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HeaderGlassPillButton(
                        label = tr("‹ 返回", "‹ Back"),
                        backdropLayer = if (doc != null) listLayer else null,
                        backdropOrigin = if (doc != null) ({ listOrigin.value }) else null,
                        onClick = ::close,
                    )
                    if (doc != null && doc.pageCount > 0) {
                        LiquidGlassBackdrop(
                            shape = CircleShape,
                            cornerRadius = 40.dp,
                            variant = GlassVariant.CHROME,
                            useSceneBackdrop = false,
                            customBackdrop = listLayer,
                            customBackdropOrigin = { listOrigin.value },
                        ) {
                            Text(
                                "$currentPage / ${doc.pageCount}",
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    GlassPrimaryPillButton(
                        label = tr("导出", "Export"),
                        enabled = doc != null && !working && !reloading,
                        onClick = {
                            val ready = doc ?: return@GlassPrimaryPillButton
                            if (reloading) return@GlassPrimaryPillButton
                            exportedDocument = ready
                            onExport(ready.file, ready.cardCount)
                        },
                    )
                }

                if (doc != null && reloading) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = smoothHeaderHeight + 6.dp)
                            .size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (doc != null) {
                    BottomEdgeFadeOverlay(
                        listLayer = listLayer,
                        listOrigin = { listOrigin.value },
                        solidHeight = bottomChromeHeight,
                        fadeHeight = 22.dp,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                    PdfColorThemeCapsule(
                        selected = colorTheme,
                        listLayer = listLayer,
                        listOrigin = { listOrigin.value },
                        onSelect = { colorTheme = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfColorThemeCapsule(
    selected: PdfColorTheme,
    listLayer: androidx.compose.ui.graphics.layer.GraphicsLayer,
    listOrigin: () -> Offset,
    onSelect: (PdfColorTheme) -> Unit,
    modifier: Modifier = Modifier,
) {
    LiquidGlassBackdrop(
        modifier = modifier,
        shape = CircleShape,
        cornerRadius = 36.dp,
        variant = GlassVariant.CHROME,
        useSceneBackdrop = false,
        customBackdrop = listLayer,
        customBackdropOrigin = listOrigin,
    ) {
        Row(
            Modifier
                .selectableGroup()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PdfColorTheme.entries.forEach { theme ->
                val isSelected = theme == selected
                val dotScale by animateFloatAsState(
                    targetValue = if (isSelected) 1.12f else 1f,
                    animationSpec = spring(dampingRatio = 0.58f, stiffness = 560f),
                    label = "PDF color theme dot",
                )
                val label = tr(theme.zh, theme.en)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .selectable(
                            selected = isSelected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.RadioButton,
                            onClick = { onSelect(theme) },
                        )
                        .semantics { contentDescription = label }
                        .graphicsLayer {
                            scaleX = dotScale
                            scaleY = dotScale
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .border(
                                    width = 2.dp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                    shape = CircleShape,
                                ),
                        )
                    }
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(theme.swatchArgb))
                            .border(0.8.dp, Color.White.copy(alpha = 0.6f), CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfPreviewPageCard(
    document: PdfPreviewDocument,
    pageIndex: Int,
    baseWidthPx: Int,
    highResWidthPx: Int,
    listState: LazyListState,
) {
    var zoom by remember(pageIndex) { mutableStateOf(1f) }
    var pan by remember(pageIndex) { mutableStateOf(Offset.Zero) }
    val highZoom by remember(pageIndex) { derivedStateOf { zoom > HighResZoomThreshold } }
    var highRes by remember(pageIndex) { mutableStateOf(false) }
    LaunchedEffect(highZoom) {
        if (highZoom) {
            delay(HighResDebounceMs)
            highRes = true
        } else {
            highRes = false
        }
    }
    val renderWidthPx = if (highRes) highResWidthPx else baseWidthPx

    // Retain the previously rendered bitmap while a sharper (or re-themed) page is rendering,
    // so zooming in or switching themes never flashes a blank white page.
    var pageBitmap by remember(pageIndex) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(document, pageIndex, renderWidthPx) {
        val rendered = document.renderPage(pageIndex, renderWidthPx)
        if (rendered != null) pageBitmap = rendered
    }

    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(10.dp)

    Column(
        Modifier.widthIn(max = 640.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.fillMaxWidth()
                .aspectRatio(A4AspectRatio)
                .shadow(
                    elevation = 10.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = Color.Black.copy(alpha = 0.18f),
                )
                .clip(shape)
                .background(Color.White)
                .pointerInput(pageIndex) {
                    var transformJob: Job? = null
                    var lastTapUpTime = 0L
                    var lastTapPosition = Offset.Zero

                    fun clampPan(proposed: Offset, zoomValue: Float): Offset {
                        val maxX = size.width * (zoomValue - 1f).coerceAtLeast(0f) / 2f
                        val maxY = size.height * (zoomValue - 1f).coerceAtLeast(0f) / 2f
                        return Offset(
                            proposed.x.coerceIn(-maxX, maxX),
                            proposed.y.coerceIn(-maxY, maxY),
                        )
                    }

                    fun animateTransform(targetZoom: Float, targetPan: Offset) {
                        transformJob?.cancel()
                        val startZoom = zoom
                        val startPan = pan
                        transformJob = scope.launch {
                            animate(
                                initialValue = 0f,
                                targetValue = 1f,
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                            ) { progress, _ ->
                                val t = progress.coerceIn(0f, 1f)
                                zoom = startZoom + (targetZoom - startZoom) * t
                                pan = startPan + (targetPan - startPan) * t
                            }
                            zoom = targetZoom
                            pan = targetPan
                        }
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        transformJob?.cancel()
                        var maxPointers = 1
                        var movedBeyondSlop = false
                        var pinching = false
                        var lastEventTime = down.uptimeMillis
                        val center = Offset(size.width / 2f, size.height / 2f)

                        while (true) {
                            val event = awaitPointerEvent()
                            lastEventTime = event.changes.firstOrNull()?.uptimeMillis ?: lastEventTime
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            maxPointers = maxOf(maxPointers, pressed.size)
                            if (pressed.size >= 2) {
                                pinching = true
                                movedBeyondSlop = true
                                val currentZoom = zoom
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false) - center
                                val nextZoom = (currentZoom * zoomChange).coerceIn(MinPdfZoom, MaxPdfZoom)
                                val ratio = if (currentZoom > 0f) nextZoom / currentZoom else 1f
                                val nextPan = clampPan(
                                    centroid + (pan - centroid) * ratio + panChange,
                                    nextZoom,
                                )
                                zoom = nextZoom
                                pan = nextPan
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) change.consume()
                                }
                            } else {
                                val change = pressed.first()
                                val delta = change.positionChange()
                                if (!movedBeyondSlop && delta.getDistance() > viewConfiguration.touchSlop) {
                                    movedBeyondSlop = true
                                }
                                val currentZoom = zoom
                                if (currentZoom > ZoomPanThreshold) {
                                    if (delta != Offset.Zero) {
                                        val proposed = pan + delta
                                        val clamped = clampPan(proposed, currentZoom)
                                        val residual = proposed - clamped
                                        pan = clamped
                                        if (abs(residual.y) > 0.01f) {
                                            listState.dispatchRawDelta(-residual.y / currentZoom)
                                        }
                                        change.consume()
                                    } else if (pinching) {
                                        change.consume()
                                    }
                                }
                                // At 1.0x leave events unconsumed so LazyColumn scrolls & flings natively.
                            }
                        }

                        if (pinching && zoom < ZoomSnapResetThreshold) {
                            animateTransform(1f, Offset.Zero)
                        } else if (!pinching && !movedBeyondSlop && maxPointers == 1) {
                            val previousTap = lastTapUpTime
                            val withinTime = previousTap != 0L &&
                                down.uptimeMillis - previousTap in 0..viewConfiguration.doubleTapTimeoutMillis
                            val withinDistance =
                                (down.position - lastTapPosition).getDistance() <= viewConfiguration.touchSlop * 4f
                            if (withinTime && withinDistance) {
                                lastTapUpTime = 0L
                                if (zoom > ZoomPanThreshold) {
                                    animateTransform(1f, Offset.Zero)
                                } else {
                                    val tapOffset = down.position - center
                                    val targetPan = clampPan(tapOffset * (1f - DoubleTapZoom), DoubleTapZoom)
                                    animateTransform(DoubleTapZoom, targetPan)
                                }
                            } else {
                                lastTapUpTime = lastEventTime
                                lastTapPosition = down.position
                            }
                        } else {
                            lastTapUpTime = 0L
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = pageBitmap
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = tr("第 ${pageIndex + 1} 页", "Page ${pageIndex + 1}"),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = pan.x
                        translationY = pan.y
                    },
                )
            } else {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        }
        Text(
            "${pageIndex + 1}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
