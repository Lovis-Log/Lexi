package io.github.lovislog.lexi

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp

internal val LocalBasicExampleWords = compositionLocalOf { emptySet<String>() }

@Composable
internal fun InteractiveEnglishText(
    segments: List<EnglishSegment>,
    fullSentence: String,
    onLookup: (LookupInput) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    highlightDifficult: Boolean = false,
    lookupContext: String = fullSentence,
) {
    val basicWords = LocalBasicExampleWords.current
    val links = remember(segments, fullSentence, highlightDifficult, basicWords) {
        val aligned = segments.takeIf { it.recreate(fullSentence) }.orEmpty()
        if (highlightDifficult) exampleLinks(fullSentence, aligned, basicWords) else aligned
    }
    if (links.none { it.query != null }) {
        Text(fullSentence, modifier, style = style)
        return
    }
    val colors = MaterialTheme.colorScheme
    // Retain last valid TextLayoutResult across streaming frame updates so dashed underlines
    // render immediately and never disappear/delay during live text growth.
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val label = buildAnnotatedString {
        links.forEach { segment ->
            val query = segment.query
            if (query == null) append(segment.text)
            else withLink(LinkAnnotation.Clickable(
                tag = query,
                styles = TextLinkStyles(focusedStyle = SpanStyle(background = colors.primaryContainer)),
                linkInteractionListener = { onLookup(LookupInput(query, lookupContext)) },
            )) { append(segment.text) }
        }
    }

    Text(label, modifier.drawBehind {
        val result = layout ?: return@drawBehind
        val layoutLength = result.layoutInput.text.length
        if (layoutLength <= 0) return@drawBehind
        var start = 0
        links.forEach { segment ->
            val end = start + segment.text.length
            if (segment.query != null && start < layoutLength) {
                val safeEnd = minOf(end, layoutLength)
                if (safeEnd > start) {
                    val color = if (segment.isPhrase) colors.primary else colors.onSurfaceVariant
                    val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
                    val firstLine = result.getLineForOffset(start)
                    val lastLine = result.getLineForOffset(safeEnd - 1)
                    for (line in firstLine..lastLine) {
                        val first = maxOf(start, result.getLineStart(line))
                        val last = minOf(safeEnd, result.getLineEnd(line, visibleEnd = true)) - 1
                        if (last < first) continue
                        val left = result.getBoundingBox(first)
                        val right = result.getBoundingBox(last)
                        val y = result.getLineBaseline(line) + 3.dp.toPx()
                        drawLine(color, Offset(minOf(left.left, right.left), y),
                            Offset(maxOf(left.right, right.right), y), strokeWidth = 1.dp.toPx(), pathEffect = dash)
                    }
                }
            }
            start = end
        }
    }, style = style, onTextLayout = { layout = it })
}

@Composable
internal fun LinkedExpression(
    text: String,
    onLookup: (LookupInput) -> Unit,
    style: TextStyle = LocalTextStyle.current,
    query: String = text,
    context: String = "",
) {
    val segments = remember(text, query) {
        if (text.isBlank()) emptyList()
        else listOf(EnglishSegment(text, query, query.any(Char::isWhitespace)))
    }
    InteractiveEnglishText(segments, text, onLookup, style = style, lookupContext = context)
}

private val ExampleToken = Regex("""[A-Za-z]+(?:['’\-][A-Za-z]+)*""")

private fun exampleLinks(
    sentence: String,
    source: List<EnglishSegment>,
    basicWords: Set<String>,
): List<EnglishSegment> = buildList {
    for (segment in source.ifEmpty { listOf(EnglishSegment(sentence, null, false)) }) {
        val tokens = ExampleToken.findAll(segment.text).toList()
        if (segment.isPhrase && segment.query != null && tokens.size > 1) {
            add(segment)
            continue
        }
        var position = 0
        for (token in tokens) {
            if (position < token.range.first) {
                add(EnglishSegment(segment.text.substring(position, token.range.first), null, false))
            }
            val query = if (token.value.isBasicExampleWord(basicWords)) null
                else segment.query.takeIf { tokens.size == 1 } ?: token.value.searchKey()
            add(EnglishSegment(token.value, query, false))
            position = token.range.last + 1
        }
        if (position < segment.text.length) add(EnglishSegment(segment.text.substring(position), null, false))
    }
}
