package dev.kent.windbook.learning.reading

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import dev.kent.windbook.core.model.reading.Attempt
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.Score
import dev.kent.windbook.testing.TestReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ReadingHomeTest {
    @get:Rule val compose = createComposeRule()
    private val calls = mutableListOf<Any>()
    private val test = TestReading.test
    private val actions = ReadingHomeActions(
        onLesson = { calls += it }, onNotes = { t, p -> calls += t to p }, onStart = { id, scope -> calls += id to scope },
        onResume = { calls += "resume $it" }, onDiscard = { calls += "discard $it" }, onResult = { calls += "result $it" },
        onDeleteTest = { calls += "delete $it" },
    )
    private val unfinished = Attempt("u", test, Scope.OneType(QuestionType.TFNG), 0, null, 125_000, emptyMap())

    private fun show(state: ReadingHomeState) = compose.setContent { ReadingHome(state, actions) }
    private fun tap(text: String) {
        compose.onNodeWithTag(READING_HOME_TAG).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).performClick()
    }

    @Test fun theMessageAppearsOnlyWhenNothingCouldBeLoaded() {
        val message = "The tests could not be loaded. Free up storage on this phone, then open the app again."
        val state = mutableStateOf(ReadingHomeState())
        compose.setContent { ReadingHome(state.value, actions) }
        compose.onAllNodesWithText(message).assertCountEquals(0)
        state.value = ReadingHomeState(tests = emptyList(), unavailable = true)
        compose.onNodeWithTag(READING_HOME_TAG).performScrollToNode(hasText(message))
        compose.onNodeWithText(message).assertIsDisplayed()
    }

    @Test fun learningComesBeforeTheExam() {
        show(ReadingHomeState(tests = emptyList()))
        val learning = compose.onNodeWithText("Learning").getUnclippedBoundsInRoot().top
        assertTrue(learning < compose.onNodeWithText("Exam").getUnclippedBoundsInRoot().top)
        tap("Matching headings")
        assertEquals(listOf<Any>(QuestionType.HEADING), calls)
    }

    @Test fun aTestOffersTheExamExercisesAndNotes() {
        show(ReadingHomeState(tests = listOf(test)))
        compose.onNodeWithTag(READING_HOME_TAG).performScrollToNode(hasText("Full test"))
        compose.onNodeWithText("2 passages · 5 questions · 60 minutes").assertExists()
        tap("Full test")
        tap("Exercises")
        tap("The lamp")
        tap("Multiple choice · 1")
        assertEquals(listOf<Any>("reading-a" to Scope.Full, "reading-a" to Scope.OnePassage("lamp"),
            "reading-a" to Scope.OneType(QuestionType.CHOICE)), calls)
        calls.clear()
        // Only a passage with notes is offered under Learning.
        compose.onNodeWithTag(READING_HOME_TAG).performScrollToNode(hasText("Words and grammar by passage"))
        tap("Invented harbour book")
        assertEquals(listOf<Any>("reading-a" to "harbour"), calls)
        compose.onAllNodesWithText("Invented lamp book").assertCountEquals(0)
    }

    @Test fun anUnfinishedAttemptCanBeResumedOrDiscardedAfterAsking() {
        show(ReadingHomeState(tests = listOf(test), unfinished = listOf(unfinished)))
        compose.onNodeWithTag(READING_HOME_TAG).performScrollToNode(hasText("Resume"))
        compose.onNodeWithText("Time used 2:05").assertIsDisplayed()
        tap("Resume")
        tap("Discard")
        assertEquals(listOf<Any>("resume u"), calls)
        compose.onNodeWithText("Discard this attempt? Its answers are deleted.").assertIsDisplayed()
        compose.onAllNodesWithText("Discard")[1].performClick()
        assertEquals(listOf<Any>("resume u", "discard u"), calls)
    }

    @Test fun finishedAttemptsShowTheirScore() {
        val done = unfinished.copy(id = "d", submittedAt = 5)
        show(ReadingHomeState(tests = emptyList(), finished = listOf(done to Score(1, 2), done.copy(id = "e") to Score(0, 0))))
        compose.onNodeWithTag(READING_HOME_TAG).performScrollToNode(hasText("Correct: 1/2", substring = true))
        compose.onNodeWithText("No questions counted", substring = true).assertExists()
        compose.onNodeWithText("Correct: 1/2", substring = true).performClick()
        assertEquals(listOf<Any>("result d"), calls)
    }

    @Test fun deletingATestAsksFirst() {
        show(ReadingHomeState(tests = listOf(test)))
        tap("Delete test")
        assertEquals(emptyList<Any>(), calls)
        compose.onNodeWithText("Delete this test from this phone? Your results stay.").assertIsDisplayed()
        compose.onAllNodesWithText("Delete test")[1].performClick()
        assertEquals(listOf<Any>("delete reading-a"), calls)
    }
}
