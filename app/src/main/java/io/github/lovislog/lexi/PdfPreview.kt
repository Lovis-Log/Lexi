package io.github.lovislog.lexi

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val A4AspectRatio = 595f / 842f

private class PdfPreviewDocument(
    val file: File,
    val cardCount: Int,
    private val descriptor: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) {
    val pageCount: Int = renderer.pageCount
    private val renderLock = Any()
    private val cache = object : LruCache<Int, ImageBitmap>(6) {}
    @Volatile private var closed = false

    suspend fun renderPage(index: Int, targetWidthPx: Int): ImageBitmap? {
        synchronized(cache) { cache.get(index) }?.let { return it }
        return withContext(Dispatchers.IO) {
            synchronized(renderLock) {
                if (closed || index !in 0 until pageCount) return@synchronized null
                synchronized(cache) { cache.get(index) }?.let { return@synchronized it }
                renderer.openPage(index).use { page ->
                    val width = targetWidthPx.coerceIn(720, 1650)
                    val height = ((width.toFloat() * page.height) / page.width.coerceAtLeast(1))
                        .roundToInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(AndroidColor.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap.asImageBitmap().also { rendered ->
                        synchronized(cache) { cache.put(index, rendered) }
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
) {
    val glass = LocalLexiGlass.current
    val density = LocalDensity.current
    var document by remember { mutableStateOf<PdfPreviewDocument?>(null) }
    var error by remember { mutableStateOf<LocalizedText?>(null) }
    var exportedFile by remember { mutableStateOf(false) }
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

    LaunchedEffect(cardIds) {
        error = null
        document?.close(deleteFile = true)
        document = null
        try {
            val (file, count) = model.generatePdfPreview(cardIds)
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
            document = opened
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.localizedFailure()
        }
    }

    DisposableEffect(document) {
        val activeDoc = document
        onDispose {
            activeDoc?.close(deleteFile = !exportedFile)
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
                            val renderWidthPx = (pageWidthPx * 1.45f).roundToInt().coerceIn(820, 1650)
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
                                        bottomSolidHeight = navBottom,
                                        bottomFadeHeight = 22.dp,
                                        bottomMinAlpha = 0.12f,
                                    ),
                                contentPadding = PaddingValues(
                                    start = 14.dp,
                                    end = 14.dp,
                                    top = smoothHeaderHeight + 10.dp,
                                    bottom = navBottom + 24.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                items(doc.pageCount, key = { it }) { pageIndex ->
                                    PdfPreviewPageCard(
                                        document = doc,
                                        pageIndex = pageIndex,
                                        renderWidthPx = renderWidthPx,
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
                        enabled = doc != null && !working,
                        onClick = {
                            val ready = doc ?: return@GlassPrimaryPillButton
                            exportedFile = true
                            onExport(ready.file, ready.cardCount)
                        },
                    )
                }

                if (doc != null) {
                    BottomEdgeFadeOverlay(
                        listLayer = listLayer,
                        listOrigin = { listOrigin.value },
                        solidHeight = navBottom,
                        fadeHeight = 22.dp,
                        modifier = Modifier.align(Alignment.BottomCenter),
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
    renderWidthPx: Int,
) {
    val pageBitmap by produceState<ImageBitmap?>(null, document, pageIndex, renderWidthPx) {
        value = document.renderPage(pageIndex, renderWidthPx)
    }
    var zoomed by remember(pageIndex) { mutableStateOf(false) }
    var focusOffset by remember(pageIndex) { mutableStateOf(Offset.Zero) }
    val scale by animateFloatAsState(
        if (zoomed) 1.85f else 1f,
        spring(dampingRatio = 0.82f, stiffness = 360f),
        label = "PDF page zoom",
    )
    val tx by animateFloatAsState(
        if (zoomed) focusOffset.x else 0f,
        spring(dampingRatio = 0.82f, stiffness = 360f),
        label = "PDF page pan X",
    )
    val ty by animateFloatAsState(
        if (zoomed) focusOffset.y else 0f,
        spring(dampingRatio = 0.82f, stiffness = 360f),
        label = "PDF page pan Y",
    )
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
                    detectTapGestures(
                        onDoubleTap = { tap ->
                            if (zoomed) {
                                zoomed = false
                                focusOffset = Offset.Zero
                            } else {
                                val targetScale = 1.85f
                                val maxX = size.width * (targetScale - 1f) / 2f
                                val maxY = size.height * (targetScale - 1f) / 2f
                                focusOffset = Offset(
                                    ((size.width / 2f - tap.x) * (targetScale - 1f)).coerceIn(-maxX, maxX),
                                    ((size.height / 2f - tap.y) * (targetScale - 1f)).coerceIn(-maxY, maxY),
                                )
                                zoomed = true
                            }
                        },
                    )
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
                        scaleX = scale
                        scaleY = scale
                        translationX = tx
                        translationY = ty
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
