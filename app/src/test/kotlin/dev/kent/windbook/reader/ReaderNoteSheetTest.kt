package dev.kent.windbook.reader

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderNoteSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun showsTheNoteAndKeepsTheWayToItReachableBelowALongOne() {
        var go = 0
        val long = "A long note. ".repeat(230)
        compose.setContent { ReaderNoteSheet(ReaderNote("4", long, "c2.xhtml#n4"), {}, { go++ }) }
        compose.onNodeWithText("Note 4").assertIsDisplayed()
        compose.onNodeWithText(long).assertIsDisplayed()
        compose.onNodeWithText("Go to note").assertIsDisplayed().performClick()
        assertEquals(1, go)
    }
}
