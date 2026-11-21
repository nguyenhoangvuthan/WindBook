package dev.kent.windbook.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceContextTest {
    @Test fun trimsToSentenceBoundaries() {
        assertEquals(SentenceSpan("We must", "take these costs into account", "before we start."),
            sentenceAround("First one. We must ", "take these costs into account", " before we start. Next."))
    }

    @Test fun noBoundaryKeepsNearest200Chars() {
        val before = "a".repeat(250) + " lead"
        val after = "tail " + "b".repeat(250)
        val span = sentenceAround(before, "quote", after)
        assertEquals(200, span.prefix.length); assertTrue(span.prefix.endsWith("lead"))
        assertEquals(200, span.suffix.length); assertTrue(span.suffix.startsWith("tail"))
    }

    @Test fun lineBreakEndsSentence() {
        assertEquals(SentenceSpan("Second line", "word", "ends here"),
            sentenceAround("Heading\nSecond line ", "word", " ends here\nNext heading"))
    }

    @Test fun collapsesWhitespaceInsideTheSides() {
        assertEquals(SentenceSpan("We   must".replace("   ", " "), "go", "now!"),
            sentenceAround("Done. We   must ", "go", " now! Later."))
    }

    @Test fun emptySurroundingsReturnQuoteOnly() {
        assertEquals(SentenceSpan("", "take into account", ""), sentenceAround("", "take into account", ""))
    }

    private fun assertTrue(value: Boolean) = org.junit.Assert.assertTrue(value)
}
