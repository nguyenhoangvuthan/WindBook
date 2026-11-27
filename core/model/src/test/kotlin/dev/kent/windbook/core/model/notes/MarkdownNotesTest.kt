package dev.kent.windbook.core.model.notes

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownNotesTest {
    private val utc = ZoneId.of("UTC")
    // 2026-11-28 07:05:00 UTC
    private val at = 1_795_849_500_000L

    private fun note(quote: String, body: String? = null, location: NoteLocation = NoteLocation.PdfPage(1), createdAt: Long = 1, color: String = "gold") =
        ExportNote(quote, body, color, location, createdAt)

    private fun render(vararg books: ExportBook) = renderMarkdown(books.toList(), at, utc)

    /** Inverse of the escaping rules, to prove the text survives as literal characters. */
    private fun unescape(s: String) = s.replace(Regex("""\\([\\`*_\[\]#<>\-+=.])"""), "$1")

    @Test fun vietnameseAndEmojiSurviveUnchanged() {
        val q = "Tiếng Việt: ơi, ừ, ữ, đ — 📚🙂 hạnh phúc"
        val md = render(ExportBook("Sách của tôi", "Nguyễn Văn Á", listOf(note(q, "Ghi chú ✨ ầ ẫ"))))
        assertTrue(md, md.contains("# Sách của tôi\n"))
        assertTrue(md, md.contains("Nguyễn Văn Á\n"))
        assertTrue(md, md.contains("> $q\n"))
        assertTrue(md, md.contains("Ghi chú ✨ ầ ẫ"))
    }

    @Test fun multiParagraphQuoteBecomesBlockquoteOnEveryLine() {
        val md = render(ExportBook("T", null, listOf(note("first\nsecond\n\nthird\r\nfourth"))))
        assertTrue(md, md.contains("> first\n> second\n>\n> third\n> fourth\n"))
    }

    @Test fun markdownSpecialCharactersAreEscaped() {
        val raw = "*bold* [x](y) # 1. item"
        val md = render(ExportBook("A_b *c*", "<Au>", listOf(note(raw, "- dash\n+ plus\n12. num\n=== eq\n`code` \\ back"))))
        assertTrue(md, md.contains("> \\*bold\\* \\[x\\](y) \\# 1. item\n"))
        assertTrue(md, md.contains("# A\\_b \\*c\\*\n"))
        assertTrue(md, md.contains("\\<Au\\>\n"))
        assertTrue(md, md.contains("\\- dash\n\\+ plus\n12\\. num\n\\=== eq\n\\`code\\` \\\\ back"))
        // The escaped quote reads back as the original text.
        val quoteLine = md.lines().first { it.startsWith("> ") }.removePrefix("> ")
        assertEquals(raw, unescape(quoteLine))
    }

    @Test fun emptyBodyOmitsBodyLine() {
        val md = render(ExportBook("T", null, listOf(note("quote", null), note("other", "  \n "))))
        val expected = """
            # T

            > quote

            Page 1 · gold

            > other

            Page 1 · gold
        """.trimIndent()
        assertTrue(md, md.trimEnd().endsWith(expected))
    }

    @Test fun orderIsDeterministicByTitleThenLocation() {
        val md = render(
            ExportBook("beta", null, listOf(note("b1"))),
            ExportBook("Alpha", "Z", listOf(
                note("p9", location = NoteLocation.PdfPage(9)),
                note("p2late", location = NoteLocation.PdfPage(2), createdAt = 9),
                note("p2early", location = NoteLocation.PdfPage(2), createdAt = 3),
                note("e-null", location = NoteLocation.EpubPlace("a.xhtml", null)),
                note("e-b", location = NoteLocation.EpubPlace("b.xhtml", 10)),
                note("e-a50", location = NoteLocation.EpubPlace("a.xhtml", 50)),
                note("e-a10", location = NoteLocation.EpubPlace("a.xhtml", 10)),
            )),
            ExportBook("Alpha", "A", listOf(note("author-a"))),
        )
        val order = Regex("""> (\S+)""").findAll(md).map { it.groupValues[1] }.toList()
        assertEquals(listOf("author-a", "p2early", "p2late", "p9", "e-a10", "e-a50", "e-null", "e-b", "b1"), order)
        assertTrue(md.indexOf("# Alpha") < md.indexOf("# beta"))
        assertEquals(md, renderMarkdown(listOf(
            ExportBook("Alpha", "A", listOf(note("author-a"))), ExportBook("beta", null, listOf(note("b1"))),
            ExportBook("Alpha", "Z", listOf(
                note("p9", location = NoteLocation.PdfPage(9)), note("p2late", location = NoteLocation.PdfPage(2), createdAt = 9),
                note("p2early", location = NoteLocation.PdfPage(2), createdAt = 3), note("e-null", location = NoteLocation.EpubPlace("a.xhtml", null)),
                note("e-b", location = NoteLocation.EpubPlace("b.xhtml", 10)), note("e-a50", location = NoteLocation.EpubPlace("a.xhtml", 50)),
                note("e-a10", location = NoteLocation.EpubPlace("a.xhtml", 10)),
            ))), at, utc))
    }

    @Test fun pdfPagesAreOneBasedAndEpubShowsHrefAndPercent() {
        val md = render(ExportBook("T", null, listOf(
            note("p", location = NoteLocation.PdfPage(12), color = "blue"),
            note("e", location = NoteLocation.EpubPlace("text/chapter3.xhtml", 40)),
            note("n", location = NoteLocation.EpubPlace("chapter4.xhtml", null)),
        )))
        assertTrue(md, md.contains("\nPage 12 · blue\n"))
        assertTrue(md, md.contains("\ntext/chapter3.xhtml · 40% · gold\n".replace("_", "\\_")))
        assertTrue(md, md.contains("\nchapter4.xhtml · gold\n"))
    }

    @Test fun headerSaysThisIsNotABackup() {
        val md = render()
        assertTrue(md, md.contains("2026-11-28 07:05"))
        assertTrue(md, md.contains("This file is not a backup"))
        assertFalse(md, md.contains("# "))
        val shifted = renderMarkdown(emptyList(), at, ZoneId.of("Asia/Ho_Chi_Minh"))
        assertTrue(shifted, shifted.contains("2026-11-28 14:05"))
    }

    @Test fun parenthesisNumberingIsEscapedAtLineStartInQuoteAndBody() {
        val md = render(ExportBook("T", null, listOf(note("1) Install the package\nthen 2) later", "3) Body step\n10) Another"))))
        assertTrue(md, md.contains("> 1\\) Install the package\n> then 2) later\n"))
        assertTrue(md, md.contains("3\\) Body step\n10\\) Another\n"))
    }

    @Test fun tildeFenceAndStrikethroughAreEscaped() {
        val md = render(ExportBook("T", null, listOf(note("~~~ not a fence", "~~~\nkeep ~~this~~ plain\n~~~"))))
        assertTrue(md, md.contains("> \\~\\~\\~ not a fence\n"))
        assertTrue(md, md.contains("\\~\\~\\~\nkeep \\~\\~this\\~\\~ plain\n\\~\\~\\~\n"))
        // Nothing after the note can be swallowed by an unclosed fence: no line starts with an unescaped tilde.
        assertTrue(md, md.lines().none { it.trimStart('>', ' ').startsWith("~") })
    }

    @Test fun ampersandEntitiesStayLiteral() {
        val raw = "&lt;div&gt; &amp; &#169; Tom & Jerry"
        val md = render(ExportBook("A & B", null, listOf(note(raw))))
        assertTrue(md, md.contains("> \\&lt;div\\&gt; \\&amp; \\&\\#169; Tom \\& Jerry\n"))
        assertTrue(md, md.contains("# A \\& B\n"))
        val quoteLine = md.lines().first { it.startsWith("> ") }.removePrefix("> ")
        assertEquals(raw, quoteLine.replace(Regex("""\\([~&#])"""), "$1"))
    }

    @Test fun authorLineIsEscapedLikeAnyOtherLine() {
        fun authorLine(author: String) = render(ExportBook("T", author, listOf(note("q")))).lines().let { it[it.indexOf("# T") + 2] }
        assertEquals("\\- x", authorLine("- x"))
        assertEquals("\\+ x", authorLine("+ x"))
        assertEquals("1\\. x", authorLine("1. x"))
        assertEquals("1\\) x", authorLine("1) x"))
        assertEquals("\\===", authorLine("==="))
        assertEquals("Nguyễn \\*Á\\*", authorLine("Nguyễn *Á*"))
    }
}
