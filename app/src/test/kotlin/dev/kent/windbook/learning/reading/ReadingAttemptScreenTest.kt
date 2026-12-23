package dev.kent.windbook.learning.reading

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.runtime.mutableStateOf
import dev.kent.windbook.core.model.reading.Attempt
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.testing.TestReading
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ReadingAttemptScreenTest {
    @get:Rule val compose = createComposeRule()
    private var submitted = 0
    private var backs = 0
    private val long = TestReading.test.copy(passages = listOf(
        TestReading.harbour.copy(paragraphs = TestReading.harbour.paragraphs + List(40) { "Later paragraph number $it goes on for a while." }),
        TestReading.lamp))
    private val state = mutableStateOf(ReadingAttemptState.Open(Attempt("a", long, Scope.Full, 0, null, 0, emptyMap()), emptyMap(), 2_530_000))

    private fun show(scope: Scope = Scope.Full, answers: Map<String, String> = emptyMap(), millis: Long = 2_530_000) {
        state.value = ReadingAttemptState.Open(state.value.attempt.copy(scope = scope), answers, millis)
        compose.setContent {
            ReadingAttemptScreen(state.value,
                onAnswer = { id, value -> state.value = state.value.copy(answers = state.value.answers + (id to value)) },
                onSubmit = { submitted++ }, onBack = { backs++ })
        }
    }
    private fun scrollTo(text: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    @Test fun passageAndQuestionsKeepTheirPlaces() {
        show()
        compose.onNodeWithText("Passage 1/2").assertIsDisplayed()
        compose.onNodeWithText(TestReading.harbour.paragraphs[0]).assertIsDisplayed()
        scrollTo("Later paragraph number 39 goes on for a while.")
        compose.onNodeWithText("Questions 0/3").performClick()
        compose.onNodeWithText("1. The wall was destroyed slowly.").assertIsDisplayed()
        compose.onNodeWithText("Passage").performClick()
        compose.onNodeWithText("Later paragraph number 39 goes on for a while.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Passage 2/2").performClick()
        compose.onNodeWithText("The sea came higher every winter.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Passage 1/2").performClick()
        compose.onNodeWithText("Later paragraph number 39 goes on for a while.").assertIsDisplayed()
        compose.onNodeWithText(TestReading.harbour.paragraphs[0]).assertDoesNotExist()
    }

    @Test fun aFailedSaveIsShownAboveThePassage() {
        show()
        val warning = "Your answers are not being saved. Free up storage on this phone and keep this page open."
        compose.onNodeWithText(warning).assertDoesNotExist()
        state.value = state.value.copy(notSaved = true)
        compose.onNodeWithText(warning).assertIsDisplayed()
    }

    @Test fun everyQuestionTypeCanBeAnswered() {
        show()
        compose.onNodeWithText("Questions 0/3").performClick()
        compose.onNodeWithText("FALSE").performClick()
        compose.onNodeWithText("FALSE").assertIsSelected()
        scrollTo("B. Bad weather")
        compose.onNodeWithText("B. Bad weather").performClick()
        scrollTo("Your answer")
        compose.onNodeWithText("Your answer").performTextInput("hut")
        compose.onNodeWithText("Questions 3/3").assertIsDisplayed()
        compose.onNodeWithContentDescription("Passage 2/2").performClick()
        compose.onNodeWithText("C. The price of light").assertIsDisplayed()
        compose.onNodeWithContentDescription("C. The price of light").performClick()
        assertEquals(mapOf("h1" to "FALSE", "h2" to "B", "h3" to "hut", "l1" to "C"), state.value.answers)
    }

    @Test fun aFullTestShowsTheTimeLeftAndAnExerciseTheTimeUsed() {
        show()
        compose.onNodeWithContentDescription("Time left 42:10").assertIsDisplayed()
        state.value = state.value.copy(attempt = state.value.attempt.copy(scope = Scope.OneType(QuestionType.TFNG)), millis = 61_000)
        compose.onNodeWithContentDescription("Time used 1:01").assertIsDisplayed()
    }

    @Test fun anExerciseShowsOnlyItsQuestions() {
        show(Scope.OneType(QuestionType.HEADING))
        compose.onNodeWithText("The sea came higher every winter.").assertIsDisplayed()
        compose.onNodeWithText("Questions 0/1").performClick()
        compose.onNodeWithText("1. Paragraph B").assertIsDisplayed()
    }

    @Test fun submittingWithEmptyAnswersAsksOnce() {
        show(answers = mapOf("h1" to "TRUE", "h2" to " "))
        compose.onNodeWithText("Submit").performClick()
        assertEquals(0, submitted)
        compose.onNodeWithText("4 questions have no answer. Submit anyway?").assertIsDisplayed()
        compose.onNodeWithText("Keep answering").performClick()
        compose.onNodeWithText("4 questions have no answer. Submit anyway?").assertDoesNotExist()
        assertEquals(0, submitted)
    }

    @Test fun aCompleteAttemptIsSubmittedAtOnce() {
        show(Scope.OnePassage("lamp"), mapOf("l1" to "A", "l2" to "TRUE"))
        compose.onNodeWithText("Submit").performClick()
        assertEquals(1, submitted)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }
}
