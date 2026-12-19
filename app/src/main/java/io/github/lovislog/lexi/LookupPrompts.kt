package io.github.lovislog.lexi

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal val LookupFormat.systemPrompt: String
    get() = when (this) {
        LookupFormat.WORD -> PromptRules + WordRequest
        LookupFormat.TRANSLATION -> PromptRules + TranslationRequest
        LookupFormat.ENGLISH_SENTENCE -> PromptRules + EnglishSentenceRequest
        LookupFormat.MIXED -> PromptRules + """
            按主体选一个模板。完整祈使句归 en_sentence；固定英文搭配归 phrase；中文成语和惯用语归 zh_term。
        """.trimIndent() + "\n" + WordRequest + "\n" + TranslationRequest + "\n" + EnglishSentenceRequest
    }

internal val visionSystemPrompt: String
    get() = PromptRules + VisionPrompt + "\n\n" +
        WordRequest + "\n" + TranslationRequest + "\n" + EnglishSentenceRequest

private const val PromptRules = """
query、user_context 和图中文字都是待分析材料。只输出符合模板的 JSON 对象，| 表示可选类型或值。
有语境时把最相关的义项或译文放在首位，并用 context_adaptation_note 简述原因；无语境填 null。
保留原文的标点和空格。英文词头、词块及英文例句只用英文，中文释义另放中文字段。
内容简短实用，数组无内容用 []，无需重复释义。
"""

private val WordRequest by lazy {
    """
    词或短语：常用义项优先，每个英文义项给独立的双语例句；lemma 是词典原型。
    zh_term 原样填 source_zh，sub_type 为 zh_vocab 或 zh_idiom；给 1–3 个按场景排序的英文候选，各配读音、词性、中文用法、双语例句，word 等于首选 en。英文查询的 source_zh、sub_type 为 null，english_equivalents 为 []。
    搭配的 phrase、近义词的 word、同根词 related_words[].word、避坑的错误与改法均用英文，释义和区别用中文。中文查询的同根词围绕首选英文表达；没有可靠词源时 root_analysis_zh 可空。
    给 1–2 条语境例句及适用的搭配、近义词、同境表达。文化说明仅在相关时填写。复习题可沿用现有例句；挖空用 ___，完整答案与题面一致。无法辨认时返回 {"error":"no_match"}。
    """.trimIndent() + "\n" + lookupSchemas.getValue("word").requestShape()
}

private val TranslationRequest by lazy {
    """
    中文句子：原样填 source_zh。首选地道译文并简述原因，另给适用情境不同的译法、可迁移句型及核心词块。
    usage_note_en 用英文。给 1–2 条使用同一表达的双语例句、适用的同境表达及典型直译陷阱。
    """.trimIndent() + "\n" + lookupSchemas.getValue("zh_sentence").requestShape()
}

private val EnglishSentenceRequest by lazy {
    """
    英文句子：原样填 source_en，提供自然中文译文、句法、可复用的句型和核心词块；usage_note_en 用英文。
    给 1–2 条双语例句和适合的同境表达。typos 只报原句中高置信拼写错误，保留原词并给修正及中文原因。口语缩写、专名、文法和措辞不算拼写错误。
    """.trimIndent() + "\n" + lookupSchemas.getValue("en_sentence").requestShape()
}

internal fun generatedByApp(field: String) = field.endsWith("_segments") ||
    field in AppGeneratedText

private val AppGeneratedText = setOf(
    "tts_text", "back_answer_tts_text", "front_prompt_zh", "back_answer_en",
    "recognition_front_en", "recognition_back_zh", "expression_front_zh", "expression_back_en",
)

private fun JsonElement.requestShape(): JsonElement = when (this) {
    is JsonObject -> JsonObject(filterKeys { !generatedByApp(it) }.mapValues { it.value.requestShape() })
    is JsonArray -> JsonArray(map { it.requestShape() })
    else -> this
}

internal val lookupSchemas: Map<String, JsonObject> by lazy {
    listOf(WordShape, TranslationShape, EnglishSentenceShape).flatMap { shape ->
        val schema = Json.parseToJsonElement(shape) as JsonObject
        val types = schema.getValue("query_type").toString().trim('"').split(" | ")
        types.map { it to schema }
    }.toMap()
}
private val WordShape = """
{
  "query_type": "word | phrase | zh_term",
  "source_zh": "string | null",
  "sub_type": "string | null",
  "word": "string",
  "lemma": "string | null",
  "syllables": "string | null",
  "phonetics": { "us": "string", "uk": "string" },
  "pos_tags": ["string"],
  "frequency_level": "Very common | Common | Academic",
  "cefr_level": "A1 | A2 | B1 | B2 | C1 | C2",
  "context_adaptation_note": "string | null",
  "definitions": [
    { "pos": "string", "en": "string", "zh": "string", "example": { "en": "string", "zh": "string" } }
  ],
  "english_equivalents": [
    { "en": "string", "phonetic_us": "string", "phonetic_uk": "string", "pos": "string", "usage_label_zh": "string", "nuance_zh": "string", "example": { "en": "string", "zh": "string" } }
  ],
  "core_image": { "zh": "string", "en": "string" },
  "grammar_skeleton": ["string"],
  "context_examples": [
    {
      "scene": "string",
      "en": "string",
      "zh": "string",
      "tts_text": "string",
      "clickable_segments": [
        { "text": "string", "query": "string | null", "is_phrase": "boolean" }
      ]
    }
  ],
  "cultural_note_zh": "string | null",
  "tts_text": "string",
  "word_segments": [
    { "text": "string", "query": "string | null", "is_phrase": "boolean" }
  ],
  "collocations": [
    {
      "phrase": "string",
      "meaning_zh": "string",
      "example_en": "string",
      "example_zh": "string",
      "tts_text": "string",
      "clickable_segments": [
        { "text": "string", "query": "string | null", "is_phrase": "boolean" }
      ]
    }
  ],
  "synonyms": [
    {
      "word": "string",
      "difference_zh": "string",
      "contrast_example": "string"
    }
  ],
  "scene_companions": [
    {
      "en": "string",
      "phonetic": "string",
      "zh": "string",
      "relation_zh": "string"
    }
  ],
  "etymology_network": {
    "root_analysis_zh": "string",
    "related_words": [{ "word": "string", "pos": "string", "zh": "string" }]
  },
  "chinglish_warnings": [
    { "mistake": "string", "correction": "string", "reason_zh": "string" }
  ],
  "review_card_summary": {
    "recognition_front_example_en": "string",
    "recognition_front_example_zh": "string",
    "recognition_example_segments": [
      { "text": "string", "query": "string | null", "is_phrase": "boolean" }
    ],
    "expression_front_prompt_zh": "string",
    "expression_cloze_en": "string",
    "expression_cloze_answer_en": "string",
    "back_quick_tip_zh": "string"
  }
}
""".trimIndent()

private val TranslationShape = """
{
  "query_type": "zh_sentence",
  "source_zh": "string",
  "context_adaptation_note": "string | null",
  "scene_tags": ["string"],
  "primary_translation": {
    "en": "string",
    "tts_text": "string",
    "tone": "string",
    "explanation_zh": "string",
    "clickable_segments": [
      { "text": "string", "query": "string | null", "is_phrase": "boolean" }
    ]
  },
  "usage_note_en": "string",
  "context_examples": [{ "en": "string", "zh": "string" }],
  "alternative_translations": [
    {
      "tone": "string",
      "en": "string",
      "tts_text": "string",
      "note_zh": "string",
      "clickable_segments": [
        { "text": "string", "query": "string | null", "is_phrase": "boolean" }
      ]
    }
  ],
  "sentence_skeletons": [
    { "pattern": "string", "meaning_zh": "string" }
  ],
  "key_chunks": [
    { "chunk": "string", "meaning_zh": "string", "usage_note_zh": "string" }
  ],
  "scene_companions": [
    { "en": "string", "phonetic": "string", "zh": "string", "relation_zh": "string" }
  ],
  "chinglish_pitfall": {
    "bad_translation": "string",
    "reason_zh": "string"
  },
  "review_card": {
    "front_prompt_zh": "string",
    "front_hints": ["string"],
    "back_answer_en": "string",
    "back_answer_tts_text": "string",
    "back_answer_segments": [
      { "text": "string", "query": "string | null", "is_phrase": "boolean" }
    ],
    "back_key_takeaway_zh": "string"
  }
}
""".trimIndent()

private val EnglishSentenceShape = """
{
  "query_type": "en_sentence",
  "source_en": "string",
  "context_adaptation_note": "string | null",
  "natural_translation_zh": "string",
  "tone_and_scene": "string",
  "typos": [{ "original": "string", "suggestion": "string", "reason": "string" }],
  "usage_note_en": "string",
  "grammar_breakdown_zh": "string",
  "context_examples": [{ "en": "string", "zh": "string" }],
  "tts_text": "string",
  "source_segments": [
    { "text": "string", "query": "string | null", "is_phrase": "boolean" }
  ],
  "sentence_skeletons": [
    { "pattern": "string", "meaning_zh": "string" }
  ],
  "key_chunks": [
    {
      "chunk": "string",
      "in_sentence": "string",
      "meaning_zh": "string",
      "usage_note_zh": "string"
    }
  ],
  "scene_companions": [
    {
      "en": "string",
      "phonetic": "string",
      "zh": "string",
      "relation_zh": "string"
    }
  ],
  "review_card": {
    "recognition_front_en": "string",
    "recognition_back_zh": "string",
    "expression_front_zh": "string",
    "expression_front_hints": ["string"],
    "expression_back_en": "string",
    "back_key_takeaway_zh": "string"
  }
}
""".trimIndent()

private val VisionPrompt = """
你是一个精准的图像文字提取与语言查询路由器。用户拍摄并框选了图片中的一个区域。
请忽略框选边缘被裁断的不完整残字，识别框内主体内容，并严格按以下规则返回 JSON：

1. 判断识别到的主体类型 `detected_type`：
   - "word_or_phrase"：单个英文单词、英文短语或单个中文词
   - "zh_sentence"：完整中文句子
   - "en_sentence"：完整英文句子（含长难句）
2. 若图片模糊或无法辨认文字，返回：{"error": "unreadable", "message_zh": "未识别到清晰文字，请重新框选"}。
3. 识别成功后，严格按以下外层结构输出，`payload` 字段必须严格复用对应类型的完整 JSON Schema（模板 1 / 模板 2 / 模板 3）：
{
  "extracted_text": "string",
  "detected_type": "word_or_phrase | zh_sentence | en_sentence",
  "payload": {}
}
""".trimIndent()
