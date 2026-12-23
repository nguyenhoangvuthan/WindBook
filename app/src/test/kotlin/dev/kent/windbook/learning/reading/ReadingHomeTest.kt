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
import androidx.compose.ui.unit.dp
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

    private val builtIn = test.copy(id = "updraft-2", title = "ignored")
    private val topics = builtIn.copy(passages = listOf(TestReading.lamp.copy(source = "cities"), TestReading.harbour))
    private val results = listOf(
        Attempt("x", builtIn, Scope.OnePassage("harbour"), 30, 31, 0, emptyMap()) to Score(5, 5),
        Attempt("y", builtIn, Scope.Full, 20, 21, 0, emptyMap()) to Score(28, 40),
        Attempt("z", builtIn, Scope.Full, 10, 11, 0, emptyMap()) to Score(20, 40),
    )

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

    @Test fun testsComeBeforeTheLessons() {
        show(ReadingHomeState(tests = listOf(builtIn.copy(passages = listOf(TestReading.lamp)))))
        val tests = compose.onNodeWithText("Tests").getUnclippedBoundsInRoot().top
        assertTrue(tests < compose.onNodeWithText("How to answer").getUnclippedBoundsInRoot().top)
        tap("Matching headings")
        assertEquals(listOf<Any>(QuestionType.HEADING), calls)
    }

    @Test fun aBuiltInTestIsNamedByNumberAndCannotBeDeleted() {
        show(ReadingHomeState(tests = listOf(builtIn)))
        compose.onNodeWithText("Test 2").assertIsDisplayed()
        compose.onAllNodesWithText("ignored").assertCountEquals(0)
        compose.onAllNodesWithText("Delete test").assertCountEquals(0)
    }

    @Test fun anImportedTestKeepsItsTitleAndCanBeDeleted() {
        show(ReadingHomeState(tests = listOf(test)))
        compose.onNodeWithText("Reading test A").assertIsDisplayed()
        compose.onNodeWithText("Delete test").assertExists()
    }

    @Test fun builtInTestsAreInOrderBeforeImportedOnes() {
        val short = builtIn.copy(passages = listOf(TestReading.lamp))
        show(ReadingHomeState(tests = listOf(test.copy(passages = short.passages), short.copy(id = "updraft-10"), short)))
        fun top(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot().top
        assertTrue(top("Test 2") < top("Test 10"))
        assertTrue(top("Test 10") < top("Reading test A"))
    }

    @Test fun topicsAreTranslatedAndUnknownOnesShownAsWritten() {
        show(ReadingHomeState(tests = listOf(topics)))
        compose.onNodeWithText("Cities · Invented harbour book").assertIsDisplayed()
    }

    @Config(qualifiers = "vi-w411dp-h891dp")
    @Test fun topicsAreTranslatedToVietnamese() {
        show(ReadingHomeState(tests = listOf(topics)))
        compose.onNodeWithText("Thành phố · Invented harbour book").assertIsDisplayed()
        compose.onNodeWithText("Đề 2").assertIsDisplayed()
    }

    @Test fun theCardShowsTheNewestFullResultOnly() {
        show(ReadingHomeState(tests = listOf(builtIn), finished = results))
        compose.onNodeWithText("Correct: 28/40").assertIsDisplayed()
        compose.onNodeWithText("Do it again").assertIsDisplayed()
        compose.onAllNodesWithText("Full test").assertCountEquals(0)
        compose.onAllNodesWithText("Correct: 5/5").assertCountEquals(0)
    }

    @Test fun aResultWithoutCountedQuestionsIsNotShownOnTheCard() {
        show(ReadingHomeState(tests = listOf(builtIn), finished = listOf(results[1].first to Score(0, 0))))
        compose.onNodeWithText("Do it again").assertIsDisplayed()
        compose.onAllNodesWithText("No questions counted").assertCountEquals(0)
    }

    @Test fun partsOfferPassagesTypesAndNotes() {
        show(ReadingHomeState(tests = listOf(builtIn)))
        compose.onNodeWithText("2 passages · 5 questions · 60 minutes").assertExists()
        tap("Full test")
        tap("Practise parts")
        tap("The lamp")
        tap("Multiple choice · 1")
        assertEquals(listOf<Any>("updraft-2" to Scope.Full, "updraft-2" to Scope.OnePassage("lamp"),
            "updraft-2" to Scope.OneType(QuestionType.CHOICE)), calls)
        calls.clear()
        compose.onNodeWithTag(READING_HOME_TAG).performScrollToNode(hasText("Words and grammar"))
        // Only the harbour has notes, so its title is there twice and the lamp's once.
        compose.onAllNodesWithText("The lamp").assertCountEquals(1)
        compose.onAllNodesWithText("The harbour").assertCountEquals(2)[1].performClick()
        assertEquals(listOf<Any>("updraft-2" to "harbour"), calls)
    }

    @Config(qualifiers = "vi-w360dp-h800dp", fontScale = 1.5f)
    @Test fun withLargeTextTheResultAndButtonsStayOnTheScreen() {
        show(ReadingHomeState(tests = listOf(topics), finished = results))
        for (text in listOf("Đề 2", "Đúng 28/40", "Làm lại", "Luyện từng phần")) {
            compose.onNodeWithTag(READING_HOME_TAG).performScrollToNode(hasText(text))
            compose.onNodeWithText(text).assertIsDisplayed()
            val bounds = compose.onNodeWithText(text).getUnclippedBoundsInRoot()
            assertTrue("$text ends at ${bounds.right}", bounds.left >= 0.dp && bounds.right <= 360.dp)
        }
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
