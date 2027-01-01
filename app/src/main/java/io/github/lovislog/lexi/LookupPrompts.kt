package io.github.lovislog.lexi

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal val LookupInput.systemPrompt: String
    get() = when (val route = format) {
        LookupFormat.WORD -> if (text.containsHan()) PromptRules + ChineseTermRequest else route.systemPrompt
        else -> route.systemPrompt
    }

internal val LookupFormat.systemPrompt: String
    get() = when (this) {
        LookupFormat.WORD -> PromptRules + EnglishWordRequest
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
按模板字段顺序输出。解析力求准确、凝练、实用，不重复造句；确实不适用的数组填 []，宁缺毋滥。
"""

private const val WordRules = """
常用义项优先，给 1–4 个核心义项（zh 精准、en 精炼），每条核心义项尽量配 1 条含词头的地道短例句；context_examples 仅补充不同场景的 0–1 条例句，不与义项例句重复。
core_image 用 1 句传神中文点透核心意象；grammar_skeleton 给 1–3 个高频句型；collocations（1–3 项）、synonyms（1–3 项，讲清语境与正式度差异）、etymology_network（写可靠词根与常用同根词）、chinglish_warnings（高频实用误区）保持高质量且不硬凑。无法辨认时返回 {"error":"no_match"}。
"""

private const val ChineseTermRules = """
zh_term 原样填 source_zh，sub_type 用 zh_vocab 或 zh_idiom。按语境给 1–3 个最地道的英文表达，写清音标、场景标签、细微差异及 1 条地道双语例句，word 填首选 en。按需补充实用 collocations、scene_companions、cultural_note_zh 和 chinglish_warnings。
"""

private val WordRequest by lazy {
    WordRules + ChineseTermRules + "英文查询的 lemma 是词典原型，source_zh、sub_type 填 null，english_equivalents 填 []。\n" +
        lookupSchemas.getValue("word").requestShape()
}

private val EnglishWordRequest by lazy {
    val fields = lookupSchemas.getValue("word") - "source_zh" - "sub_type" - "english_equivalents"
    val orderedKeys = listOf(
        "query_type", "word", "phonetics", "definitions",
        "pos_tags", "syllables", "lemma", "frequency_level", "cefr_level", "context_adaptation_note",
        "core_image", "grammar_skeleton", "context_examples", "cultural_note_zh", "scene_companions",
        "collocations", "synonyms", "etymology_network", "chinglish_warnings",
    )
    val ordered = orderedKeys.associateWith(fields::getValue)
    WordRules + "lemma 是词典原型。\n" +
        JsonObject(ordered + ("query_type" to JsonPrimitive("word | phrase"))).requestShape()
}

private val ChineseTermRequest by lazy {
    val fields = lookupSchemas.getValue("zh_term")
    val orderedKeys = listOf(
        "query_type", "source_zh", "sub_type", "word", "english_equivalents",
        "context_adaptation_note", "cultural_note_zh", "scene_companions", "collocations", "chinglish_warnings",
    )
    val ordered = orderedKeys.associateWith(fields::getValue)
    ChineseTermRules + JsonObject(ordered + ("query_type" to JsonPrimitive("zh_term"))).requestShape()
}

private val TranslationRequest by lazy {
    """
    中文句子：原样填 source_zh。首选地道译文并简述原因，另给 1–2 种不同语气的自然译法、可迁移句型、核心词块、1–2 条使用同一表达的双语例句、同境表达及典型直译陷阱。
    """.trimIndent() + "\n" + lookupSchemas.getValue("zh_sentence").requestShape()
}

private val EnglishSentenceRequest by lazy {
    """
    英文句子：原样填 source_en，提供自然中文译文、语气场景、清晰句法拆解、可复用句型、核心词块、1–2 条双语例句和同境表达。
    typos 只报原句中高置信拼写错误，保留原词并给修正及中文原因；口语缩写、专名、文法和措辞不算拼写错误。
    """.trimIndent() + "\n" + lookupSchemas.getValue("en_sentence").requestShape()
}

internal fun generatedByApp(field: String) = field.endsWith("_segments") ||
    field in AppGeneratedText

private val AppGeneratedText = setOf(
    "review_card_summary", "review_card", "tts_text", "back_answer_tts_text", "front_prompt_zh", "back_answer_en",
    "recognition_front_en", "recognition_back_zh", "expression_front_zh", "expression_back_en",
    "usage_note_en",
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
  "phonetics": { "us": "string", "uk": "string" },
  "definitions": [
    { "pos": "string", "zh": "string", "en": "string", "example": { "en": "string", "zh": "string" } }
  ],
  "english_equivalents": [
    { "en": "string", "phonetic_us": "string", "phonetic_uk": "string", "pos": "string", "usage_label_zh": "string", "nuance_zh": "string", "example": { "en": "string", "zh": "string" } }
  ],
  "pos_tags": ["string"],
  "syllables": "string | null",
  "lemma": "string | null",
  "frequency_level": "Very common | Common | Academic",
  "cefr_level": "A1 | A2 | B1 | B2 | C1 | C2",
  "context_adaptation_note": "string | null",
  "core_image": { "zh": "string" },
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
  "scene_companions": [
    {
      "en": "string",
      "zh": "string"
    }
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
  "primary_translation": {
    "en": "string",
    "tts_text": "string",
    "tone": "string",
    "explanation_zh": "string",
    "clickable_segments": [
      { "text": "string", "query": "string | null", "is_phrase": "boolean" }
    ]
  },
  "context_adaptation_note": "string | null",
  "scene_tags": ["string"],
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
    {
      "en": "string",
      "zh": "string"
    }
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
  "natural_translation_zh": "string",
  "context_adaptation_note": "string | null",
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
      "zh": "string"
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
