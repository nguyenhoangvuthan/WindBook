package dev.kent.windbook.reader

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
class OpeningSheetTest {
    @get:Rule val compose = createComposeRule()

    /** What happens on a phone with "Remove animations": Material opens the sheet once and it stays hidden. */
    @Test fun opensAgainWhenTheFirstOpeningLeftTheSheetHidden() {
        var openings = 0
        compose.setContent {
            val sheet = rememberOpeningSheetState { value -> value == SheetValue.Hidden || openings++ > 0 }
            ModalBottomSheet({}, sheetState = sheet) { Text("Inside") }
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Inside").assertIsDisplayed()
    }

    @Test fun staysClosedOnceDismissed() {
        var dismissed = 0
        compose.setContent { ModalBottomSheet({ dismissed++ }, sheetState = rememberOpeningSheetState()) { Text("Inside") } }
        compose.onNodeWithText("Inside").assertIsDisplayed()
        compose.onNodeWithContentDescription("Close sheet").performClick()
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(1, dismissed)
        compose.onNodeWithText("Inside").assertIsNotDisplayed()
    }
}
