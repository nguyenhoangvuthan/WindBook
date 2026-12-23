package dev.kent.windbook.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kent.windbook.core.model.ReaderTypography
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The number of pages left is the number of page turns to the next file, whatever changes the layout. */
@RunWith(AndroidJUnit4::class)
class PagesLeftDeviceTest {
    private val left = AtomicReference<Int?>()
    private val callbacks = object : ReaderHostFragment.Callbacks {
        override fun onLocatorChanged(locatorJson: String, progression: Double, chapterTitle: String?) = Unit
        override fun onPagesLeft(count: Int?) { left.set(count) }
        override fun onCenterTap() = Unit
    }

    /** Waits until the count has not changed for a second. */
    private fun LinkedBook.settled(): Int {
        var last: Int? = null
        var since = System.currentTimeMillis()
        await("the pages are counted", 12_000) {
            val now = left.get()
            if (now != last) { last = now; since = System.currentTimeMillis() }
            now != null && System.currentTimeMillis() - since > 1000
        }
        return last!!
    }

    @Test fun countsDownToTheNextFileAndFollowsTheTextSizeWithoutAPageTurn() =
        LinkedBook(listOf(LinkedBook.prose("a", 24), LinkedBook.prose("b", 3)), listOf("One" to "c1.xhtml", "Two" to "c2.xhtml"), callbacks = callbacks).use { book ->
            val normal = book.settled()
            assertTrue("a chapter of several pages: $normal", normal >= 2)
            // The reader stays on the first page, so Readium reports no new location.
            book.scenario.onFragment { it.applyTypography(ReaderTypography(size = 160), false) }
            Thread.sleep(500)
            val large = book.settled()
            assertTrue("larger text needs more pages: $large > $normal", large > normal)
            for (expected in large - 1 downTo 0) {
                assertTrue(book.run { it.turnPage(true) })
                Thread.sleep(300)
                assertEquals(expected, book.settled())
            }
            assertEquals("true", book.eval("document.getElementById('a1')!==null"))
            book.run { it.turnPage(true) }
            book.awaitTrue("the next file follows the last page", "document.getElementById('b1')!==null")
        }
}
