package io.github.lovislog.lexi

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import java.io.OutputStream
import java.time.LocalDate
import kotlin.math.ceil

private const val PageWidth = 595
private const val PageHeight = 842
private const val A4Top = 40f
private const val A4Side = 36f
private const val A4Bottom = 46f
private const val ContentWidth = PageWidth - 2 * A4Side
private const val ContentHeight = PageHeight - A4Top - A4Bottom
private const val CardGap = 13f
private const val BrandLine = "极简 AI 词典，让查词不止释义"

internal enum class PdfColorTheme(
    val accent: Int,
    val accentSoft: Int,
    val logoBackFill: Int,
    val swatchArgb: Long,
    val zh: String,
    val en: String,
) {
    BLUE(0xFF005BB8.toInt(), 0xFFEEF5FD.toInt(), 0xFFDCEBFF.toInt(), 0xFF0066CC, "晴空蓝", "Sky blue"),
    VIOLET(0xFF5B3FD1.toInt(), 0xFFF3F0FE.toInt(), 0xFFEDE9FE.toInt(), 0xFF6D28D9, "星云紫", "Violet"),
    MINT(0xFF006B5E.toInt(), 0xFFECF8F5.toInt(), 0xFFD5F5EE.toInt(), 0xFF007A6E, "薄荷绿", "Mint"),
    INK(0xFF1D1D1F.toInt(), 0xFFF2F2F6.toInt(), 0xFFEAEAEF.toInt(), 0xFF1D1D1F, "纯墨黑", "Monochrome"),
}

internal fun Accent.toPdfColorTheme(): PdfColorTheme = when (this) {
    Accent.BLUE -> PdfColorTheme.BLUE
    Accent.VIOLET -> PdfColorTheme.VIOLET
    Accent.MINT -> PdfColorTheme.MINT
}

// Editorial monochrome ink scale + single cohesive theme accent for calm print hierarchy.
private val Ink = 0xFF1D1D1F.toInt()
private val BodyInk = 0xFF3A3A40.toInt()
private val Secondary = 0xFF63636B.toInt()
private val Muted = 0xFF8E8E93.toInt()
private val Border = 0xFFE5E5EA.toInt()
private val SoftPaper = 0xFFF7F7FA.toInt()
private val PillNeutral = 0xFFF0F0F5.toInt()

internal fun writeVocabularyPdf(
    output: OutputStream,
    cards: List<SavedCard>,
    colorTheme: PdfColorTheme = PdfColorTheme.BLUE,
) {
    val pages = mutableListOf(PdfBlock(ContentWidth))
    var current = pages.last()
    current.stack(vocabularyHeader(cards, LocalDate.now(), colorTheme), 16f)

    LibraryLanguage.entries.forEach { language ->
        val library = cards.filter { it.result.langGroup == language }
        if (library.isEmpty()) return@forEach
        var languageHeading: PdfBlock? = languageHeading(language, library.size, colorTheme)
        LibrarySubType.entries.filter { it.language == language }.forEach { type ->
            val entries = library.filter { it.result.subType == type }
            if (entries.isEmpty()) return@forEach
            var typeHeading: PdfBlock? = typeHeading(type, colorTheme)
            entries.forEach { entry ->
                val card = vocabularyCard(entry, colorTheme)
                val headings = listOfNotNull(languageHeading, typeHeading)
                val headingHeight = headings.sumOf { (it.height + 8f).toDouble() }.toFloat()
                val scale = minOf(1f, (ContentHeight - headingHeight) / card.height)
                if (current.height + headingHeight + card.height * scale > ContentHeight + 0.01f) {
                    current = PdfBlock(ContentWidth)
                    pages.add(current)
                }
                headings.forEach { current.stack(it, 8f) }
                current.stack(card, CardGap, scale)
                languageHeading = null
                typeHeading = null
            }
        }
    }
    if (cards.isEmpty()) current.line("词库暂无已收录的词条。", color = Muted)

    val pdf = PdfDocument()
    try {
        pages.forEachIndexed { index, content ->
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(PageWidth, PageHeight, index + 1).create())
            try {
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                content.draw(canvas, A4Side, A4Top)
                drawFooter(canvas, index + 1, pages.size)
            } finally {
                pdf.finishPage(page)
            }
        }
        pdf.writeTo(output)
    } finally {
        pdf.close()
    }
}

private fun drawFooter(canvas: Canvas, pageIndex: Int, totalPages: Int) {
    val ruleY = PageHeight - 36f
    val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Border; strokeWidth = 0.6f }
    canvas.drawLine(A4Side, ruleY, PageWidth - A4Side, ruleY, rule)
    val left = PdfBlock(ContentWidth).apply {
        line("Lexi · $BrandLine", size = 10.4f, color = Muted)
    }
    val right = PdfBlock(ContentWidth).apply {
        line("$pageIndex / $totalPages", size = 10.4f, color = Muted, right = true)
    }
    left.draw(canvas, A4Side, ruleY + 8f)
    right.draw(canvas, A4Side, ruleY + 8f)
}

private fun vocabularyHeader(cards: List<SavedCard>, date: LocalDate, colorTheme: PdfColorTheme) = PdfBlock(ContentWidth).apply {
    val logoSize = 31f
    operations.add { canvas -> drawLogo(canvas, 0f, 2f, logoSize, colorTheme) }
    val brand = PdfBlock(310f).apply {
        line(
            styledLine("Lexi", "   $BrandLine", firstColor = Ink, secondColor = Secondary, firstSize = 24),
            size = 11.6f,
        )
    }
    val englishCount = cards.count { it.result.langGroup == LibraryLanguage.EN }
    val chineseCount = cards.size - englishCount
    val breakdown = buildList {
        add("共 ${cards.size} 词")
        if (englishCount > 0 && chineseCount > 0) {
            add("英文 $englishCount")
            add("中文 $chineseCount")
        } else if (englishCount > 0) {
            add("英文")
        } else if (chineseCount > 0) {
            add("中文")
        }
    }.joinToString(" · ")
    val month = date.monthValue.toString().padStart(2, '0')
    val day = date.dayOfMonth.toString().padStart(2, '0')
    val meta = PdfBlock(168f).apply {
        line("${date.year}年${month}月${day}日", size = 10.8f, color = Secondary, right = true)
        line(breakdown, size = 10.4f, color = Muted, right = true, gap = 2.5f)
    }
    place(brand, logoSize + 10f, 2f)
    place(meta, width - meta.width, 0f)
    height = maxOf(logoSize + 4f, brand.height + 4f, meta.height) + 10f
    rect(0f, height, width, 0.7f, Border)
    rect(0f, height - 0.4f, 68f, 1.6f, colorTheme.accent)
    height += 4f
}

private fun languageHeading(language: LibraryLanguage, count: Int, colorTheme: PdfColorTheme) = PdfBlock(ContentWidth).apply {
    val title = if (language == LibraryLanguage.EN) "一、英文词库" else "二、中文词库"
    val text = PdfBlock(width - 24f).apply {
        line(styledLine(title, "  ·  $count 词", firstColor = Ink, secondColor = Muted), size = 15.5f)
    }
    height = text.height + 11f
    rect(0f, 0f, width, height, SoftPaper, radius = 5f)
    rect(0f, 0f, 3f, height, colorTheme.accent, radius = 1.5f)
    place(text, 12f, 5.5f)
}

private fun typeHeading(type: LibrarySubType, colorTheme: PdfColorTheme) = PdfBlock(ContentWidth).apply {
    line(type.zh, size = 12.0f, color = colorTheme.accent, bold = true, gap = 2f)
}

private fun vocabularyCard(entry: SavedCard, colorTheme: PdfColorTheme): PdfBlock {
    val result = entry.result
    val answer = result.explanation
    val word = answer.wordAnalysis
    val sentence = answer.englishSentence
    val translation = answer.translation
    val chinese = result.langGroup == LibraryLanguage.ZH
    val isSentence = result.subType in setOf(LibrarySubType.ZH_SENTENCE, LibrarySubType.SENTENCE)
    val title = if (chinese) result.chineseHeadword else sentence?.sourceEn ?: answer.answerEn
    val pos = word?.posTags.orEmpty().filter(String::isNotBlank).joinToString(" / ")
        .ifBlank { answer.partOfSpeech.ifBlank { answer.senses.map { it.pos }.filter(String::isNotBlank).distinct().joinToString(" / ") } }
    val cefr = word?.cefrLevel.orEmpty().ifBlank { answer.cefr }
    val headerTags = listOf(result.subType.zh, pos, cefr).filter(String::isNotBlank).distinct()

    val inside = PdfBlock(ContentWidth - 30f).apply {
        val accent = colorTheme.accent
        val accentSoft = colorTheme.accentSoft
        // 1. Header: Headword + subtle tags + phonetics (lemma only when distinct from headword)
        val tagWidth = minOf(width * 0.46f, headerTags.sumOf { (textWidth(it, 10.2f, true) + 13f).toDouble() }.toFloat())
        val tags = PdfBlock(tagWidth).apply {
            pills(headerTags, size = 10.2f, alignmentRight = true, firstAccent = accent, accentSoft = accentSoft)
        }
        val head = PdfBlock(width - tagWidth - 8f).apply {
            line(title, size = if (isSentence) 16.5f else 20f, color = Ink, bold = true)
            if (!chinese && !isSentence) {
                val ipa = phonetics(
                    word?.phonetics?.us.orEmpty().ifBlank { answer.ipaUs.ifBlank { answer.ipa } },
                    word?.phonetics?.uk.orEmpty().ifBlank { answer.ipaUk },
                )
                val lemma = word?.lemma?.takeUnless { it.equals(title, ignoreCase = true) }
                val subLine = listOfNotNull(
                    ipa.takeIf(String::isNotBlank),
                    lemma?.let { "原型 $it" },
                ).joinToString("   ·   ")
                if (subLine.isNotBlank()) line(subLine, size = 11.5f, color = Secondary, gap = 3f)
            }
        }
        place(head, 0f, 0f)
        place(tags, width - tags.width, 1.5f)
        height = maxOf(head.height, tags.height) + 9f

        // 2. Main body tailored to entry type — clear focal emphasis on key meaning/equivalents
        when {
            chinese && !isSentence -> {
                val equivalents = result.englishEquivalents
                    .filter { it.en.isNotBlank() && !it.en.containsHan() }
                    .take(3)
                if (equivalents.isNotEmpty()) {
                    candidateRows(equivalents, colorTheme)
                } else if (answer.answerEn.isNotBlank()) {
                    line(answer.answerEn, size = 14.5f, color = accent, bold = true)
                    if (answer.meaningZh.isNotBlank()) line(answer.meaningZh, size = 11.6f, color = BodyInk, gap = 2.5f)
                }
            }
            translation != null -> {
                val primary = translation.primaryTranslation
                calloutBlock(accentSoft, accent) {
                    line(primary.en, size = 14.5f, color = accent, bold = true)
                    val metaText = listOf(primary.tone, primary.explanationZh).filter(String::isNotBlank).joinToString(" · ")
                    if (metaText.isNotBlank()) line(metaText, size = 11.8f, color = BodyInk, gap = 3.5f)
                }
                val alts = translation.alternativeTranslations.filter { it.en.isNotBlank() }.take(2)
                if (alts.isNotEmpty()) {
                    height += 6f
                    alts.forEachIndexed { idx, alt ->
                        val prefix = if (alt.tone.isNotBlank()) "${alt.tone}  " else ""
                        line(
                            styledLine(prefix, alt.en, firstColor = Secondary, secondColor = Ink),
                            size = 12.2f,
                            gap = if (idx == 0) 0f else 3.5f,
                        )
                        if (alt.noteZh.isNotBlank()) line(alt.noteZh, size = 11.2f, color = Secondary, gap = 1.5f)
                    }
                }
            }
            sentence != null || result.subType == LibrarySubType.SENTENCE -> {
                val zh = sentence?.naturalTranslationZh?.ifBlank { answer.meaningZh } ?: answer.meaningZh
                if (zh.isNotBlank()) {
                    calloutBlock(SoftPaper, accent) {
                        line(zh, size = 13.5f, color = Ink, bold = true)
                        val note = listOfNotNull(
                            sentence?.toneAndScene?.takeIf(String::isNotBlank),
                            sentence?.grammarBreakdownZh?.takeIf(String::isNotBlank),
                        ).distinct().joinToString("  ")
                        if (note.isNotBlank()) line(note, size = 11.6f, color = Secondary, gap = 3.5f)
                    }
                }
                val typos = sentence?.typos.orEmpty()
                if (typos.isNotEmpty()) {
                    height += 6f
                    val typoText = typos.joinToString("；") { "${it.original} → ${it.suggestion}" }
                    line(styledLine("拼写提示  ", typoText, firstColor = accent, secondColor = BodyInk), size = 11.6f)
                }
            }
            else -> {
                // English Word / Phrase: Clear numbered senses with bold Chinese core meaning first,
                // then crisp English nuance below — effortless scanning rhythm.
                val senses = answer.senses.ifEmpty { listOf(Sense(pos, answer.usageEn, answer.meaningZh)) }
                senses.forEachIndexed { index, sense ->
                    val prefix = if (sense.pos.isNotBlank()) "${index + 1}. ${sense.pos}  " else "${index + 1}. "
                    val zh = sense.zh.trim()
                    val en = sense.en.trim()
                    if (zh.isNotBlank()) {
                        line(
                            styledLine(prefix, zh, firstColor = accent, secondColor = Ink, secondBold = true),
                            size = 13.5f,
                            gap = if (index == 0) 0f else 7.5f,
                        )
                        if (en.isNotBlank()) {
                            line(en, size = 12.0f, color = BodyInk, gap = 2f)
                        }
                    } else if (en.isNotBlank()) {
                        line(
                            styledLine(prefix, en, firstColor = accent, secondColor = Ink, secondBold = true),
                            size = 13.0f,
                            gap = if (index == 0) 0f else 7.5f,
                        )
                    }
                    sense.example?.let { ex ->
                        if (ex.en.isNotBlank()) {
                            line(highlightTerm(ex.en, title), size = 12.0f, color = BodyInk, gap = 2.5f)
                            if (ex.zh.isNotBlank()) line(ex.zh, size = 11.2f, color = Secondary, gap = 1f)
                        }
                    }
                }
            }
        }

        // 3. Grammar skeleton & Core image (concise study focus for words/phrases)
        val grammar = word?.grammarSkeleton.orEmpty().filter(String::isNotBlank).take(3).joinToString("  ·  ")
            .ifBlank { answer.grammar.trim() }
        val coreImage = word?.let {
            listOf(it.coreImage.zh, it.coreImage.en).filter(String::isNotBlank).joinToString(" — ")
        }.orEmpty().ifBlank { answer.imagery.trim() }
        if (!isSentence && (grammar.isNotBlank() || coreImage.isNotBlank())) {
            height += 8f
            calloutBlock(SoftPaper, accent) {
                if (grammar.isNotBlank()) {
                    line(styledLine("语法骨架  ", grammar, firstColor = accent, secondColor = BodyInk), size = 11.6f)
                }
                if (coreImage.isNotBlank()) {
                    line(
                        styledLine("核心意象  ", coreImage, firstColor = accent, secondColor = BodyInk),
                        size = 11.6f,
                        gap = if (grammar.isNotBlank()) 3.5f else 0f,
                    )
                }
            }
        }

        // 4. Contextual examples (omit completely if empty or already duplicated in Chinese candidates)
        val senseExamples = answer.senses.mapNotNull { it.example?.en?.trim()?.lowercase() }.toSet()
        val extraExamples = answer.examples
            .filter { it.en.isNotBlank() && it.en.trim().lowercase() !in senseExamples }
            .take(2)
        if (extraExamples.isNotEmpty() && !chinese) {
            height += 8f
            val box = PdfBlock(width - 20f).apply {
                line("场景例句", size = 10.5f, color = accent, bold = true)
                extraExamples.forEachIndexed { idx, ex ->
                    line(highlightTerm(ex.en, title), size = 12.2f, color = Ink, gap = if (idx == 0) 3.5f else 5.5f)
                    if (ex.zh.isNotBlank()) line(ex.zh, size = 11.4f, color = Secondary, gap = 1.5f)
                }
            }
            rect(0f, height, width, box.height + 15f, SoftPaper, radius = 6f)
            place(box, 10f, height + 7.5f)
            height += box.height + 15f
        }

        // 5. High-frequency collocations & scene companions (only when non-empty — zero "暂无" clutter!)
        val collocations = word?.collocations.orEmpty()
            .filter { it.phrase.isNotBlank() }
            .take(4)
            .map { if (it.meaningZh.isNotBlank()) "${it.phrase} ${it.meaningZh}" else it.phrase }
        if (collocations.isNotEmpty()) {
            height += 8f
            inlinePillStrip("高频搭配", collocations)
        }
        val companions = answer.sceneCompanions
            .filter { it.en.isNotBlank() }
            .take(5)
            .map { if (it.zh.isNotBlank()) "${it.en} ${it.zh}" else it.en }
        if (companions.isNotEmpty()) {
            height += 7f
            inlinePillStrip("同境表达", companions)
        }

        // 6. User's personal note (exported when present!)
        val personalNote = entry.note?.trim().orEmpty()
        if (personalNote.isNotEmpty()) {
            height += 8f
            calloutBlock(accentSoft, accent) {
                line(styledLine("个人批注  ", personalNote, firstColor = accent, secondColor = Ink), size = 11.8f)
            }
        }
    }

    return PdfBlock(ContentWidth).apply {
        height = inside.height + 26f
        rect(0.4f, 0.4f, width - 0.8f, height - 0.8f, Color.WHITE, radius = 8f, border = Border)
        place(inside, 15f, 13f)
    }
}

private fun PdfBlock.calloutBlock(bgColor: Int, barColor: Int, build: PdfBlock.() -> Unit) {
    val inner = PdfBlock(width - 22f).apply(build)
    if (inner.height <= 0f) return
    val blockHeight = inner.height + 14f
    rect(0f, height, width, blockHeight, bgColor, radius = 5.5f)
    rect(0f, height, 2.8f, blockHeight, barColor, radius = 1.4f)
    place(inner, 12f, height + 7f)
    height += blockHeight
}

private fun PdfBlock.inlinePillStrip(labelText: String, items: List<String>) {
    val prefix = "$labelText  "
    val labelWidth = textWidth(prefix, 11.0f, true) + 3f
    val label = PdfBlock(labelWidth).apply { line(labelText, size = 11.0f, color = Muted, bold = true) }
    val chips = PdfBlock(width - labelWidth).apply { pills(items, size = 10.6f) }
    place(label, 0f, height + 3f)
    place(chips, labelWidth, height)
    height += maxOf(label.height + 3.5f, chips.height)
}

/**
 * Full-width airy candidate rows for Chinese terms so long English phrases and IPA never wrap awkwardly.
 */
private fun PdfBlock.candidateRows(candidates: List<EnglishEquivalent>, colorTheme: PdfColorTheme) {
    val accent = colorTheme.accent
    val accentSoft = colorTheme.accentSoft
    candidates.forEachIndexed { idx, candidate ->
        val tile = PdfBlock(width - 22f).apply {
            val tagPart = candidate.usageLabelZh.takeIf(String::isNotBlank)?.let { "   ·   $it" }.orEmpty()
            line(
                styledLine(candidate.en, tagPart, firstColor = accent, secondColor = Secondary),
                size = 14.5f,
            )
            val ipa = phonetics(candidate.phoneticUs, candidate.phoneticUk)
            if (ipa.isNotBlank()) line(ipa, size = 11.2f, color = Secondary, gap = 2.5f)
            if (candidate.nuanceZh.isNotBlank()) line(candidate.nuanceZh, size = 12.2f, color = Ink, gap = 3.5f)
            candidate.example?.let { ex ->
                if (ex.en.isNotBlank()) {
                    line(highlightTerm(ex.en, candidate.en), size = 11.8f, color = BodyInk, gap = 3.5f)
                    if (ex.zh.isNotBlank()) line(ex.zh, size = 11.0f, color = Secondary, gap = 1f)
                }
            }
        }
        val boxHeight = tile.height + 15f
        rect(0f, height, width, boxHeight, if (idx == 0) accentSoft else SoftPaper, radius = 6f, border = if (idx == 0) null else Border)
        if (idx == 0) rect(0f, height, 2.8f, boxHeight, accent, radius = 1.4f)
        place(tile, 12f, height + 7.5f)
        height += boxHeight + if (idx < candidates.lastIndex) 7f else 0f
    }
}

private fun highlightTerm(sentence: String, term: String): CharSequence {
    val clean = term.trim()
    if (clean.length < 2 || clean.containsHan() || clean.length > 40) return sentence
    val match = Regex("\\b${Regex.escape(clean)}\\w*", RegexOption.IGNORE_CASE).find(sentence) ?: return sentence
    return SpannableString(sentence).apply {
        setSpan(StyleSpan(Typeface.BOLD), match.range.first, match.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(ForegroundColorSpan(Ink), match.range.first, match.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

private fun phonetics(us: String, uk: String): String =
    listOf("US" to us, "UK" to uk).mapNotNull { (label, text) ->
        formatIpa(text).takeIf(String::isNotBlank)?.let { "$label $it" }
    }.joinToString("  ·  ")

private fun styledLine(
    first: String,
    rest: String,
    firstColor: Int,
    secondColor: Int,
    firstSize: Int? = null,
    secondBold: Boolean = false,
): CharSequence = SpannableString(first + rest).apply {
    setSpan(ForegroundColorSpan(firstColor), 0, first.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    setSpan(StyleSpan(Typeface.BOLD), 0, first.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    firstSize?.let { setSpan(android.text.style.AbsoluteSizeSpan(it), 0, first.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    if (rest.isNotEmpty()) {
        setSpan(ForegroundColorSpan(secondColor), first.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (secondBold) {
            setSpan(StyleSpan(Typeface.BOLD), first.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}

private class PdfBlock(val width: Float) {
    var height = 0f
    val operations = mutableListOf<(Canvas) -> Unit>()

    fun line(
        text: CharSequence,
        size: Float = 10f,
        color: Int = Ink,
        bold: Boolean = false,
        right: Boolean = false,
        gap: Float = 0f,
    ) {
        if (text.isBlank()) return
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint(size, color, bold), width.toInt().coerceAtLeast(1))
            .setIncludePad(false)
            .setLineSpacing(0f, 1.38f)
            .setAlignment(if (right) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
            .build()
        val top = height + gap
        operations.add { canvas ->
            canvas.save()
            canvas.translate(0f, top)
            layout.draw(canvas)
            canvas.restore()
        }
        height = top + layout.height
    }

    fun pills(
        labels: List<String>,
        size: Float,
        alignmentRight: Boolean = false,
        firstAccent: Int? = null,
        accentSoft: Int = PillNeutral,
    ) {
        val gap = 5f
        val padding = 13f
        val paddingY = 6f
        val pills = labels.mapIndexed { index, label ->
            val accent = firstAccent.takeIf { index == 0 }
            val pillWidth = minOf(width, ceil(textWidth(label, size, accent != null)) + padding)
            val pill = PdfBlock(pillWidth)
            val text = PdfBlock(pillWidth - padding).apply {
                line(label, size = size, color = accent ?: BodyInk, bold = accent != null)
            }
            pill.height = text.height + paddingY
            val fill = if (accent != null) accentSoft else PillNeutral
            pill.rect(0f, 0f, pillWidth, pill.height, fill, radius = 5f)
            pill.place(text, padding / 2f, paddingY / 2f)
            pill
        }
        val rows = mutableListOf<MutableList<PdfBlock>>()
        var occupied = 0f
        pills.forEach { pill ->
            if (rows.isEmpty() || occupied + gap + pill.width > width) {
                rows.add(mutableListOf())
                occupied = 0f
            }
            val row = rows.last()
            occupied += pill.width + if (row.isEmpty()) 0f else gap
            row.add(pill)
        }
        rows.forEachIndexed { index, row ->
            if (index > 0) height += gap
            val rowWidth = row.sumOf { it.width.toDouble() }.toFloat() + gap * (row.size - 1)
            var x = if (alignmentRight) width - rowWidth else 0f
            row.forEach { pill ->
                place(pill, x, height)
                x += pill.width + gap
            }
            height += row.maxOf { it.height }
        }
    }

    fun rect(x: Float, y: Float, w: Float, h: Float, color: Int, radius: Float = 0f, border: Int? = null) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val outline = border?.let {
            Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = it; style = Paint.Style.STROKE; strokeWidth = 0.65f }
        }
        operations.add { canvas ->
            canvas.drawRoundRect(x, y, x + w, y + h, radius, radius, fill)
            if (outline != null) canvas.drawRoundRect(x, y, x + w, y + h, radius, radius, outline)
        }
    }

    fun place(block: PdfBlock, x: Float, y: Float, scale: Float = 1f) {
        operations.add { block.draw(it, x, y, scale) }
    }

    fun stack(block: PdfBlock, gap: Float, scale: Float = 1f) {
        place(block, (width - block.width * scale) / 2, height, scale)
        height += block.height * scale + gap
    }

    fun draw(canvas: Canvas, x: Float, y: Float, scale: Float = 1f) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(scale, scale)
        operations.forEach { it(canvas) }
        canvas.restore()
    }
}

private fun textPaint(size: Float, color: Int, bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color
    textSize = size
    typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
    fontFeatureSettings = "tnum"
}

private fun textWidth(text: String, size: Float, bold: Boolean) = textPaint(size, Ink, bold).measureText(text)

private fun drawLogo(canvas: Canvas, x: Float, y: Float, size: Float, colorTheme: PdfColorTheme) {
    canvas.save()
    canvas.translate(x, y)
    canvas.scale(size / 44f, size / 44f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = colorTheme.logoBackFill
    canvas.drawRoundRect(9f, 5f, 37f, 38f, 6f, 6f, paint)
    paint.style = Paint.Style.STROKE
    paint.color = colorTheme.accent
    paint.strokeWidth = 2f
    canvas.drawRoundRect(9f, 5f, 37f, 38f, 6f, 6f, paint)
    paint.style = Paint.Style.FILL
    paint.color = Color.WHITE
    canvas.drawRoundRect(5f, 8f, 33f, 40f, 6f, 6f, paint)
    paint.style = Paint.Style.STROKE
    paint.color = Ink
    paint.strokeWidth = 2.2f
    canvas.drawRoundRect(5f, 8f, 33f, 40f, 6f, 6f, paint)
    paint.strokeWidth = 3.2f
    paint.strokeCap = Paint.Cap.ROUND
    paint.strokeJoin = Paint.Join.ROUND
    val monogram = Path().apply { moveTo(13.5f, 16f); lineTo(13.5f, 29.5f); lineTo(23.5f, 29.5f) }
    canvas.drawPath(monogram, paint)
    paint.style = Paint.Style.FILL
    paint.color = colorTheme.accent
    canvas.drawCircle(25.5f, 15.5f, 2.6f, paint)
    canvas.restore()
}
