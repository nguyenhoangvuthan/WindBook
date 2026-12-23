package dev.kent.windbook.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Collections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Following a link tells the app that the reader left a place, and only when the page really moved. */
@RunWith(AndroidJUnit4::class)
class LinkDeviceTest {
    private val events = Collections.synchronizedList(mutableListOf<String>())
    private val callbacks = object : ReaderHostFragment.Callbacks {
        override fun onLocatorChanged(locatorJson: String, progression: Double, chapterTitle: String?) {
            events += "at " + locatorJson.toLocatorOrNull()!!.let { "${it.href} ${it.locations.progression}" }
        }
        override fun onLinkFollowed() { events += "link" }
        override fun onCenterTap() { events += "center" }
    }
    private fun LinkedBook.shown(id: String) = "(function(){const e=document.getElementById('$id');if(!e)return false;const r=e.getBoundingClientRect();return r.left<innerWidth&&r.right>0&&scrollX>=0;})()"

    private fun book() = LinkedBook(
        listOf(
            "<p>See <a id=\"other\" href=\"c2.xhtml#far\">the other file</a> or <a id=\"same\" href=\"#later\">a later page</a> or <a id=\"here\" href=\"#top\">this page</a> or <a id=\"out\" href=\"https://example.org/\">the web</a>.</p><p id=\"top\">Here.</p>" +
                LinkedBook.prose("a", 40) + "<p id=\"later\">Later.</p>" + LinkedBook.prose("b", 10),
            LinkedBook.prose("c", 40) + "<p id=\"far\">Far.</p>" + LinkedBook.prose("d", 10),
        ),
        listOf("One" to "c1.xhtml", "Two" to "c2.xhtml"), callbacks = callbacks,
    )

    @Test fun aLinkToAnotherFileReportsTheJumpBeforeTheNewPlace() = book().use { book ->
        val before = events.size
        book.tap("other")
        book.awaitTrue("the linked paragraph is shown", book.shown("far"))
        book.await("the jump is reported") { "link" in events }
        val tail = events.drop(before)
        assertEquals("reported once, first: $tail", 0, tail.indexOf("link"))
        assertEquals(1, tail.count { it == "link" })
        assertTrue("then the new place: $tail", tail.last().contains("c2.xhtml"))
    }

    @Test fun aLinkInsideTheFileReportsTheJumpAndLandsOnAWholePage() = book().use { book ->
        book.tap("same")
        book.awaitTrue("the linked paragraph is shown", book.shown("later"))
        book.await("the jump is reported") { "link" in events }
        assertEquals("true", book.eval("Math.abs(scrollX/innerWidth-Math.round(scrollX/innerWidth))<.05"))
        assertTrue(events.indexOf("link") < events.lastIndex)
    }

    @Test fun aLinkThatMovesNothingIsNoJumpEvenAfterThePageIsTurned() = book().use { book ->
        book.tap("here")
        Thread.sleep(1000)
        book.run { it.turnPage(true) }
        Thread.sleep(1500)
        assertEquals(0, events.count { it == "link" })
        assertTrue(events.last().startsWith("at"))
    }

    @Test fun anExternalLinkDoesNothing() = book().use { book ->
        val before = events.toList()
        book.tap("out")
        Thread.sleep(1500)
        assertEquals(before, events.toList())
        assertEquals("true", book.eval("document.getElementById('top')!==null"))
    }

    /** Clean layout takes the book's blue away; a link in a sentence must still look like something to tap. */
    @Test fun onlyLinksInRunningTextAreUnderlined() = LinkedBook(
        listOf(
            "<h2><a id=\"title\" href=\"c2.xhtml#d1\">A title that leads back to the list</a></h2>" +
                "<p>The river is told of <a id=\"text\" href=\"c2.xhtml#d1\">in another chapter</a> of this book" +
                "<a id=\"note\" href=\"c2.xhtml#d2\"><sup>4</sup></a>, or <a id=\"typed\" epub:type=\"noteref\" href=\"c2.xhtml#d2\">note</a>, or on <a id=\"web\" href=\"https://example.org/\">the web</a>.</p>" +
                "<p><a id=\"entry\" href=\"c2.xhtml#d1\">Chapter two, in a list of contents</a></p>" +
                "<p>2. <a id=\"numbered\" href=\"c2.xhtml#d1\">Chapter two</a> 17</p>" + LinkedBook.prose("a", 6),
            LinkedBook.prose("d", 4),
        ),
        listOf("One" to "c1.xhtml", "Two" to "c2.xhtml"), callbacks = callbacks,
    ).use { book ->
        fun line(id: String) = book.eval("getComputedStyle(document.getElementById('$id')).textDecorationLine")
        assertEquals("underline", line("text"))
        for (id in listOf("title", "note", "typed", "web", "entry", "numbered")) assertEquals(id, "none", line(id))
        book.scenario.onFragment { it.applyTypography(dev.kent.windbook.core.model.ReaderTypography(originalLayout = true), false) }
        book.awaitTrue("the book's own style is back", "getComputedStyle(document.getElementById('entry')).textDecorationLine==='underline'")
        assertEquals("none of ours", "auto", book.eval("getComputedStyle(document.getElementById('text')).textUnderlineOffset"))
    }
}
