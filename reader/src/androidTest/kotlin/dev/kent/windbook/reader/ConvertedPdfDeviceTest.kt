package dev.kent.windbook.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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

    /** Left edge and top of the first letter, and bottom of the last one. */
    private fun LayoutPage.box(id: String) = eval(
        "(function(){var r=document.createRange();r.selectNodeContents(document.getElementById('$id').lastChild);var b=r.getClientRects(),z=b[b.length-1];return [b[0].left,b[0].top,z.bottom].join(' ')})()",
    ).split(' ').map(String::toDouble)

    @Test fun groupsStartAtTheEdgeWithTheSpaceOfParagraphs() = page(
        "<p id=\"a\">$whole</p>\n<p id=\"b\">$whole</p>\n<p id=\"s1\">4.1.4</p>\n<p>Predictive Accuracy</p>\n<p id=\"n1\">119</p>\n<p id=\"s2\">4.1.5</p>\n<p>Charts</p>\n<p id=\"n2\">120</p>\n" +
            "<p id=\"s3\">4.1.6</p>\n<p>Lift</p>\n<p id=\"n3\">122</p>\n<p id=\"c\">$whole</p>\n<p id=\"d\">When the model is trained, the first set of data may only contain some</p>\n<p id=\"e\">fraudulent claims.</p>\n" +
            "<p id=\"f\">When the model is used, the second set of data may also contain the</p>\n<p id=\"g\">honest claims.</p>\n<p id=\"h\">$whole</p>",
    ).use { page ->
        val edge = page.box("a")[0]
        listOf("s1", "s2", "s3", "c", "d", "f", "h").forEach { assertEquals(it, edge, page.box(it)[0], 1.0) }
        val space = page.box("b")[1] - page.box("a")[2]
        listOf("b" to "s1", "n1" to "s2", "n2" to "s3", "n3" to "c", "c" to "d", "e" to "f", "g" to "h")
            .forEach { (above, below) -> assertEquals("$above to $below", space, page.box(below)[1] - page.box(above)[2], 1.5) }
    }

    @Test fun aSentenceCutInTwoReadsOn() = page(
        "<p id=\"a\">$whole</p><p id=\"b\">When the model is trained, the first set of data may only contain 0.1%</p><p id=\"c\">fraudulent claims.</p><p id=\"d\">$whole</p>",
    ).use { page ->
        assertEquals(page.at("b", last = true), page.at("c"))
        assertNotEquals("a finished sentence keeps its own paragraph", page.at("a", last = true), page.at("b"))
        assertNotEquals(page.at("c", last = true), page.at("d"))
        assertEquals("the text itself is untouched", "fraudulent claims.", page.eval("document.getElementById('c').textContent"))
    }

    @Test fun aWordCutAtItsHyphenStaysInsideTheColumn() = page(
        "<p id=\"a\">$whole</p>" + (0..12).joinToString("\n") { "<p>${"We ".repeat(it)}always add the word to every one of these long state-</p>\n<p class=\"t\">ments within its scope and never think about it again.</p>" },
    ).use { page ->
        val edge = page.box("a")[0]
        val least = page.eval("Math.min.apply(null,Array.from(document.querySelectorAll('.t')).map(e=>Math.min.apply(null,Array.from(e.getClientRects()).map(r=>r.left%innerWidth))))").toDouble()
        assertTrue("$least is left of $edge", least >= edge - 1)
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
        listOf("a", "b").forEach { assertTrue("$it is hidden", page.height(it) > 10) }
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

    /** Where a selection handle dropped at each point between two rows would land, on a later page of the chapter. */
    private fun LayoutPage.strays(from: String, to: String, allowed: String): String {
        eval("document.scrollingElement.scrollLeft=Math.floor((document.getElementById('$from').getClientRects()[0].left+scrollX)/innerWidth)*innerWidth;1")
        Thread.sleep(300)
        return eval(
            "(function(){function box(i){var r=document.createRange();r.selectNodeContents(document.getElementById(i).lastChild);return r.getBoundingClientRect()}" +
                "var a=box('$from'),b=box('$to'),out={};if(a.left<0||a.left>innerWidth||b.bottom<=a.bottom)return 'rows are not on one page';" +
                "[5,60,150,250,innerWidth-a.left-25].forEach(function(x){for(var y=a.top+2;y<b.bottom-2;y+=1){var c=document.caretRangeFromPoint(a.left+x,y),n=c&&c.startContainer;" +
                "n=n&&(n.nodeType===3?(n.data.trim()?n.parentElement:n.previousElementSibling||n.parentElement):n);var k=n?n.id||n.localName:'none';" +
                "if(!/$allowed/.test(k)){k+='@'+Math.round(x);(out[k]=out[k]||[]).push(Math.round(y-a.bottom))}}});" +
                "return Object.keys(out).map(function(k){return k+':'+out[k][0]+'..'+out[k][out[k].length-1]+'('+out[k].length+')'}).join(' ')})()",
        )
    }

    @Test fun aSelectionDroppedNearAContentsRowStaysThere() = page(
        LayoutPage.PROSE + (1..90).joinToString("\n") { "<p id=\"s$it\">4.1.$it</p>\n<p id=\"t$it\">Predictive Accuracy</p>\n<p id=\"n$it\">11$it</p>" } + "<p>$whole</p>",
    ).use { page ->
        // The list runs over several pages; take two rows in the middle of one of them.
        val row = page.eval("(function(){for(var i=50;i<80;i++){var a=document.getElementById('t'+i).getBoundingClientRect(),b=document.getElementById('t'+(i+1)).getBoundingClientRect();if(b.top>a.top&&a.top>innerHeight/3)return i}})()").toInt()
        assertEquals("", page.strays("t$row", "t${row + 1}", "^[stn](${row - 1}|$row|${row + 1})\$"))
    }

    @Test fun aSelectionDroppedNearAJoinedSentenceStaysThere() = page(
        LayoutPage.PROSE + "<p id=\"a\">Each of the observations is then assigned to one of the groups and the</p>\n<p id=\"b\">degree of association.</p>\n" +
            "<p id=\"c\">Every one of the observations is later compared with all of the others by</p>\n<p id=\"d\">the same measure.</p>\n<p>$whole</p>",
    ).use { page -> assertEquals("", page.strays("a", "d", "^[abcd]\$")) }

    /** A long press on word [id], then a real drag of the end handle to [dx], [dy]: how far start and end of the selection moved, and the windows of its menu and handles. */
    private fun LayoutPage.drag(id: String, dx: Int, dy: Int): Triple<Int, Int, Int> {
        fun shell(command: String) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
            .let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).bufferedReader().use { r -> r.readText() } }
        fun numbers(script: String) = eval(script).split(' ').map(String::toDouble)
        val scale = eval("devicePixelRatio").toDouble()
        val (left, top) = origin()
        val state = "(function(){var s=getSelection();if(s.isCollapsed)return '-1 -1 0 0';var r=s.getRangeAt(0),b=Array.from(r.getClientRects()).filter(function(q){return q.width>1}),z=b[b.length-1];function at(n,o){var w=document.createRange();w.setStart(document.body,0);w.setEnd(n,o);return w.toString().length}" +
            "return [at(r.startContainer,r.startOffset),at(r.endContainer,r.endOffset),z.right,z.bottom].join(' ')})()"
        val word = numbers("(function(){getSelection().removeAllRanges();var b=document.getElementById('$id').getClientRects()[0];return [b.left+50,(b.top+b.bottom)/2].join(' ')})()").let { (x, y) -> listOf(left + (x * scale).toInt(), top + (y * scale).toInt()) }
        shell("input swipe ${word[0]} ${word[1]} ${word[0]} ${word[1]} 700"); Thread.sleep(600)
        val before = numbers(state)
        assertTrue("nothing was selected at $word", before[1] > before[0])
        val x = left + (before[2] * scale).toInt() + 20; val y = top + (before[3] * scale).toInt() + 26
        shell("input swipe $x $y ${x + dx} ${y + dy} 600"); Thread.sleep(900)
        val after = numbers(state)
        return Triple((after[0] - before[0]).toInt(), (after[1] - before[1]).toInt(), Regex("Window #\\d+ Window\\{\\S+ u0 PopupWindow").findAll(shell("dumpsys window windows")).count())
    }

    /** `caretRangeFromPoint` answers well where a real drag does not, so this one uses touches. */
    @Test fun aRealDragOfASelectionKeepsItsStartAndItsMenu() = page(
        LayoutPage.PROSE + (1..90).joinToString("\n") { "<p id=\"s$it\">4.1.$it</p>\n<p id=\"t$it\">Predictive Accuracy</p>\n<p id=\"n$it\">11$it</p>" } + "<p>$whole</p>",
    ).use { page ->
        page.eval("document.scrollingElement.scrollLeft=Math.floor((document.getElementById('t60').getClientRects()[0].left+scrollX)/innerWidth)*innerWidth;1")
        Thread.sleep(300)
        val row = page.eval("(function(){for(var i=45;i<80;i++){var a=document.getElementById('t'+i).getBoundingClientRect();if(a.left>0&&a.left<innerWidth&&a.top>innerHeight/4)return i}})()").toInt()
        listOf(0 to 90, 60 to 130, 30 to 170).forEachIndexed { i, (dx, dy) ->
            val (start, end, windows) = page.drag("t${row + i}", dx, dy)
            assertEquals("start of drag $i", 0, start)
            assertTrue("end of drag $i moved by $end", end > 0)
            assertTrue("two handles and the menu, not $windows windows", windows >= 3)
        }
    }

    @Test fun whatIsAddedToTheChapterLaterIsShown() = page(
        "<p id=\"a\">When the model is trained, the first set of data may only contain some</p>\n<p id=\"b\">fraudulent claims.</p>\n<p>$whole</p>",
    ).use { page ->
        page.eval("(function(){var d=document.createElement('div');d.id='late';d.textContent='highlight';document.body.append(d)})()")
        Thread.sleep(200)
        assertTrue(page.height("late") > 10)
        assertEquals("the chapter's own tree is untouched", "html>body>p", page.eval("(function(){var e=document.getElementById('b'),o=[];for(;e;e=e.parentElement)o.unshift(e.localName);return o.join('>')})()"))
    }

    /** Only elements and text can be given to a slot; one refused node must not take the chapter with it. */
    @Test fun commentsInTheFileHideNothing() = page(
        "<!-- one --><p id=\"a\">When the model is trained, the first set of data may only contain some</p><!-- two -->\n<p id=\"b\">fraudulent claims.</p>\n<!-- three --><?four five?><p id=\"c\">$whole</p>",
    ).use { page ->
        page.eval("document.body.append(document.createComment('late'),Object.assign(document.createElement('div'),{id:'late',textContent:'highlight'}));1")
        Thread.sleep(200)
        listOf("a", "b", "c", "late").forEach { assertTrue("$it is hidden", page.height(it) > 10) }
        assertEquals(page.at("a", last = true).substringBefore(','), page.at("b").substringBefore(','))
    }

    /** Everything in its place, as in the same file without the repair. */
    @Test fun originalFormattingShowsEveryParagraphWhereTheFilePutsIt() {
        val body = "<p>$whole</p>\n<p>4.1.4</p>\n<p>Predictive Accuracy</p>\n<p>119</p>\n<p>4.1.5</p>\n<p>Charts</p>\n<p>120</p>\n<p>4.1.6</p>\n<p>Lift</p>\n<p>122</p>\n" +
            "<p>When the model is trained, the first set of data may only contain some</p>\n<p>fraudulent claims.</p>\n<p>$whole</p>"
        fun places(head: String) = LayoutPage(css = "p{margin:1em 0}", body = body, head = head, typography = ReaderTypography(originalLayout = true)).use {
            it.eval("Array.from(document.querySelectorAll('p')).map(function(p){var b=p.getBoundingClientRect();return [b.left,b.top,b.width,b.height].map(Math.round).join(',')}).join(' ')")
        }
        assertEquals(places(""), places(converted))
    }

    /** Justified lines stretch their spaces, so spaces inside a hidden header would open a hole in the line. */
    @Test fun wordsCloseUpAroundAPrintedPagesHeader() = page(
        (0..7).joinToString("\n") { "<p id=\"a$it\">${"And ".repeat(it)}people make mistakes and it is a part of being human, so many application designs</p>\n<p id=\"h$it\">${2 * it + 28} PART 1 <b>Introducing AI</b></p>\n" +
            "<p id=\"b$it\">assume that they do not make mistakes of any sort at all, or at least say so.</p>" } + "<p>$whole</p>",
    ).use { page ->
        assertTrue("the header is hidden", page.height("h3") < 2)
        val worst = page.eval(
            "(function(){function box(t,i){var r=document.createRange();r.setStart(t,i);r.setEnd(t,i+1);return r.getBoundingClientRect()}var out=[];" +
                "for(var i=0;i<8;i++){var a=document.getElementById('a'+i).lastChild,b=document.getElementById('b'+i).lastChild,s=a.length-8;var p=box(a,s-1),q=box(a,s+1),x=box(a,a.length-1),y=box(b,0);" +
                "if(Math.abs(p.top-y.top)<2&&p.left<y.left)out.push((y.left-x.right)-(q.left-p.right))}return out.length?Math.max.apply(null,out.map(Math.abs)):-1})()",
        ).toDouble()
        assertTrue("$worst px more than between other words", worst in 0.0..1.5)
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
        listOf("a", "b").forEach { assertTrue("$it is hidden", page.height(it) > 10) }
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
