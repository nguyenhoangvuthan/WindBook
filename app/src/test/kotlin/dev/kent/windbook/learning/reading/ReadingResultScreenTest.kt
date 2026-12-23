package dev.kent.windbook.learning.reading

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.runtime.mutableStateOf
import dev.kent.windbook.core.model.reading.Attempt
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.Score
import dev.kent.windbook.testing.TestReading
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ReadingResultScreenTest {
    @get:Rule val compose = createComposeRule()
    private val attempt = Attempt("a", TestReading.test, Scope.Full, 0, 754_000, 0, mapOf("h1" to "FALSE", "h2" to "A", "h3" to "Hut.", "l1" to "C"))
    private val excluded = mutableStateOf(emptySet<String>())
    private val opened = mutableListOf<String>()

    private fun show(earlier: List<Pair<Attempt, Score>> = emptyList()) = compose.setContent {
        ReadingResultScreen(ReadingResultState(attempt, excluded.value, earlier),
            onExclude = { id, out -> excluded.value = if (out) excluded.value + id else excluded.value - id }, onResult = { opened += it }, onBack = {})
    }
    private fun scrollTo(text: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
    private fun see(text: String) { scrollTo(text); compose.onAllNodesWithText(text).onFirst().assertIsDisplayed() }

    @Test fun theScoreIsShownInTotalPerPassageAndPerType() {
        show()
        see("Correct: 3/5")
        see("Time used 12:34")
        see("The harbour")
        see("Correct: 2/3")
        see("True / False / Not Given")
        see("Correct: 1/2")
        compose.onAllNodesWithText("band", substring = true, ignoreCase = true).assertCountEquals(0)
    }

    @Test fun eachQuestionShowsTheAnswerTheKeyAndWhy() {
        show()
        see("2. What broke the wall?")
        see("Your answer: A. A ship")
        see("Key: B. Bad weather")
        see("Explained h2")
        see("Key: keeper's hut / hut")
        see("Your answer: no answer")
    }

    @Test @Config(qualifiers = "vi-w411dp-h891dp") fun explanationsFollowTheAppLanguage() {
        show()
        see("Giải thích h2")
        compose.onAllNodesWithText("Explained h2").assertCountEquals(0)
    }

    @Test fun theEvidenceIsMarkedInThePassage() {
        show()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("show-h3"))
        compose.onNode(hasTestTag("show-h3")).performClick()
        val text: AnnotatedString = compose.onNodeWithText(TestReading.harbour.paragraphs[1]).assertIsDisplayed()
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.single()
        val marked = text.spanStyles.single()
        assertEquals("the keeper's hut stood empty for years", text.text.substring(marked.start, marked.end))
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onAllNodesWithText("Your answer: Hut.").onFirst().assertExists()
    }

    @Test fun aNotGivenStatementHasNothingToShow() {
        show()
        see("5. The lamp was made abroad.")
        compose.onNode(hasTestTag("show-l2")).assertDoesNotExist()
    }

    @Test fun aWrongKeyLeavesTheScoreAndCanComeBack() {
        show()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("exclude-h2"))
        compose.onNode(hasTestTag("exclude-h2")).performClick()
        assertEquals(setOf("h2"), excluded.value)
        see("Correct: 3/4")
        see("Not counted")
        see("Count this question again")
        compose.onNodeWithText("Count this question again").performClick()
        see("Correct: 3/5")
    }

    @Test fun withNoQuestionLeftNothingIsCounted() {
        excluded.value = TestReading.test.questions.map { it.id }.toSet()
        show()
        see("No questions counted")
    }

    @Test fun earlierAttemptsAreListed() {
        show(listOf(attempt.copy(id = "old") to Score(1, 5)))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Correct: 1/5", substring = true))
        compose.onNodeWithText("Correct: 1/5", substring = true).performClick()
        assertEquals(listOf("old"), opened)
    }
}
