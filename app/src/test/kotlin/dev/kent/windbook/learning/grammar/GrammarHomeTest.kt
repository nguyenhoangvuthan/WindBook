package dev.kent.windbook.learning.grammar

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import dev.kent.windbook.core.data.learning.LessonProgress
import dev.kent.windbook.core.model.grammar.REVIEW_AFTER_MILLIS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class GrammarHomeTest {
    @get:Rule val compose = createComposeRule()
    private val opened = mutableListOf<String>()
    private val lessons = listOf(TestGrammar.lesson, TestGrammar.second, TestGrammar.higher)

    private fun show(progress: Map<String, LessonProgress> = emptyMap(), now: Long = 0) =
        compose.setContent { GrammarHome(GrammarState(lessons, progress, now), opened::add) }

    @Test fun lessonsAreGroupedByLevelWithTheApproximateBand() {
        show(mapOf(TestGrammar.lesson.id to LessonProgress(0, null)))
        compose.onNodeWithText("B1 · about band 4.0–5.0").assertIsDisplayed()
        compose.onNodeWithText("Learned 1/2").assertIsDisplayed()
        compose.onNodeWithText("C1 · about band 7.0–8.0").assertIsDisplayed()
        compose.onNodeWithText("Learned 0/1").assertIsDisplayed()
        compose.onAllNodesWithText("Learned").assertCountEquals(1)
        compose.onNodeWithText("Present simple").performClick()
        assertEquals(listOf(TestGrammar.lesson.id), opened)
    }

    @Test fun theFirstCardOpensTheNextNewLesson() {
        show(mapOf(TestGrammar.lesson.id to LessonProgress(0, null)))
        compose.onNodeWithText("Continue").assertIsDisplayed()
        compose.onNodeWithText("Open lesson").performClick()
        assertEquals(listOf(TestGrammar.second.id), opened)
    }

    @Test fun aLessonDueForReviewComesFirst() {
        show(mapOf(TestGrammar.higher.id to LessonProgress(0, null)), now = REVIEW_AFTER_MILLIS)
        compose.onAllNodesWithText("Review due").assertCountEquals(2)
        compose.onNodeWithText("Open lesson").performClick()
        assertEquals(listOf(TestGrammar.higher.id), opened)
    }

    @Test fun whenEverythingIsReviewedThereIsNoNextCard() {
        show(lessons.associate { it.id to LessonProgress(0, 1) })
        compose.onAllNodesWithText("Open lesson").assertCountEquals(0)
        compose.onAllNodesWithText("Reviewed").assertCountEquals(3)
    }

    @Test @Config(qualifiers = "vi-w360dp-h800dp", fontScale = 1.3f)
    fun withLargeVietnameseTextStatusAndButtonStayOnTheScreen() {
        show(mapOf(TestGrammar.lesson.id to LessonProgress(0, null)), now = REVIEW_AFTER_MILLIS)
        for (node in listOf(compose.onNodeWithText("Vào bài"), compose.onAllNodesWithText("Cần ôn lại").onLast(), compose.onNodeWithText("Đã học 1/2"))) {
            node.assertIsDisplayed()
            assertTrue(node.getUnclippedBoundsInRoot().right <= 360.dp)
        }
        compose.onAllNodesWithText("Hiện tại đơn").onFirst().assertIsDisplayed()
        compose.onNodeWithTag(GRAMMAR_HOME_TAG).performScrollToNode(hasText("Inversion"))
        compose.onNodeWithText("Đảo ngữ").assertIsDisplayed()
    }
}
