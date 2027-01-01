package io.github.lovislog.lexi

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class SettingSection { ENDPOINT, THEME, BACKUP, REVIEW, UPDATE, INFO }

private const val SavedKeyMaskSentinel = "••••••••••••"

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsPage(modifier: Modifier, model: LexiModel, openAi: Boolean) {
    val config by model.provider.collectAsStateWithLifecycle()
    val form by model.providerForm.collectAsStateWithLifecycle()
    val working by model.working.collectAsStateWithLifecycle()
    val cards by model.cards.collectAsStateWithLifecycle()
    var choosePdf by rememberSaveable { mutableStateOf(false) }
    var previewPdfIds by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val appearance = LocalAppearance.current

    // Hoisted accordion expansion state so system Back collapses ALL open sections first.
    var expandedSections by rememberSaveable {
        mutableStateOf(if (openAi) listOf(SettingSection.ENDPOINT.name) else emptyList<String>())
    }
    LaunchedEffect(openAi) {
        if (openAi && SettingSection.ENDPOINT.name !in expandedSections) {
            expandedSections = expandedSections + SettingSection.ENDPOINT.name
        }
    }
    BackHandler(enabled = expandedSections.isNotEmpty() && !choosePdf && previewPdfIds == null) {
        expandedSections = emptyList()
    }

    fun isExpanded(section: SettingSection) = section.name in expandedSections
    fun setExpanded(section: SettingSection, open: Boolean) {
        expandedSections = if (open) (expandedSections + section.name).distinct()
        else expandedSections - section.name
    }

    var base by rememberSaveable(config?.baseUrl) { mutableStateOf(config?.baseUrl.orEmpty()) }
    var modelId by rememberSaveable(config?.baseUrl, config?.model) { mutableStateOf(config?.model.orEmpty()) }
    var modelEndpoint by rememberSaveable(config?.baseUrl) { mutableStateOf(endpoint(config?.baseUrl.orEmpty())?.toString()) }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let(model::export)
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (model.finishPdfExport(uri)) {
            previewPdfIds = null
            choosePdf = false
        }
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::restore)
    }
    LaunchedEffect(Unit) { model.loadProvider() }

    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val dockBottom = LocalDockBottomInset.current
    val listLayer = rememberGraphicsLayer()
    val listOrigin = remember { mutableStateOf(Offset.Zero) }
    val bottomSolid by animateDpAsState(
        if (imeVisible) 0.dp else (dockBottom - 44.dp).coerceAtLeast(0.dp),
        spring(dampingRatio = 0.88f, stiffness = 420f),
        label = "Settings bottom fade height",
    )
    val bottomFadeHeight = if (imeVisible) 28.dp else 36.dp
    val bottomMinAlpha = if (imeVisible) 0.14f else 0.08f
    Box(
        modifier.fillMaxHeight().imePadding()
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
                    bottomFadeHeight = bottomFadeHeight,
                    bottomMinAlpha = bottomMinAlpha,
                )
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 18.dp,
                    end = 18.dp,
                    top = 16.dp,
                    bottom = if (imeVisible) 20.dp else dockBottom + 20.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        PageTitle(tr("设置", "Settings"))
        SettingsGroup {
            SettingsRow(
                icon = SettingIcon.ENDPOINT,
                title = tr("AI 接口", "AI endpoint"),
                expanded = isExpanded(SettingSection.ENDPOINT),
                onExpandedChange = { setExpanded(SettingSection.ENDPOINT, it) },
            ) {
                config?.let { saved ->
                    val draftEndpoint = endpoint(base)
                    val draftEndpointId = draftEndpoint?.toString()
                    val sameEndpoint = draftEndpoint != null && draftEndpoint == endpoint(saved.baseUrl)
                    ProviderForm(
                        config = saved,
                        form = form,
                        app = model,
                        base = base,
                        model = modelId.takeIf { draftEndpointId == modelEndpoint }.orEmpty(),
                        hasSavedKey = saved.hasKey && sameEndpoint,
                        onBase = {
                            base = it
                            if (form.feedback != null || form.models.isNotEmpty()) {
                                model.clearProviderFeedback(clearModels = true)
                            }
                        },
                        onModel = {
                            modelId = it
                            modelEndpoint = draftEndpointId
                            if (form.feedback != null) model.clearProviderFeedback()
                        },
                    )
                } ?: GlassSecondaryPillButton(
                    label = tr("读取配置", "Load configuration"),
                    enabled = !working,
                    onClick = { model.loadProvider() },
                )
            }
            SettingsDivider()
            SettingsRow(
                icon = SettingIcon.THEME,
                title = tr("外观设置", "Appearance"),
                expanded = isExpanded(SettingSection.THEME),
                onExpandedChange = { setExpanded(SettingSection.THEME, it) },
            ) {
                SectionTitle(tr("系统语言", "Language"))
                LiquidSelector(listOf("简体中文", "English"), if (appearance.english) 1 else 0, { index ->
                    model.updateAppearance { it.copy(english = index == 1) }
                })
                SectionTitle(tr("阅读字号", "Reading text size"))
                LiquidSelector(
                    listOf(tr("小", "Small"), tr("中", "Medium"), tr("大", "Large")),
                    appearance.readingSize.ordinal,
                    { index -> model.updateAppearance { it.copy(readingSize = ReadingSize.entries[index]) } },
                )
                SectionTitle(tr("主题外观", "Theme"))
                LiquidSelector(
                    listOf(tr("跟随系统", "System"), tr("浅色", "Light"), tr("深色", "Dark")),
                    appearance.themeMode.ordinal,
                    { index -> model.updateAppearance { it.copy(themeMode = ThemeMode.entries[index]) } },
                )
                SectionTitle(tr("背景动态氛围", "Background ambience"))
                LiquidSelector(
                    listOf(tr("柔光流云", "Clouds"), tr("神经网格", "Grid"), tr("纯净静态", "Static")),
                    appearance.atmosphere.ordinal,
                    { index -> model.updateAppearance { it.copy(atmosphere = Atmosphere.entries[index]) } },
                )
                SectionTitle(tr("主题配色", "Accent color"))
                LiquidSelector(
                    listOf(tr("晴空蓝", "Sky blue"), tr("星云紫", "Violet"), tr("薄荷绿", "Mint")),
                    appearance.accent.ordinal,
                    { index -> model.updateAppearance { it.copy(accent = Accent.entries[index]) } },
                )
            }
        }
        SettingsGroup {
            SettingsRow(
                icon = SettingIcon.BACKUP,
                title = tr("词库导出与备份", "Vocabulary export and backup"),
                expanded = isExpanded(SettingSection.BACKUP),
                onExpandedChange = { setExpanded(SettingSection.BACKUP, it) },
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassSecondaryPillButton(
                        label = tr("导出 JSON", "Export JSON"),
                        enabled = !working,
                        onClick = { saveFile.launch("Lexi-backup.json") },
                        modifier = Modifier.weight(1f),
                    )
                    GlassPrimaryPillButton(
                        label = tr("导出 PDF", "Export PDF"),
                        enabled = !working && cards.isNotEmpty(),
                        onClick = { choosePdf = true },
                        modifier = Modifier.weight(1f),
                    )
                }
                TextButton(enabled = !working, onClick = { openFile.launch(arrayOf("application/json", "text/plain")) }) {
                    Text(tr("导入 JSON", "Import JSON"))
                }
            }
            var limit by remember(appearance.dailyLimit) { mutableFloatStateOf(appearance.dailyLimit.toFloat()) }
            SettingsDivider()
            SettingsRow(
                icon = SettingIcon.REVIEW,
                title = tr("复习设置", "Review settings"),
                expanded = isExpanded(SettingSection.REVIEW),
                onExpandedChange = { setExpanded(SettingSection.REVIEW, it) },
            ) {
                SectionTitle(tr("显示复习标签", "Show the Review tab"))
                LiquidSelector(listOf(tr("是", "Yes"), tr("否", "No")), if (appearance.reviewEnabled) 0 else 1, { index ->
                    model.updateAppearance { it.copy(reviewEnabled = index == 0) }
                })
                AnimatedVisibility(appearance.reviewEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            SectionTitle(tr("每日复习词数上限", "Daily review limit"))
                            Text(limit.roundToInt().toString(), style = MaterialTheme.typography.labelLarge)
                        }
                        Text(tr("每天可复习的不同词句总数，包含新卡和旧卡。同一词句的多个语境卡和当天的重复复习只计一次。",
                            "Counts distinct words and phrases across new and existing cards. Different contexts and repeats count once per day."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Slider(
                            value = limit,
                            onValueChange = { limit = it },
                            onValueChangeFinished = { model.updateAppearance { it.copy(dailyLimit = limit.roundToInt()) } },
                            valueRange = 5f..50f, steps = 8,
                        )
                    }
                }
            }
        }
        SettingsGroup {
            if (model.appUpdates.availableForThisBuild) {
                SettingsRow(
                    icon = SettingIcon.UPDATE,
                    title = tr("应用更新", "App updates"),
                    expanded = isExpanded(SettingSection.UPDATE),
                    onExpandedChange = { setExpanded(SettingSection.UPDATE, it) },
                    trailing = model.appUpdates.currentVersion,
                ) {
                    AppUpdateSettings(model.appUpdates)
                }
                SettingsDivider()
            }
            SettingsRow(
                icon = SettingIcon.INFO,
                title = tr("关于 Lexi", "About Lexi"),
                expanded = isExpanded(SettingSection.INFO),
                onExpandedChange = { setExpanded(SettingSection.INFO, it) },
            ) { AboutLexi() }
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
            fadeHeight = bottomFadeHeight,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    if (choosePdf) PdfCardPickerSheet(cards, onClose = { choosePdf = false }) { ids ->
        previewPdfIds = ArrayList(ids)
    }
    previewPdfIds?.let { ids ->
        PdfPreviewDialog(
            cardIds = ids,
            model = model,
            working = working,
            initialColorTheme = appearance.accent.toPdfColorTheme(),
            generatePreview = { previewIds, theme -> model.generatePdfPreview(previewIds, theme) },
            onDismiss = { previewPdfIds = null },
            onExport = { file, count ->
                model.preparePdfExport(ids, previewFile = file, cardCount = count)
                savePdf.launch("Lexi-vocabulary.pdf")
            },
        )
    }
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    FrostedCard(Modifier.fillMaxWidth()) { Column(content = content) }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(Modifier.padding(start = 48.dp), thickness = 0.5.dp, color = LocalLexiGlass.current.divider)
}

private enum class SettingIcon { ENDPOINT, THEME, BACKUP, REVIEW, UPDATE, INFO }

@Composable
private fun SettingsRow(
    icon: SettingIcon,
    title: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    trailing: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tint = MaterialTheme.colorScheme.primary
    FoldingRow(
        title = title,
        trailing = trailing,
        expandedOverride = expanded,
        onExpandedChange = onExpandedChange,
        leading = {
            Canvas(Modifier.size(23.dp)) {
                val u = size.width / 24f
                val stroke = Stroke(1.8f * u, cap = StrokeCap.Round)
                fun line(x: Float, y: Float, x2: Float, y2: Float) =
                    drawLine(tint, Offset(x, y) * u, Offset(x2, y2) * u, stroke.width, StrokeCap.Round)
                when (icon) {
                    SettingIcon.ENDPOINT -> {
                        drawRoundRect(tint, Offset(2f, 4f) * u, Size(20f, 16f) * u, CornerRadius(4f * u), style = stroke)
                        line(6f, 9f, 9f, 12f)
                        line(9f, 12f, 6f, 15f)
                        line(13f, 15f, 17f, 15f)
                    }
                    SettingIcon.THEME -> {
                        drawCircle(tint, 9f * u, style = stroke)
                        drawArc(tint, 90f, 180f, true, Offset(3f, 3f) * u, Size(18f, 18f) * u)
                    }
                    SettingIcon.BACKUP -> {
                        line(12f, 3f, 12f, 15f)
                        line(8f, 7f, 12f, 3f)
                        line(16f, 7f, 12f, 3f)
                        line(4f, 13f, 4f, 20f)
                        line(4f, 20f, 20f, 20f)
                        line(20f, 20f, 20f, 13f)
                    }
                    SettingIcon.REVIEW -> {
                        drawRoundRect(tint, Offset(3f, 6f) * u, Size(18f, 15f) * u, CornerRadius(3f * u), style = stroke)
                        line(7f, 2.5f, 17f, 2.5f)
                        line(8f, 13.5f, 11f, 16.5f)
                        line(11f, 16.5f, 16f, 11f)
                    }
                    SettingIcon.UPDATE -> {
                        drawCircle(tint, 9f * u, style = stroke)
                        line(12f, 7f, 12f, 17f)
                        line(8f, 13f, 12f, 17f)
                        line(16f, 13f, 12f, 17f)
                    }
                    SettingIcon.INFO -> {
                        drawCircle(tint, 9f * u, style = stroke)
                        drawCircle(tint, 1.15f * u, Offset(12f, 8f) * u)
                        line(12f, 11.5f, 12f, 16.5f)
                    }
                }
            }
        },
        content = content,
    )
}

/**
 * Apple Liquid Glass bottom sheet replacing the mismatched Material AlertDialog for PDF card picking.
 */
@Composable
private fun PdfCardPickerSheet(cards: List<SavedCard>, onClose: () -> Unit, onExport: (List<String>) -> Unit) {
    var selectedIds by rememberSaveable { mutableStateOf<List<String>>(arrayListOf()) }
    val allIds = remember(cards) { cards.mapTo(linkedSetOf(), SavedCard::id) }
    val selected = remember(selectedIds, allIds) { selectedIds.toSet().intersect(allIds) }
    val groups = remember(cards) { cards.groupBy { localDay(it.savedAt) } }
    val dates = rememberDateAccordion()
    val allCollapsed = dates.areAllCollapsed(groups.keys)
    fun toggle(ids: Set<String>) {
        selectedIds = ArrayList(if (selected.containsAll(ids)) selected - ids else selected + ids)
    }

    LexiSheet(
        title = tr("选择要导出的词卡", "Select cards to export"),
        expandable = true,
        initiallyExpanded = true,
        onDismiss = onClose,
    ) { close ->
        Column(Modifier.weight(1f).fillMaxWidth()) {
            val allState = when {
                selected.isEmpty() -> ToggleableState.Off
                selected.containsAll(allIds) -> ToggleableState.On
                else -> ToggleableState.Indeterminate
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.heightIn(min = 44.dp).triStateToggleable(
                        allState, enabled = allIds.isNotEmpty(), role = Role.Checkbox, onClick = { toggle(allIds) },
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TriStateCheckbox(allState, onClick = null)
                    Text(
                        tr("全选 (${cards.size})", "Select all (${cards.size})"),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                if (groups.size > 1) {
                    FoldAllGlassButton(
                        allCollapsed = allCollapsed,
                        onClick = { dates.toggleAll(groups.keys) },
                    )
                }
            }
            HorizontalDivider(color = LocalLexiGlass.current.divider)
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth()
                    .edgeListFadeMask(
                        topSolidHeight = 0.dp,
                        topFadeHeight = 12.dp,
                        bottomSolidHeight = 0.dp,
                        bottomFadeHeight = 14.dp,
                    ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            ) {
                groups.forEach { (day, entries) ->
                    val ids = entries.mapTo(linkedSetOf(), SavedCard::id)
                    val dayState = when {
                        ids.all { it in selected } -> ToggleableState.On
                        ids.any { it in selected } -> ToggleableState.Indeterminate
                        else -> ToggleableState.Off
                    }
                    item(key = "select-$day") {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.padding(top = 8.dp).triStateToggleable(
                                    state = dayState,
                                    role = Role.Checkbox,
                                    onClick = { toggle(ids) },
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                TriStateCheckbox(state = dayState, onClick = null)
                            }
                            Box(Modifier.weight(1f)) {
                                DateGroupHeading(day, entries.size, dates.isExpanded(day)) { dates.toggle(day) }
                            }
                        }
                    }
                    if (dates.isExpanded(day)) {
                        items(entries, key = SavedCard::id) { card ->
                            val checked = card.id in selected
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 46.dp)
                                    .toggleable(checked, role = Role.Checkbox) { toggle(setOf(card.id)) }
                                    .padding(start = 24.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked, onCheckedChange = null)
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        card.result.input.text,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meaning = remember(card.result) { card.result.listMeaning }
                                    if (meaning.isNotBlank()) {
                                        Text(
                                            meaning,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = LocalLexiGlass.current.divider)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassSecondaryPillButton(tr("取消", "Cancel"), onClick = close)
                GlassPrimaryPillButton(
                    label = tr("预览 PDF (${selected.size})", "Preview PDF (${selected.size})"),
                    enabled = selected.isNotEmpty(),
                    onClick = { onExport(selected.toList()) },
                )
            }
        }
    }
}

@Composable
private fun ProviderForm(
    config: ProviderInfo,
    form: ProviderFormState,
    app: LexiModel,
    base: String,
    model: String,
    hasSavedKey: Boolean,
    onBase: (String) -> Unit,
    onModel: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var keyVisible by remember { mutableStateOf(false) }

    // Local synchronous TextFieldValue buffers prevent Compose async StateFlow cursor jumping on backspace.
    var baseField by remember(config.baseUrl) {
        mutableStateOf(TextFieldValue(base, TextRange(base.length)))
    }
    LaunchedEffect(base) {
        if (baseField.text != base) {
            baseField = TextFieldValue(base, TextRange(base.length))
        }
    }

    var usingSavedMask by remember(hasSavedKey, config.baseUrl, config.model) {
        mutableStateOf(hasSavedKey)
    }
    var keyField by remember(hasSavedKey, config.baseUrl, config.model) {
        val initial = if (hasSavedKey) SavedKeyMaskSentinel else ""
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    val effectiveApiKey = if (usingSavedMask) "" else keyField.text

    val canAuthenticate = baseField.text.isNotBlank() && (effectiveApiKey.isNotBlank() || hasSavedKey)
    val draftEndpoint = endpoint(baseField.text)
    val savedReasoning = if (draftEndpoint == endpoint(config.baseUrl) && model == config.model) {
        config.reasoning
    } else {
        recommendedReasoning(baseField.text, model)
    }
    var reasoningDraft by remember(draftEndpoint, model, config.reasoning) { mutableStateOf<ReasoningEffort?>(null) }
    val reasoning = reasoningDraft ?: savedReasoning
    val efforts = reasoningOptions(baseField.text, model)
    var editingModel by remember { mutableStateOf(false) }

    if (config.hasKey) {
        Text(
            tr("当前配置已保存 · ${config.model}", "Configuration saved · ${config.model}"),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium,
        )
    }

    OutlinedTextField(
        value = baseField,
        onValueChange = { next ->
            baseField = next
            if (next.text != base) onBase(next.text)
        },
        label = { Text("Base URL") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = !form.busy,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            autoCorrectEnabled = false,
        ),
    )

    OutlinedTextField(
        value = keyField,
        onValueChange = { next ->
            if (usingSavedMask) {
                val edited = next.text
                val stripped = edited.replace("•", "")
                if (stripped.isEmpty() && edited.length < SavedKeyMaskSentinel.length) {
                    // First backspace on pure bullets clears the saved-key mask cleanly.
                    usingSavedMask = false
                    keyVisible = false
                    keyField = TextFieldValue("", TextRange.Zero)
                } else {
                    // Typing or pasting over selected bullets preserves the new text of any length.
                    usingSavedMask = false
                    keyField = TextFieldValue(stripped, TextRange(stripped.length))
                }
            } else {
                keyField = next
            }
            if (form.feedback != null || form.models.isNotEmpty()) {
                app.clearProviderFeedback(clearModels = true)
            }
        },
        label = { Text("API Key") },
        trailingIcon = {
            IconButton(
                onClick = {
                    if (usingSavedMask && !keyVisible) {
                        scope.launch {
                            try {
                                val savedKey = app.loadSavedApiKey()
                                if (!savedKey.isNullOrEmpty()) {
                                    usingSavedMask = false
                                    keyField = TextFieldValue(savedKey, TextRange(savedKey.length))
                                    keyVisible = true
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                app.showNotice(failure.localizedFailure())
                            }
                        }
                    } else {
                        keyVisible = !keyVisible
                    }
                },
                enabled = keyField.text.isNotEmpty() || hasSavedKey,
            ) {
                Icon(
                    painterResource(if (keyVisible) R.drawable.lexi_visibility_off else R.drawable.lexi_visibility),
                    contentDescription = if (keyVisible) tr("隐藏 API Key", "Hide API key") else tr("查看 API Key", "Show API key"),
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = !form.busy,
        shape = RoundedCornerShape(14.dp),
        visualTransformation = if (keyVisible && !usingSavedMask) VisualTransformation.None else PasswordVisualTransformation('●'),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
        ),
    )

    GlassSecondaryPillButton(
        label = tr("获取模型", "Fetch models"),
        enabled = !form.busy && canAuthenticate,
        onClick = {
            focus.clearFocus()
            app.fetchModels(baseField.text, effectiveApiKey, openPicker = true)
        },
    )

    OutlinedCard(
        onClick = {
            focus.clearFocus()
            if (form.showPicker) reasoningDraft = null
            app.setModelPicker(!form.showPicker)
            if (!form.showPicker && form.models.isEmpty()) app.fetchModels(baseField.text, effectiveApiKey, openPicker = true)
        },
        enabled = !form.busy && canAuthenticate,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = Color.Transparent),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Model", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(model.ifBlank { tr("请选择模型", "Select a model") },
                    style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Chevron(form.showPicker)
        }
    }

    AnimatedVisibility(
        form.showPicker,
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ModelPicker(form.models, enabled = !form.busy, onSelect = onModel)
            if (form.models.isEmpty() && !form.busy) {
                TextButton(onClick = { editingModel = true }) { Text(tr("手动输入模型", "Enter model manually")) }
            }
            if (efforts.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SectionTitle(tr("思考强度", "Reasoning effort"))
                    Text(reasoning.label(), style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    tr("查词推荐关闭或最低思考强度，响应明显更快。", "Off or minimal reasoning gives much faster dictionary lookups."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = efforts.indexOf(reasoning).coerceAtLeast(0).toFloat(),
                    onValueChange = { reasoningDraft = efforts[it.roundToInt()] },
                    enabled = !form.busy,
                    valueRange = 0f..efforts.lastIndex.toFloat(),
                    steps = efforts.size - 2,
                )
            }
        }
    }

    if (editingModel) {
        var manual by remember { mutableStateOf(TextFieldValue(model, TextRange(model.length))) }
        LexiGlassDialog(
            title = tr("手动输入模型", "Enter model ID"),
            onDismiss = { editingModel = false },
            content = {
                OutlinedTextField(
                    value = manual,
                    onValueChange = { if (it.text.length <= 150) manual = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
            },
            actions = { close ->
                GlassSecondaryPillButton(tr("取消", "Cancel"), onClick = close)
                GlassPrimaryPillButton(
                    label = tr("使用此模型", "Use model"),
                    enabled = manual.text.isNotBlank(),
                    onClick = {
                        onModel(manual.text.trim())
                        close()
                    },
                )
            },
        )
    }

    form.feedback?.let { feedback ->
        Text(
            feedback.text.display(),
            color = if (feedback.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (form.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    GlassPrimaryPillButton(
        label = tr("保存并测试", "Save and test"),
        enabled = !form.busy && canAuthenticate && model.isNotBlank(),
        onClick = {
            focus.clearFocus()
            keyVisible = false
            app.saveProvider(baseField.text, model, effectiveApiKey, reasoning)
        },
    )
}

@Composable
private fun ModelPicker(models: List<String>, enabled: Boolean, onSelect: (String) -> Unit) {
    var filter by remember { mutableStateOf("") }
    val visible = remember(models, filter) { models.filter { it.contains(filter.trim(), ignoreCase = true) } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (models.isNotEmpty()) {
            if (models.size > 8) {
                SearchField(filter, { filter = it }, tr("搜索模型", "Search models"), clearable = true, enabled = enabled)
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                items(visible, key = { it }) { id ->
                    TextButton(onClick = { onSelect(id) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(id) }
                }
                if (visible.isEmpty()) item { Text(tr("没有匹配的模型。", "No matching models.")) }
            }
        }
    }
}

@Composable
private fun ReasoningEffort.label() = when (this) {
    ReasoningEffort.DEFAULT -> tr("跟随模型", "Model default")
    ReasoningEffort.OFF -> tr("关闭", "Off")
    ReasoningEffort.MINIMAL -> tr("最低", "Minimal")
    ReasoningEffort.LOW -> tr("低", "Low")
    ReasoningEffort.MEDIUM -> tr("中", "Medium")
    ReasoningEffort.HIGH -> tr("高", "High")
    ReasoningEffort.MAX -> tr("最高", "Maximum")
}
