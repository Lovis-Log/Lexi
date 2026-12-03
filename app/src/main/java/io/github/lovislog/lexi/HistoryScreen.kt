package io.github.lovislog.lexi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun RecentLookups(
    history: List<HistoryEntry>, expanded: Boolean, onExpand: (Boolean) -> Unit,
    onOpen: (LookupInput) -> Unit, showHistory: () -> Unit,
) {
    FoldingCard(tr("最近查询", "Recent lookups"), tr("${history.size} 条", "${history.size}"),
        expandedOverride = expanded, onExpandedChange = onExpand) {
        if (history.isEmpty()) Text(tr("暂无查询记录", "No recent lookups"), style = MaterialTheme.typography.bodySmall)
        if (history.isNotEmpty()) {
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                history.take(12).forEach { entry ->
                    Surface(
                        onClick = { onOpen(entry.row.input) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        HistoryEntryText(entry, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), titleLines = 1)
                    }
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
    var selectedIds by rememberSaveable(managing) { mutableStateOf(arrayListOf<String>()) }
    var confirmDelete by rememberSaveable(managing) { mutableStateOf(false) }
    var confirmClear by rememberSaveable(managing) { mutableStateOf(false) }
    var collapsedDates by rememberSaveable(managing) { mutableStateOf(arrayListOf<String>()) }
    val selected = remember(selectedIds) { selectedIds.toSet() }
    val visible = remember(history, search) {
        val query = search.trim()
        history.filter { (row, meaning) ->
            row.text.contains(query, ignoreCase = true) || row.context.contains(query, ignoreCase = true) ||
                meaning.contains(query, ignoreCase = true)
        }
    }
    val groups = remember(visible, managing) {
        if (managing) visible.groupBy { localDay(it.row.viewedAt) } else mapOf(null to visible)
    }
    val listState = key(managing) { rememberLazyListState() }
    Column(modifier.fillMaxHeight()) {
        Column(Modifier.padding(horizontal = 18.dp).padding(top = 8.dp, bottom = 10.dp)) {
            TextButton(onClick = onBack) {
                Text(if (managing) tr("← 返回历史记录", "← Back to history") else tr("← 返回查词", "← Back to lookup"))
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { PageTitle(tr("历史记录", "Lookup history")) }
                OutlinedButton(onClick = { onManage(!managing) }, enabled = managing || history.isNotEmpty()) {
                    Text(if (managing) tr("完成", "Done") else tr("管理", "Manage"))
                }
            }
            SearchField(search, { search = it }, tr("搜索历史记录", "Search history"), clearable = true)
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 15.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (visible.isEmpty()) item {
                Text(if (history.isEmpty()) tr("暂无查询记录", "No lookup history")
                    else tr("没有匹配的记录", "No matching lookups"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            groups.forEach { (day, entries) ->
                if (day != null) {
                    val dayKey = day.toString()
                    val expanded = dayKey !in collapsedDates
                    item(key = "history-$dayKey") {
                        DateGroupHeading(day, entries.size, expanded = expanded) {
                            collapsedDates = ArrayList(if (expanded) collapsedDates + dayKey else collapsedDates - dayKey)
                        }
                    }
                    if (!expanded) return@forEach
                }
                items(entries, key = { it.row.id }) { entry ->
                    val id = entry.row.id
                    val checked = id in selected
                    val interaction = if (managing) {
                        Modifier.toggleable(checked, enabled = !working, role = Role.Checkbox) {
                            selectedIds = ArrayList(if (checked) selected - id else selected + id)
                        }
                    } else {
                        Modifier.clickable { onOpen(entry.row.input) }
                    }
                    FrostedCard(Modifier.fillMaxWidth(), radius = 18) {
                        Row(
                            Modifier.fillMaxWidth().then(interaction).padding(horizontal = 14.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (managing) Checkbox(checked, onCheckedChange = null, enabled = !working)
                            HistoryEntryText(entry, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (managing) {
            FrostedCard(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp), radius = 24) {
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
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
            .then(interaction).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$day ($count)", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onToggle != null) Chevron(expanded)
    }
}

@Composable
internal fun SearchField(value: String, onChange: (String) -> Unit, label: String, clearable: Boolean = false) {
    OutlinedTextField(
        value, onChange, modifier = Modifier.fillMaxWidth().background(
            MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), RoundedCornerShape(50),
        ),
        placeholder = { Text(label) }, singleLine = true, shape = RoundedCornerShape(50),
        trailingIcon = if (clearable && value.isNotEmpty()) ({
            val color = MaterialTheme.colorScheme.onSurfaceVariant
            val clearSearchLabel = tr("清空搜索", "Clear search")
            IconButton(onClick = { onChange("") }, modifier = Modifier.semantics { contentDescription = clearSearchLabel }) {
                Canvas(Modifier.size(12.dp)) {
                    drawLine(color, Offset.Zero, Offset(size.width, size.height), strokeWidth = 1.5.dp.toPx())
                    drawLine(color, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = 1.5.dp.toPx())
                }
            }
        }) else null,
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
internal fun formatDate(time: Long): String {
    val english = LocalAppearance.current.english
    val pattern = if (english) "MMM d, yyyy · HH:mm" else "yyyy年M月d日 HH:mm"
    return Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern(pattern, if (english) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE))
}
