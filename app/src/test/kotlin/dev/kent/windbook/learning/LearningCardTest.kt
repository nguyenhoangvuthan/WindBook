package dev.kent.windbook.learning

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kent.windbook.core.data.learning.LearningAnswer
import dev.kent.windbook.core.model.SentenceSpan
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LearningCardTest {
    @get:Rule val compose = createComposeRule()

    private val v2 = LearningAnswer(translation = "BẢN DỊCH CẢ CÂU", context = "NGỮ CẢNH", words = emptyList(),
        meaning = "NGHĨA Ở CÂU", phrase = "take sth into account", ipa = "/teɪk/", structure = "CHỦ VỊ TÂN",
        traps = "BẪY SỐ NHIỀU", version = 2)

    private fun show(answer: LearningAnswer) = compose.setContent { Column { LearningAnswerSections(answer, onWord = {}) } }

    @Test fun translationHiddenUntilTapped() {
        show(v2)
        compose.onNodeWithText("BẢN DỊCH CẢ CÂU").assertDoesNotExist()
        compose.onNodeWithText("Translate whole sentence").performClick()
        compose.onNodeWithText("BẢN DỊCH CẢ CÂU").assertIsDisplayed()
    }

    @Test fun sectionsAppearInApprovedOrder() {
        show(v2)
        val tops = listOf("Meaning here", "Phrase", "Sentence structure", "Watch out")
            .map { compose.onNodeWithText(it).getBoundsInRoot().top.value }
        assertTrue(tops.zipWithNext().all { (a, b) -> a < b })
        compose.onNodeWithText("NGHĨA Ở CÂU").assertIsDisplayed()
        compose.onNodeWithText("take sth into account", substring = true).assertIsDisplayed()
        compose.onNodeWithText("/teɪk/", substring = true).assertIsDisplayed()
    }

    @Test fun emptyTrapsIsHidden() {
        show(v2.copy(traps = ""))
        compose.onNodeWithText("Watch out").assertDoesNotExist()
    }

    @Test fun replyShownFirstWhenPresent() {
        show(v2.copy(reply = "TRẢ LỜI CÂU HỎI"))
        val reply = compose.onNodeWithText("TRẢ LỜI CÂU HỎI").getBoundsInRoot().top.value
        val meaning = compose.onNodeWithText("Meaning here").getBoundsInRoot().top.value
        assertTrue(reply < meaning)
    }

    @Test fun versionOneAnswerShowsOldSections() {
        show(LearningAnswer(translation = "Dịch", context = "Ctx", words = emptyList(), grammar = "G", idioms = "I"))
        compose.onNodeWithText("Translation").assertIsDisplayed()
        compose.onNodeWithText("Grammar").assertIsDisplayed()
        compose.onNodeWithText("Translate whole sentence").assertDoesNotExist()
    }

    @Test fun headerShowsTheWholeSentence() {
        compose.setContent { LearningSentence(SentenceSpan("We must", "take these costs into account", "before we start.")) }
        compose.onNodeWithText("We must take these costs into account before we start.").assertIsDisplayed()
    }
}
