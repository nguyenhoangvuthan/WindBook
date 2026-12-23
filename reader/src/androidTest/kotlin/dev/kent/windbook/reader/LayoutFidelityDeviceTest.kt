package dev.kent.windbook.reader

import androidx.test.ext.junit.runners.AndroidJUnit4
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
        css = "body{text-align:center}", body = "<p id=\"s\">A short line the book also centres.</p>$PROSE",
    ).use { page ->
        assertEquals("justify", page.align("b1"))
        assertEquals("center", page.align("s"))
    }

    /** Readium only stops alignment set on a paragraph or the body, not one inherited from a wrapper. */
    @Test fun textCentredByAWrapperIsStillJustified() = LayoutPage(
        css = ".w{text-align:center}",
        body = "<div class=\"w\"><p id=\"s\">A short line.</p>$PROSE<table><tr><td><p id=\"cell\">${"A long centred cell. ".repeat(20)}</p></td></tr></table></div>",
    ).use { page ->
        assertEquals("justify", page.align("b1"))
        assertEquals("center", page.align("s"))
        assertEquals("tables keep the book's alignment", "center", page.align("cell"))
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

    @Test fun longTableOverSeveralPagesIsNotMistakenForWide() = LayoutPage(
        css = "", body = "<table id=\"t\">${(1..80).joinToString("") { "<tr><td>Row $it</td><td>short text</td></tr>" }}</table>$PROSE",
    ).use { page -> assertEquals("null", page.mark("t", "table")) }

    @Test fun originalFormattingKeepsTodaysTableWrapping() = LayoutPage(
        css = "", body = "<table><tr><td id=\"cell\">Responsibility</td></tr></table>$PROSE",
        typography = ReaderTypography(originalLayout = true),
    ).use { page -> assertEquals("anywhere", page.css("cell", "overflowWrap")) }
}
