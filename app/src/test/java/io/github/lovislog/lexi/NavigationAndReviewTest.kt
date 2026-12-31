package io.github.lovislog.lexi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class NavigationAndReviewTest {
    @Test
    fun pageContentNeverSharesSaveableKeyAcrossDisjointModes() {
        val home = PageContent(Page.LOOKUP, history = false, resultVisit = null, photoUri = null, cameraPath = null, stateKey = "0:0")
        val result = PageContent(Page.LOOKUP, history = false, resultVisit = 1, photoUri = null, cameraPath = null, stateKey = "0:0")
        val history = PageContent(Page.LOOKUP, history = true, resultVisit = null, photoUri = null, cameraPath = null, stateKey = "4:0")
        val library = PageContent(Page.LIBRARY, history = false, resultVisit = null, photoUri = null, cameraPath = null, stateKey = "2:0")
        assertTrue(home.usesSaveableHolder)
        assertFalse(result.usesSaveableHolder)
        assertTrue(history.usesSaveableHolder)
        assertTrue(library.usesSaveableHolder)
        val saveableKeys = listOf(home, history, library).map { it.stateKey }
        assertEquals(saveableKeys.size, saveableKeys.distinct().size)
    }

    @Test
    fun lookupStaysCenteredWithOrWithoutReview() {
        for (review in listOf(true, false)) {
            val tabs = DockTab.visible(review)
            assertEquals(if (review) 5 else 3, tabs.size)
            assertEquals(review, DockTab.REVIEW in tabs)
            assertEquals(review, DockTab.HISTORY in tabs)
            assertEquals(DockTab.LOOKUP, tabs[tabs.size / 2])
            for (width in listOf(287, 318, 1272, 1793)) {
                for (rtl in listOf(true, false)) {
                    val middle = slotPosition(width / 2f, width, tabs.size, rtl)
                    assertEquals(tabs.indexOf(DockTab.LOOKUP).toFloat(), middle, 0.0001f)
                    tabs.indices.forEach { i ->
                        val x = (i + 0.5f) * width / tabs.size
                        assertEquals(if (rtl) tabs.lastIndex - i else i, slotPosition(x, width, tabs.size, rtl).roundToInt())
                    }
                }
            }
        }
    }

    @Test
    fun scrubbingPastTheEdgeCannotSelectAMissingTab() {
        assertEquals(0f, slotPosition(-20f, 300, 3, false), 0f)
        assertEquals(2f, slotPosition(320f, 300, 3, false), 0f)
        assertEquals(4f, slotPosition(-20f, 300, 5, true), 0f)
        assertEquals(0f, slotPosition(320f, 300, 5, true), 0f)
    }

    @Test
    fun recognitionTipDoesNotRepeatTheAnswer() {
        val word = WordAnalysis(
            word = "exponent",
            definitions = listOf(Sense("n.", "power", "指数"), Sense("n.", "power", "指数 ")),
            reviewCardSummary = WordReviewSummary(backQuickTipZh = " 指数 "),
        )
        val explanation = Explanation(
            LookupIntent.UNDERSTAND, ContentKind.WORD, word.word, "指数", "power", wordAnalysis = word,
        )
        val answer = LookupResult(LookupInput(word.word), explanation).reviewFaces(false).back
        assertEquals("指数", answer.title)
        assertTrue(answer.notes.isEmpty())
    }
}
