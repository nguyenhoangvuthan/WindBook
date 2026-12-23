package dev.kent.windbook.learning.reading

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.kent.windbook.testing.TestReading
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp")
class ReadingNotesScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun notesAreGroupedWithMeaningSentenceAndPronunciation() {
        compose.setContent { ReadingNotesScreen(TestReading.harbour, onBack = {}) { Text("say $it") } }
        val tops = listOf("Words", "hut", "Phrases", "in one night", "Grammar", "stand + adjective")
            .map { compose.onNodeWithText(it).assertIsDisplayed().getUnclippedBoundsInRoot().top.value }
        assertEquals(tops.sorted(), tops)
        compose.onNodeWithText("túp lều").assertIsDisplayed()
        compose.onNodeWithText("The keeper's hut stood empty.").assertIsDisplayed()
        compose.onNodeWithText("say hut").assertIsDisplayed()
        // A pattern such as "stand + adjective" cannot be spoken.
        compose.onNodeWithText("say stand + adjective").assertDoesNotExist()
    }

    @Test fun aPassageWithoutNotesSaysSo() {
        compose.setContent { ReadingNotesScreen(TestReading.lamp, onBack = {}) {} }
        compose.onNodeWithText("This passage has no notes yet.").assertIsDisplayed()
    }
}
