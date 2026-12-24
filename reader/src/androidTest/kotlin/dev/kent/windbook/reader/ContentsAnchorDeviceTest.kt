package dev.kent.windbook.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Many books point their contents at `<a id="x"></a>`, an element without any width. */
@RunWith(AndroidJUnit4::class)
class ContentsAnchorDeviceTest {
    @Test fun theCurrentEntryIsFoundByFileAndAnchorNotByTitle() {
        val part = { name: String -> "<p><a id=\"$name\"></a>Exercises</p>" + LinkedBook.prose(name, 25) }
        val chapters = listOf(LinkedBook.prose("intro", 3), LinkedBook.prose("lead", 25) + part("x") + part("y"), LinkedBook.prose("rest", 25))
        LinkedBook(chapters, listOf("Exercises" to "c1.xhtml", "Exercises" to "c2.xhtml#x", "Exercises" to "c2.xhtml#y")).use { book ->
            val reader = ReaderNavigationController(book.session)
            val entries = runBlocking { reader.contents() }
            fun at(file: String, id: String): Int {
                assertNotEquals(NavigationResult.FAILED, book.run { it.navigate("""{"href":"OEBPS/$file.xhtml","type":"application/xhtml+xml","locations":{"fragments":["$id"]}}""") })
                val current = book.run { host -> reader.currentEntry(entries, book.locator()) { host.lastReachedAnchor(it) } ?: "none" }
                return entries.indexOfFirst { it.id == current }
            }
            assertEquals("start of the book", 0, at("c1", "intro1"))
            assertEquals("before the first anchor the earlier chapter goes on", 0, at("c2", "lead2"))
            assertEquals(1, at("c2", "x10"))
            // An entry that starts lower on the page now shown already counts as the current one.
            val sharesPage = { "(function(){const p=e=>Math.floor(document.getElementById(e).getBoundingClientRect().left/innerWidth+.01);return p('x20')+','+p('y');})()" }
            val now = at("c2", "x20")
            val (paragraph, anchor) = book.eval(sharesPage()).split(',').map(String::toInt)
            assertEquals("x20 on page $paragraph, y on page $anchor", if (anchor <= 0) 2 else 1, now)
            assertEquals(2, at("c2", "y20"))
            assertEquals("a file without entries continues the chapter", 2, at("c3", "rest20"))
        }
    }

    @Test fun contentsEntryAtAnEmptyAnchorArrives() {
        val body = LinkedBook.prose("a", 20) + "<h2 id=\"head\"><a id=\"x\"></a>The second part</h2>" + LinkedBook.prose("b", 20) + "<div id=\"block\"></div>" + LinkedBook.prose("d", 20)
        LinkedBook(listOf(LinkedBook.prose("c", 5), body), listOf("One" to "c1.xhtml", "Two" to "c2.xhtml#x", "Three" to "c2.xhtml#block", "Gone" to "c2.xhtml#missing")).use { book ->
            val entries = runBlocking { ReaderNavigationController(book.session).contents() }
            assertEquals("true", book.eval("document.getElementById('c1')!==null"))
            for ((index, near) in listOf(1 to "head", 2 to "d1")) {
                val from = System.currentTimeMillis()
                val result = book.run { it.navigate(entries[index].locatorJson!!) }
                val took = System.currentTimeMillis() - from
                assertEquals(entries[index].title, NavigationResult.COMPLETED, result)
                assertTrue("${entries[index].title} took $took ms", took < 3000)
                assertEquals("true", book.eval("(function(){const r=document.getElementById('$near').getBoundingClientRect();return r.left<innerWidth&&r.right>0;})()"))
            }
            assertEquals("an anchor that does not exist is still a failure", NavigationResult.FAILED, book.run { it.navigate(entries[3].locatorJson!!) })
        }
    }

    @Test fun anAnchorThatIsNotOnAnyPageIsNeverCurrent() {
        val body = LinkedBook.prose("a", 25) + "<p id=\"x\">Part</p>" + LinkedBook.prose("b", 25) + "<a id=\"h\" style=\"display:none\"></a>"
        LinkedBook(listOf(body), listOf("Start" to "c1.xhtml", "Part" to "c1.xhtml#x", "Hidden" to "c1.xhtml#h")).use { book ->
            assertEquals("none", book.run { host -> host.lastReachedAnchor(listOf("x", "h"))?.toString() ?: "none" })
        }
    }
}
