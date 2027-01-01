package io.github.lovislog.lexi

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

@Serializable
data class EnglishSegment(val text: String, val query: String?, @SerialName("is_phrase") val isPhrase: Boolean)

@Serializable
data class SceneCompanion(
    val en: String,
    val phonetic: String = "",
    val zh: String,
    @SerialName("relation_zh") val relationZh: String = "",
)

@Serializable
data class EnglishEquivalent(
    val en: String,
    @SerialName("phonetic_us") val phoneticUs: String = "",
    @SerialName("phonetic_uk") val phoneticUk: String = "",
    val pos: String = "",
    @SerialName("usage_label_zh") val usageLabelZh: String = "",
    @SerialName("nuance_zh") val nuanceZh: String = "",
    val example: Example? = null,
)

@Serializable
data class WordAnalysis(
    val word: String,
    val syllables: String? = null,
    @SerialName("pos_tags") val posTags: List<String> = emptyList(),
    @SerialName("frequency_level") val frequencyLevel: String = "",
    @SerialName("cefr_level") val cefrLevel: String = "",
    val phonetics: Phonetics = Phonetics("", ""),
    @SerialName("core_image") val coreImage: CoreImage = CoreImage("", ""),
    @SerialName("grammar_skeleton") val grammarSkeleton: List<String> = emptyList(),
    val definitions: List<Sense> = emptyList(),
    val collocations: List<Collocation> = emptyList(),
    @SerialName("context_examples") val contextExamples: List<Example> = emptyList(),
    val synonyms: List<SynonymContrast> = emptyList(),
    @SerialName("etymology_network") val etymologyNetwork: EtymologyNetwork = EtymologyNetwork("", emptyList()),
    @SerialName("chinglish_warnings") val chinglishWarnings: List<ChinglishWarning> = emptyList(),
    @SerialName("review_card_summary") val reviewCardSummary: WordReviewSummary = WordReviewSummary(),
    @SerialName("query_type") val queryType: String? = null,
    @SerialName("tts_text") val ttsText: String = "",
    @SerialName("word_segments") val wordSegments: List<EnglishSegment> = emptyList(),
    @SerialName("context_adaptation_note") val contextAdaptationNote: String? = null,
    @SerialName("scene_companions") val sceneCompanions: List<SceneCompanion> = emptyList(),
    @SerialName("source_zh") val sourceZh: String? = null,
    @SerialName("english_equivalents") val englishEquivalents: List<EnglishEquivalent> = emptyList(),
    @SerialName("sub_type") val chineseSubType: String? = null,
    val lemma: String? = null,
    @SerialName("cultural_note_zh") val culturalNoteZh: String? = null,
) {
    internal fun isValid() = invalidField() == null

    internal fun invalidField(): String? = when {
        word.isBlank() || word.length > 1600 -> "word"
        definitions.isEmpty() || definitions.size > 16 || definitions.any {
            it.zh.isBlank() || it.en.isBlank() || it.zh.length > 1000 || it.en.length > 1000
        } -> "definitions"
        collocations.size > 20 || contextExamples.size > 20 || synonyms.size > 20 ||
            sceneCompanions.size > 20 || chinglishWarnings.size > 20 || englishEquivalents.size > 12 ||
            etymologyNetwork.relatedWords.size > 20 -> "collections"
        else -> null
    }

    internal fun toExplanation() = Explanation(
        intent = LookupIntent.UNDERSTAND,
        kind = when {
            queryType == "word" || queryType == "zh_term" -> ContentKind.WORD
            queryType == null && posTags.any { it.equals("sentence", ignoreCase = true) } -> ContentKind.SENTENCE
            queryType == "phrase" || word.any(Char::isWhitespace) -> ContentKind.PHRASE
            else -> ContentKind.WORD
        },
        answerEn = word,
        meaningZh = definitions.first().zh,
        usageEn = definitions.first().en,
        senses = definitions,
        examples = contextExamples,
        wordAnalysis = this,
    )
}

@Serializable
data class Phonetics(val us: String, val uk: String)

@Serializable
data class CoreImage(val zh: String = "", val en: String = "")

@Serializable
data class Collocation(
    val phrase: String,
    @SerialName("meaning_zh") val meaningZh: String,
    @SerialName("example_en") val exampleEn: String,
    @SerialName("example_zh") val exampleZh: String,
    @SerialName("tts_text") val ttsText: String = "",
    @SerialName("clickable_segments") val clickableSegments: List<EnglishSegment> = emptyList(),
)

@Serializable
data class SynonymContrast(
    val word: String,
    @SerialName("difference_zh") val differenceZh: String,
    @SerialName("contrast_example") val contrastExample: String,
)

@Serializable
data class EtymologyNetwork(
    @SerialName("root_analysis_zh") val rootAnalysisZh: String,
    @SerialName("related_words") val relatedWords: List<RelatedWord>,
)

@Serializable
data class RelatedWord(val word: String, val pos: String, val zh: String)

@Serializable
data class ChinglishWarning(val mistake: String, val correction: String, @SerialName("reason_zh") val reasonZh: String)

@Serializable
data class WordReviewSummary(
    @SerialName("recognition_front_example_en") val recognitionFrontExampleEn: String = "",
    @SerialName("recognition_front_example_zh") val recognitionFrontExampleZh: String = "",
    @SerialName("expression_cloze_en") val expressionClozeEn: String = "",
    @SerialName("back_quick_tip_zh") val backQuickTipZh: String = "",
    @SerialName("recognition_example_segments") val recognitionExampleSegments: List<EnglishSegment> = emptyList(),
    @SerialName("expression_front_prompt_zh") val expressionFrontPromptZh: String = "",
    @SerialName("expression_cloze_answer_en") val expressionClozeAnswerEn: String = "",
) {
    internal fun hasAlignedCloze(): Boolean {
        val pieces = expressionClozeEn.split("___")
        return pieces.size == 2 &&
            expressionClozeAnswerEn.startsWith(pieces.first()) &&
            expressionClozeAnswerEn.endsWith(pieces.last()) &&
            expressionClozeAnswerEn.length > pieces.first().length + pieces.last().length
    }
}

@Serializable
data class TranslationAnalysis(
    @SerialName("source_zh") val sourceZh: String,
    @SerialName("scene_tags") val sceneTags: List<String> = emptyList(),
    @SerialName("primary_translation") val primaryTranslation: PrimaryTranslation,
    @SerialName("alternative_translations") val alternativeTranslations: List<TranslationVariant> = emptyList(),
    @SerialName("sentence_skeletons") val sentenceSkeletons: List<SentenceSkeleton> = emptyList(),
    @SerialName("key_chunks") val keyChunks: List<KeyChunk> = emptyList(),
    @SerialName("chinglish_pitfall") val chinglishPitfall: TranslationPitfall = TranslationPitfall("", ""),
    @SerialName("review_card") val reviewCard: TranslationReviewSummary,
    @SerialName("query_type") val queryType: String? = null,
    @SerialName("context_adaptation_note") val contextAdaptationNote: String? = null,
    @SerialName("scene_companions") val sceneCompanions: List<SceneCompanion> = emptyList(),
    @SerialName("usage_note_en") val usageNoteEn: String = "",
    @SerialName("context_examples") val contextExamples: List<Example> = emptyList(),
) {
    internal fun isValid() = sourceZh.isNotBlank() && sourceZh.length <= 1600 &&
        primaryTranslation.en.isNotBlank() && primaryTranslation.en.length <= 1600 &&
        alternativeTranslations.size <= 16 && sentenceSkeletons.size <= 16 &&
        keyChunks.size <= 20 && contextExamples.size <= 20 && sceneCompanions.size <= 20

    internal fun toExplanation() = Explanation(
        intent = LookupIntent.EXPRESS,
        kind = ContentKind.SENTENCE,
        answerEn = primaryTranslation.en,
        meaningZh = sourceZh,
        usageEn = primaryTranslation.explanationZh,
        examples = contextExamples,
        alternatives = alternativeTranslations.map { Alternative(it.tone, it.en) },
        translation = this,
    )
}

@Serializable
data class PrimaryTranslation(
    val en: String,
    val tone: String = "",
    @SerialName("explanation_zh") val explanationZh: String = "",
    @SerialName("tts_text") val ttsText: String = "",
    @SerialName("clickable_segments") val clickableSegments: List<EnglishSegment> = emptyList(),
)

@Serializable
data class TranslationVariant(
    val tone: String,
    val en: String,
    @SerialName("note_zh") val noteZh: String,
    @SerialName("tts_text") val ttsText: String = "",
    @SerialName("clickable_segments") val clickableSegments: List<EnglishSegment> = emptyList(),
)

@Serializable
data class SentenceSkeleton(val pattern: String, @SerialName("meaning_zh") val meaningZh: String)

@Serializable
data class KeyChunk(
    val chunk: String,
    @SerialName("meaning_zh") val meaningZh: String,
    @SerialName("usage_note_zh") val usageNoteZh: String,
)

@Serializable
data class TranslationPitfall(
    @SerialName("bad_translation") val badTranslation: String,
    @SerialName("reason_zh") val reasonZh: String,
)

@Serializable
data class TranslationReviewSummary(
    @SerialName("front_prompt_zh") val frontPromptZh: String,
    @SerialName("front_hints") val frontHints: List<String>,
    @SerialName("back_key_takeaway_zh") val backKeyTakeawayZh: String,
    @SerialName("back_answer_en") val backAnswerEn: String = "",
    @SerialName("back_answer_tts_text") val backAnswerTtsText: String = "",
    @SerialName("back_answer_segments") val backAnswerSegments: List<EnglishSegment> = emptyList(),
)

@Serializable
data class EnglishSentenceAnalysis(
    @SerialName("query_type") val queryType: String,
    @SerialName("source_en") val sourceEn: String,
    @SerialName("tts_text") val ttsText: String = "",
    @SerialName("source_segments") val sourceSegments: List<EnglishSegment> = emptyList(),
    @SerialName("context_adaptation_note") val contextAdaptationNote: String? = null,
    @SerialName("natural_translation_zh") val naturalTranslationZh: String,
    @SerialName("tone_and_scene") val toneAndScene: String = "",
    @SerialName("grammar_breakdown_zh") val grammarBreakdownZh: String = "",
    @SerialName("sentence_skeletons") val sentenceSkeletons: List<SentenceSkeleton> = emptyList(),
    @SerialName("key_chunks") val keyChunks: List<EnglishSentenceChunk> = emptyList(),
    @SerialName("review_card") val reviewCard: EnglishSentenceReview,
    @SerialName("scene_companions") val sceneCompanions: List<SceneCompanion> = emptyList(),
    @SerialName("usage_note_en") val usageNoteEn: String = "",
    @SerialName("context_examples") val contextExamples: List<Example> = emptyList(),
    val typos: List<SentenceTypo> = emptyList(),
) {
    internal fun isValid() = sourceEn.isNotBlank() && sourceEn.length <= 1600 &&
        naturalTranslationZh.isNotBlank() && naturalTranslationZh.length <= 1600 &&
        sentenceSkeletons.size <= 16 && keyChunks.size <= 20 &&
        contextExamples.size <= 20 && sceneCompanions.size <= 20 && typos.size <= 16

    internal fun toExplanation() = Explanation(
        LookupIntent.UNDERSTAND, ContentKind.SENTENCE, sourceEn, naturalTranslationZh, grammarBreakdownZh,
        examples = contextExamples, englishSentence = this,
    )
}

@Serializable
data class SentenceTypo(val original: String, val suggestion: String, val reason: String = "")

@Serializable
data class EnglishSentenceChunk(
    val chunk: String,
    @SerialName("in_sentence") val inSentence: String,
    @SerialName("meaning_zh") val meaningZh: String,
    @SerialName("usage_note_zh") val usageNoteZh: String,
)

@Serializable
data class EnglishSentenceReview(
    @SerialName("recognition_front_en") val recognitionFrontEn: String,
    @SerialName("recognition_back_zh") val recognitionBackZh: String,
    @SerialName("expression_front_zh") val expressionFrontZh: String,
    @SerialName("expression_front_hints") val expressionFrontHints: List<String>,
    @SerialName("expression_back_en") val expressionBackEn: String,
    @SerialName("back_key_takeaway_zh") val backKeyTakeawayZh: String,
)

internal fun List<EnglishSegment>.recreate(text: String) = text.isNotBlank() &&
    joinToString("") { it.text } == text && all {
        it.text.isNotEmpty() && if (it.query == null) !it.isPhrase
        else it.text.isNotBlank() && LookupInput(it.query, text).isValid()
    }

private val Han = Regex("\\p{sc=Han}")
internal fun String.containsHan() = Han.containsMatchIn(this)
private val Latin = Regex("\\p{sc=Latin}")
private val EnglishSubject = Regex(
    "^(?:I|you|he|she|it|we|they|there|this|that)(?:['’](?:m|re|s|ve|d|ll))?\\s",
    RegexOption.IGNORE_CASE,
)
private val EnglishWords = Regex("\\s+")
private val ClauseStarter = Regex(
    """(?:who|what|where|when|why|how|which|whose|if|unless|because|although|while|please|let's|let’s|(?:do|does|did|is|are|was|were|have|has|had|can|could|may|might|will|would|should|must)(?:n['’]t)?)""",
    RegexOption.IGNORE_CASE,
)
private val PhraseWord = Regex("""[a-zA-Z]+(?:[-'’][a-zA-Z]+)*""")
private val ChineseClause = Regex("^(?:我[们想要会能该在把被没不已今天]?|你[们想要会能在没不]?|他[们想要会能在没不]?|她[们想要会能在没不]?|请|如何|怎么|能否|可以|今天|昨天|明天).{2,}")

internal enum class LookupFormat { WORD, TRANSLATION, ENGLISH_SENTENCE, MIXED }

internal val LookupInput.format: LookupFormat
    get() {
        val han = Han.containsMatchIn(text)
        val latin = Latin.containsMatchIn(text)
        if (han && latin) return LookupFormat.MIXED
        if (han) {
            return when {
                text.isKnownChineseExpression() -> LookupFormat.WORD
                text.any { it in "。！？!?" } || ChineseClause.containsMatchIn(text) -> LookupFormat.TRANSLATION
                text.any { it in "；，、;" } -> LookupFormat.MIXED
                text.count { Han.matches(it.toString()) } <= 4 -> LookupFormat.WORD
                else -> LookupFormat.MIXED
            }
        }
        val words = text.trim().split(EnglishWords)
        return when {
            words.size == 1 -> LookupFormat.WORD
            text.last() in ".!?" || EnglishSubject.containsMatchIn(text) -> LookupFormat.ENGLISH_SENTENCE
            words.size in 2..3 && words.all(PhraseWord::matches) &&
                words.none(ClauseStarter::matches) -> LookupFormat.WORD
            else -> LookupFormat.MIXED
        }
    }

@Serializable
internal data class AnalysisRequest(val query: String, @SerialName("user_context") val userContext: String?)

internal fun LookupInput.decodeAnalysis(json: String): Explanation =
    decodeAnalysis(lexiJson.parseToJsonElement(json) as? JsonObject ?: throw invalidAnalysis())

internal fun LookupInput.decodeAnalysis(
    payload: JsonObject,
    expectedFormat: LookupFormat = format,
    exactSource: Boolean = expectedFormat != LookupFormat.MIXED ||
        !(Han.containsMatchIn(text) && Latin.containsMatchIn(text)),
): Explanation {
    if (payload.text("error") == "no_match") throw LookupFailure(
        "没有找到这个词或表达。可以检查拼写，或补充出现它的上下文再试。",
        "No match found for this expression. Check the spelling or try adding context.",
    )
    val type = (payload["query_type"] as? JsonPrimitive)?.content ?: throw AnalysisFormatFailure("query_type")
    val schema = lookupSchemas[type] ?: throw AnalysisFormatFailure("query_type")
    val actualFormat = when (type) {
        "zh_sentence" -> LookupFormat.TRANSLATION
        "en_sentence" -> LookupFormat.ENGLISH_SENTENCE
        else -> LookupFormat.WORD
    }
    val incompatibleFormat = expectedFormat != LookupFormat.MIXED && expectedFormat != actualFormat
    val sourceIsChinese = type == "zh_term" || type == "zh_sentence"
    val wrongLanguage = exactSource && sourceIsChinese != text.containsHan()
    if (incompatibleFormat || wrongLanguage) throw AnalysisFormatFailure("query_type")
    val data = payload.compatibleFields(schema).toMutableMap()
    val analysis = when (actualFormat) {
        LookupFormat.WORD -> decodeWord(payload, schema, data, type).toExplanation()
        LookupFormat.TRANSLATION -> decodeChineseSentence(payload, schema, data).toExplanation()
        LookupFormat.ENGLISH_SENTENCE -> decodeEnglishSentence(payload, schema, data).toExplanation()
        LookupFormat.MIXED -> error("A response must use a single schema.")
    }
    val source = analysis.englishSentence?.sourceEn ?: analysis.translation?.sourceZh ?: analysis.wordAnalysis?.sourceZh
    if (exactSource && source != null && source != text) {
        throw AnalysisFormatFailure(if (sourceIsChinese) "source_zh" else "source_en")
    }
    return analysis.copy(analysisPayload = payload, analysisSchemaVersion = LookupSchemaVersion)
}

private fun LookupInput.decodeWord(
    payload: JsonObject, schema: JsonObject, data: MutableMap<String, JsonElement>, type: String,
): WordAnalysis {
    val chinese = type == "zh_term"
    val rawWord = payload.text("word").trim()
    val fallbackCandidateEn = ((payload["english_equivalents"] as? JsonArray)
        ?.firstOrNull() as? JsonObject)?.text("en")?.trim().orEmpty()
    val word = rawWord.ifBlank { if (chinese) fallbackCandidateEn else "" }
    if (word.isBlank() || word.length > 1600) throw AnalysisFormatFailure("word")
    data["word"] = JsonPrimitive(word)

    // Keep valid senses even when one optional example was returned in the wrong shape.
    if ("definitions" !in data && payload["definitions"] is JsonArray) {
        val shape = schema.getValue("definitions") as JsonArray
        val exampleShape = (shape.single() as JsonObject).getValue("example")
        val repaired = JsonArray((payload.getValue("definitions") as JsonArray).map { item ->
            val example = (item as? JsonObject)?.get("example")
            if (example != null && example.schemaIssue(exampleShape, "example") != null) JsonObject(item - "example")
            else item
        })
        if (repaired.schemaIssue(shape, "definitions") == null) data["definitions"] = repaired
    }
    val definitions = data["definitions"] as? JsonArray
    if (!chinese && definitions.isNullOrEmpty()) throw AnalysisFormatFailure("definitions")
    val review = payload.optionalObject("review_card_summary", schema)
    data["review_card_summary"] = review
    val raw = lexiJson.decodeFromJsonElement<WordAnalysis>(JsonObject(data))
    val explicitLemma = raw.lemma?.trim()?.takeIf { !chinese && it.isNotBlank() && it.length <= 160 && !it.containsHan() }
    val candidates = raw.englishEquivalents.filter { it.en.isEnglishExpression() }
        .distinctBy { it.en.lowercase() }.take(3).map { it.copy(example = it.example?.usableExample()) }
    val equivalents = if (chinese) candidates.ifEmpty {
        listOf(EnglishEquivalent(word, raw.phonetics.us, raw.phonetics.uk, raw.posTags.firstOrNull().orEmpty()))
    } else emptyList()
    val head = equivalents.firstOrNull()?.en ?: word
    if (!head.isEnglishExpression()) throw AnalysisFormatFailure(if (chinese) "english_equivalents" else "word")
    val sourceZh = if (chinese) raw.sourceZh?.takeIf(String::isNotBlank) ?: text else null
    val synthesizedSenses = if (chinese && raw.definitions.isEmpty()) {
        equivalents.map { eq ->
            Sense(
                pos = eq.pos,
                en = eq.en,
                zh = eq.nuanceZh.ifBlank { sourceZh ?: text },
                example = eq.example,
            )
        }
    } else {
        raw.definitions.map { it.copy(example = it.example?.usableExample()) }
    }
    val validatedRaw = raw.copy(word = head, definitions = synthesizedSenses)
    validatedRaw.invalidField()?.let { throw AnalysisFormatFailure(it) }
    if (validatedRaw.definitions.any { !it.en.isEnglishExpression() }) throw AnalysisFormatFailure("definitions.en")
    val lemma = explicitLemma ?: head.takeIf { !chinese && it.length <= 160 }
    val examples = raw.contextExamples.mapNotNull(Example::usableExample)
    val senses = validatedRaw.definitions
    val targets = listOfNotNull(head, explicitLemma).distinct().joinToString("|") { Regex.escape(it) }
    val clozePattern = Regex("(?<![\\p{L}\\p{N}])(?:$targets)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    val reviewExamples = examples + listOfNotNull(equivalents.firstOrNull()?.example) + senses.mapNotNull(Sense::example)
    val firstExample = reviewExamples.firstOrNull { clozePattern.containsMatchIn(it.en) } ?: reviewExamples.firstOrNull()
    val reviewSense = senses.firstOrNull { firstExample != null && it.example == firstExample } ?: senses.first()
    val card = raw.reviewCardSummary
    val hasRecognitionExample = card.recognitionFrontExampleEn.isNotBlank() && card.recognitionFrontExampleZh.isNotBlank()
    val recognitionEn = if (hasRecognitionExample) card.recognitionFrontExampleEn else firstExample?.en.orEmpty()
    val recognitionZh = if (hasRecognitionExample) card.recognitionFrontExampleZh else firstExample?.zh.orEmpty()
    val recognitionSegments = if (hasRecognitionExample) card.recognitionExampleSegments.alignedWith(recognitionEn)
        else firstExample?.clickableSegments.orEmpty()
    val clozeMatch = clozePattern.find(recognitionEn)
    val hasCloze = card.hasAlignedCloze()
    return raw.copy(
        word = head, ttsText = if (head == word) raw.ttsText.ifBlank { head } else head,
        wordSegments = raw.wordSegments.alignedWith(head),
        definitions = senses,
        contextExamples = examples,
        lemma = lemma,
        culturalNoteZh = raw.culturalNoteZh?.trim()?.takeIf { it.isNotBlank() && it.length <= 600 },
        collocations = raw.collocations.filter { it.phrase.isEnglishExpression() }.map {
            it.copy(ttsText = it.ttsText.ifBlank { it.exampleEn }, clickableSegments = it.clickableSegments.alignedWith(it.exampleEn))
        },
        synonyms = raw.synonyms.filter { it.word.isEnglishExpression() },
        etymologyNetwork = raw.etymologyNetwork.copy(
            relatedWords = raw.etymologyNetwork.relatedWords.filter { it.word.isEnglishExpression() },
        ),
        sourceZh = sourceZh,
        englishEquivalents = equivalents,
        chineseSubType = raw.chineseSubType?.takeIf { chinese && it in setOf("zh_vocab", "zh_idiom") },
        sceneCompanions = raw.sceneCompanions.usable(),
        contextAdaptationNote = usableContext(raw.contextAdaptationNote),
        reviewCardSummary = card.copy(
            recognitionFrontExampleEn = recognitionEn, recognitionFrontExampleZh = recognitionZh,
            recognitionExampleSegments = recognitionSegments,
            expressionFrontPromptZh = card.expressionFrontPromptZh.ifBlank { if (chinese) text else reviewSense.zh },
            expressionClozeEn = if (hasCloze) card.expressionClozeEn
                else clozeMatch?.let { recognitionEn.replaceRange(it.range, "___") }.orEmpty(),
            expressionClozeAnswerEn = if (hasCloze) card.expressionClozeAnswerEn
                else recognitionEn.takeIf { clozeMatch != null }.orEmpty(),
            backQuickTipZh = card.backQuickTipZh.ifBlank {
                equivalents.firstOrNull()?.nuanceZh.orEmpty().ifBlank {
                    raw.chinglishWarnings.firstOrNull()?.reasonZh.orEmpty().ifBlank { reviewSense.zh }
                }
            },
        ),
    )
}

private fun String.isEnglishExpression() = Latin.containsMatchIn(this) && !containsHan() && LookupInput(this).isValid()

private fun Example.usableExample(): Example? =
    takeIf { en.isEnglishExpression() && zh.isNotBlank() && en.length <= 500 && zh.length <= 500 }?.copy(
        ttsText = ttsText.ifBlank { en }, clickableSegments = clickableSegments.alignedWith(en),
    )

private fun LookupInput.decodeChineseSentence(
    payload: JsonObject, schema: JsonObject, data: MutableMap<String, JsonElement>,
): TranslationAnalysis {
    val source = payload.requiredText("source_zh")
    val primary = payload["primary_translation"] as? JsonObject ?: throw AnalysisFormatFailure("primary_translation.en")
    val english = primary.requiredText("en", "primary_translation.en")
    val draft = lexiJson.decodeFromJsonElement<PrimaryTranslation>(payload.optionalObject("primary_translation", schema))
    val translation = draft.copy(
        ttsText = draft.ttsText.ifBlank { english },
        clickableSegments = draft.clickableSegments.alignedWith(english),
    )
    val review = payload.optionalObject("review_card", schema)
    val chunks = data.reviewChunks()
    val card = TranslationReviewSummary(
        source, review.hints("front_hints").ifEmpty { chunks.reviewHints(english) },
        review.text("back_key_takeaway_zh").ifBlank { draft.explanationZh }.ifBlank { chunks.reviewTip() },
        english, translation.ttsText, translation.clickableSegments,
    )
    data["primary_translation"] = lexiJson.encodeToJsonElement(translation)
    data["review_card"] = lexiJson.encodeToJsonElement(card)
    val raw = lexiJson.decodeFromJsonElement<TranslationAnalysis>(JsonObject(data))
    return raw.copy(
        sceneCompanions = raw.sceneCompanions.usable(),
        contextAdaptationNote = usableContext(raw.contextAdaptationNote),
        alternativeTranslations = raw.alternativeTranslations.map {
            it.copy(ttsText = it.ttsText.ifBlank { it.en }, clickableSegments = it.clickableSegments.alignedWith(it.en))
        },
    )
}

private fun LookupInput.decodeEnglishSentence(
    payload: JsonObject, schema: JsonObject, data: MutableMap<String, JsonElement>,
): EnglishSentenceAnalysis {
    val source = payload.requiredText("source_en")
    val translation = payload.requiredText("natural_translation_zh")
    val review = payload.optionalObject("review_card", schema)
    val chunks = data.reviewChunks()
    data["review_card"] = lexiJson.encodeToJsonElement(
        EnglishSentenceReview(
            source, translation, translation, review.hints("expression_front_hints").ifEmpty { chunks.reviewHints(source) }, source,
            review.text("back_key_takeaway_zh").ifBlank { payload.text("grammar_breakdown_zh") }.ifBlank { chunks.reviewTip() },
        ),
    )
    data.remove("typos")
    val raw = lexiJson.decodeFromJsonElement<EnglishSentenceAnalysis>(JsonObject(data))
    return raw.copy(
        ttsText = raw.ttsText.ifBlank { source },
        sourceSegments = raw.sourceSegments.alignedWith(source),
        sceneCompanions = raw.sceneCompanions.usable(),
        contextAdaptationNote = usableContext(raw.contextAdaptationNote),
        typos = payload.sentenceTypos(source),
    )
}

private fun Map<String, JsonElement>.reviewChunks() =
    (get("key_chunks") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

private fun List<JsonObject>.reviewHints(answer: String) = map { it.text("chunk").trim() }
    .filter { it.isNotBlank() && !it.equals(answer.trimEnd('.', '?', '!'), ignoreCase = true) }
    .distinct().take(3)

private fun List<JsonObject>.reviewTip() =
    firstNotNullOfOrNull { it.text("usage_note_zh").takeIf(String::isNotBlank) }.orEmpty()

private val SpellingToken = Regex("[a-zA-Z]+(?:['’\u002d][a-zA-Z]+)*")

private fun JsonObject.sentenceTypos(source: String): List<SentenceTypo> {
    val tokens = SpellingToken.findAll(source).map { it.value.searchKey() }.toSet()
    return (get("typos") as? JsonArray).orEmpty().asSequence().mapNotNull { item ->
        val typo = item as? JsonObject ?: return@mapNotNull null
        val original = typo.text("original").trim()
        val suggestion = typo.text("suggestion").trim()
        val key = original.searchKey()
        if (key !in tokens || key in ProtectedColloquialisms || key == suggestion.searchKey() ||
            original.length > 60 || suggestion.isBlank() || suggestion.length > 60 ||
            !suggestion.split(' ').all { SpellingToken.matches(it) }) return@mapNotNull null
        SentenceTypo(original, suggestion, typo.text("reason").trim().take(120))
    }.distinctBy { it.original.searchKey() }.take(8).toList()
}

private fun JsonObject.text(field: String) =
    (get(field) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

private fun JsonObject.requiredText(field: String, label: String = field) =
    text(field).takeIf { it.isNotBlank() && it.length <= 1600 } ?: throw AnalysisFormatFailure(label)

private fun JsonObject.hints(field: String) = (get(field) as? JsonArray).orEmpty()
    .mapNotNull { (it as? JsonPrimitive)?.takeIf { value -> value.isString && value.content.isNotBlank() }?.content }

private fun JsonObject.compatibleFields(schema: JsonObject): Map<String, JsonElement> =
    filter { (key, value) -> schema[key]?.let { value.schemaIssue(it, key) == null } == true }

private fun JsonObject.optionalObject(key: String, schema: JsonObject): JsonObject =
    JsonObject((get(key) as? JsonObject)?.compatibleFields(schema.getValue(key) as JsonObject).orEmpty())

private fun List<EnglishSegment>.alignedWith(text: String) = takeIf { it.recreate(text) }.orEmpty()

private fun List<SceneCompanion>.usable() = filter { LookupInput(it.en).isValid() && it.zh.isNotBlank() }

private fun LookupInput.usableContext(note: String?) = note?.takeIf { context.isNotBlank() && it.isNotBlank() }

private val OptionalJsonFields = setOf(
    "phonetic_us", "phonetic_uk", "pos", "usage_label_zh", "nuance_zh", "scene", "contrast_example", "tone",
)

private fun JsonElement.schemaIssue(schema: JsonElement, path: String): String? {
    val label = path.ifEmpty { "JSON" }
    return when (schema) {
        is JsonObject -> {
            if (this !is JsonObject) return label
            val issue = schema.entries.firstNotNullOfOrNull { (key, shape) ->
                val field = if (path.isEmpty()) key else "$path.$key"
                val value = get(key)
                when {
                    (key == "example" || key in OptionalJsonFields) && (value == null || value == JsonNull) -> null
                    value == null && generatedByApp(key) -> null
                    value == null -> field
                    else -> value.schemaIssue(shape, field)
                }
            }
            issue
        }
        is JsonArray -> {
            if (this !is JsonArray) return label
            withIndex().firstNotNullOfOrNull { (index, item) ->
                item.schemaIssue(schema.single(), "$path[$index]")
            }
        }
        is JsonPrimitive -> {
            val valid = when (schema.content) {
                "string" -> this is JsonPrimitive && isString
                "string | null" -> this == JsonNull || this is JsonPrimitive && isString
                "boolean" -> this is JsonPrimitive && !isString && booleanOrNull != null
                else -> this is JsonPrimitive && isString && content in schema.content.split(" | ")
            }
            label.takeUnless { valid }
        }
    }
}


@Serializable
private data class VisionAnalysis(
    @SerialName("extracted_text") val extractedText: String,
    @SerialName("detected_type") val detectedType: String,
    val payload: JsonObject,
)

internal fun decodeVisionAnalysis(json: String, context: String): LookupResult {
    val root = lexiJson.parseToJsonElement(json) as? JsonObject ?: throw invalidAnalysis()
    if (root["error"] == JsonPrimitive("unreadable")) {
        throw LookupFailure("未识别到清晰文字，请重新框选", "No clear text found. Adjust the selection and try again.")
    }
    if (root.keys != setOf("extracted_text", "detected_type", "payload")) throw invalidAnalysis()
    val vision = lexiJson.decodeFromJsonElement<VisionAnalysis>(root)
    val format = when (vision.detectedType) {
        "word_or_phrase" -> LookupFormat.WORD
        "zh_sentence" -> LookupFormat.TRANSLATION
        "en_sentence" -> LookupFormat.ENGLISH_SENTENCE
        else -> throw invalidAnalysis()
    }
    val extracted = LookupInput(vision.extractedText, context).normalized()
    if (!extracted.isValid()) throw invalidAnalysis()
    val explanation = extracted.decodeAnalysis(vision.payload, format)
    return LookupResult(extracted, explanation)
}

internal data class StreamingPreview(
    val query: String,
    val thinking: Boolean = false,
    val headword: String = "",
    val lemma: String = "",
    val syllables: String = "",
    val ipaUs: String = "",
    val ipaUk: String = "",
    val posTags: List<String> = emptyList(),
    val frequency: String = "",
    val cefr: String = "",
    val contextNote: String = "",
    val translationEn: String = "",
    val translationTone: String = "",
    val translationNoteZh: String = "",
    val naturalTranslationZh: String = "",
    val coreImageZh: String = "",
    val definitions: List<Sense> = emptyList(),
    val equivalents: List<String> = emptyList(),
    val charsReceived: Int = 0,
    val queryType: String = "",
    val localGloss: String = "",
    val coreImageEn: String = "",
    val grammarSkeleton: List<String> = emptyList(),
    val toneAndScene: String = "",
    val equivalentCards: List<EnglishEquivalent> = emptyList(),
    val examples: List<Example> = emptyList(),
    val culturalNoteZh: String = "",
    val sceneCompanions: List<SceneCompanion> = emptyList(),
    val collocations: List<Collocation> = emptyList(),
    val synonyms: List<SynonymContrast> = emptyList(),
    val etymologyRoot: String = "",
    val relatedWords: List<RelatedWord> = emptyList(),
    val chinglishWarnings: List<ChinglishWarning> = emptyList(),
    val chineseSubType: String = "",
    val grammarBreakdownZh: String = "",
) {
    val hasCoreContent: Boolean
        get() = when (queryType) {
            "zh_term" -> equivalentCards.isNotEmpty() || equivalents.isNotEmpty()
            "zh_sentence" -> translationEn.isNotBlank()
            "en_sentence" -> naturalTranslationZh.isNotBlank()
            else -> headword.isNotBlank() && definitions.isNotEmpty()
        }

    val hasContent: Boolean
        get() = headword.isNotBlank() || translationEn.isNotBlank() ||
            naturalTranslationZh.isNotBlank() || definitions.isNotEmpty() || equivalents.isNotEmpty() ||
            localGloss.isNotBlank() || equivalentCards.isNotEmpty()
}

// Keep the last safe cut before a dangling comma, key, colon or scalar. A string value
// can be shown immediately, but a key only becomes safe once its value has started.
internal fun parsePartialJsonObject(raw: String): JsonObject? {
    val start = raw.indexOf('{')
    if (start < 0) return null
    val prefix = raw.substring(0, start).trim()
    if (prefix.isNotEmpty() && prefix != "```" && !prefix.equals("```json", ignoreCase = true)) return null

    val closers = ArrayDeque<Char>()
    var index = start
    var safeEnd = start
    var closeString = false
    var afterColon = false
    scan@ while (index < raw.length) {
        when (val ch = raw[index++]) {
            '{', '[' -> {
                if (closers.size >= 64) return null
                closers.addLast(if (ch == '{') '}' else ']')
                safeEnd = index
                afterColon = false
            }
            '}', ']' -> {
                if (closers.removeLastOrNull() != ch) return null
                safeEnd = index
                if (closers.isEmpty()) break
            }
            ':' -> afterColon = true
            ',', ' ', '\t', '\n', '\r' -> Unit
            '"' -> {
                val value = afterColon || closers.last() == ']'
                afterColon = false
                while (true) {
                    if (value) {
                        safeEnd = index
                        closeString = true
                    }
                    if (index == raw.length) break@scan
                    when (raw[index++]) {
                        '"' -> {
                            if (value) safeEnd = index
                            closeString = false
                            break
                        }
                        '\\' -> {
                            if (index == raw.length) break@scan
                            if (raw[index++] == 'u') {
                                if (raw.length - index < 4) break@scan
                                index += 4
                            }
                        }
                    }
                }
            }
            else -> {
                val from = index - 1
                while (index < raw.length && raw[index] !in ",}] \t\r\n") index++
                val token = raw.substring(from, index)
                if (token == "null" || token == "true" || token == "false" ||
                    token.last().isDigit() && token.toDoubleOrNull() != null) {
                    safeEnd = index
                } else break
                afterColon = false
            }
        }
    }
    val json = buildString {
        append(raw, start, safeEnd)
        if (closeString) append('"')
        while (closers.isNotEmpty()) append(closers.removeLast())
    }
    return try {
        lexiJson.parseToJsonElement(json) as? JsonObject
    } catch (_: SerializationException) {
        null
    }
}

private fun JsonObject.previewExample(): Example? {
    val en = text("en")
    val zh = text("zh")
    if (en.isBlank() || zh.isBlank()) return null
    return Example(en, zh, text("scene"), text("tts_text"))
}

internal fun extractStreamingPreview(raw: String, query: String, thinking: Boolean): StreamingPreview {
    val root = parsePartialJsonObject(raw) ?: return StreamingPreview(query, thinking, charsReceived = raw.length)
    fun objects(key: String) = (root[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    val type = root.text("query_type").takeIf { it in lookupSchemas }.orEmpty()
    // Some providers emit the discriminator last. Never display the English candidate as a Chinese lemma.
    val chineseTerm = type == "zh_term" ||
        (type.isEmpty() && query.containsHan() && ("word" in root || "english_equivalents" in root))
    val resolvedType = when {
        type.isNotEmpty() -> type
        chineseTerm -> "zh_term"
        "primary_translation" in root -> "zh_sentence"
        "natural_translation_zh" in root -> "en_sentence"
        else -> ""
    }
    val sourceZh = root.text("source_zh")
    val headword = when {
        chineseTerm -> sourceZh.ifBlank { query }
        type == "zh_sentence" -> sourceZh
        type == "en_sentence" -> root.text("source_en")
        else -> root.text("word").ifBlank { root.text("source_en") }.ifBlank { sourceZh }
    }
    val phonetics = root["phonetics"] as? JsonObject
    val primary = root["primary_translation"] as? JsonObject
    val image = root["core_image"] as? JsonObject
    val cards = objects("english_equivalents").mapNotNull { item ->
        val en = item.text("en").trim()
        if (en.isBlank() || en.containsHan()) return@mapNotNull null
        EnglishEquivalent(
            en, item.text("phonetic_us"), item.text("phonetic_uk"), item.text("pos"),
            item.text("usage_label_zh"), item.text("nuance_zh"), (item["example"] as? JsonObject)?.previewExample(),
        )
    }.distinctBy { it.en.lowercase() }.take(3)
    val etymology = root["etymology_network"] as? JsonObject
    val related = (etymology?.get("related_words") as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        .mapNotNull { item ->
            val w = item.text("word").trim()
            val zh = item.text("zh").trim()
            if (w.isBlank()) null else RelatedWord(w, item.text("pos").trim(), zh)
        }.take(6)
    val companions = objects("scene_companions").mapNotNull { item ->
        val en = item.text("en").trim()
        val zh = item.text("zh").trim()
        if (en.isBlank() || zh.isBlank()) null else SceneCompanion(en = en, zh = zh)
    }.take(6)
    val collocations = objects("collocations").mapNotNull { item ->
        val phrase = item.text("phrase").trim()
        val meaning = item.text("meaning_zh").trim()
        if (phrase.isBlank() || meaning.isBlank()) null
        else Collocation(phrase, meaning, item.text("example_en").trim(), item.text("example_zh").trim())
    }.take(6)
    val synonyms = objects("synonyms").mapNotNull { item ->
        val w = item.text("word").trim()
        val diff = item.text("difference_zh").trim()
        if (w.isBlank() || diff.isBlank()) null
        else SynonymContrast(w, diff, item.text("contrast_example").trim())
    }.take(6)
    val warnings = objects("chinglish_warnings").mapNotNull { item ->
        val mistake = item.text("mistake").trim()
        val correction = item.text("correction").trim()
        if (mistake.isBlank() || correction.isBlank()) null
        else ChinglishWarning(mistake, correction, item.text("reason_zh").trim())
    }.take(4)
    return StreamingPreview(
        query = query,
        thinking = thinking && root.isEmpty(),
        queryType = resolvedType,
        headword = headword,
        lemma = root.text("lemma").takeIf {
            !chineseTerm && !query.containsHan() && it != headword && !it.containsHan()
        }.orEmpty(),
        syllables = root.text("syllables"),
        ipaUs = formatIpa(phonetics?.text("us").orEmpty()),
        ipaUk = formatIpa(phonetics?.text("uk").orEmpty()),
        posTags = root.hints("pos_tags").take(4),
        frequency = root.text("frequency_level"),
        cefr = root.text("cefr_level"),
        contextNote = root.text("context_adaptation_note"),
        translationEn = primary?.text("en").orEmpty(),
        translationTone = primary?.text("tone").orEmpty(),
        translationNoteZh = primary?.text("explanation_zh").orEmpty(),
        naturalTranslationZh = root.text("natural_translation_zh"),
        toneAndScene = root.text("tone_and_scene"),
        coreImageZh = image?.text("zh").orEmpty(),
        coreImageEn = image?.text("en").orEmpty(),
        grammarSkeleton = root.hints("grammar_skeleton"),
        definitions = objects("definitions").mapNotNull { item ->
            val en = item.text("en")
            val zh = item.text("zh")
            // Emit as soon as Chinese core meaning streams in (new prompt outputs zh before en for ~4x faster reveal).
            if (zh.isBlank()) null
            else Sense(item.text("pos"), en, zh, (item["example"] as? JsonObject)?.previewExample())
        }.take(5),
        equivalentCards = cards,
        equivalents = cards.map(EnglishEquivalent::en),
        examples = objects("context_examples").mapNotNull(JsonObject::previewExample),
        culturalNoteZh = root.text("cultural_note_zh"),
        sceneCompanions = companions,
        collocations = collocations,
        synonyms = synonyms,
        etymologyRoot = etymology?.text("root_analysis_zh").orEmpty(),
        relatedWords = related,
        chinglishWarnings = warnings,
        chineseSubType = root.text("sub_type").takeIf { chineseTerm }.orEmpty(),
        grammarBreakdownZh = root.text("grammar_breakdown_zh"),
        charsReceived = raw.length,
    )
}

internal class AnalysisFormatFailure(val field: String) : LookupFailure(
    "AI 返回的 $field 未通过校验。",
    "The model returned an invalid value or structure for $field.",
)

private fun invalidAnalysis() = AnalysisFormatFailure("JSON")
