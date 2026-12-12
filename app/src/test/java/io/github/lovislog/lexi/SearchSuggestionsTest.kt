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
            "I'm gonna go", "fill out this from", "UnfamiliarName", "环境")) {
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

    companion object {
        private val dictionary by lazy {
            val path = listOf(File("src/main/assets/search-lexicon.tsv"), File("app/src/main/assets/search-lexicon.tsv"))
                .first(File::isFile)
            assertTrue(path.useLines { it.count() } in 20_000..50_000)
            SearchDictionary.read(path.bufferedReader())
        }
    }
}
