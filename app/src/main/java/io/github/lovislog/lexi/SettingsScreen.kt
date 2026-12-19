package io.github.lovislog.lexi

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsPage(modifier: Modifier, model: LexiModel, openAi: Boolean) {
    val config by model.provider.collectAsStateWithLifecycle()
    val form by model.providerForm.collectAsStateWithLifecycle()
    val working by model.working.collectAsStateWithLifecycle()
    val cards by model.cards.collectAsStateWithLifecycle()
    var choosePdf by rememberSaveable { mutableStateOf(false) }
    val appearance = LocalAppearance.current
    val keyDraft by model.providerKeyDraft.collectAsStateWithLifecycle()
    var base by rememberSaveable(config?.baseUrl) { mutableStateOf(config?.baseUrl.orEmpty()) }
    var modelId by rememberSaveable(config?.baseUrl, config?.model) { mutableStateOf(config?.model.orEmpty()) }
    var modelEndpoint by rememberSaveable(config?.baseUrl) { mutableStateOf(endpoint(config?.baseUrl.orEmpty())?.toString()) }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        it?.let(model::export)
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) {
        model.finishPdfExport(it)
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::restore)
    }
    LaunchedEffect(Unit) { model.loadProvider() }

    val dockBottom = LocalDockBottomInset.current
    Column(
        modifier.imePadding().verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = dockBottom + 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageTitle(tr("设置", "Settings"))
        SettingsGroup {
            SettingsRow(SettingIcon.ENDPOINT, tr("AI 接口", "AI endpoint"), initiallyExpanded = openAi) {
                config?.let { saved ->
                    val draftEndpoint = endpoint(base)
                    val draftEndpointId = draftEndpoint?.toString()
                    val sameEndpoint = draftEndpoint != null && draftEndpoint == endpoint(saved.baseUrl)
                    ProviderForm(
                        saved, form, model, base,
                        modelId.takeIf { draftEndpointId == modelEndpoint }.orEmpty(),
                        keyDraft.orEmpty(),
                        hasSavedKey = saved.hasKey && sameEndpoint,
                        onBase = {
                            base = it
                            model.clearProviderFeedback(clearModels = true)
                        },
                        onModel = {
                            modelId = it
                            modelEndpoint = draftEndpointId
                            model.clearProviderFeedback()
                        },
                    )
                } ?: OutlinedButton(
                    onClick = { model.loadProvider() }, enabled = !working,
                ) { Text(tr("读取配置", "Load configuration")) }
            }
            SettingsDivider()
            SettingsRow(SettingIcon.THEME, tr("外观设置", "Appearance")) {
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
            SettingsRow(SettingIcon.BACKUP, tr("词库导出与备份", "Vocabulary export and backup")) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(enabled = !working, onClick = { saveFile.launch("Lexi-backup.json") },
                        modifier = Modifier.weight(1f)) { Text(tr("导出 JSON", "Export JSON")) }
                    OutlinedButton(enabled = !working && cards.isNotEmpty(), onClick = { choosePdf = true },
                        modifier = Modifier.weight(1f)) { Text(tr("导出 PDF", "Export PDF")) }
                }
                TextButton(enabled = !working, onClick = { openFile.launch(arrayOf("application/json", "text/plain")) }) {
                    Text(tr("导入 JSON", "Import JSON"))
                }
            }
            var limit by remember(appearance.dailyLimit) { mutableFloatStateOf(appearance.dailyLimit.toFloat()) }
            SettingsDivider()
            SettingsRow(SettingIcon.REVIEW, tr("复习设置", "Review settings")) {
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
                SettingsRow(SettingIcon.UPDATE, tr("应用更新", "App updates"), trailing = model.appUpdates.currentVersion) {
                    AppUpdateSettings(model.appUpdates)
                }
                SettingsDivider()
            }
            SettingsRow(SettingIcon.INFO, tr("关于 Lexi", "About Lexi")) { AboutLexi() }
        }
    }
    if (choosePdf) PdfCardPicker(cards, onClose = { choosePdf = false }) { ids ->
        choosePdf = false
        model.preparePdfExport(ids)
        savePdf.launch("Lexi-vocabulary.pdf")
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
    icon: SettingIcon, title: String, initiallyExpanded: Boolean = false, trailing: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tint = MaterialTheme.colorScheme.primary
    FoldingRow(title, trailing, initiallyExpanded, leading = {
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
    }, content = content)
}

@Composable
private fun PdfCardPicker(cards: List<SavedCard>, onClose: () -> Unit, onExport: (List<String>) -> Unit) {
    var selectedIds by rememberSaveable { mutableStateOf<List<String>>(arrayListOf()) }
    val allIds = remember(cards) { cards.mapTo(linkedSetOf(), SavedCard::id) }
    val selected = remember(selectedIds, allIds) { selectedIds.toSet().intersect(allIds) }
    val groups = remember(cards) { cards.groupBy { localDay(it.savedAt) } }
    val dates = rememberDateAccordion()
    fun toggle(ids: Set<String>) {
        selectedIds = ArrayList(if (selected.containsAll(ids)) selected - ids else selected + ids)
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("选择要导出的词卡", "Select cards to export")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val allState = when {
                    selected.isEmpty() -> ToggleableState.Off
                    selected.containsAll(allIds) -> ToggleableState.On
                    else -> ToggleableState.Indeterminate
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).triStateToggleable(
                    allState, enabled = allIds.isNotEmpty(), role = Role.Checkbox, onClick = { toggle(allIds) },
                ), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TriStateCheckbox(allState, onClick = null)
                    Text(tr("全选 (${cards.size})", "Select all (${cards.size})"))
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    groups.forEach { (day, entries) ->
                        val ids = entries.mapTo(linkedSetOf(), SavedCard::id)
                        item(key = "select-$day") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    DateGroupHeading(day, entries.size, dates.isExpanded(day)) { dates.toggle(day) }
                                }
                                TextButton(onClick = { toggle(ids) }) {
                                    Text(if (selected.containsAll(ids)) tr("取消全选", "Deselect day")
                                        else tr("全选当天", "Select day"))
                                }
                            }
                        }
                        if (dates.isExpanded(day)) items(entries, key = SavedCard::id) { card ->
                            val checked = card.id in selected
                            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                .toggleable(checked, role = Role.Checkbox) { toggle(setOf(card.id)) },
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked, onCheckedChange = null)
                                Text(card.result.input.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected.isNotEmpty(), onClick = { onExport(selected.toList()) }) {
                Text(tr("导出所选 (${selected.size})", "Export selected (${selected.size})"))
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("取消", "Cancel")) } },
    )
}

@Composable
private fun ProviderForm(
    config: ProviderInfo,
    form: ProviderFormState,
    app: LexiModel,
    base: String,
    model: String,
    apiKey: String,
    hasSavedKey: Boolean,
    onBase: (String) -> Unit,
    onModel: (String) -> Unit,
) {
    var keyVisible by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val canAuthenticate = base.isNotBlank() && (apiKey.isNotBlank() || hasSavedKey)
    val draftEndpoint = endpoint(base)
    val savedReasoning = if (draftEndpoint == endpoint(config.baseUrl) && model == config.model) {
        config.reasoning
    } else {
        recommendedReasoning(base, model)
    }
    var reasoningDraft by remember(draftEndpoint, model, config.reasoning) { mutableStateOf<ReasoningEffort?>(null) }
    val reasoning = reasoningDraft ?: savedReasoning
    val efforts = reasoningOptions(base, model)
    var editingModel by remember { mutableStateOf(false) }
    if (config.hasKey) {
        Text(
            tr("当前配置已保存 · ${config.model}", "Configuration saved · ${config.model}"),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    OutlinedTextField(
        value = base,
        onValueChange = onBase,
        label = { Text("Base URL") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = !form.busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
    )
    OutlinedTextField(
        value = apiKey,
        onValueChange = app::editProviderKey,
        label = { Text("API Key") },
        placeholder = if (hasSavedKey) ({
            Text(tr("已安全保存（留空沿用当前密钥）", "Saved securely (leave blank to keep)"))
        }) else null,
        trailingIcon = {
            IconButton(onClick = { keyVisible = !keyVisible }, enabled = apiKey.isNotEmpty()) {
                Icon(
                    painterResource(if (keyVisible) R.drawable.lexi_visibility_off else R.drawable.lexi_visibility),
                    contentDescription = if (keyVisible) tr("隐藏 API Key", "Hide API key") else tr("查看 API Key", "Show API key"),
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = !form.busy,
        visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Ascii,
            autoCorrectEnabled = false,
        ),
    )
    OutlinedButton(
        enabled = !form.busy && canAuthenticate,
        onClick = {
            focus.clearFocus()
            app.fetchModels(base, apiKey, openPicker = true)
        },
    ) { Text(tr("获取模型", "Fetch models")) }
    OutlinedCard(
        onClick = {
            focus.clearFocus()
            if (form.showPicker) reasoningDraft = null
            app.setModelPicker(!form.showPicker)
            if (!form.showPicker && form.models.isEmpty()) app.fetchModels(base, apiKey, openPicker = true)
        },
        enabled = !form.busy && canAuthenticate,
        modifier = Modifier.fillMaxWidth(),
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
        var manual by remember { mutableStateOf(model) }
        AlertDialog(
            onDismissRequest = { editingModel = false },
            title = { Text("Model") },
            text = {
                OutlinedTextField(manual, { if (it.length <= 150) manual = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(enabled = manual.isNotBlank(), onClick = {
                    onModel(manual.trim())
                    editingModel = false
                }) { Text(tr("使用此模型", "Use model")) }
            },
            dismissButton = { TextButton(onClick = { editingModel = false }) { Text(tr("取消", "Cancel")) } },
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
    Button(
        enabled = !form.busy && canAuthenticate && model.isNotBlank(),
        onClick = {
            focus.clearFocus()
            app.saveProvider(base, model, apiKey, reasoning)
        },
    ) { Text(tr("保存并测试", "Save and test")) }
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
