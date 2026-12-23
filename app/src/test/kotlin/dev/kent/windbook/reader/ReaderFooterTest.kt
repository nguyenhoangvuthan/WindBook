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

    private fun pages(left: Int?) = FooterPages(left, 0.317, androidx.compose.ui.graphics.Color.Black)

    @Test fun showsThePagesLeftAndTheShareOfTheBook() {
        compose.setContent { ReaderFooter(linkReturn = false, onReturn = {}, pages = pages(5)) }
        compose.onNodeWithText("5 pages left in this section").assertIsDisplayed()
        compose.onNodeWithText("32%").assertIsDisplayed()
        // It changes on every page; a screen reader must not announce it each time.
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.LiveRegion)).assertCountEquals(0)
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    @Test fun onePageIsSingular() {
        compose.setContent { ReaderFooter(linkReturn = false, onReturn = {}, pages = pages(1)) }
        compose.onNodeWithText("1 page left in this section").assertIsDisplayed()
    }

    @Test fun anUnknownCountShowsOnlyTheShare() {
        compose.setContent { ReaderFooter(linkReturn = false, onReturn = {}, pages = pages(null)) }
        compose.onNodeWithText("32%").assertIsDisplayed()
        compose.onNodeWithText("left in this section", substring = true).assertDoesNotExist()
    }

    @Test fun theWayBackTakesThePlaceOfTheCount() {
        compose.setContent { ReaderFooter(linkReturn = true, onReturn = {}, pages = pages(5)) }
        compose.onNodeWithText("Back to where I was").assertIsDisplayed()
        compose.onNodeWithText("5 pages left in this section").assertDoesNotExist()
    }
}
