package io.github.lovislog.lexi

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class SearchSuggestionsTest {
    @Test
    fun bundledWordsAndPhrasesSupplyBilingualCandidatesWithoutAI() {
        val terms = dictionary.suggestions("buck", listOf(SearchSuggestion("buckle up", "系好安全带")))
        assertTrue(terms.size in 4..6)
        assertEquals("buckle up", terms.first().text)
        assertTrue(terms.any { it.text == "buck" && it.gloss.isNotBlank() })
        assertTrue(terms.any { it.text == "buckle" && it.gloss.isNotBlank() })
        assertTrue(dictionary.suggestions("buckleup", emptyList()).any { it.text == "buckle up" })
        assertTrue(dictionary.suggestions("bukle up", emptyList()).any { it.text == "buckle up" })
    }

    @Test
    fun automaticCorrectionsKeepContextAndAnExplicitOriginal() {
        for ((typed, expected) in listOf(
            "enviroment" to "environment", "bukle up" to "buckle up", "buckleup" to "buckle up",
            "alot" to "a lot", "infront" to "in front",
        )) {
            val input = LookupInput(typed, "while driving")
            val hint = requireNotNull(dictionary.spelling(input)) { typed }
            assertEquals(typed, input, hint.original)
            assertEquals(typed, LookupInput(expected, "while driving"), hint.corrected)
        }
    }

    @Test
    fun exactWordsColloquialismsSentencesAndOtherLanguagesAreNotRedirected() {
        for (typed in listOf("from", "form", "gonna", "wanna", "tbh", "I definately agree",
            "I'm gonna go", "fill out this from", "UnfamiliarName", "环境", "多管闲事")) {
            assertNull(typed, dictionary.spelling(LookupInput(typed)))
        }
        assertEquals(LookupFormat.ENGLISH_SENTENCE, LookupInput("I'm gonna go").format)
    }

    @Test
    fun commonIrregularFormsAreSentForLookupAsEntered() {
        for (typed in listOf("went", "taken", "wrote", "made up", "children")) {
            assertNull(typed, dictionary.spelling(LookupInput(typed)))
        }
    }

    @Test
    fun similarlyRankedCandidatesRequireAnExplicitChoice() {
        val terms = listOf("house", "hose", "huge").mapIndexed { i, word -> SearchWord(word, "", 3000 + i) }
        val hint = requireNotNull(SearchDictionary(terms).spelling(LookupInput("huse")))
        assertFalse(hint.automatic)
        assertEquals(listOf("house", "hose", "huge"), hint.alternatives)
    }

    @Test
    fun emptyAndWhitespaceQueriesNeverProduceCandidates() {
        val personal = listOf(SearchSuggestion("buckle up", "系好安全带"))
        assertTrue(dictionary.suggestions("", personal).isEmpty())
        assertTrue(dictionary.suggestions("   ", personal).isEmpty())
    }

    @Test
    fun lexiconFilesAreWellFormedAndWellSized() {
        val englishCount = assertTrueCount(englishPath, 55_000..90_000)
        val chineseCount = assertTrueCount(chinesePath, 12_000..35_000)
        val glossLimit = 36
        val hanWord = Regex("^[\\u4e00-\\u9fff]{2,6}$")
        englishPath.useLines { lines ->
            lines.forEachIndexed { index, line ->
                assertFalse("line ${index + 1} has CR", line.contains('\r'))
                val parts = line.split('\t')
                assertEquals("line ${index + 1}: $line", 3, parts.size)
                assertNotNull("line ${index + 1} rank", parts[0].toIntOrNull())
                assertTrue("line ${index + 1} term", parts[1].isNotBlank())
                assertTrue("line ${index + 1} gloss", parts[2].isNotBlank())
                assertTrue("line ${index + 1} gloss length", parts[2].length <= glossLimit)
            }
        }
        chinesePath.useLines { lines ->
            lines.forEachIndexed { index, line ->
                assertFalse("line ${index + 1} has CR", line.contains('\r'))
                val parts = line.split('\t')
                assertEquals("line ${index + 1}: $line", 3, parts.size)
                assertNotNull("line ${index + 1} rank", parts[0].toIntOrNull())
                assertTrue("line ${index + 1} term: ${parts[1]}", hanWord.matches(parts[1]))
                assertTrue("line ${index + 1} gloss", parts[2].isNotBlank())
                assertTrue("line ${index + 1} gloss length", parts[2].length <= 42)
            }
        }
        assertEquals(englishCount, SearchDictionary.readWords(englishPath.bufferedReader()).size)
        assertEquals(chineseCount, SearchDictionary.readWords(chinesePath.bufferedReader()).size)
    }

    @Test
    fun expandedEnglishLexiconCoversExamAcademicAndIdiomWords() {
        for (word in listOf("ubiquitous", "serendipity", "resilient", "ambiguous", "meticulous")) {
            val gloss = dictionary.quickGloss(word)
            assertNotNull(word, gloss)
            assertTrue(word, gloss!!.isNotBlank())
        }
        for (phrase in listOf(
            "sleep on it", "take for granted", "in the long run", "rule of thumb",
            "on the same page", "silver lining", "cut corners", "burn the midnight oil",
            "get out of hand", "hit the nail on the head", "piece of cake", "wrap up",
            "poke one's nose into", "meddle in", "reach out", "sort out",
        )) {
            val gloss = dictionary.quickGloss(phrase)
            assertNotNull(phrase, gloss)
            assertTrue(phrase, gloss!!.isNotBlank())
        }
        assertTrue(dictionary.suggestions("ubiq", emptyList()).any { it.text == "ubiquitous" })
        assertTrue(dictionary.suggestions("resil", emptyList()).any { it.text == "resilient" })
        assertTrue(dictionary.suggestions("serendip", emptyList()).any { it.text == "serendipity" })
    }

    @Test
    fun chinesePrefixExactAndSubstringSuggestions() {
        val prefix = dictionary.suggestions("多管", emptyList())
        assertEquals("多管闲事", prefix.first().text)
        assertTrue(prefix.first().gloss.isNotBlank())
        assertEquals("心照不宣", dictionary.suggestions("心照", emptyList()).first().text)
        val exact = dictionary.suggestions("性价比", emptyList())
        assertEquals("性价比", exact.first().text)
        assertTrue(exact.first().gloss.contains("value", ignoreCase = true))
        assertTrue(dictionary.suggestions("松弛", emptyList()).any { it.text == "松弛感" })
        assertTrue(dictionary.suggestions("闲事", emptyList()).any { it.text == "多管闲事" })
        assertTrue(dictionary.suggestions("不以为然", emptyList()).any { it.text == "不以为然" })
    }

    @Test
    fun chinesePersonalHistoryAndCardsRankFirst() {
        val history = listOf(
            HistoryEntry(HistoryRow("1", "多管闲事", "", 1L), "meddle\nsecond line"),
            HistoryEntry(HistoryRow("2", "Environment", "", 2L), "环境"),
            HistoryEntry(HistoryRow("3", "内卷", "", 3L), "involution"),
            HistoryEntry(HistoryRow("4", "relax", "", 4L), "放松"),
        )
        val personal = searchPersonalEntries(history, emptyList())
        assertEquals(listOf("多管闲事", "Environment", "内卷", "relax"), personal.map { it.text })
        assertEquals("meddle", personal.first().gloss)

        val ranked = dictionary.suggestions("多管", personal)
        assertEquals("多管闲事", ranked.first().text)
        assertEquals("meddle", ranked.first().gloss)

        val contained = dictionary.suggestions("闲事", personal)
        assertEquals("多管闲事", contained.first().text)
        assertEquals("meddle", contained.first().gloss)

        val card = SavedCard(
            result = LookupResult(
                LookupInput("内卷"),
                Explanation(LookupIntent.UNDERSTAND, ContentKind.WORD, "involution", "内卷", "usage"),
            ),
            savedAt = 5L,
            schedule = ReviewState(dueAt = 6L),
        )
        val withCard = searchPersonalEntries(history.take(1), listOf(card))
        assertEquals(listOf("多管闲事", "内卷"), withCard.map { it.text })
        assertEquals("内卷", dictionary.suggestions("内卷", withCard).first().text)
    }

    @Test
    fun quickGlossCoversEnglishAndChineseWords() {
        assertNotNull(dictionary.quickGloss("buckle up"))
        assertNotNull(dictionary.quickGloss("BUCKLE UP"))
        assertNotNull(dictionary.quickGloss("ubiquitous"))
        assertNotNull(dictionary.quickGloss("多管闲事"))
        assertNotNull(dictionary.quickGloss(" 心照不宣 "))
        assertNull(dictionary.quickGloss(""))
        assertNull(dictionary.quickGloss("   "))
        assertNull(dictionary.quickGloss("zzzznotaword"))
        assertNull(dictionary.quickGloss("这种词肯定没有"))
    }

    @Test
    fun exactDictionaryMatchIsNotShadowedBySixPersonalPrefixMatches() {
        val enPrefixPersonal = listOf("artful", "article", "artifact", "artistic", "artist", "artisan")
            .map { SearchSuggestion(it, "personal") }
        val exactEn = dictionary.suggestions("art", enPrefixPersonal)
        assertEquals("artful", exactEn.first().text)
        assertTrue(exactEn.any { it.text == "art" })
    }

    @Test
    fun legacySingleReaderReadKeepsEnglishOnlyBackwardCompatibility() {
        val legacy = englishPath.bufferedReader().use { SearchDictionary.read(it) }
        assertNotNull(legacy.quickGloss("ubiquitous"))
        assertNull(legacy.quickGloss("多管闲事"))
        assertTrue(legacy.suggestions("多管", emptyList()).isEmpty())
        assertTrue(legacy.suggestions("buck", emptyList()).any { it.text == "buckle" })
    }

    private fun assertTrueCount(path: File, range: IntRange): Int {
        val count = path.useLines { it.count() }
        assertTrue("$path has $count lines, expected $range", count in range)
        return count
    }

    companion object {
        private val assetsDir by lazy {
            listOf(File("src/main/assets"), File("app/src/main/assets")).first { File(it, "search-lexicon.tsv").isFile }
        }
        private val englishPath by lazy { File(assetsDir, "search-lexicon.tsv") }
        private val chinesePath by lazy { File(assetsDir, "search-lexicon-zh.tsv") }
        private val dictionary by lazy {
            SearchDictionary.read(englishPath.bufferedReader(), chinesePath.bufferedReader())
        }
    }
}
