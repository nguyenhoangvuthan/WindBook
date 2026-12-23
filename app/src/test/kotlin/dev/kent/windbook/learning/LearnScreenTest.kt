package dev.kent.windbook.learning

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import dev.kent.windbook.core.data.db.VocabularyEntity
import dev.kent.windbook.core.data.db.VocabularyRow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LearnScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun emptyCollectionExplainsWhereToSaveWords() {
        compose.setContent { LearnScreen(emptyList(), onOpen = { _, _ -> }, onDelete = {}, pronounce = {}, startWithWords = true) }
        compose.onNodeWithText("Learn English").assertIsDisplayed()
        compose.onNodeWithText("No saved words or phrases yet.").assertIsDisplayed()
        compose.onNodeWithText("Save words from the AI card while reading.").assertIsDisplayed()
    }

    @Test fun readingComesFirstAndSavedWordsAreOneTapAway() {
        compose.setContent { LearnScreen(emptyList(), onOpen = { _, _ -> }, onDelete = {}, pronounce = {}, reading = { Text("Reading home") }) }
        compose.onNodeWithText("Reading home").assertIsDisplayed()
        compose.onNodeWithText("Reading practice").assertIsSelected()
        compose.onNodeWithText("Vocabulary").performClick()
        compose.onNodeWithText("No saved words or phrases yet.").assertIsDisplayed()
        compose.onNodeWithText("Reading home").assertDoesNotExist()
        compose.onNodeWithText("Grammar").assertDoesNotExist()
        compose.onNodeWithText("Reading practice").performClick()
        compose.onNodeWithText("Reading home").assertIsDisplayed()
    }

    @Test fun searchesByTermAndMeaningAndOpensTheSource() {
        val word = VocabularyRow(
            VocabularyEntity("word", "answer", "take into account", "consider", 1L),
            annotationId = "annotation",
            bookId = "book",
            quote = "Take the weather into account.",
        )
        var opened: Pair<String, String>? = null
        compose.setContent {
            LearnScreen(listOf(word), onOpen = { book, annotation -> opened = book to annotation },
                onDelete = {}, pronounce = {}, startWithWords = true)
        }
        val search = compose.onNodeWithText("Search saved vocabulary")
        search.performTextInput("missing")
        compose.onNodeWithText("No matching words or phrases.").assertIsDisplayed()
        search.performTextClearance()
        search.performTextInput("ACCOUNT")
        compose.onNodeWithText(word.word.term).assertIsDisplayed()
        search.performTextClearance()
        search.performTextInput("consider")
        compose.onNodeWithText(word.quote).assertIsDisplayed()
        compose.onNodeWithText("Go to passage").performClick()
        assertEquals("book" to "annotation", opened)
    }
}
