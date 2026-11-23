package dev.kent.windbook.core.model

import org.junit.Assert.*
import org.junit.Test

class SpeakingPracticeTest {
    @Test fun everyHalfBandHasAFamily() {
        val expected = List(7) { 0 } + listOf(1,1,2,2,3,3,4,4,5,5,5)
        assertEquals(expected, (1..18).map { speakingFamily(it) })
        assertNull(speakingFamily(19))
        assertNull(speakingFamily(0))
    }

    @Test fun onlyExplicitCompletionEnablesReview() {
        val ready = SpeakingPractice()
        assertEquals(ready, ready.finishTurn())
        val started = ready.startTurn()
        assertFalse(started.canOpenExamples)
        assertEquals(ready, started.cancelTurn())
        val review = started.finishTurn()
        assertTrue(review.canOpenExamples)
        assertFalse(review.startTurn().canOpenExamples)
        assertEquals(review, review.startTurn().cancelTurn())
    }
}
