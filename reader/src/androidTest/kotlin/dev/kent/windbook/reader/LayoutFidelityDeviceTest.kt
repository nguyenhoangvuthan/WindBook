package dev.kent.windbook.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.kent.windbook.core.model.ReaderAlign
import dev.kent.windbook.core.model.ReaderColors
import dev.kent.windbook.core.model.ReaderTypography
import dev.kent.windbook.reader.LayoutPage.Companion.PROSE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Clean layout tidies body text but keeps what the book sets apart on purpose. */
@RunWith(AndroidJUnit4::class)
class LayoutFidelityDeviceTest {
    private fun LayoutPage.css(id: String, property: String) = eval("getComputedStyle(document.getElementById('$id')).$property")
    private fun LayoutPage.align(id: String) = css(id, "textAlign")
    private fun LayoutPage.size(id: String) = css(id, "fontSize").removeSuffix("px").toDouble()
    private fun LayoutPage.rem() = eval("getComputedStyle(document.documentElement).fontSize").removeSuffix("px").toDouble()
    private fun LayoutPage.mark(id: String, name: String) = eval("document.getElementById('$id').getAttribute('data-wb-$name')")
    private fun LayoutPage.markCount() = eval(
        "Array.from(document.querySelectorAll('*')).filter(e=>Array.from(e.attributes).some(a=>a.name.startsWith('data-wb-'))).length",
    )

    @Test fun keepsStyledTitlesAndAlignment() = LayoutPage(
        css = ".t{text-align:center;font-size:1.5em}.c{text-align:center}.r{text-align:right}.i span{font-size:1.4em}",
        body = "<p id=\"t\" class=\"t\">Chapter One</p><p id=\"c\" class=\"c\">* * *</p><p id=\"inner\" class=\"i\"><span>Inner title</span></p>$PROSE<p id=\"r\" class=\"r\">The author</p>",
    ).use { page ->
        val rem = page.rem()
        assertEquals("center", page.align("t"))
        assertEquals(1.45 * rem, page.size("t"), 0.06 * rem)
        assertEquals("center", page.align("c"))
        assertEquals(rem, page.size("c"), 0.1)
        assertEquals("right", page.align("r"))
        assertEquals("0", page.mark("inner", "head"))
        assertEquals("justify", page.align("b1"))
        assertEquals(rem, page.size("b1"), 0.1)
        assertEquals("only the four special paragraphs are marked", "4", page.markCount())
    }

    @Test fun capsHugeTitlesAndFollowsTheReadersSize() = LayoutPage(
        css = ".t{font-size:4em}", body = "<p id=\"t\" class=\"t\">One</p>$PROSE",
    ).use { page ->
        val rem = page.rem()
        assertEquals(1.75 * rem, page.size("t"), 0.1)
        page.apply(ReaderTypography(size = 150))
        assertEquals(1.5 * rem, page.rem(), 0.1)
        assertEquals(1.75 * 1.5 * rem, page.size("t"), 0.1)
    }

    @Test fun chapterCentredThroughoutIsStillJustified() = LayoutPage(
        css = "body{text-align:center}.t{font-size:1.5em}",
        body = "<p id=\"t\" class=\"t\">One</p><p id=\"d\">'Home,' he said.</p><p id=\"stars\">* * *</p>$PROSE",
    ).use { page ->
        assertEquals("justify", page.align("b1"))
        assertEquals("short dialogue follows the body text", "justify", page.align("d"))
        assertEquals("center", page.align("t"))
        assertEquals("center", page.align("stars"))
    }

    @Test fun leftAlignmentReachesEveryRunningTextAndKeepsWhatTheBookSetsApart() = LayoutPage(
        css = "body{text-align:center}.t{font-size:1.5em}",
        body = "<p id=\"t\" class=\"t\">One</p><p id=\"d\">'Home,' he said.</p><p id=\"stars\">* * *</p>$PROSE",
    ).use { page ->
        page.apply(ReaderTypography(align = ReaderAlign.LEFT))
        assertEquals("start", page.align("b1"))
        assertEquals("start", page.align("d"))
        assertEquals("center", page.align("t"))
        assertEquals("center", page.align("stars"))
        page.apply(ReaderTypography(align = ReaderAlign.LEFT, colors = ReaderColors.SOFT_DARK))
        assertEquals("rgb(33, 29, 25)", page.eval("getComputedStyle(document.documentElement).backgroundColor"))
        assertEquals("rgb(217, 206, 188)", page.css("b1", "color"))
        page.apply(ReaderTypography())
        assertEquals("justify", page.align("b1"))
    }

    @Test fun pageOfShortCentredLinesStaysCentred() = LayoutPage(
        css = "body{text-align:center}", body = "<p id=\"a\">A Novel</p><p id=\"b\">The Author</p><p>The Publisher</p>",
    ).use { page ->
        assertEquals("center", page.align("a"))
        assertEquals("center", page.align("b"))
    }

    /** Readium only stops alignment set on a paragraph or the body, not one inherited from a wrapper. */
    @Test fun textCentredByAWrapperIsStillJustified() = LayoutPage(
        css = ".w{text-align:center}",
        body = "<div class=\"w\"><p id=\"s\">* * *</p>$PROSE<p id=\"d\">'Home,' he said.</p><table><tr><td><p id=\"cell\">${"A long centred cell. ".repeat(20)}</p></td></tr></table></div>",
    ).use { page ->
        assertEquals("justify", page.align("b1"))
        assertEquals("justify", page.align("d"))
        assertEquals("center", page.align("s"))
        assertEquals("tables keep the book's alignment", "center", page.align("cell"))
    }

    @Test fun justifiedTextInsideACentredWrapperStaysJustified() = LayoutPage(
        css = ".w{text-align:center}.w p{text-align:justify}", body = "<div class=\"w\">$PROSE</div>",
    ).use { page -> assertEquals("justify", page.align("b1")) }

    /** A dedication or copyright page is often one block of short lines. */
    @Test fun centredBlockOfShortLinesStaysCentred() = LayoutPage(
        css = ".c{text-align:center}",
        body = "<div id=\"v\" class=\"c\">${"Published in the spring of that year<br/>".repeat(12)}</div>$PROSE",
    ).use { page -> assertEquals("center", page.align("v")) }

    @Test fun titlesDoNotDependOnTheReadersFontSize() {
        for (size in listOf(80, 150)) LayoutPage(
            css = ".t{font-size:24px}.o{font-size:16px}",
            body = "<p id=\"t\" class=\"t\">Chapter One</p><p id=\"o\" class=\"o\">An ordinary short line.</p>$PROSE",
            typography = ReaderTypography(size = size),
        ).use { page ->
            assertEquals("title at $size %", "3", page.mark("t", "head"))
            assertEquals("ordinary line at $size %", "null", page.mark("o", "head"))
        }
    }

    @Test fun smallCodeDoesNotTurnProseIntoTitles() = LayoutPage(
        css = ".code{font-size:.8em}",
        body = "<p id=\"t\" style=\"font-size:1.5em\">Loops</p><p id=\"o\">Compile it and run the result.</p>$PROSE" +
            "<p class=\"code\">for (int index = 0; index != count; index++) total += values[index];</p>".repeat(150),
    ).use { page ->
        assertEquals("null", page.mark("o", "head"))
        assertEquals("3", page.mark("t", "head"))
    }

    @Test fun keepsCentredImageParagraphs() = LayoutPage(
        css = ".c{text-align:center}", body = "<p id=\"i\" class=\"c\"><img src=\"a.png\" alt=\"\"/></p>$PROSE",
        images = mapOf("a.png" to LayoutPage.png()),
    ).use { page -> assertEquals("center", page.align("i")) }

    @Test fun resetsTightLetterSpacing() = LayoutPage(
        css = ".k{letter-spacing:-1px}", body = "<p id=\"k\" class=\"k\">Letters pushed together by the publisher.</p>$PROSE",
    ).use { page -> assertTrue(page.css("k", "letterSpacing") in listOf("normal", "0px")) }

    @Test fun cellTextIsNotAHeading() = LayoutPage(
        css = "td p{font-size:1.5em}", body = "<table><tr><td><p id=\"cell\">Total</p></td></tr></table>$PROSE",
    ).use { page -> assertEquals("null", page.mark("cell", "head")) }

    @Test fun originalFormattingIsUntouchedAndSwitchesWithoutReload() = LayoutPage(
        css = ".t{text-align:center;font-size:4em}", body = "<p id=\"t\" class=\"t\">One</p>$PROSE",
        typography = ReaderTypography(originalLayout = true),
    ).use { page ->
        assertEquals(4 * page.rem(), page.size("t"), 0.1)
        page.apply(ReaderTypography())
        assertEquals("center", page.align("t"))
        assertEquals(1.75 * page.rem(), page.size("t"), 0.1)
    }

    @Test fun marksChangeNoText() = LayoutPage(
        css = ".t{text-align:center;font-size:1.5em}", body = "<p id=\"t\" class=\"t\">Dế Mèn</p>$PROSE",
    ).use { page ->
        assertEquals("center", page.align("t"))
        val source = ("Dế Mèn" + PROSE.replace(Regex("<[^>]+>"), ""))
        // Readium appends its own zero-width page filler.
        assertEquals(source, page.eval("document.body.textContent").replace("\u200B", ""))
        assertEquals("0", page.eval("document.querySelectorAll('body p[style]').length"))
    }

    @Test fun chapterOverTheLimitStaysPlain() = LayoutPage(
        css = ".t{text-align:center}", body = "<p id=\"t\" class=\"t\">One</p>" + "<p>x</p>".repeat(6000),
    ).use { page ->
        assertEquals("0", page.markCount())
        val style = page.eval("document.documentElement.getAttribute('style')")
        assertTrue(style, style.contains("readium-advanced-on"))
        assertFalse(style, style.contains("wb-measure"))
    }

    /** Readium builds selectors from any attribute; a mark in a saved position would break when the marks change. */
    @Test fun savedPositionOnAMarkedTitleUsesNoMark() = LayoutPage(
        css = "body>p:first-child{text-align:center;font-size:1.5em}", body = "<p>Chapter One</p>$PROSE",
    ).use { page ->
        assertEquals("1", page.markCount())
        val locator = page.recordedLocator().toLocatorOrNull()!!
        val selector = locator.locations.otherLocations["cssSelector"] as String
        assertFalse(selector, selector.contains("data-wb-"))
        assertEquals("Chapter One", page.eval("document.querySelectorAll(${org.json.JSONObject.quote(selector)}).length===1&&document.querySelector(${org.json.JSONObject.quote(selector)}).textContent"))
        assertEquals("true", page.eval(navigationVisibilityScript(locator)!!))
    }

    /** How many line pieces the text of `#id` is drawn in; 1 means the word was not split. */
    private fun LayoutPage.pieces(id: String) =
        eval("(function(){const r=document.createRange();r.selectNodeContents(document.getElementById('$id'));return r.getClientRects().length;})()")
    private fun LayoutPage.insideColumn(id: String) =
        eval("document.getElementById('$id').getBoundingClientRect().right<=document.getElementById('b1').getBoundingClientRect().right+1")

    @Test fun tableThatFitsKeepsWordsWhole() = LayoutPage(
        css = ".n{width:5%}",
        body = "<table id=\"t\"><tr><td class=\"n\"><span id=\"w\">Responsibility</span></td><td>${"some longer cell text ".repeat(4)}</td><td>${"more cell text here ".repeat(4)}</td></tr></table>$PROSE",
    ).use { page ->
        assertEquals("1", page.pieces("w"))
        assertEquals("null", page.mark("t", "table"))
        assertEquals("true", page.insideColumn("t"))
    }

    @Test fun tooWideTableBreaksInsteadOfSpilling() = LayoutPage(
        css = "", body = "<table id=\"t\"><tr><td id=\"cell\">Internationalization</td>${"<td>Internationalization</td>".repeat(7)}</tr></table>$PROSE",
    ).use { page ->
        assertEquals("wide", page.mark("t", "table"))
        assertEquals("true", page.insideColumn("t"))
        assertEquals(.85 * page.rem(), page.size("cell"), 0.1)
    }

    @Test fun tableIsMeasuredAgainWhenTheTextGrows() = LayoutPage(
        css = "", body = "<table id=\"t\"><tr><td><span id=\"w\">Responsibility</span></td><td>Responsibility</td><td>Responsibility</td></tr></table>$PROSE",
    ).use { page ->
        assertEquals("null", page.mark("t", "table"))
        page.apply(ReaderTypography(size = 200))
        assertEquals("wide", page.mark("t", "table"))
        assertEquals("true", page.insideColumn("t"))
        page.apply(ReaderTypography(size = 100))
        assertEquals("null", page.mark("t", "table"))
        assertEquals("1", page.pieces("w"))
    }

    /** Tables of growing width, so some fit the page only when their own margins are ignored. */
    @Test fun tablesWithSideMarginsStayInsideTheColumn() = LayoutPage(
        css = "table{margin:1em 40px}",
        body = "<p id=\"b1\">${"Column width reference. ".repeat(10)}</p>" + (4..20).joinToString("") {
            "<table><tr><td>${"n".repeat(it)}</td><td>${"n".repeat(it)}</td></tr></table>"
        },
    ).use { page ->
        // Pages are laid out side by side, so compare each table with the page it starts on.
        assertEquals("0", page.eval("""(function(){
            const right=document.getElementById('b1').getBoundingClientRect().right;
            return Array.from(document.querySelectorAll('table')).filter(t=>(t.getClientRects()[0].right%innerWidth+innerWidth)%innerWidth>right+1||t.getClientRects()[0].width>right).length;})()"""))
    }

    /** The browser reports a negative margin for a centred or sized table that overflows its column. */
    @Test fun centredTooWideTableStillBreaks() = LayoutPage(
        css = "table{margin-left:auto;margin-right:auto;width:100%}",
        body = "<table id=\"t\"><tr>${"<td>Internationalization</td>".repeat(8)}</tr></table><table id=\"n\" style=\"margin:0 0 0 -20px\"><tr>${"<td>Internationalization</td>".repeat(8)}</tr></table>$PROSE",
    ).use { page ->
        assertEquals("wide", page.mark("t", "table"))
        assertEquals("wide", page.mark("n", "table"))
        assertEquals("true", page.insideColumn("t"))
    }

    @Test fun smallCellTextIsNotEnlarged() = LayoutPage(
        css = "td{font-size:.6em}",
        body = "<table id=\"t\"><tr><td id=\"cell\">Internationalization</td>${"<td>Internationalization</td>".repeat(7)}</tr></table>$PROSE",
    ).use { page ->
        assertEquals("wide", page.mark("t", "table"))
        assertEquals(.6 * page.rem(), page.size("cell"), 0.1)
    }

    @Test fun longTableOverSeveralPagesIsNotMistakenForWide() = LayoutPage(
        css = "", body = "<table id=\"t\">${(1..80).joinToString("") { "<tr><td>Row $it</td><td>short text</td></tr>" }}</table>$PROSE",
    ).use { page -> assertEquals("null", page.mark("t", "table")) }

    @Test fun originalFormattingKeepsTodaysTableWrapping() = LayoutPage(
        css = "", body = "<table><tr><td id=\"cell\">Responsibility</td></tr></table>$PROSE",
        typography = ReaderTypography(originalLayout = true),
    ).use { page -> assertEquals("anywhere", page.css("cell", "overflowWrap")) }
}
