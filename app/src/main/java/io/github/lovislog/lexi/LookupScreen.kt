package io.github.lovislog.lexi

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun LookupSearchBar(
    modifier: Modifier,
    query: String,
    context: String,
    active: Boolean,
    contextVersion: Int,
    queryFocus: FocusRequester,
    contextFocus: FocusRequester,
    onQuery: (String) -> Unit,
    onContext: (String) -> Unit,
    onFocusQuery: () -> Unit,
    onFocusContext: () -> Unit,
    onQueryFocused: (Boolean) -> Unit,
    suggestions: List<SearchSuggestion>,
    onSearch: (SearchSuggestion?) -> Unit,
    onCamera: () -> Unit,
    onContextFocused: (Boolean) -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    var showContext by key(contextVersion) { rememberSaveable { mutableStateOf(context.isNotBlank()) } }
    val queryInteractions = remember { MutableInteractionSource() }
    val queryFocused by queryInteractions.collectIsFocusedAsState()
    val reportQueryFocus by rememberUpdatedState(onQueryFocused)
    LaunchedEffect(queryFocused) { reportQueryFocus(queryFocused) }
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val queryLabel = tr("要查的词句", "Word or expression")
    val searchLabel = tr("查询", "Search")
    val clearLabel = tr("清空输入", "Clear input")
    val optionsLabel = tr("查词选项", "Lookup options")
    val canSearch = query.isNotBlank()
    fun submit(candidate: SearchSuggestion? = null) {
        if (candidate == null && !canSearch) return
        focus.clearFocus()
        onSearch(candidate)
    }

    Column(modifier) {
        FrostedCard(Modifier.fillMaxWidth(), radius = 28, variant = GlassVariant.CHROME) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { if (canSearch) submit() else onFocusQuery() },
                    modifier = Modifier.semantics { contentDescription = searchLabel },
                ) {
                    Canvas(Modifier.size(22.dp)) {
                        drawLookupMark(if (canSearch || queryFocused) colors.primary else colors.onSurfaceVariant)
                    }
                }
                Box(Modifier.weight(1f)) {
                    BasicTextField(
                        value = if (field.text == query) field else TextFieldValue(query, TextRange(query.length)),
                        onValueChange = {
                            if (it.text.length <= LookupInput.MaxQueryLength || it.text.length < query.length) {
                                field = it
                                if (it.text != query) onQuery(it.text)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().focusRequester(queryFocus)
                            .semantics { if (active) contentDescription = queryLabel },
                        enabled = active,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        interactionSource = queryInteractions,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() }),
                        // Intentionally empty placeholder for pure minimalist glass capsule; TalkBack uses contentDescription.
                        decorationBox = { input ->
                            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                                input()
                            }
                        },
                    )
                    if (!active) Box(
                        Modifier.matchParentSize().clickable(onClick = onFocusQuery)
                            .semantics { contentDescription = queryLabel },
                    )
                }
                if (active && query.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            field = TextFieldValue("", TextRange.Zero)
                            onQuery("")
                            onFocusQuery()
                        },
                        modifier = Modifier.size(36.dp).semantics { contentDescription = clearLabel },
                    ) {
                        Box(
                            Modifier.size(22.dp).background(LocalLexiGlass.current.insetFill, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            CrossMark(colors.onSurfaceVariant, Modifier.size(12.dp))
                        }
                    }
                }
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.semantics { contentDescription = optionsLabel },
                    ) {
                        Canvas(Modifier.size(20.dp)) {
                            val stroke = 2.dp.toPx()
                            drawLine(colors.onSurfaceVariant, Offset(size.width * 0.22f, center.y),
                                Offset(size.width * 0.78f, center.y), stroke, StrokeCap.Round)
                            drawLine(colors.onSurfaceVariant, Offset(center.x, size.height * 0.22f),
                                Offset(center.x, size.height * 0.78f), stroke, StrokeCap.Round)
                        }
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        shape = RoundedCornerShape(22.dp),
                        containerColor = LocalLexiGlass.current.sheet.copy(alpha = 0.98f),
                        tonalElevation = 0.dp,
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (showContext) tr("收起上下文", "Hide context") else tr("补充上下文", "Add context")) },
                            leadingIcon = { ContextMark() },
                            onClick = {
                                menuOpen = false
                                showContext = !showContext
                                if (showContext) onFocusContext() else focus.clearFocus()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(tr("拍照或从相册识字", "Read text from a photo")) },
                            leadingIcon = { CameraMark() },
                            onClick = {
                                menuOpen = false
                                focus.clearFocus()
                                onCamera()
                            },
                        )
                    }
                }
            }
        }
        if (suggestions.isNotEmpty()) SearchSuggestionPanel(
            query, suggestions, onSearch = ::submit,
            onFill = { text ->
                val value = text.take(LookupInput.MaxQueryLength)
                field = TextFieldValue(value, TextRange(value.length))
                onQuery(value)
            },
            modifier = Modifier.padding(top = 7.dp),
        )
        AnimatedVisibility(showContext) {
            LookupContextField(
                context, onContext, Modifier.padding(top = 8.dp).focusRequester(contextFocus)
                    .onFocusChanged { onContextFocused(it.hasFocus) },
            )
        }
    }
}

@Composable
private fun ContextMark() {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(22.dp)) {
        val unit = size.width / 24f
        val stroke = 1.6f * unit
        val bubble = Path().apply {
            moveTo(6f * unit, 5f * unit)
            lineTo(18f * unit, 5f * unit)
            quadraticTo(20f * unit, 5f * unit, 20f * unit, 7f * unit)
            lineTo(20f * unit, 15f * unit)
            quadraticTo(20f * unit, 17f * unit, 18f * unit, 17f * unit)
            lineTo(10f * unit, 17f * unit)
            lineTo(6f * unit, 20f * unit)
            lineTo(6f * unit, 17f * unit)
            quadraticTo(4f * unit, 17f * unit, 4f * unit, 15f * unit)
            lineTo(4f * unit, 7f * unit)
            quadraticTo(4f * unit, 5f * unit, 6f * unit, 5f * unit)
            close()
        }
        drawPath(bubble, color, style = Stroke(stroke))
        drawLine(color, Offset(8f * unit, 9.5f * unit), Offset(16f * unit, 9.5f * unit), stroke, StrokeCap.Round)
        drawLine(color, Offset(8f * unit, 13f * unit), Offset(13f * unit, 13f * unit), stroke, StrokeCap.Round)
    }
}

internal fun DrawScope.drawLookupMark(color: Color) {
    val unit = size.width / 24f
    val stroke = 1.6f * unit
    drawCircle(color, 6f * unit, Offset(10f * unit, 10f * unit), style = Stroke(stroke))
    drawLine(color, Offset(14.5f * unit, 14.5f * unit), Offset(20f * unit, 20f * unit), stroke, StrokeCap.Round)
}

@Composable
internal fun SelectionLookupForm(
    query: String,
    context: String,
    loading: Boolean,
    onQuery: (String) -> Unit,
    onContext: (String) -> Unit,
    onSearch: () -> Unit,
    contextVersion: Int = 0,
) {
    var showContext by key(contextVersion) { rememberSaveable { mutableStateOf(context.isNotBlank()) } }
    val focus = LocalFocusManager.current
    val queryLabel = tr("要查的词句", "Word or expression")

    LaunchedEffect(context.isNotBlank()) {
        if (context.isNotBlank()) showContext = true
    }

    FrostedCard(Modifier.fillMaxWidth(), radius = 26, variant = GlassVariant.CHROME) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val tint = MaterialTheme.colorScheme.onSurfaceVariant
                Canvas(Modifier.padding(top = 3.dp).size(20.dp)) { drawLookupMark(tint) }
                BasicTextField(
                    value = query,
                    onValueChange = { if (it.length <= LookupInput.MaxQueryLength || it.length < query.length) onQuery(it) },
                    modifier = Modifier.weight(1f).semantics { contentDescription = queryLabel },
                    enabled = !loading,
                    minLines = 2,
                    maxLines = 5,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                )
            }
            AnimatedVisibility(showContext) {
                LookupContextField(context, onContext, enabled = !loading)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { showContext = !showContext }) {
                    Text(
                        if (showContext) tr("− 收起上下文", "− Hide context")
                        else tr("+ 补充上下文", "+ Add context"),
                    )
                }
                GlassPrimaryPillButton(
                    label = if (loading) tr("查询中", "Looking up") else tr("查询", "Look up"),
                    enabled = !loading && query.isNotBlank(),
                    onClick = {
                        focus.clearFocus()
                        onSearch()
                    },
                )
            }
        }
    }
}

@Composable
private fun LookupContextField(
    context: String, onContext: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
) {
    val fill = LocalLexiGlass.current.cardFillTop
    TextField(
        value = context,
        onValueChange = { if (it.length <= LookupInput.MaxContextLength || it.length < context.length) onContext(it) },
        modifier = modifier.fillMaxWidth(),
        label = { Text(tr("原句或语境（选填）", "Source sentence or context")) },
        shape = RoundedCornerShape(18.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = fill, unfocusedContainerColor = fill,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
        maxLines = 4,
        enabled = enabled,
    )
}

@Composable
internal fun LookupResultContent(
    state: LookupState,
    cards: List<SavedCard>,
    working: Boolean,
    onSave: (LookupResult) -> Unit,
    onRemove: (LookupResult) -> Unit,
    onSettings: () -> Unit,
    onLinkedLookup: (LookupInput) -> Unit,
    onRetry: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onSaveNote: ((LookupResult, String) -> Unit)? = null,
    showIdleHint: Boolean = false,
) {
    // Allow tapping the 5-pointed star immediately during streaming and auto-saving the instant Ready arrives.
    var pendingFavoriteQuery by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state) {
        when (state) {
            is LookupState.Ready -> {
                val pending = pendingFavoriteQuery
                if (pending != null && pending.equals(state.result.input.text, ignoreCase = true)) {
                    pendingFavoriteQuery = null
                    if (cards.none { it.id == state.result.id }) onSave(state.result)
                } else if (pending != null) {
                    pendingFavoriteQuery = null
                }
            }
            LookupState.Idle, is LookupState.Failed -> pendingFavoriteQuery = null
            else -> Unit
        }
    }

    when (state) {
        LookupState.ChooseSpelling -> Unit
        LookupState.Idle -> if (showIdleHint) {
            Text(
                tr("新查询会发送到已配置的 AI 接口。", "New queries are sent to the configured AI endpoint."),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        LookupState.Loading -> LiquidShimmerLoadingCard(onCancel = onCancel)
        is LookupState.Streaming -> {
            val previewQuery = state.preview.query
            val existingCard = cards.firstOrNull { it.result.input.text.equals(previewQuery, ignoreCase = true) }
            val savedDuringStream = existingCard != null ||
                (pendingFavoriteQuery != null && pendingFavoriteQuery.equals(previewQuery, ignoreCase = true))
            StreamingLookupCard(
                preview = state.preview,
                onLookup = onLinkedLookup,
                onCancel = onCancel,
                saved = savedDuringStream,
                working = working,
                onToggleSave = {
                    if (existingCard != null) {
                        onRemove(existingCard.result)
                    } else {
                        pendingFavoriteQuery = if (pendingFavoriteQuery.equals(previewQuery, ignoreCase = true)) {
                            null
                        } else {
                            previewQuery
                        }
                    }
                },
            )
        }
        is LookupState.Failed -> FrostedCard(Modifier.fillMaxWidth(), radius = 24) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(state.message.display(), color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.opensSettings) GlassSecondaryPillButton(
                        label = tr("打开 Lexi 设置", "Open Settings"),
                        onClick = onSettings,
                    )
                    if (onRetry != null) GlassPrimaryPillButton(
                        label = tr("重试", "Try again"),
                        onClick = onRetry,
                    )
                }
            }
        }
        is LookupState.Ready -> key(state.result.id) {
            val existing = cards.firstOrNull { it.id == state.result.id }
            val canUpdate = existing != null &&
                existing.result.explanation.analysisVersion < state.result.explanation.analysisVersion
            var editingNote by rememberSaveable(state.result.id) { mutableStateOf(false) }

            LookupExplanation(
                result = state.result,
                onLookup = onLinkedLookup,
                saved = existing != null,
                working = working,
                onSave = { if (existing == null) onSave(state.result) else onRemove(state.result) },
                onUpdate = if (canUpdate) ({ onSave(state.result) }) else null,
            )

            // Bottom personal annotation card directly on the lookup result page (notes only — favorite star stays in the header).
            if (onSaveNote != null) {
                LookupBottomNoteCard(
                    note = existing?.note,
                    working = working,
                    onEditNote = { editingNote = true },
                )
                if (editingNote) {
                    NoteEditorGlassDialog(
                        initialNote = existing?.note,
                        working = working,
                        willAutoSaveToLibrary = existing == null,
                        onSave = { text -> onSaveNote(state.result, text) },
                        onDelete = if (existing?.note != null) ({ onSaveNote(state.result, "") }) else null,
                        onDismiss = { editingNote = false },
                    )
                }
            }
        }
    }
}

/**
 * Refined SF-Symbols–inspired rounded 5-pointed star icon for saving/removing a word in the library.
 * Uses plump golden-ratio proportions with C1-continuous quadratic Bezier rounded vertices.
 */
@Composable
private fun StarFavoriteButton(
    saved: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    val interaction = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(
        if (saved) 1.06f else 1f,
        spring(dampingRatio = 0.45f, stiffness = 360f),
        label = "Star favorite bounce",
    )
    val label = if (saved) tr("移出词库", "Remove from library") else tr("加入词库", "Save to library")
    val starGold = if (glass.isDark) Color(0xFFFFD60A) else Color(0xFFF5A623)
    val tint = if (saved) starGold else colors.onSurfaceVariant.copy(alpha = 0.78f)
    val bg = if (saved) starGold.copy(alpha = if (glass.isDark) 0.16f else 0.13f) else Color.Transparent
    Box(
        Modifier.size(40.dp)
            .liquidPress(interaction, pressedScale = 0.88f)
            .clip(CircleShape)
            .background(bg)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClickLabel = label,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size((22 * scale).dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f + size.minDimension * 0.03f
            val outer = size.minDimension * 0.46f
            val inner = outer * 0.47f
            val pts = Array(10) { i ->
                val r = if (i % 2 == 0) outer else inner
                val angle = Math.toRadians((i * 36.0) - 90.0)
                Offset(
                    cx + (r * kotlin.math.cos(angle)).toFloat(),
                    cy + (r * kotlin.math.sin(angle)).toFloat(),
                )
            }
            val star = Path()
            for (i in 0 until 10) {
                val prev = pts[(i + 9) % 10]
                val curr = pts[i]
                val next = pts[(i + 1) % 10]
                val corner = if (i % 2 == 0) 0.26f else 0.20f
                val start = Offset(
                    curr.x + (prev.x - curr.x) * corner,
                    curr.y + (prev.y - curr.y) * corner,
                )
                val end = Offset(
                    curr.x + (next.x - curr.x) * corner,
                    curr.y + (next.y - curr.y) * corner,
                )
                if (i == 0) star.moveTo(start.x, start.y) else star.lineTo(start.x, start.y)
                star.quadraticTo(curr.x, curr.y, end.x, end.y)
            }
            star.close()
            if (saved) {
                drawPath(star, tint)
            } else {
                drawPath(
                    star,
                    tint,
                    style = Stroke(width = 1.65.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

@Composable
private fun LookupBottomNoteCard(
    note: String?,
    working: Boolean,
    onEditNote: () -> Unit,
) = LookupReading {
    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    val interaction = remember { MutableInteractionSource() }
    FrostedCard(
        Modifier.fillMaxWidth()
            .liquidPress(interaction, pressedScale = 0.98f)
            .clickable(
                enabled = !working,
                interactionSource = interaction,
                indication = null,
                onClick = onEditNote,
            ),
        radius = 22,
    ) {
        if (note.isNullOrBlank()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NoteMark(colors.primary)
                Text(
                    tr("添加批注", "Add note"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NoteMark(colors.primary)
                    Text(
                        tr("个人批注", "Note"),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        tr("编辑", "Edit"),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary,
                    )
                }
                Text(
                    note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
            }
        }
    }
}

@Composable
internal fun NoteMark(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier) {
        val u = size.width / 24f
        val stroke = Stroke(1.8f * u, cap = StrokeCap.Round)
        drawLine(color, Offset(15.5f, 4.5f) * u, Offset(19.5f, 8.5f) * u, stroke.width, StrokeCap.Round)
        val path = Path().apply {
            moveTo(4f * u, 20f * u)
            lineTo(5.5f * u, 14.5f * u)
            lineTo(16.5f * u, 3.5f * u)
            lineTo(20.5f * u, 7.5f * u)
            lineTo(9.5f * u, 18.5f * u)
            close()
        }
        drawPath(path, color, style = stroke)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LookupExplanation(
    result: LookupResult,
    onLookup: (LookupInput) -> Unit,
    saved: Boolean = false,
    working: Boolean = false,
    onSave: (() -> Unit)? = null,
    onUpdate: (() -> Unit)? = null,
) = LookupReading {
    val answer = result.explanation
    val word = answer.wordAnalysis
    val translation = answer.translation
    val englishSentence = answer.englishSentence
    val chineseTerm = result.langGroup == LibraryLanguage.ZH && result.subType != LibrarySubType.ZH_SENTENCE
    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    val english = LocalAppearance.current.english
    FrostedCard(Modifier.fillMaxWidth(), radius = 24) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            answer.contextAdaptationNote?.let { note ->
                ResultCaption(tr("语境适配", "Context adaptation"), note,
                    Modifier.fillMaxWidth().background(colors.primaryContainer.copy(alpha = 0.72f), RoundedCornerShape(14.dp)).padding(11.dp))
            }
            val topLabels = when {
                chineseTerm -> listOf(result.subType.label(english))
                translation != null -> translation.sceneTags
                word != null && answer.kind != ContentKind.SENTENCE -> word.posTags.ifEmpty {
                    listOf(answer.senses.firstOrNull()?.pos.orEmpty().ifBlank { answer.kind.display() })
                }
                else -> listOf(answer.partOfSpeech.ifBlank { answer.senses.firstOrNull()?.pos.orEmpty() }
                    .ifBlank { answer.kind.display() })
            }.filter(String::isNotBlank).distinct()
            val frequency = if (chineseTerm) "" else (word?.frequencyLevel ?: answer.frequency.ifBlank { answer.tag })
            val cefr = if (chineseTerm) "" else (word?.cefrLevel ?: answer.cefr)
            if (topLabels.isNotEmpty() || frequency.isNotBlank() || cefr.isNotBlank()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    topLabels.forEach { ResultPill(it, colors.primaryContainer, colors.onPrimaryContainer) }
                    if (frequency.isNotBlank()) {
                        val frequent = frequency.lowercase() in setOf("common", "very common", "high frequency", "常用", "高频")
                        if (frequent) ResultPill(frequency, glass.positiveBg, glass.positiveInk)
                        else ResultPill(frequency, glass.warningBg, glass.warningInk)
                    }
                    if (cefr.isNotBlank()) ResultPill(cefr)
                }
            }
            if (translation != null) {
                ResultCaption(tr("中文原句", "Chinese source"), translation.sourceZh)
                ResultSectionLabel(tr("首选译文", "Recommended translation"))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    if (chineseTerm) {
                        Text(result.input.text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    } else {
                        val headStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                        if (result.subType == LibrarySubType.SENTENCE || translation != null) {
                            InteractiveEnglishText(answer.headSegments, answer.answerEn, onLookup,
                                style = headStyle, highlightDifficult = true)
                        } else {
                            LinkedExpression(answer.answerEn, onLookup, headStyle, query = word?.lemma ?: answer.answerEn)
                        }
                        val syllables = word?.syllables ?: answer.syllables
                        if (syllables.isNotBlank()) Text(syllables, style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant)
                        word?.lemma?.takeUnless { it.equals(answer.answerEn, ignoreCase = true) }?.let { lemma ->
                            ResultCaption(tr("原型", "Base form"), lemma)
                        }
                    }
                }
                if (onSave != null) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StarFavoriteButton(saved = saved, enabled = !working, onClick = onSave)
                    if (onUpdate != null) TextButton(onClick = onUpdate, enabled = !working) {
                        Text(tr("更新", "Update"))
                    }
                }
            }

            when {
                translation != null -> {
                    val primary = translation.primaryTranslation
                    if (primary.tone.isNotBlank()) ResultPill(primary.tone)
                    ResultCaption(tr("为什么这样说", "Why this fits"), primary.explanationZh)
                }
                englishSentence != null || result.subType == LibrarySubType.SENTENCE -> {
                    val typos = englishSentence?.typos.orEmpty()
                    if (typos.isNotEmpty()) MeaningSummary(tr("拼写提示", "Spelling suggestions")) {
                        typos.forEach { typo ->
                            SummaryMeaning("${typo.original} → ${typo.suggestion}")
                            if (typo.reason.isNotBlank()) Text(typo.reason, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    MeaningSummary(tr("自然译文", "Natural translation")) {
                        SummaryMeaning(englishSentence?.naturalTranslationZh ?: answer.meaningZh)
                    }
                    englishSentence?.let { ResultCaption(tr("语气与场景", "Tone and situation"), it.toneAndScene) }
                }
                chineseTerm -> ChineseEquivalentCards(result.englishEquivalents, onLookup)
                else -> {
                    // Unified Apple Dictionary flow: Phonetics -> Core Bilingual Senses (zero duplication!)
                    ResultPhonetics(answer)
                    val unifiedSenses = answer.senses.ifEmpty {
                        listOf(Sense(answer.partOfSpeech, answer.usageEn, answer.meaningZh))
                    }
                    UnifiedSensesBlock(unifiedSenses, onLookup)
                }
            }

            // Understanding callouts cleanly positioned AFTER core definitions so meanings always lead.
            val imagery = if (chineseTerm) "" else (
                word?.let {
                    listOf(it.coreImage.zh, it.coreImage.en)
                        .map(String::trim)
                        .filter(String::isNotBlank)
                        .distinct()
                        .joinToString("\n")
                } ?: answer.imagery
            )
            if (imagery.isNotBlank()) {
                ResultCaption(
                    tr("核心意象", "Core image"), imagery,
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(listOf(colors.primaryContainer.copy(alpha = 0.48f), glass.insetFill)),
                        )
                        .border(0.8.dp, glass.insetBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
            val grammar = if (chineseTerm) "" else (word?.grammarSkeleton?.joinToString("\n") ?: answer.grammar)
            if (grammar.isNotBlank()) {
                ResultCaption(
                    tr("语法骨架", "Grammar patterns"),
                    grammar,
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(glass.insetFill)
                        .border(0.8.dp, glass.insetBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }

            word?.culturalNoteZh?.let { ResultCaption(tr("文化背景", "Cultural background"), it) }

            // Deduplicate context examples against inline sense examples so v8 and v9 cards never repeat a sentence.
            val senseExampleKeys = answer.senses.mapNotNull { it.example?.en?.trim()?.lowercase() }.toSet()
            val extraExamples = if (chineseTerm) emptyList() else answer.examples.filter {
                it.en.isNotBlank() && it.en.trim().lowercase() !in senseExampleKeys
            }
            if (extraExamples.isNotEmpty()) {
                Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ResultSectionLabel(tr("场景例句", "Example scenes"))
                    extraExamples.forEach { example ->
                        Surface(
                            color = glass.insetFill,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.8.dp, glass.insetBorder),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)) {
                                if (example.scene.isNotBlank()) ResultSectionLabel(example.scene)
                                ResultExample(example.en, example.zh, example.clickableSegments, onLookup)
                            }
                        }
                    }
                }
            }
            if (answer.sceneCompanions.isNotEmpty()) {
                SceneCompanionsBlock(answer.sceneCompanions, onLookup)
            }
        }
    }

    when {
        translation != null -> {
            TranslationSections(translation, onLookup)
            return@LookupReading
        }
        word != null -> {
            WordSections(word, onLookup)
            return@LookupReading
        }
        englishSentence != null -> {
            EnglishSentenceSections(englishSentence, onLookup)
            return@LookupReading
        }
    }

    val noNotes = tr("这条查询暂无相关信息。", "No notes for this entry.")
    FoldingCard(
        tr("高频搭配与句型", "Common collocations and patterns"),
        trailing = tr("${answer.collocations.size} 个搭配", "${answer.collocations.size} collocations"),
        radius = 24,
    ) {
        if (answer.collocations.isEmpty()) Text(noNotes, style = MaterialTheme.typography.bodyMedium)
        answer.collocations.forEachIndexed { index, entry ->
            if (index != 0) HorizontalDivider(color = colors.surfaceVariant)
            ResultTerm(entry.label, entry.en, onLookup)
        }
    }
    FoldingCard(tr("近义词深度辨析", "Synonym distinctions"),
        trailing = tr("语境与正式度差异", "Context and register"), radius = 24) {
        if (answer.synonymNotes.isEmpty() && answer.alternatives.isEmpty()) {
            Text(noNotes, style = MaterialTheme.typography.bodyMedium)
        }
        answer.synonymNotes.forEach { ResultTerm(it.label, it.en, onLookup) }
        LinkedNotes(tr("类似表达", "Alternative expressions"), answer.alternatives, onLookup)
    }
    FoldingCard(tr("词源词根 & 记忆网络", "Etymology & memory network"),
        trailing = tr("同根串联", "Related roots"), radius = 24) {
        if (answer.etymology.isBlank() && answer.memoryNetwork.isBlank()) {
            Text(noNotes, style = MaterialTheme.typography.bodyMedium)
        }
        if (answer.etymology.isNotBlank()) ResultCaption(tr("词源词根", "Etymology and roots"), answer.etymology)
        if (answer.memoryNetwork.isNotBlank()) ResultCaption(tr("记忆网络", "Memory connections"), answer.memoryNetwork)
    }
    FoldingCard(tr("中式英语避坑提示", "Pitfalls for Mandarin speakers"),
        trailing = tr("常见误区", "Common mistakes"), radius = 24) {
        Text(answer.pitfalls.ifBlank { noNotes }, style = MaterialTheme.typography.bodyMedium,
            color = if (answer.pitfalls.isBlank()) colors.onSurfaceVariant else glass.warningInk)
    }
}

/**
 * Unified zero-flash progressive streaming renderer.
 * Mirrors the exact 1:1 visual hierarchy of [LookupExplanation] per queryType (`zh_term`,
 * `zh_sentence`, `en_sentence`, `word`/`phrase`), including the immediate 5-pointed favorite star
 * and immediate interactive dashed underlines — zero late pop-in when switching to Ready.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamingLookupCard(
    preview: StreamingPreview,
    onLookup: (LookupInput) -> Unit,
    onCancel: (() -> Unit)?,
    saved: Boolean = false,
    working: Boolean = false,
    onToggleSave: (() -> Unit)? = null,
) = LookupReading {
    if (!preview.hasCoreContent) {
        LiquidShimmerLoadingCard(
            query = preview.query,
            localGloss = preview.localGloss,
            thinking = preview.thinking,
            onCancel = onCancel,
        )
        return@LookupReading
    }

    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    val isChineseTerm = preview.queryType == "zh_term"
    val isTranslation = preview.queryType == "zh_sentence"
    val isEnglishSentence = preview.queryType == "en_sentence"

    FrostedCard(Modifier.fillMaxWidth(), radius = 24) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (preview.contextNote.isNotBlank()) {
                ResultCaption(
                    tr("语境适配", "Context adaptation"),
                    preview.contextNote,
                    Modifier.fillMaxWidth().background(colors.primaryContainer.copy(alpha = 0.72f), RoundedCornerShape(14.dp))
                        .padding(11.dp),
                )
            }
            val topPills = when {
                isChineseTerm -> listOf(
                    when (preview.chineseSubType) {
                        "zh_idiom" -> tr("成语", "Idiom")
                        "zh_vocab" -> tr("中文词汇", "Chinese term")
                        else -> ""
                    },
                ).filter(String::isNotBlank)
                else -> preview.posTags
            }
            if (topPills.isNotEmpty() || (!isChineseTerm && (preview.frequency.isNotBlank() || preview.cefr.isNotBlank()))) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    topPills.forEach { ResultPill(it, colors.primaryContainer, colors.onPrimaryContainer) }
                    if (!isChineseTerm && preview.frequency.isNotBlank()) {
                        val frequent = preview.frequency.lowercase() in setOf("common", "very common", "high frequency", "常用", "高频")
                        ResultPill(
                            preview.frequency,
                            if (frequent) glass.positiveBg else glass.warningBg,
                            if (frequent) glass.positiveInk else glass.warningInk,
                        )
                    }
                    if (!isChineseTerm && preview.cefr.isNotBlank()) ResultPill(preview.cefr)
                }
            }

            if (isTranslation) {
                ResultCaption(tr("中文原句", "Chinese source"), preview.headword.ifBlank { preview.query })
                ResultSectionLabel(tr("首选译文", "Recommended translation"))
            }

            val displayHead = when {
                isChineseTerm -> preview.headword.ifBlank { preview.query }
                isTranslation -> preview.translationEn
                else -> preview.headword.ifBlank { preview.query }
            }
            if (displayHead.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val headStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                        when {
                            isChineseTerm -> Text(displayHead, style = headStyle)
                            isEnglishSentence || isTranslation -> InteractiveEnglishText(
                                emptyList(),
                                displayHead,
                                onLookup,
                                style = headStyle,
                                highlightDifficult = true,
                            )
                            else -> LinkedExpression(
                                displayHead,
                                onLookup,
                                headStyle,
                                query = preview.lemma.ifBlank { displayHead },
                            )
                        }
                        if (!isChineseTerm && !isTranslation && !isEnglishSentence) {
                            if (preview.syllables.isNotBlank()) {
                                Text(preview.syllables, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            }
                            if (preview.lemma.isNotBlank() && !preview.lemma.equals(displayHead, ignoreCase = true)) {
                                ResultCaption(tr("原型", "Base form"), preview.lemma)
                            }
                        }
                    }
                    if (onToggleSave != null) {
                        StarFavoriteButton(saved = saved, enabled = !working, onClick = onToggleSave)
                    }
                }
            }

            when {
                isTranslation -> {
                    if (preview.translationTone.isNotBlank()) ResultPill(preview.translationTone)
                    if (preview.translationNoteZh.isNotBlank()) {
                        ResultCaption(tr("为什么这样说", "Why this fits"), preview.translationNoteZh)
                    }
                }
                isEnglishSentence -> {
                    if (preview.naturalTranslationZh.isNotBlank()) {
                        MeaningSummary(tr("自然译文", "Natural translation")) {
                            SummaryMeaning(preview.naturalTranslationZh)
                        }
                    }
                    if (preview.toneAndScene.isNotBlank()) {
                        ResultCaption(tr("语气与场景", "Tone and situation"), preview.toneAndScene)
                    }
                }
                isChineseTerm -> {
                    val cards = preview.equivalentCards.ifEmpty {
                        preview.equivalents.map { EnglishEquivalent(en = it) }
                    }
                    ChineseEquivalentCards(cards, onLookup)
                }
                else -> {
                    if (preview.ipaUs.isNotBlank() || preview.ipaUk.isNotBlank()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (preview.ipaUs.isNotBlank()) PhoneticLabel(tr("美式 US", "US"), preview.ipaUs)
                            if (preview.ipaUk.isNotBlank()) PhoneticLabel(tr("英式 UK", "UK"), preview.ipaUk)
                        }
                    }
                    if (preview.definitions.isNotEmpty()) {
                        UnifiedSensesBlock(preview.definitions, onLookup)
                    }
                }
            }

            val imagery = if (isChineseTerm) "" else listOf(preview.coreImageZh, preview.coreImageEn)
                .map(String::trim)
                .filter(String::isNotBlank)
                .distinct()
                .joinToString("\n")
            if (imagery.isNotBlank()) {
                ResultCaption(
                    tr("核心意象", "Core image"),
                    imagery,
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(listOf(colors.primaryContainer.copy(alpha = 0.48f), glass.insetFill)),
                        )
                        .border(0.8.dp, glass.insetBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }

            if (!isChineseTerm && preview.grammarSkeleton.isNotEmpty()) {
                ResultCaption(
                    tr("语法骨架", "Grammar patterns"),
                    preview.grammarSkeleton.joinToString("\n"),
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(glass.insetFill)
                        .border(0.8.dp, glass.insetBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }

            if (preview.culturalNoteZh.isNotBlank()) {
                ResultCaption(tr("文化背景", "Cultural background"), preview.culturalNoteZh)
            }

            val senseExampleKeys = preview.definitions.mapNotNull { it.example?.en?.trim()?.lowercase() }.toSet()
            val extraExamples = if (isChineseTerm) emptyList() else preview.examples.filter {
                it.en.isNotBlank() && it.en.trim().lowercase() !in senseExampleKeys
            }
            if (extraExamples.isNotEmpty()) {
                Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ResultSectionLabel(tr("场景例句", "Example scenes"))
                    extraExamples.forEach { example ->
                        Surface(
                            color = glass.insetFill,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(0.8.dp, glass.insetBorder),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)) {
                                if (example.scene.isNotBlank()) ResultSectionLabel(example.scene)
                                ResultExample(example.en, example.zh, emptyList(), onLookup)
                            }
                        }
                    }
                }
            }

            if (preview.sceneCompanions.isNotEmpty()) {
                SceneCompanionsBlock(preview.sceneCompanions, onLookup)
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary,
                    )
                    Text(
                        tr("正在补全深度解析…", "Completing deep notes…"),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (onCancel != null) {
                    TextButton(
                        onClick = onCancel,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    ) { Text(tr("取消", "Cancel"), style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
    }

    // Stream arrived deep folding sections immediately so the card feels complete even before final SSE frame.
    if (isEnglishSentence && preview.grammarBreakdownZh.isNotBlank()) {
        FoldingCard(tr("句法拆解", "Sentence structure"), initiallyExpanded = true, radius = 24) {
            Text(preview.grammarBreakdownZh, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (preview.collocations.isNotEmpty()) {
        FoldingCard(tr("高频搭配", "Common collocations"), radius = 24) {
            preview.collocations.forEach { entry ->
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    ResultTerm(entry.phrase, entry.meaningZh, onLookup)
                    if (entry.exampleEn.isNotBlank()) {
                        ResultExample(entry.exampleEn, entry.exampleZh, emptyList(), onLookup)
                    }
                }
            }
        }
    }
    if (preview.synonyms.isNotEmpty()) {
        FoldingCard(tr("近义词辨析", "Synonym distinctions"), radius = 24) {
            preview.synonyms.forEach { entry ->
                ResultTerm(entry.word, entry.differenceZh, onLookup)
                if (entry.contrastExample.isNotBlank()) ResultExample(entry.contrastExample, "", emptyList(), onLookup)
            }
        }
    }
    if (preview.etymologyRoot.isNotBlank() || preview.relatedWords.isNotEmpty()) {
        FoldingCard(tr("词源与同根词", "Etymology and related words"), radius = 24) {
            if (preview.etymologyRoot.isNotBlank()) Text(preview.etymologyRoot, style = MaterialTheme.typography.bodyMedium)
            preview.relatedWords.forEach { entry ->
                ResultTerm(entry.word, "${entry.pos}  ${entry.zh}", onLookup)
            }
        }
    }
    if (preview.chinglishWarnings.isNotEmpty()) {
        FoldingCard(tr("中式英语避坑", "Pitfalls for Mandarin speakers"), radius = 24) {
            preview.chinglishWarnings.forEach { entry ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(22.dp).background(glass.dangerBg, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { CrossMark(glass.dangerInk, Modifier.size(12.dp)) }
                    LinkedExpression(entry.mistake, onLookup,
                        MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(22.dp).background(glass.positiveBg, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { CheckMark(glass.positiveInk, Modifier.size(13.dp)) }
                    LinkedAlternatives(entry.correction, onLookup, MaterialTheme.typography.bodyMedium)
                }
                if (entry.reasonZh.isNotBlank()) {
                    Text(entry.reasonZh, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun LiquidShimmerLoadingCard(
    query: String = "",
    localGloss: String = "",
    thinking: Boolean = false,
    onCancel: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    val transition = rememberInfiniteTransition(label = "Liquid shimmer")
    val shimmer by transition.animateFloat(
        initialValue = -0.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "Shimmer sweep",
    )
    val barBrush = Brush.linearGradient(
        colors = listOf(
            glass.insetFill,
            colors.primary.copy(alpha = if (glass.isDark) 0.30f else 0.18f),
            glass.insetFill,
        ),
        start = Offset(shimmer * 600f - 220f, 0f),
        end = Offset(shimmer * 600f + 220f, 120f),
    )
    FrostedCard(Modifier.fillMaxWidth(), radius = 24) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ResultPill(
                    label = when {
                        thinking -> tr("模型思考中…", "Model thinking…")
                        localGloss.isNotBlank() -> tr("离线速览 · AI 语境精析中…", "Quick gloss · AI analyzing…")
                        else -> tr("正在连接 AI 接口…", "Connecting to AI…")
                    },
                    background = colors.primaryContainer,
                    ink = colors.onPrimaryContainer,
                )
                if (onCancel != null) {
                    TextButton(
                        onClick = onCancel,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    ) { Text(tr("取消", "Cancel"), style = MaterialTheme.typography.labelMedium) }
                }
            }
            if (query.isNotBlank()) {
                Text(query, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            } else {
                Box(Modifier.fillMaxWidth(0.52f).height(24.dp).clip(RoundedCornerShape(10.dp)).background(barBrush))
            }
            if (localGloss.isNotBlank()) {
                MeaningSummary(tr("本地词典速览", "Quick local gloss")) {
                    SummaryMeaning(localGloss)
                }
            } else {
                Box(Modifier.fillMaxWidth(0.36f).height(16.dp).clip(CircleShape).background(barBrush))
                Box(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(14.dp)).background(barBrush))
            }
            Box(Modifier.fillMaxWidth(0.78f).height(16.dp).clip(RoundedCornerShape(8.dp)).background(barBrush))
        }
    }
}

@Composable
private fun UnifiedSensesBlock(
    senses: List<Sense>,
    onLookup: (LookupInput) -> Unit,
) {
    val valid = senses.filter { it.zh.isNotBlank() || it.en.isNotBlank() }
    if (valid.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.primaryContainer.copy(alpha = if (glass.isDark) 0.18f else 0.24f))
            .border(0.75.dp, glass.insetBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Text(
            tr("核心释义", "Definitions"),
            color = colors.onPrimaryContainer,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
        valid.forEachIndexed { index, sense ->
            if (index != 0) HorizontalDivider(color = glass.divider)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        "${index + 1}.",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                    )
                    if (sense.pos.isNotBlank()) {
                        ResultPill(sense.pos, colors.surface.copy(alpha = if (glass.isDark) 0.72f else 0.92f), colors.onSurfaceVariant)
                    }
                    val primaryText = sense.zh.trim().ifBlank { sense.en.trim() }
                    Text(
                        primaryText,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                    )
                }
                if (sense.zh.isNotBlank() && sense.en.isNotBlank()) {
                    Text(
                        sense.en,
                        Modifier.padding(start = 18.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                sense.example?.let { ex ->
                    if (ex.en.isNotBlank()) {
                        Row(
                            Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = 18.dp, top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                Modifier.width(2.dp).fillMaxHeight().padding(vertical = 2.dp)
                                    .clip(CircleShape)
                                    .background(colors.primary.copy(alpha = 0.42f)),
                            )
                            Box(Modifier.weight(1f)) {
                                ResultExample(ex.en, ex.zh, ex.clickableSegments, onLookup)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SceneCompanionsBlock(
    companions: List<SceneCompanion>,
    onLookup: (LookupInput) -> Unit,
) {
    val glass = LocalLexiGlass.current
    ResultSectionLabel(tr("同境表达", "Related expressions"))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        companions.forEach { companion ->
            Surface(
                color = glass.insetFill,
                shape = CircleShape,
                border = BorderStroke(0.8.dp, glass.insetBorder),
            ) {
                Row(
                    Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    LinkedExpression(companion.en, onLookup, MaterialTheme.typography.labelLarge)
                    Text(companion.zh, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChineseEquivalentCards(
    equivalents: List<EnglishEquivalent>,
    onLookup: (LookupInput) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    equivalents.forEachIndexed { index, candidate ->
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.primaryContainer.copy(alpha = if (glass.isDark) 0.28f else 0.36f),
            border = BorderStroke(0.8.dp, glass.insetBorder),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (index == 0) ResultSectionLabel(tr("首选表达", "Recommended expression"))
                LinkedExpression(
                    candidate.en,
                    onLookup,
                    MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, color = colors.primary),
                )
                val us = formatIpa(candidate.phoneticUs)
                val uk = formatIpa(candidate.phoneticUk)
                if (us.isNotBlank() || uk.isNotBlank()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (us.isNotBlank()) PhoneticLabel(tr("美式 US", "US"), us)
                        if (uk.isNotBlank()) PhoneticLabel(tr("英式 UK", "UK"), uk)
                    }
                }
                if (candidate.pos.isNotBlank() || candidate.usageLabelZh.isNotBlank()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (candidate.pos.isNotBlank()) ResultPill(candidate.pos)
                        if (candidate.usageLabelZh.isNotBlank()) ResultPill(candidate.usageLabelZh)
                    }
                }
                if (candidate.nuanceZh.isNotBlank()) {
                    Text(candidate.nuanceZh, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                candidate.example?.let { ResultExample(it.en, it.zh, it.clickableSegments, onLookup) }
            }
        }
    }
}

@Composable
private fun WordSections(word: WordAnalysis, onLookup: (LookupInput) -> Unit) {
    if (word.collocations.isNotEmpty()) FoldingCard(tr("高频搭配", "Common collocations"), radius = 24) {
        word.collocations.forEach { entry ->
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                ResultTerm(entry.phrase, entry.meaningZh, onLookup)
                ResultExample(entry.exampleEn, entry.exampleZh, entry.clickableSegments, onLookup)
            }
        }
    }
    if (word.synonyms.isNotEmpty()) FoldingCard(tr("近义词辨析", "Synonym distinctions"), radius = 24) {
        word.synonyms.forEach { entry ->
            ResultTerm(entry.word, entry.differenceZh, onLookup)
            if (entry.contrastExample.isNotBlank()) ResultExample(entry.contrastExample, "", emptyList(), onLookup)
        }
    }
    val etymology = word.etymologyNetwork
    if (etymology.rootAnalysisZh.isNotBlank() || etymology.relatedWords.isNotEmpty()) {
        FoldingCard(tr("词源与同根词", "Etymology and related words"), radius = 24) {
            if (etymology.rootAnalysisZh.isNotBlank()) Text(etymology.rootAnalysisZh, style = MaterialTheme.typography.bodyMedium)
            etymology.relatedWords.forEach { entry ->
                if (entry.word.containsHan() && entry.zh.isNotBlank() && !entry.zh.containsHan()) {
                    ResultTerm(entry.zh, "${entry.pos}  ${entry.word}", onLookup)
                } else {
                    ResultTerm(entry.word, "${entry.pos}  ${entry.zh}", onLookup)
                }
            }
        }
    }
    val glass = LocalLexiGlass.current
    if (word.chinglishWarnings.isNotEmpty()) FoldingCard(tr("中式英语避坑", "Pitfalls for Mandarin speakers"), radius = 24) {
        word.chinglishWarnings.forEach { entry ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(22.dp).background(glass.dangerBg, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { CrossMark(glass.dangerInk, Modifier.size(12.dp)) }
                LinkedExpression(entry.mistake, onLookup,
                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(22.dp).background(glass.positiveBg, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { CheckMark(glass.positiveInk, Modifier.size(13.dp)) }
                LinkedAlternatives(entry.correction, onLookup, MaterialTheme.typography.bodyMedium)
            }
            Text(entry.reasonZh, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TranslationSections(translation: TranslationAnalysis, onLookup: (LookupInput) -> Unit) {
    FoldingCard(tr("不同语气的表达", "Translations by tone"), initiallyExpanded = true, radius = 24) {
        translation.alternativeTranslations.forEach { entry ->
            ResultSectionLabel(entry.tone)
            ResultExample(entry.en, entry.noteZh, entry.clickableSegments, onLookup)
        }
    }
    FoldingCard(tr("可迁移句型", "Reusable sentence patterns"), radius = 24) {
        translation.sentenceSkeletons.forEach { entry -> ResultTerm(entry.pattern, entry.meaningZh, onLookup) }
    }
    FoldingCard(tr("核心词块", "Key chunks"), radius = 24) {
        translation.keyChunks.forEach { entry ->
            ResultTerm(entry.chunk, "${entry.meaningZh}\n${entry.usageNoteZh}", onLookup)
        }
    }
    FoldingCard(tr("中式直译避坑", "Literal translation pitfalls"), radius = 24) {
        val pitfall = translation.chinglishPitfall
        ResultTerm(pitfall.badTranslation, pitfall.reasonZh, onLookup)
    }
}

@Composable
private fun ResultExample(
    en: String, note: String, segments: List<EnglishSegment>, onLookup: (LookupInput) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        InteractiveEnglishText(segments, en, onLookup, style = MaterialTheme.typography.bodyMedium,
            highlightDifficult = true)
        if (note.isNotBlank()) {
            Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EnglishSentenceSections(sentence: EnglishSentenceAnalysis, onLookup: (LookupInput) -> Unit) {
    FoldingCard(tr("句法拆解", "Sentence structure"), initiallyExpanded = true, radius = 24) {
        Text(sentence.grammarBreakdownZh, style = MaterialTheme.typography.bodyMedium)
        sentence.sentenceSkeletons.forEach { ResultTerm(it.pattern, it.meaningZh, onLookup) }
    }
    if (sentence.keyChunks.isNotEmpty()) FoldingCard(tr("核心词块", "Key chunks"), radius = 24) {
        sentence.keyChunks.forEach { entry ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinkedExpression(entry.inSentence, onLookup,
                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    query = entry.chunk, context = sentence.sourceEn)
                Text(entry.meaningZh + "\n" + entry.usageNoteZh, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ResultSectionLabel(label: String) {
    Text(label, style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun ResultCaption(label: String, body: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ResultTerm(term: String, meaning: String, onLookup: (LookupInput) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        LinkedAlternatives(term, onLookup, MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        if (meaning.isNotBlank()) {
            Text(meaning, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LinkedAlternatives(
    text: String, onLookup: (LookupInput) -> Unit, style: androidx.compose.ui.text.TextStyle,
) {
    val pieces = remember(text) {
        val separators = Regex("""[;；]|\s+/\s+""")
        buildList {
            var start = 0
            for (separator in separators.findAll(text)) {
                val term = text.substring(start, separator.range.first)
                if (term.isNotBlank()) add(EnglishSegment(term, term.trim(), true))
                else if (term.isNotEmpty()) add(EnglishSegment(term, null, false))
                add(EnglishSegment(separator.value, null, false))
                start = separator.range.last + 1
            }
            val term = text.substring(start)
            if (term.isNotBlank()) add(EnglishSegment(term, term.trim(), true))
            else if (term.isNotEmpty()) add(EnglishSegment(term, null, false))
        }
    }
    InteractiveEnglishText(pieces, text, onLookup, style = style, lookupContext = "")
}

@Composable
private fun ResultPill(
    label: String,
    background: Color = LocalLexiGlass.current.pillBg,
    ink: Color = LocalLexiGlass.current.pillInk,
) {
    Text(label, Modifier.background(background, RoundedCornerShape(50))
        .padding(horizontal = 9.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium, color = ink, fontWeight = FontWeight.SemiBold)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ResultPhonetics(answer: Explanation) {
    val us = formatIpa(answer.wordAnalysis?.phonetics?.us.orEmpty()).ifBlank { formatIpa(answer.ipaUs) }
    val uk = formatIpa(answer.wordAnalysis?.phonetics?.uk.orEmpty()).ifBlank { formatIpa(answer.ipaUk) }
    val general = formatIpa(answer.ipa)
    if (us.isBlank() && uk.isBlank() && general.isBlank()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (us.isNotBlank()) PhoneticLabel(tr("美式 US", "US"), us)
        if (uk.isNotBlank()) PhoneticLabel(tr("英式 UK", "UK"), uk)
        if (us.isBlank() && uk.isBlank()) PhoneticLabel(tr("音标", "IPA"), general)
    }
}

@Composable
private fun PhoneticLabel(accent: String, ipa: String) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalLexiGlass.current
    val style = MaterialTheme.typography.labelMedium
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = glass.insetFill,
        border = BorderStroke(0.8.dp, glass.insetBorder),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(accent, style = style, fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant)
            Text(ipa, Modifier.weight(1f, fill = false), style = style.copy(
                fontFamily = FontFamily.Serif, fontFeatureSettings = "", letterSpacing = 0.sp,
            ), color = colors.onSurface)
        }
    }
}

@Composable
internal fun CoreMeaning(answer: Explanation) {
    SectionTitle(tr("核心释义", "Core meaning"))
    Text(answer.meaningZh, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    answer.senses.forEach { sense ->
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (sense.pos.isNotBlank()) Tag(sense.pos)
            Text(sense.en, style = MaterialTheme.typography.bodyMedium)
            Text(sense.zh, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun Examples(examples: List<Example>, onLookup: (LookupInput) -> Unit) {
    if (examples.isEmpty()) return
    SectionTitle(tr("语境例句", "Examples in context"))
    examples.forEach { example ->
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(15.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (example.scene.isNotBlank()) ResultSectionLabel(example.scene)
            ResultExample(example.en, example.zh, example.clickableSegments, onLookup)
        }
    }
}

@Composable
internal fun LinkedNotes(title: String, entries: List<Alternative>, onLookup: (LookupInput) -> Unit) {
    if (entries.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        SectionTitle(title)
        entries.forEach { entry ->
            ResultTerm(entry.label, entry.en, onLookup)
        }
    }
}

@Composable
internal fun Note(title: String, body: String) {
    if (body.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(title)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimaryContainer)
}

@Composable
internal fun Tag(label: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(50),
    ) {
        Text(label, Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun FoldingCard(
    title: String,
    trailing: String? = null,
    initiallyExpanded: Boolean = false,
    radius: Int = 18,
    expandedOverride: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    FrostedCard(Modifier.fillMaxWidth(), radius = radius) {
        FoldingRow(title, trailing, initiallyExpanded, expandedOverride, onExpandedChange, content = content)
    }
}

@Composable
internal fun FoldingRow(
    title: String,
    trailing: String? = null,
    initiallyExpanded: Boolean = false,
    expandedOverride: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    var localExpanded by rememberSaveable(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    LaunchedEffect(initiallyExpanded) { if (initiallyExpanded) localExpanded = true }
    val expanded = expandedOverride ?: localExpanded
    val glass = LocalLexiGlass.current
    Column {
        Row(
            Modifier.fillMaxWidth()
                .liquidPress(interaction, pressedScale = 0.967f)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClickLabel = if (expanded) tr("收起", "Collapse") else tr("展开", "Expand"),
                ) {
                    localExpanded = !expanded
                    onExpandedChange?.invoke(!expanded)
                }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke()
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            trailing?.let {
                Text(it, Modifier.widthIn(max = 115.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Chevron(expanded)
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(180)),
            exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)) + fadeOut(tween(140)),
        ) {
            Column {
                HorizontalDivider(color = glass.divider)
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
            }
        }
    }
}

@Composable
private fun MeaningSummary(label: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().background(colors.primaryContainer.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(label, color = colors.onPrimaryContainer,
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun SummaryMeaning(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun Chevron(up: Boolean) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val edge by animateFloatAsState(if (up) 0.62f else 0.38f, tween(240, easing = FastOutSlowInEasing),
        label = "Chevron direction")
    Canvas(Modifier.size(16.dp)) {
        val edgeY = size.height * edge
        val pointY = size.height - edgeY
        val stroke = 1.7.dp.toPx()
        drawLine(color, Offset(size.width * 0.22f, edgeY), Offset(center.x, pointY), stroke, StrokeCap.Round)
        drawLine(color, Offset(center.x, pointY), Offset(size.width * 0.78f, edgeY), stroke, StrokeCap.Round)
    }
}
