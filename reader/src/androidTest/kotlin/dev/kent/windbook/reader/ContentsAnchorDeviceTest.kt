package dev.kent.windbook.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Many books point their contents at `<a id="x"></a>`, an element without any width. */
@RunWith(AndroidJUnit4::class)
class ContentsAnchorDeviceTest {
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
}
