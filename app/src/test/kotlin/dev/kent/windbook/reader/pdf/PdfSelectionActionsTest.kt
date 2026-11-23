package dev.kent.windbook.reader.pdf

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.kent.windbook.core.model.AnnotationColor
import dev.kent.windbook.core.model.PdfTextAnnotation
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfSelectionActionsTest {
    @get:Rule val compose = createComposeRule()
    private fun ui(ai: Boolean) = PdfAnnotationUi(
        records = emptyList(), selection = null, activeIds = emptyList(), onSelect = {}, onExisting = {}, onNote = {},
        onColor = {}, onDelete = {}, onClear = {}, onNoText = {}, onAi = if (ai) ({}) else null)
    private val saved = PdfTextAnnotation("a", "b", "f", null, "quote", AnnotationColor.GOLD, null, 0, 0)

    @Test fun everyActionIsAButtonOnOneAlignedBar() {
        compose.setContent { PdfSelectionActions(listOf(saved), ui(ai = true)) }
        val labels = listOf("Highlight color", "Note", "AI translate", "Delete")
        val bounds = labels.map { compose.onNodeWithText(it).assertHasClickAction().fetchSemanticsNode().boundsInRoot }
        // Same left edge column or same row: no action may sit on a line of its own with a different inset.
        assertEquals("All actions share one row height", 1, bounds.map { it.height }.distinct().size)
        val rows = bounds.groupBy { it.top }
        assertEquals("Actions wrap only as whole rows", true, rows.values.all { row -> row.map { it.height }.distinct().size == 1 })
        assertEquals("Every row starts at the same left edge", 1, rows.values.map { row -> row.minOf { it.left } }.distinct().size)
    }

    @Test fun aiTranslateIsAbsentWithoutTheAction() {
        compose.setContent { PdfSelectionActions(emptyList(), ui(ai = false)) }
        compose.onNodeWithText("AI translate").assertDoesNotExist()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        compose.onNodeWithText("Note").assertHasClickAction()
    }

    @Test fun returnPreservesViewportOnlyForTheExactSelectedOccurrence() {
        val rect = dev.kent.windbook.core.model.PdfTextRect(.2f,.1f,.4f,.2f)
        val anchor = dev.kent.windbook.core.model.PdfTextAnchor(page=0,width=500f,height=800f,rects=listOf(rect),quote="repeated")
        val other = anchor.copy(rects=listOf(rect.copy(top=.6f,bottom=.7f)))
        assertEquals(false, needsPracticeReveal(anchor, anchor))
        assertEquals(true, needsPracticeReveal(anchor, other))
        assertEquals(true, needsPracticeReveal(anchor, null))
        val restored = selectionForPractice(other)
        assertEquals(other, restored.anchor)
        assertEquals(560f, restored.start.y, .001f)
    }

    @Test fun practiceActionOpensFromTheSelectionBar() {
        var clicks = 0
        compose.setContent { PdfSelectionActions(listOf(saved), ui(false).copy(onSpeak = { clicks++ })) }
        compose.onNodeWithText("Speaking practice").performClick()
        assertEquals(1, clicks)
    }

    @Test fun pronounceSlotReceivesTheSelectedQuote() {
        val ui = ui(ai = true).copy(pronounce = { quote, _ -> androidx.compose.material3.Text("Speak: $quote") })
        compose.setContent { PdfSelectionActions(listOf(saved), ui) }
        compose.onNodeWithText("Speak: quote").assertExists()
    }
}
