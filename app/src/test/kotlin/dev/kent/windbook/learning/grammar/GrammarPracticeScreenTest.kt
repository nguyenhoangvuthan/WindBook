package dev.kent.windbook.learning.grammar

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import dev.kent.windbook.core.model.grammar.LessonStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class GrammarPracticeScreenTest {
    @get:Rule val compose = createComposeRule()
    private val calls = mutableListOf<String>()
    private val status = mutableStateOf(LessonStatus.NEW)

    @androidx.compose.runtime.Composable
    private fun Screen() = GrammarPracticeScreen(TestGrammar.lesson, status.value, notSaved = false,
        onPassed = { calls += "passed" }, onDone = { calls += "done" }, onBack = { calls += "back" })
    private fun show() = compose.setContent { Screen() }

    private fun tap(text: String) = compose.onNodeWithText(text).performClick()
    private fun type(text: String) = compose.onNode(hasSetTextAction()).performTextInput(text)
    private fun shown(text: String) {
        compose.onNodeWithTag(GRAMMAR_PRACTICE_TAG).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }
    private fun choose(from: Int, right: Boolean) {
        for (i in from..5) { tap(if (right) "right $i" else "wrong $i"); tap("Check"); tap(if (i == 5) "See result" else "Next") }
    }

    @Test fun aRightAnswerIsExplainedAndTheRuleIsOneTapAway() {
        show()
        compose.onNodeWithText("1/8").assertIsDisplayed()
        compose.onNodeWithText("Fill the gap").assertIsDisplayed()
        compose.onNodeWithText("Use: call").assertIsDisplayed()
        compose.onNodeWithText("Check").assertIsNotEnabled()
        type("calls")
        tap("Check")
        shown("Correct")
        shown("Because of the tense.")
        compose.onAllNodesWithText("My answer also fits").assertCountEquals(0)
        tap("See the rule again")
        compose.onNodeWithText("Use it for habits.").assertIsDisplayed()
        compose.onAllNodesWithText("Do the exercises").assertCountEquals(0)
        compose.onNodeWithTag("back-to-exercise").performClick()
        shown("Correct")
        tap("Next")
        compose.onNodeWithText("2/8").assertIsDisplayed()
    }

    @Test fun aMissShowsEveryAcceptedAnswerAndCanBeCounted() {
        show()
        type("rings")
        tap("Check")
        shown("Not quite")
        shown("Answer: calls / phones")
        tap("My answer also fits")
        shown("Counted as correct")
        tap("Next")
        compose.onNodeWithText("Correct the mistake").assertIsDisplayed()
        compose.onNodeWithText("Replace: go").assertIsDisplayed()
        type("goes")
        tap("Check")
        tap("Next")
        choose(0, right = true)
        compose.onNodeWithText("Correct: 8/8").assertIsDisplayed()
        assertEquals(listOf("passed"), calls)
    }

    @Test fun sevenOfEightIsLearnedAndTheMissedOneIsShown() {
        show()
        type("rings"); tap("Check"); tap("Next")
        type("goes"); tap("Check"); tap("Next")
        choose(0, right = true)
        compose.runOnIdle { status.value = LessonStatus.LEARNED }
        compose.onNodeWithText("Correct: 7/8").assertIsDisplayed()
        compose.onNodeWithText("You have learned this lesson. It comes back for review after 3 days.").assertIsDisplayed()
        shown("If she calls, tell me.")
        assertEquals(listOf("passed"), calls)
        tap("Done")
        assertEquals(listOf("passed", "done"), calls)
    }

    @Test fun belowSevenAsksForAnotherTryAndStartsAgain() {
        show()
        type("rings"); tap("Check"); tap("Next")
        type("went"); tap("Check"); tap("Next")
        choose(0, right = true)
        compose.onNodeWithText("Correct: 6/8").assertIsDisplayed()
        compose.onNodeWithText("You need 7 of 8 to pass. Read the rule once more, then try again.").assertIsDisplayed()
        assertEquals(emptyList<String>(), calls)
        tap("Try again")
        compose.onNodeWithText("1/8").assertIsDisplayed()
        compose.onNodeWithText("Check").assertIsNotEnabled()
    }

    @Test fun aChoiceHasNoOverrideAndTheRunSurvivesRecreation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Screen() }
        type("calls"); tap("Check"); tap("Next")
        type("goes"); tap("Check"); tap("Next")
        tap("wrong 0"); tap("Check")
        shown("Answer: right 0")
        compose.onAllNodesWithText("My answer also fits").assertCountEquals(0)
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("3/8").assertIsDisplayed()
        shown("Not quite")
        tap("Next")
        choose(1, right = true)
        compose.onNodeWithText("Correct: 7/8").assertIsDisplayed()
    }

    /** Days may pass before the app comes back to a result; showing it again is no second pass. */
    @Test fun aResultThatIsShownAgainIsNotRecordedAgain() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Screen() }
        type("calls"); tap("Check"); tap("Next")
        type("goes"); tap("Check"); tap("Next")
        choose(0, right = true)
        compose.runOnIdle { status.value = LessonStatus.LEARNED }
        compose.waitForIdle()
        compose.runOnIdle { status.value = LessonStatus.REVIEW_DUE }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Correct: 8/8").assertIsDisplayed()
        assertEquals(listOf("passed"), calls)
        tap("Try again")
        type("calls"); tap("Check"); tap("Next")
        type("goes"); tap("Check"); tap("Next")
        choose(0, right = true)
        compose.waitForIdle()
        assertEquals("a new run is recorded", listOf("passed", "passed"), calls)
    }

    @Test @Config(qualifiers = "vi-w360dp-h640dp", fontScale = 1.3f)
    fun inVietnameseTheEnglishExplanationFollows() {
        show()
        type("calls")
        tap("Kiểm tra")
        shown("Đúng")
        shown("Vì thì của động từ.")
        shown("Because of the tense.")
        compose.onNodeWithText("Câu tiếp").assertIsDisplayed()
    }
}
