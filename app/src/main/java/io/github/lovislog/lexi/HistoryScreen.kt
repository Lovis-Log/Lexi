package io.github.lovislog.lexi

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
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
                history.take(12).forEachIndexed { index, entry ->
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
        FilledTonalButton(onClick = showHistory, modifier = Modifier.fillMaxWidth()) {
            Text(tr("显示更多  →", "Show more  →"))
        }
    }
}

@Composable
internal fun HistoryPage(
    modifier: Modifier, history: List<HistoryEntry>, working: Boolean,
    managing: Boolean, onManage: (Boolean) -> Unit, onBack: () -> Unit,
    onOpen: (LookupInput) -> Unit, onDelete: (List<String>) -> Unit, onClear: () -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    var selectedIds by rememberSaveable(managing) { mutableStateOf<List<String>>(arrayListOf()) }
    var confirmDelete by rememberSaveable(managing) { mutableStateOf(false) }
    var confirmClear by rememberSaveable(managing) { mutableStateOf(false) }
    val accordion = rememberDateAccordion()
    val selected = remember(selectedIds) { selectedIds.toSet() }
    val visible = remember(history, search) {
        val query = search.trim()
        history.filter { (row, meaning) ->
            row.text.contains(query, ignoreCase = true) || row.context.contains(query, ignoreCase = true) ||
                meaning.contains(query, ignoreCase = true)
        }
    }
    val groups = remember(visible) { visible.groupBy { localDay(it.row.viewedAt) } }
    val historyScroll = rememberLazyListState()
    val managementScroll = rememberLazyListState()
    Column(modifier.fillMaxHeight().imePadding()) {
        Column(Modifier.padding(horizontal = 18.dp).padding(top = 16.dp, bottom = 12.dp)) {
            if (!LocalAppearance.current.reviewEnabled && !managing) {
                TextButton(onClick = onBack) { Text(tr("← 返回查词", "← Back to lookup")) }
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { PageTitle(tr("历史记录", "Lookup history")) }
                FilledTonalButton(
                    onClick = { onManage(!managing) },
                    enabled = managing || history.isNotEmpty(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = LocalLexiGlass.current.cardFillTop,
                        contentColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Text(if (managing) tr("完成", "Done") else tr("管理", "Manage"))
                }
            }
            SearchField(search, { search = it }, tr("搜索历史记录", "Search history"), clearable = true)
        }
        val dockBottom = LocalDockBottomInset.current
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = if (managing) managementScroll else historyScroll,
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = if (managing) 20.dp else dockBottom + 20.dp),
        ) {
            if (visible.isEmpty()) item {
                Text(if (history.isEmpty()) tr("暂无查询记录", "No lookup history")
                    else tr("没有匹配的记录", "No matching lookups"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val row: @Composable (HistoryEntry) -> Unit = { entry ->
                val id = entry.row.id
                val checked = id in selected
                val interaction = if (managing) {
                    Modifier.toggleable(checked, enabled = !working, role = Role.Checkbox) {
                        selectedIds = ArrayList(if (checked) selected - id else selected + id)
                    }
                } else {
                    Modifier.clickable { onOpen(entry.row.input) }
                }
                Row(
                    Modifier.fillMaxWidth().then(interaction).padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (managing) Checkbox(checked, onCheckedChange = null, enabled = !working)
                    HistoryEntryText(entry, Modifier.weight(1f))
                }
            }
            if (managing) {
                groups.forEach { (day, entries) ->
                    dateGroup(day, entries, accordion, { it.row.id }, row = row)
                }
            } else {
                itemsIndexed(visible, key = { _, entry -> entry.row.id }) { index, entry ->
                    GroupedRow(index, visible.lastIndex) { row(entry) }
                }
            }
        }
        if (managing) {
            FrostedCard(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 9.dp),
                radius = 24, variant = GlassVariant.CHROME,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { confirmClear = true }, enabled = history.isNotEmpty() && !working) {
                        Text(tr("清空全部", "Clear all"))
                    }
                    FilledTonalButton(onClick = { confirmDelete = true }, enabled = selected.isNotEmpty() && !working) {
                        Text(tr("删除所选 (${selected.size})", "Delete selected (${selected.size})"))
                    }
                }
            }
        }
    }
    if (confirmClear || confirmDelete) AlertDialog(
        onDismissRequest = { confirmClear = false; confirmDelete = false },
        title = { Text(if (confirmClear) tr("清空查询历史？", "Clear lookup history?")
            else tr("删除选中的 ${selected.size} 条记录？", "Delete ${selected.size} selected records?")) },
        confirmButton = {
            TextButton(onClick = {
                if (confirmClear) onClear() else onDelete(selectedIds)
                confirmClear = false
                confirmDelete = false
                selectedIds = arrayListOf()
            }, enabled = !working) {
                Text(if (confirmClear) tr("清空", "Clear") else tr("删除", "Delete"),
                    color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = { confirmClear = false; confirmDelete = false }) { Text(tr("取消", "Cancel")) }
        },
    )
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

@Composable
internal fun DateGroupHeading(
    day: LocalDate, count: Int, expanded: Boolean = true, onToggle: (() -> Unit)? = null,
) {
    val interaction = if (onToggle == null) Modifier else Modifier.clickable(
        onClickLabel = if (expanded) tr("收起", "Collapse") else tr("展开", "Expand"),
        role = Role.Button,
        onClick = onToggle,
    )
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics { heading() }
            .then(interaction).padding(horizontal = 5.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$day ($count)", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onToggle != null) Chevron(expanded)
    }
}

@Composable
internal fun SearchField(
    value: String, onChange: (String) -> Unit, label: String,
    modifier: Modifier = Modifier, clearable: Boolean = false, enabled: Boolean = true,
) {
    val iconColor = MaterialTheme.colorScheme.onSurfaceVariant
    val glass = LocalLexiGlass.current
    OutlinedTextField(
        value, onChange, modifier = modifier.fillMaxWidth().background(
            glass.cardFillTop, RoundedCornerShape(50),
        ).semantics { contentDescription = label },
        enabled = enabled,
        placeholder = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = {
            Canvas(Modifier.size(20.dp)) { drawLookupMark(iconColor) }
        },
        singleLine = true, shape = RoundedCornerShape(50),
        trailingIcon = if (clearable && value.isNotEmpty()) ({
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            val clearSearchLabel = tr("清空搜索", "Clear search")
            IconButton(onClick = { onChange("") }, enabled = enabled,
                modifier = Modifier.semantics { contentDescription = clearSearchLabel }) {
                Canvas(Modifier.size(12.dp)) {
                    drawLine(color, Offset.Zero, Offset(size.width, size.height), strokeWidth = 1.5.dp.toPx())
                    drawLine(color, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = 1.5.dp.toPx())
                }
            }
        }) else null,
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = glass.insetBorder),
    )
}

@Composable
internal fun formatDate(time: Long): String {
    val english = LocalAppearance.current.english
    val pattern = if (english) "MMM d, yyyy · HH:mm" else "yyyy年M月d日 HH:mm"
    return Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(pattern, if (english) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE))
}
