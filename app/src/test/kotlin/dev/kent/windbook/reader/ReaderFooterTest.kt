package dev.kent.windbook.reader

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderFooterTest {
    @get:Rule val compose = createComposeRule()

    @Test fun theWayBackIsAButtonWithWords() {
        var taps = 0
        compose.setContent { ReaderFooter(linkReturn = true, onReturn = { taps++ }) }
        compose.onNodeWithText("Back to where I was").assertHasClickAction().performClick()
        assertEquals(1, taps)
    }

    @Test fun nothingIsShownWithoutALinkJump() {
        compose.setContent { ReaderFooter(linkReturn = false, onReturn = {}) }
        compose.onNodeWithText("Back to where I was").assertDoesNotExist()
    }
}
