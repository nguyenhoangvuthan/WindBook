package dev.kent.windbook.notes

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.kent.windbook.core.model.*
import dev.kent.windbook.core.model.notes.ExportNote
import dev.kent.windbook.core.model.notes.NoteLocation
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotesExportTest {
    @get:Rule val compose = createComposeRule()

    @Test fun dialogOffersAllBooksAndEachBookWithNotes() {
        var chosen: String? = "unset"
        compose.setContent {
            ExportNotesDialog(listOf(ExportChoice("b1", "Sách một"), ExportChoice("b2", "Book two")), onChoose = { chosen = it }, onDismiss = {})
        }
        compose.onNodeWithText("Export notes as Markdown").assertIsDisplayed()
        compose.onNodeWithText("All books").assertIsDisplayed()
        compose.onNodeWithText("Sách một").assertIsDisplayed()
        compose.onNodeWithText("Book two").assertIsDisplayed()
        compose.onNodeWithText(
            "Markdown is for reading and sharing. It is not a backup and cannot be restored into Updraft.", substring = true,
        ).assertIsDisplayed()
        compose.onNodeWithText("Book two").performClick()
        assertEquals("b2", chosen)
        compose.onNodeWithText("All books").performClick()
        assertNull(chosen)
    }

    private fun epub(locations: String) =
        """{"href":"c.xhtml","type":"application/xhtml+xml","locations":$locations,"text":{"highlight":"q"}}"""

    @Test fun epubPercentPrefersTotalProgressionThenProgressionElseNull() {
        assertEquals(40, epubPercent(epub("""{"progression":0.9,"totalProgression":0.4}""")))
        assertEquals(90, epubPercent(epub("""{"progression":0.9}""")))
        assertEquals(100, epubPercent(epub("""{"totalProgression":1.7}""")))
        assertNull(epubPercent(epub("{}")))
        assertNull(epubPercent("not json"))
    }

    @Test fun annotationsBecomeExportBooksWithOneBasedPagesAndLocatorPercent() {
        val pdf = PdfTextAnnotation("p", "b1", "sha", PdfTextAnchor(page = 11, width = 4f, height = 6f, rects = listOf(PdfTextRect(.1f, .1f, .2f, .2f)), quote = "pq"),
            "pq", AnnotationColor.BLUE, "pb", 5, 6, "Sách")
        val locator = epub("""{"totalProgression":0.255}""")
        val ep = PdfTextAnnotation("e", "b2", "sha2", null, "q", AnnotationColor.GOLD, null, 7, 8, "Book", "EPUB_TEXT",
            EpubTextAnchor(href = "c.xhtml", locatorJson = locator, quote = "q"))
        val broken = PdfTextAnnotation("x", "b2", "sha2", null, "lost", AnnotationColor.PINK, "kept", 9, 9, "Book", "EPUB_TEXT", null)
        val books = exportBooks(listOf(pdf, ep, broken), mapOf("b1" to "Tác giả", "b2" to null))
        assertEquals(listOf("Sách", "Book"), books.map { it.title })
        assertEquals(listOf("Tác giả", null), books.map { it.author })
        assertEquals(ExportNote("pq", "pb", "blue", NoteLocation.PdfPage(12), 5), books[0].notes.single())
        assertEquals(NoteLocation.EpubPlace("c.xhtml", 26), books[1].notes[0].location)
        assertEquals(ExportNote("lost", "kept", "pink", NoteLocation.EpubPlace(LOCATION_UNAVAILABLE, null), 9), books[1].notes[1])
    }

    @Test fun fileNameUsesLocalDate() {
        // 2026-11-28 23:30 UTC is already the 29th in Ho Chi Minh City.
        val at = 1_795_908_600_000L
        assertEquals("Updraft-notes-2026-11-28.md", exportFileName(at, ZoneId.of("UTC")))
        assertEquals("Updraft-notes-2026-11-29.md", exportFileName(at, ZoneId.of("Asia/Ho_Chi_Minh")))
    }
}
