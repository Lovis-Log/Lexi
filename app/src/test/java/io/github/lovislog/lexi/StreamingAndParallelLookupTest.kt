package io.github.lovislog.lexi

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingAndParallelLookupTest {
    @Test
    fun allPrefixesCloseCleanlyAcrossEscapesKeysScalarsAndFences() {
        val json = """{
          "source_zh":"\u591a\u7ba1\u95f2\u4e8b",
          "quoted":"a \"quote\" and \\ plus {,[]}", "a\"b":[null,true,false,-1.5e+2],
          "definitions":[{"example":{"en":"Say \"Hi\".","zh":"打招呼。"},"zh":"问好","en":"greet"}],
          "query_type":"zh_term"
        }"""
        val expected = lexiJson.parseToJsonElement(json)
        for (fence in listOf("", "```\n", "```json\n")) {
            val source = fence + json + if (fence.isEmpty()) "" else "\n```"
            for (end in fence.length + 1..source.length) {
                val prefix = source.take(end)
                assertNotNull(prefix, parsePartialJsonObject(prefix))
            }
            assertEquals(expected, parsePartialJsonObject(source))
        }
        assertNull(parsePartialJsonObject("```json"))
        assertEquals(JsonPrimitive("多管闲事"), parsePartialJsonObject(json)?.get("source_zh"))
        assertEquals(JsonPrimitive("多"), parsePartialJsonObject("""{"source_zh":"\u591a\u7b""")?.get("source_zh"))
        assertEquals(JsonPrimitive("go"), parsePartialJsonObject("""{"word":"go\""")?.get("word"))
        for (tail in listOf(",", ""","par""", ""","key":""", ""","key":fal""")) {
            assertEquals(setOf("word"), parsePartialJsonObject("""{"word":"go"""" + tail)?.keys)
        }
    }

    @Test
    fun reversedDefinitionsNeverReadTheirExamplesAsAdditionalSenses() {
        val json = """{
          "query_type":"word","word":"ran","lemma":"run",
          "phonetics":{"uk":"ræn","us":"ræn"},"pos_tags":["v."],
          "definitions":[{"example":{"en":"I ran.","zh":"我跑了。"},"zh":"跑","en":"move quickly","pos":"v."}],
          "synonyms":[{"word":"sprint","en":"sprint","zh":"冲刺"}],
          "context_examples":[{"en":"We ran.","zh":"我们跑了。","scene":"sports"}],
          "core_image":{"en":"speed","zh":"速度"},"grammar_skeleton":["run fast"]
        }"""
        for (end in 1..json.length) {
            val preview = extractStreamingPreview(json.take(end), "ran", false)
            assertTrue(preview.definitions.all { it.zh == "跑" })
            assertEquals(preview.headword.isNotBlank() && preview.definitions.isNotEmpty(), preview.hasCoreContent)
        }
        val preview = extractStreamingPreview(json, "ran", false)
        assertEquals("word", preview.queryType)
        assertEquals("run", preview.lemma)
        assertEquals("/ræn/", preview.ipaUs)
        assertEquals("I ran.", preview.definitions.single().example?.en)
        assertEquals("sports", preview.examples.single().scene)
        assertEquals("speed", preview.coreImageEn)
        assertEquals(listOf("run fast"), preview.grammarSkeleton)
        val phrase = extractStreamingPreview("""{"query_type":"phrase","word":"make up","definitions":[{"en":"reconcile","zh":"和好""", "make up", false)
        assertTrue(phrase.hasCoreContent)
        assertEquals("phrase", phrase.queryType)
    }

    @Test
    fun chineseTermKeepsTheChineseHeadwordAndOnlyTopLevelEquivalentCards() {
        val json = """{
          "lemma":"meddle","word":"meddle",
          "english_equivalents":[{"example":{"zh":"别多管闲事！","en":"Don't meddle!"},
           "phonetic_us":"medl","phonetic_uk":"medl","pos":"v.","usage_label_zh":"口语",
           "nuance_zh":"干预他人的事","en":"meddle"},{"en":"interfere"}],
          "context_examples":[{"en":"Stop it.","zh":"停下。"}],
          "source_zh":"\u591a\u7ba1\u95f2\u4e8b","query_type":"zh_term"
        }"""
        for (end in 1..json.length) {
            val preview = extractStreamingPreview(json.take(end), "多管闲事", false)
            assertEquals("", preview.lemma)
            assertFalse(preview.headword.contains("meddle"))
            assertFalse(preview.equivalents.any { it.startsWith("Don't") || it.startsWith("Stop") })
        }
        val preview = extractStreamingPreview(json, "多管闲事", false)
        assertEquals("zh_term", preview.queryType)
        assertEquals("多管闲事", preview.headword)
        assertTrue(preview.hasCoreContent)
        assertEquals(listOf("meddle", "interfere"), preview.equivalents)
        assertEquals(
            EnglishEquivalent("meddle", "medl", "medl", "v.", "口语", "干预他人的事", Example("Don't meddle!", "别多管闲事！")),
            preview.equivalentCards.first(),
        )
        val early = extractStreamingPreview("""{"query_type":"zh_term","word":"meddle","lemma":"meddle"""", "多管闲事", false)
        assertEquals("多管闲事", early.headword)
        assertEquals("", early.lemma)
        assertFalse(early.hasCoreContent)
    }

    @Test
    fun sentencePreviewsUseOnlyThePrimaryTranslationAndRootTone() {
        val zh = extractStreamingPreview("""{
          "query_type":"zh_sentence","source_zh":"走吧。",
          "alternative_translations":[{"tone":"formal","en":"Shall we leave?"}],
          "primary_translation":{"tone":"casual","explanation_zh":"口语","en":"Let's go.""", "走吧。", false)
        assertEquals("zh_sentence", zh.queryType)
        assertTrue(zh.hasCoreContent)
        assertEquals("Let's go.", zh.translationEn)
        assertEquals("casual", zh.translationTone)
        assertEquals("口语", zh.translationNoteZh)
        val en = extractStreamingPreview("""{
          "query_type":"en_sentence","source_en":"Let's go.","tone_and_scene":"日常",
          "natural_translation_zh":"走吧。""", "Let's go.", false)
        assertTrue(en.hasCoreContent)
        assertEquals("en_sentence", en.queryType)
        assertEquals("走吧。", en.naturalTranslationZh)
        assertEquals("日常", en.toneAndScene)
    }

    @Test
    fun differentInputsOverlapWhileIdenticalInputsShareTheSameStateAndRequest() = runBlocking {
        withTimeout(5_000) {
            val started = Channel<LookupInput>(Channel.UNLIMITED)
            val release = CompletableDeferred<Unit>()
            val manager = LookupTaskManager(this) { input, preview ->
                preview(StreamingPreview(input.text, headword = input.text))
                started.send(input)
                release.await()
                result(input)
            }
            val first = LookupInput("apple")
            val second = first.copy(context = "a company")
            val apple = manager.startOrAttach(first, "苹果")
            assertEquals("苹果", (apple.value as LookupState.Streaming).preview.localGloss)
            assertSame(apple, manager.startOrAttach(LookupInput(" apple ")))
            val company = manager.startOrAttach(second)
            assertEquals(setOf(first, second), setOf(started.receive(), started.receive()))
            assertSame(apple, manager.stateFor(first.identity))
            assertEquals(2, manager.activeLookups.value.size)
            assertEquals("苹果", (apple.value as LookupState.Streaming).preview.localGloss)
            release.complete(Unit)
            assertEquals(result(first), (apple.first { it is LookupState.Ready } as LookupState.Ready).result)
            company.first { it is LookupState.Ready }
            assertTrue(started.tryReceive().isFailure)
            assertTrue(manager.activeLookups.value.isEmpty())
        }
    }

    @Test
    fun detachingACollectorLeavesTheTaskRunningAndEmitsBackgroundCompletion() = runBlocking {
        withTimeout(5_000) {
            val release = CompletableDeferred<Unit>()
            val manager = LookupTaskManager(this) { input, _ ->
                release.await()
                result(input)
            }
            val completed = async(start = CoroutineStart.UNDISPATCHED) { manager.completedInBackground.first() }
            val input = LookupInput("orange")
            val state = manager.startOrAttach(input)
            val observer = launch(start = CoroutineStart.UNDISPATCHED) { state.collect() }
            observer.cancelAndJoin()
            assertSame(state, manager.startOrAttach(input))
            release.complete(Unit)
            assertEquals(result(input), completed.await())
            assertEquals(LookupState.Ready(result(input)), state.value)
            assertNull(manager.stateFor(input.identity))
        }
    }

    @Test
    fun staleCallbacksAfterCancellationCannotReplaceTheNewTaskForTheSameKey() = runBlocking {
        withTimeout(5_000) {
            val input = LookupInput("ship")
            val started = Channel<(StreamingPreview) -> Unit>(Channel.UNLIMITED)
            val release = CompletableDeferred<Unit>()
            val manager = LookupTaskManager(this) { query, preview ->
                started.send(preview)
                release.await()
                result(query)
            }
            val old = manager.startOrAttach(input)
            val latePreview = started.receive()
            manager.cancel(input.identity)
            val current = manager.startOrAttach(input)
            started.receive()
            latePreview(StreamingPreview("ship", headword = "stale"))
            assertEquals(LookupState.Idle, old.value)
            assertSame(current, manager.stateFor(input.identity))
            assertEquals(LookupState.Loading, current.value)
            release.complete(Unit)
            assertEquals(LookupState.Ready(result(input)), current.first { it is LookupState.Ready })
        }
    }

    @Test
    fun fourPermitsBoundActiveWorkAndCancellationAlsoRemovesQueuedTasks() = runBlocking {
        withTimeout(5_000) {
            val started = Channel<String>(Channel.UNLIMITED)
            val stopped = Channel<String>(Channel.UNLIMITED)
            val manager = LookupTaskManager(this) { input, _ ->
                started.send(input.text)
                try {
                    awaitCancellation()
                } finally {
                    stopped.trySend(input.text)
                }
            }
            val inputs = (1..6).map { LookupInput("term $it") }
            val flows = inputs.map { manager.startOrAttach(it) }
            val running = List(4) { started.receive() }
            assertTrue(started.tryReceive().isFailure)
            val first = inputs.first { it.text == running.first() }
            manager.cancel(first.identity)
            assertNull(manager.stateFor(first.identity))
            assertEquals(first.text, stopped.receive())
            val next = started.receive()
            assertFalse(next in running)
            manager.cancelAll()
            assertEquals((running.drop(1) + next).toSet(), List(4) { stopped.receive() }.toSet())
            assertTrue(started.tryReceive().isFailure)
            assertTrue(flows.all { it.value == LookupState.Idle })
            assertTrue(manager.activeLookups.value.isEmpty())
        }
    }

    private fun result(input: LookupInput) = LookupResult(
        input, Explanation(LookupIntent.UNDERSTAND, ContentKind.PHRASE, input.text, "释义", "An expression."),
    )
}
