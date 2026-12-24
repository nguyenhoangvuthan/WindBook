package dev.kent.windbook.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Collections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A tapped note marker shows the note as text; every other link is followed. */
@RunWith(AndroidJUnit4::class)
class NoteDeviceTest {
    private val notes = Collections.synchronizedList(mutableListOf<ReaderNote>())
    private val events = Collections.synchronizedList(mutableListOf<String>())
    private val callbacks = object : ReaderHostFragment.Callbacks {
        override fun onLocatorChanged(locatorJson: String, progression: Double, chapterTitle: String?) = Unit
        override fun onLinkFollowed() { events += "link" }
        override fun onNote(note: ReaderNote) { notes += note }
        override fun onCenterTap() { events += "center" }
    }
    private val text = """
        <p>Sup inside<a id="a1" href="c2.xhtml#n1"><sup>1</sup></a> and sup around<sup><a id="a2" href="c2.xhtml#n2">[2]</a></sup>.</p>
        <p>Raised by style<a id="a3" style="vertical-align:super" href="#n3">*</a> and typed<a id="a4" epub:type="noteref" href="c2.xhtml#n4">4</a>.</p>
        <p>Plain number <a id="p1" href="c2.xhtml#n1">1</a> and <a id="p2" href="c2.xhtml#n1">words with a marker<sup>1</sup></a>.</p>
        <p>Points nowhere<sup><a id="a5" href="c2.xhtml#none">5</a></sup> or at a chapter<sup><a id="a6" href="c3.xhtml#whole">6</a></sup>.</p>
        <p id="n3">* A note in the same file.</p><p><sup><a id="back" href="c2.xhtml#n1">7</a></sup> A note that links back.</p>
    """.trimIndent()
    private val noteFile = """
        <p id="n1"><a href="c1.xhtml#a1">1</a>. The first note,&#160;with <i>italics</i>.<img src="x.png" alt="picture"/><script>document.title='x'</script></p>
        <p><a id="n2"></a><a href="c1.xhtml#a2">[2]</a> The second note, see page <a href="c1.xhtml#x">12</a>. ↩</p>
        <div id="n4"><p>Fourth note.</p><p>Its second paragraph.</p></div>
    """.trimIndent()
    private fun book() = LinkedBook(
        listOf(text + LinkedBook.prose("a", 10), noteFile + LinkedBook.prose("b", 10), "<div id=\"whole\">" + LinkedBook.prose("c", 40) + "</div>"),
        listOf("One" to "c1.xhtml", "Two" to "c2.xhtml"), callbacks = callbacks,
    )

    @Test fun markersOpenTheirNoteAsPlainText() = book().use { book ->
        val expected = listOf(
            "a1" to ("1" to "The first note, with italics."),
            "a2" to ("2" to "The second note, see page 12."),
            "a3" to ("*" to "A note in the same file."),
            "a4" to ("4" to "Fourth note.\n\nIts second paragraph."),
        )
        for ((id, note) in expected) {
            notes.clear()
            book.tap(id)
            book.await("the note of $id") { notes.isNotEmpty() }
            assertEquals(id, note, notes.single().label to notes.single().text)
            Thread.sleep(400)
        }
        assertEquals("the page never moved and no menu opened", emptyList<String>(), events.toList())
        val target = notes.single()
        book.run { it.followNote(target) }
        book.awaitTrue("go to note", "document.getElementById('n4')!==null")
        book.await("the way back is offered") { "link" in events }
    }

    @Test fun everythingElseIsFollowed() {
        for (id in listOf("p1", "p2", "a5", "a6", "back")) book().use { book ->
            events.clear()
            book.tap(id)
            book.await("$id is followed") { "link" in events }
            assertTrue("$id is no note: $notes", notes.isEmpty())
        }
    }
}
