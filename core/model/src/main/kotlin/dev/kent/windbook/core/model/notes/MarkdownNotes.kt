package dev.kent.windbook.core.model.notes

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Where a note sits in its book. PDF pages are 1-based; an EPUB percent is null when the position is unknown. */
sealed interface NoteLocation {
    data class PdfPage(val page: Int) : NoteLocation
    data class EpubPlace(val href: String, val percent: Int?) : NoteLocation
}

data class ExportNote(val quote: String, val body: String?, val color: String, val location: NoteLocation, val createdAt: Long)

data class ExportBook(val title: String, val author: String?, val notes: List<ExportNote>)

// `~` stops fenced blocks and strikethrough; `&` stops HTML entities such as &lt; from being decoded.
private const val SPECIALS = "\\`*_[]#<>~&"
private val LINE_BREAK = Regex("\r\n|\r|\n")
private val LEADING_NUMBER = Regex("^(\\d+)([.)])")
private val TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)

/** Backslash-escapes inline Markdown syntax. Text is otherwise untouched, so Vietnamese diacritics and emoji survive. */
private fun escapeInline(text: String): String = buildString(text.length + 8) {
    for (c in text) {
        if (c in SPECIALS) append('\\')
        append(c)
    }
}

/** Escapes one source line, including markers that only matter at its start (bullets, numbering, setext underline). */
private fun escapeLine(line: String): String {
    val text = escapeInline(line.trimStart())
    return when {
        text.startsWith("-") || text.startsWith("+") || text.startsWith("=") -> "\\$text"
        else -> LEADING_NUMBER.replace(text) { "${it.groupValues[1]}\\${it.groupValues[2]}" }
    }
}

private fun lines(text: String) = text.split(LINE_BREAK)

private fun locationLabel(location: NoteLocation): String = when (location) {
    is NoteLocation.PdfPage -> "Page ${location.page}"
    is NoteLocation.EpubPlace -> escapeInline(location.href) + (location.percent?.let { " · $it%" } ?: "")
}

private val locationOrder: Comparator<NoteLocation> = Comparator { a, b ->
    when {
        a is NoteLocation.PdfPage && b is NoteLocation.PdfPage -> a.page.compareTo(b.page)
        a is NoteLocation.PdfPage -> -1
        b is NoteLocation.PdfPage -> 1
        else -> {
            a as NoteLocation.EpubPlace; b as NoteLocation.EpubPlace
            val byHref = a.href.compareTo(b.href)
            when {
                byHref != 0 -> byHref
                a.percent == b.percent -> 0
                a.percent == null -> 1
                b.percent == null -> -1
                else -> a.percent.compareTo(b.percent)
            }
        }
    }
}

private val noteOrder: Comparator<ExportNote> = Comparator<ExportNote> { a, b -> locationOrder.compare(a.location, b.location) }
    .thenBy { it.createdAt }

private val bookOrder: Comparator<ExportBook> = compareBy<ExportBook> { it.title.lowercase(Locale.ROOT) }
    .thenBy { it.title }.thenBy { it.author.orEmpty() }

/**
 * Renders highlights and notes as Markdown. Books sort by title, notes by location then creation time, so the same
 * input always yields the same text. The header states that the file is not a restorable backup.
 */
fun renderMarkdown(books: List<ExportBook>, exportedAt: Long, zone: ZoneId): String = buildString {
    append("Updraft notes, exported ").append(TIME_FORMAT.format(Instant.ofEpochMilli(exportedAt).atZone(zone))).append(".\n")
    append("This file is not a backup. It cannot be restored into the app.\n")
    for (book in books.sortedWith(bookOrder)) {
        append("\n# ").append(escapeInline(book.title.replace(LINE_BREAK, " ").trim())).append('\n')
        book.author?.replace(LINE_BREAK, " ")?.trim()?.takeIf { it.isNotEmpty() }?.let { append('\n').append(escapeLine(it)).append('\n') }
        for (note in book.notes.sortedWith(noteOrder)) {
            append('\n')
            if (note.quote.isNotBlank()) {
                lines(note.quote.trim()).forEach { line ->
                    val text = escapeLine(line)
                    append(if (text.isEmpty()) ">" else "> $text").append('\n')
                }
                append('\n')
            }
            append(locationLabel(note.location))
            note.color.trim().takeIf { it.isNotEmpty() }?.let { append(" · ").append(escapeInline(it)) }
            append('\n')
            note.body?.trim()?.takeIf { it.isNotEmpty() }?.let { body ->
                append('\n')
                lines(body).forEach { append(escapeLine(it)).append('\n') }
            }
        }
    }
}
