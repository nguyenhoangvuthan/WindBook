package dev.kent.windbook.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kent.windbook.core.model.ReaderTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Books made from a PDF by pdftohtml carry the PDF's line breaks as paragraphs; clean layout reads past them. */
@RunWith(AndroidJUnit4::class)
class ConvertedPdfDeviceTest {
    private val converted = "<meta name=\"generator\" content=\"pdftohtml 0.36\"/>"
    private val whole = "The river moved slowly past the old mill, and the children counted every boat until evening came."

    private fun page(body: String, head: String = converted) = LayoutPage(css = "p{margin:1em 0}", body = body, head = head)

    /** Where the first letter of [id] starts, or its last letter ends: "column,line". */
    private fun LayoutPage.at(id: String, last: Boolean = false) = eval(
        "(function(){var t=document.getElementById('$id').lastChild,n=t.length,r=document.createRange();" +
            "r.setStart(t,${if (last) "n-1" else "0"});r.setEnd(t,${if (last) "n" else "1"});var b=r.getBoundingClientRect();return Math.floor(b.left/innerWidth)+','+Math.round(b.bottom)})()",
    )

    private fun LayoutPage.display(id: String) = eval("getComputedStyle(document.getElementById('$id')).display")
    private fun LayoutPage.gap(above: String, below: String) =
        eval("document.getElementById('$below').getBoundingClientRect().top-document.getElementById('$above').getBoundingClientRect().bottom").toDouble()
    private fun LayoutPage.height(id: String) = eval("document.getElementById('$id').getBoundingClientRect().height").toDouble()

    @Test fun aSentenceCutInTwoReadsOn() = page(
        "<p id=\"a\">$whole</p><p id=\"b\">When the model is trained, the first set of data may only contain 0.1%</p><p id=\"c\">fraudulent claims.</p><p id=\"d\">$whole</p>",
    ).use { page ->
        assertEquals(page.at("b", last = true), page.at("c"))
        assertNotEquals("a finished sentence keeps its own paragraph", page.at("a", last = true), page.at("b"))
        assertNotEquals(page.at("c", last = true), page.at("d"))
        assertEquals("the text itself is untouched", "fraudulent claims.", page.eval("document.getElementById('c').textContent"))
    }

    @Test fun aPrintedPagesHeaderInsideASentenceIsSkipped() = page(
        "<p id=\"a\">Each of the observations is then assigned to one of the groups and the</p><p id=\"h\"><a id=\"p86\"></a>3.2 DISTANCE MEASURES</p>" +
            "<p id=\"n\">75</p><p id=\"b\">degree of association is written down for every one of them.</p><p id=\"t\">3.2 DISTANCE MEASURES</p><p>$whole</p>",
    ).use { page ->
        assertEquals(page.at("a", last = true), page.at("b"))
        assertTrue(page.height("n") < 2)
        assertTrue("the section title stays", page.height("t") > 10)
    }

    @Test fun aPrintedPagesHeaderBetweenParagraphsLeavesNoGap() = page(
        "<p id=\"a\">$whole</p><p id=\"h\">3.2 DISTANCE MEASURES</p><p id=\"n\">75</p><p id=\"b\">$whole</p><p>3.2 DISTANCE MEASURES</p><p id=\"c\">$whole</p><p id=\"d\">$whole</p>",
    ).use { page ->
        assertTrue(page.height("h") < 2)
        assertTrue(page.height("n") < 2)
        assertEquals("block", page.display("b"))
        assertEquals("no wider than between any two paragraphs", page.gap("c", "d"), page.gap("a", "b"), 1.0)
    }

    @Test fun contentsRowsGoBackOnOneLine() = page(
        "<p id=\"s1\">4.1.4</p><p id=\"t1\">Predictive Accuracy</p><p id=\"n1\">119</p><p id=\"s2\">4.1.5</p><p id=\"t2\">Charts</p><p id=\"n2\">120</p><p>4.1.6</p><p>Lift</p><p>122</p>",
    ).use { page ->
        assertEquals(page.at("s1", last = true), page.at("t1"))
        assertEquals(page.at("t1", last = true), page.at("n1"))
        assertNotEquals(page.at("n1"), page.at("s2"))
        assertEquals(page.at("s2", last = true), page.at("n2"))
    }

    @Test fun aSelectionDraggedBetweenTwoEntriesStaysThere() = page(
        "<p>$whole</p>" + (1..6).joinToString("\n") { "<p id=\"s$it\">4.1.$it</p>\n<p id=\"t$it\">Predictive Accuracy</p>\n<p id=\"n$it\">11$it</p>" } + "<p>$whole</p>",
    ).use { page ->
        val near = page.eval(
            "(function(){function box(i){return document.getElementById(i).lastChild}var r=document.createRange();r.selectNodeContents(box('t4'));var a=r.getBoundingClientRect();" +
                "r.selectNodeContents(box('t5'));var b=r.getBoundingClientRect(),out=[];for(var y=a.bottom;y<=b.top;y+=1){var c=document.caretRangeFromPoint(a.left+40,y),n=c&&c.startContainer;" +
                "n=n&&(n.nodeType===3?n.parentElement:n);out.push(n?n.id||n.localName:'none')}return Array.from(new Set(out)).join(' ')})()",
        )
        assertTrue(near, near.split(' ').all { it in setOf("s4", "t4", "n4", "s5", "t5", "n5") })
    }

    @Test fun looseCellsOfATableShareLines() = page(
        "<p>$whole</p>" + (1..12).joinToString("") { "<p id=\"x$it\">0.$it</p>" } + "<p id=\"after\">$whole</p>",
    ).use { page ->
        assertEquals(page.at("x1", last = true), page.at("x2"))
        assertEquals("block", page.display("after"))
    }

    @Test fun aHeaderInCapitalsNextToAPageNumberNeedsNoSecondCopy() = page(
        "<p id=\"a\">$whole</p><p id=\"h\">4.6 NAIVE BAYES CLASSIFIERS</p><p id=\"n\">157</p><p id=\"b\">$whole</p>",
    ).use { page ->
        assertTrue(page.height("h") < 2)
        assertTrue(page.height("n") < 2)
    }

    @Test fun numberedTitlesAndCodeLinesAreNotPageHeaders() = page(
        "<p>$whole</p><p id=\"a\">Example for Case 2</p><p>$whole</p><p id=\"b\">Example for Case 3</p><p>$whole</p>" +
            "<p id=\"c\">14 // read the next record</p><p>$whole</p><p id=\"d\">18 // read the next record</p><p>$whole</p>" +
            "<p id=\"e\">Figure 4-11. Sample data</p><p>75</p><p>$whole</p><p id=\"f\">Figure 4-11. Sample data</p><p>$whole</p>" +
            "<p id=\"h\">Security Training | 121</p><p>$whole</p><p id=\"i\">Security Training | 123</p><p>$whole</p>" +
            "<p id=\"j\">42 Chapter 3</p><p>$whole</p><p id=\"k\">44 Chapter 3</p><p>$whole</p>",
    ).use { page ->
        listOf("a", "b", "c", "d", "e", "f").forEach { assertTrue(it, page.height(it) > 10) }
        listOf("h", "i", "j", "k").forEach { assertTrue(it, page.height(it) < 2) }
    }

    @Test fun wrappedCellsStartAtTheEdgeAndKeepLongerCells() = page(
        "<p>$whole</p>" + (1..30).joinToString("") { "<p id=\"x$it\">${if (it % 7 == 0) "6 C 0:754 0:677" else "0.$it"}</p>" } + "<p id=\"after\">$whole</p>",
    ).use { page ->
        assertEquals("inline", page.display("x14"))
        val edge = page.eval("Math.round(document.getElementById('after').getBoundingClientRect().left)").toInt()
        val lefts = page.eval("Math.min.apply(null,Array.from(document.querySelectorAll('[data-wb-flow=cell]')).map(e=>{var r=document.createRange();r.selectNodeContents(e.lastChild);return r.getBoundingClientRect().left}))").toDouble()
        assertEquals(edge.toDouble(), lefts, 1.0)
    }

    @Test fun indexEntriesKeepTheirLines() = page(
        "<p id=\"a\">view composers, Using View Composers to Share Variables with Every View, Binding</p>" +
            "<p id=\"b\">view responses, View responses</p><p id=\"c\">views and how to share them with every other view, Glossary</p><p>$whole</p>" +
            "<p id=\"d\">Outliers and other strange values, see Data mining tasks, outliers</p><p id=\"e\">multiple box plots, see Data graphics,</p><p>$whole</p>",
    ).use { page -> listOf("a", "b", "c", "d", "e").forEach { assertEquals(it, "block", page.display(it)) } }

    @Test fun codeListsAndTitlesKeepTheirLines() = page(
        "<p id=\"a\">INSERT OVERWRITE TABLE partitioned PARTITION (year = 2015) from source_table;</p><p id=\"b\">select name, count from other_table</p>" +
            "<p id=\"c\">There are three kinds of things that a careful reader will look for in the</p><p id=\"d\">\u2022 first of the pages</p><p id=\"e\">$whole</p>",
    ).use { page ->
        listOf("a", "b", "c", "d", "e").forEach { assertEquals(it, "block", page.display(it)) }
    }

    @Test fun otherBooksAndOriginalFormattingStayAsTheyAre() {
        val body = "<p id=\"b\">When the model is trained, the first set of data may only contain 0.1%</p><p id=\"c\">fraudulent claims.</p><p>$whole</p>"
        page(body, head = "").use { assertEquals("block", it.display("c")) }
        page(body).use { page ->
            assertEquals("inline", page.display("c"))
            page.apply(ReaderTypography(originalLayout = true))
            assertEquals("block", page.display("c"))
        }
    }
}
