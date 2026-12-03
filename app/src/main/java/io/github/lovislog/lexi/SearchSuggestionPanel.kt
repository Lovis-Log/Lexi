package io.github.lovislog.lexi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

@Composable
internal fun SearchSuggestionPanel(
    query: String,
    suggestions: List<SearchSuggestion>,
    onSearch: (SearchSuggestion) -> Unit,
    onFill: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val prefix = query.trim()
    FrostedCard(modifier.fillMaxWidth(), radius = 20) {
        Column(Modifier.heightIn(max = 294.dp).verticalScroll(rememberScrollState())) {
            suggestions.forEachIndexed { index, candidate ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = colors.surfaceVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            .clickable(onClickLabel = tr("查询这条", "Look up suggestion")) { onSearch(candidate) }
                            .padding(start = 14.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val display = buildAnnotatedString {
                            val matches = prefix.isNotEmpty() && candidate.text.startsWith(prefix, ignoreCase = true)
                            if (matches) {
                                withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)) {
                                    append(candidate.text.take(prefix.length))
                                }
                                append(candidate.text.drop(prefix.length))
                            } else {
                                append(candidate.text)
                            }
                        }
                        Text(
                            display, Modifier.weight(1f, fill = candidate.gloss.isBlank()),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (candidate.gloss.isNotBlank()) Text(
                            candidate.gloss, Modifier.weight(1f),
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val fillLabel = tr("填入 ${candidate.text}", "Fill in ${candidate.text}")
                    IconButton(onClick = { onFill(candidate.text) },
                        modifier = Modifier.semantics { contentDescription = fillLabel }) {
                        Canvas(Modifier.size(17.dp)) {
                            val start = Offset(size.width * .24f, size.height * .24f)
                            val stroke = 1.6.dp.toPx()
                            drawLine(colors.onSurfaceVariant, start, Offset(size.width * .78f, size.height * .78f), stroke, StrokeCap.Round)
                            drawLine(colors.onSurfaceVariant, start, Offset(size.width * .64f, start.y), stroke, StrokeCap.Round)
                            drawLine(colors.onSurfaceVariant, start, Offset(start.x, size.height * .64f), stroke, StrokeCap.Round)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchSpellingNotice(hint: SearchSpelling, loading: Boolean, onLookup: (LookupInput) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Column(Modifier.padding(start = 14.dp, end = 10.dp, top = 10.dp)) {
            val corrected = hint.corrected
            val title = if (corrected == null) tr("你是想查？", "Did you mean?")
            else if (loading) tr("正在查「${corrected.text}」", "Looking up “${corrected.text}”")
            else tr("已为你改查「${corrected.text}」", "Switched to “${corrected.text}”")
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (corrected == null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    hint.alternatives.forEach { term ->
                        AssistChip(onClick = { onLookup(hint.original.copy(text = term)) }, label = { Text(term) })
                    }
                }
            }
            TextButton(onClick = { onLookup(hint.original) }) {
                Text(tr("仍然搜索「${hint.original.text}」", "Search for “${hint.original.text}” anyway"))
            }
        }
    }
}
