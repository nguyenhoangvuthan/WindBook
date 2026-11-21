package dev.kent.windbook.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PronunciationTest {
    @Test fun acceptsWordsAndShortPhrases() {
        assertTrue(isPronounceable("account"))
        assertTrue(isPronounceable("  take into account \n"))
        assertTrue(isPronounceable("one two three four five six seven eight"))
        assertFalse(isPronounceable("one two three four five six seven eight nine"))
        assertFalse(isPronounceable("a".repeat(81)))
        assertFalse(isPronounceable("   "))
        assertFalse(isPronounceable("123"))
    }

    @Test fun secondTapWithinFourSecondsIsSlow() {
        assertEquals(1.0f, nextSpeechRate(null, null, null, "word", 0))
        assertEquals(0.6f, nextSpeechRate("word", 1.0f, 1_000, "word", 4_999))
        assertEquals(1.0f, nextSpeechRate("word", 1.0f, 1_000, "word", 5_001))
        assertEquals(1.0f, nextSpeechRate("word", 0.6f, 1_000, "word", 2_000))
        assertEquals(1.0f, nextSpeechRate("word", 1.0f, 1_000, "other", 2_000))
    }

    @Test fun accentsMapToEnglishLanguageTags() {
        assertEquals("en-GB", Accent.BRITISH.languageTag)
        assertEquals("en-US", Accent.AMERICAN.languageTag)
    }
}
