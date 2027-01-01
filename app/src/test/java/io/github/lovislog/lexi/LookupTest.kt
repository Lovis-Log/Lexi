package io.github.lovislog.lexi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LookupTest {
    @Test
    fun ipaFormatsLegacyStressLengthAndAlternativeTranscriptions() {
        assertEquals("/ˌpɝː ˈseɪ/", formatIpa("／ ,pɝ:  ’seɪ ／"))
        assertEquals("/ˌpɜː ˈseɪ/", formatIpa("//ˌpɜː ˈseɪ//"))
        assertEquals("[n̥] · /n/", formatIpa(" [n̥] /n/ "))
        assertEquals("", formatIpa("/ — /"))
        assertEquals("", formatIpa("N/A"))
    }

    @Test
    fun whitespaceNormalizesButContextAndCaseStayDistinct() {
        val bare = LookupInput("charge").normalized()
        assertEquals(bare.identity, LookupInput("  charge\n ").normalized().identity)
        assertNotEquals(bare.identity, LookupInput("charge", "They charge for delivery.").normalized().identity)
        assertNotEquals(LookupInput("US").identity, LookupInput("us").identity)
        val source = "They argued  but soon made up."
        assertEquals(source, LookupInput("make up", source).normalized().context)
    }

    @Test
    fun endpointPreservesProviderPathAndRejectsEmbeddedCredentials() {
        assertEquals("https://api.deepseek.com/chat/completions", endpoint("https://api.deepseek.com/").toString())
        assertEquals("https://example.com/v1/chat/completions", endpoint("https://example.com/v1").toString())
        assertEquals("https://example.com/v1/chat/completions", endpoint("https://example.com/v1/chat/completions/").toString())
        assertNull(endpoint("http://example.com"))
        assertNull(endpoint("https://user:pass@example.com"))
        assertNull(endpoint("https://example.com?token=example"))
    }

    @Test
    fun aMultiwordPhraseCanBeSavedWithoutWordSenses() {
        val explanation = Explanation(
            LookupIntent.UNDERSTAND, ContentKind.PHRASE,
            "get away with", "未受惩罚", "Use this when someone avoids a consequence.",
        )
        assertTrue(explanation.isValid())
        assertFalse(explanation.copy(kind = ContentKind.WORD).isValid())
        assertFalse(explanation.copy(meaningZh = "").isValid())
    }

    @Test
    fun legacyLookupRemainsReadableWhileDetailedResultsSupportSeveralExamples() {
        val legacy = lexiJson.decodeFromString<Explanation>(
            """{"intent":"UNDERSTAND","kind":"WORD","answerEn":"charge","meaningZh":"收费","usageEn":"Ask for payment.","ipa":"/tʃɑːrdʒ/","senses":[{"pos":"v.","en":"Ask for payment.","zh":"收费"}],"examples":[{"en":"They charge a fee.","zh":"他们收费。"}]}""",
        )
        assertTrue(legacy.isValid())
        assertEquals("", legacy.ipaUk)
        assertEquals("", legacy.examples.single().scene)
        val detailed = legacy.copy(
            ipaUs = "/tʃɑrdʒ/",
            ipaUk = "/tʃɑːdʒ/",
            collocations = listOf(Alternative("charge a fee", "Require a payment.")),
            examples = List(4) { Example("They charge a fee.", "他们收费。", "Scenario $it") },
        )
        assertTrue(detailed.isValid())
        assertEquals("Scenario 3", detailed.examples.last().scene)
    }

    @Test
    fun oldEntriesReceiveLanguageAndSubtypeWhenRead() {
        fun legacy(text: String, answer: String, kind: String) = lexiJson.decodeFromString<LookupResult>(
            """{"input":{"text":"$text"},"explanation":{"intent":"UNDERSTAND","kind":"$kind","answerEn":"$answer","meaningZh":"示例","usageEn":"Example."}}""",
        )
        assertEquals(LibrarySubType.ZH_VOCAB, legacy("进位", "carry over", "PHRASE").subType)
        assertEquals(LibrarySubType.ZH_IDIOM, legacy("半途而废", "give up halfway", "PHRASE").subType)
        assertEquals(LibrarySubType.ZH_SENTENCE, legacy("船已经离港。", "The ship has left.", "SENTENCE").subType)
        assertEquals(LookupFormat.WORD, LookupInput("说曹操，曹操到").format)
        assertEquals(LookupFormat.WORD, LookupInput("我行我素").format)
        assertEquals(LibrarySubType.WORD, legacy("ship", "ship", "WORD").subType)
        assertEquals(LibrarySubType.PHRASE, legacy("carry over", "carry over", "PHRASE").subType)
        assertEquals(LibrarySubType.SENTENCE, legacy("The ship has left.", "The ship has left.", "SENTENCE").subType)
        val json = lexiJson.encodeToString(legacy("进位", "carry over", "PHRASE"))
        assertTrue(json.contains("\"lang_group\":\"zh\""))
        assertTrue(json.contains("\"sub_type\":\"zh_vocab\""))
    }

    @Test
    fun shortPhrasesUseOneSchemaAndClauseStartersStayOutOfWordMode() {
        for (phrase in listOf("ice cream", "take care of", "get away with", "in front of", "credit card")) {
            assertEquals(phrase, LookupFormat.WORD, LookupInput(phrase).format)
        }
        for (sentence in listOf("They left", "I'm going", "How are you", "Please sit down", "Can we go", "Go home!")) {
            assertNotEquals(sentence, LookupFormat.WORD, LookupInput(sentence).format)
        }
        assertEquals(LookupFormat.MIXED, LookupInput("apple 什么意思").format)
    }

    @Test
    fun leanRequestsKeepTheCardOrderAndLeaveReviewFieldsToTheApp() {
        fun shape(input: String) = lexiJson.parseToJsonElement(LookupInput(input).systemPrompt.trim().substringAfterLast('\n'))
            as kotlinx.serialization.json.JsonObject
        val keys = listOf(
            "query_type", "word", "phonetics", "definitions",
            "pos_tags", "syllables", "lemma", "frequency_level", "cefr_level", "context_adaptation_note",
            "core_image", "grammar_skeleton", "context_examples", "cultural_note_zh", "scene_companions",
            "collocations", "synonyms", "etymology_network", "chinglish_warnings",
        )
        assertEquals(keys, shape("ice cream").keys.toList())
        val zhKeys = shape("多管闲事").keys.toList()
        assertTrue(zhKeys.take(5).contains("english_equivalents"))
        assertFalse(zhKeys.contains("definitions"))
        for (query in listOf("apple", "多管闲事", "我想回家。", "I left.", "apple 是什么")) {
            val prompt = LookupInput(query).systemPrompt
            assertFalse(prompt.contains("review_card"))
            assertFalse(prompt.contains("usage_note_en"))
            assertFalse(prompt.contains("relation_zh"))
        }
        assertFalse(visionSystemPrompt.contains("review_card"))
    }

    @Test
    fun reviewCardsReuseExamplesAndKeyChunksWithoutAnExtraModelResponse() {
        val word = LookupInput("apple").decodeAnalysis("""{
            "query_type":"word","word":"apple","definitions":[
              {"pos":"n.","en":"A fruit.","zh":"苹果","example":{"en":"Eat an apple.","zh":"吃个苹果。"}}]
        }""").wordAnalysis!!.reviewCardSummary
        assertEquals("Eat an ___.", word.expressionClozeEn)
        assertEquals("吃个苹果。", word.recognitionFrontExampleZh)
        assertTrue(word.hasAlignedCloze())
        val zh = LookupInput("请坐。").decodeAnalysis("""{
            "query_type":"zh_sentence","source_zh":"请坐。",
            "primary_translation":{"en":"Please sit down.","explanation_zh":"礼貌邀请对方坐下。"},
            "key_chunks":[{"chunk":"sit down","meaning_zh":"坐下","usage_note_zh":"动词短语"}]
        }""").translation!!.reviewCard
        assertEquals("Please sit down.", zh.backAnswerEn)
        assertEquals(listOf("sit down"), zh.frontHints)
        assertEquals("礼貌邀请对方坐下。", zh.backKeyTakeawayZh)
        val en = LookupInput("Please sit down.").decodeAnalysis("""{
            "query_type":"en_sentence","source_en":"Please sit down.","natural_translation_zh":"请坐。",
            "grammar_breakdown_zh":"祈使句","key_chunks":[
                {"chunk":"sit down","in_sentence":"sit down","meaning_zh":"坐下","usage_note_zh":"动词短语"}]
        }""").englishSentence!!.reviewCard
        assertEquals("请坐。", en.expressionFrontZh)
        assertEquals("Please sit down.", en.expressionBackEn)
        assertEquals(listOf("sit down"), en.expressionFrontHints)
        assertEquals("祈使句", en.backKeyTakeawayZh)
    }

    @Test
    fun revisitingALinkedResultConsumesTheInterveningTrail() {
        fun location(input: LookupInput, historyOpen: Boolean = false) = AppLocation(
            Page.LOOKUP, historyOpen, false, input.text, input.context,
            LookupState.Ready(
                LookupResult(input, Explanation(LookupIntent.UNDERSTAND, ContentKind.WORD, input.text, "释义", "Usage.")),
            ),
        )
        val source = location(LookupInput("ship"))
        val first = location(LookupInput("harbor"))
        val differentContext = location(LookupInput("harbor", "A ship entered the harbor."))
        val history = location(LookupInput("harbor"), historyOpen = true)
        val trail = mutableListOf(source, first, differentContext, history)

        assertEquals(first, trail.popThrough { it.showsLookup(LookupInput("harbor")) })
        assertEquals(listOf(source), trail)
        assertNull(trail.popThrough { it.showsLookup(LookupInput("cargo")) })
        assertEquals(listOf(source), trail)
    }
}
