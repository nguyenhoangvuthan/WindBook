package dev.kent.windbook.learning.reading

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.model.reading.GAP
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.core.model.reading.STATEMENT_ANSWERS
import dev.kent.windbook.core.model.reading.letter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ReadingLessonsTest {
    @get:Rule val compose = createComposeRule()
    private val lessons = ReadingLessons.load(ApplicationProvider.getApplicationContext())

    @Test fun everyQuestionTypeHasACompleteLessonInBothLanguages() {
        assertEquals(QuestionType.entries.toSet(), lessons.keys)
        for ((type, lesson) in lessons) {
            assertTrue("$type", lesson.method.size >= 3 && lesson.traps.size >= 2 && lesson.items.isNotEmpty())
            for (text in listOf(lesson.asked) + lesson.method + lesson.traps + lesson.items.map { it.explain }) {
                assertTrue("$type: $text", text.en.isNotBlank() && text.vi.isNotBlank() && text.en != text.vi)
            }
        }
    }

    @Test fun theWorkedExamplesFollowTheRulesOfTheirType() {
        for (item in lessons.getValue(QuestionType.TFNG).items) assertTrue(item.answer in STATEMENT_ANSWERS)
        assertEquals(STATEMENT_ANSWERS.toSet(), lessons.getValue(QuestionType.TFNG).items.map { it.answer }.toSet())
        for (type in listOf(QuestionType.CHOICE, QuestionType.HEADING)) for (item in lessons.getValue(type).items) {
            assertTrue(item.answer in item.options.indices.map(::letter))
        }
        val completion = lessons.getValue(QuestionType.COMPLETION)
        for (item in completion.items) {
            assertTrue(GAP in item.prompt)
            assertTrue(completion.text.any { item.answer in it })
        }
    }

    @Test fun aLessonShowsItsPartsInOrder() {
        compose.setContent { ReadingLessonScreen(QuestionType.TFNG, lessons.getValue(QuestionType.TFNG), onBack = {}) }
        compose.onNodeWithText("True / False / Not Given").assertIsDisplayed()
        for (part in listOf("What is asked", "Method", "Traps", "Example", "Answer: NOT GIVEN")) {
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(part))
            compose.onAllNodesWithText(part).onFirst().assertIsDisplayed()
        }
    }

    @Test @Config(qualifiers = "vi-w411dp-h891dp") fun aLessonIsShownInVietnamese() {
        val lesson = lessons.getValue(QuestionType.HEADING)
        compose.setContent { ReadingLessonScreen(QuestionType.HEADING, lesson, onBack = {}) }
        compose.onNodeWithText("Đề hỏi gì").assertIsDisplayed()
        compose.onNodeWithText(lesson.asked.vi).assertIsDisplayed()
    }
}
