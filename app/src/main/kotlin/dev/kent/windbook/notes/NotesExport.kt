package dev.kent.windbook.notes

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.kent.windbook.R
import dev.kent.windbook.core.model.PdfTextAnnotation
import dev.kent.windbook.core.model.notes.ExportBook
import dev.kent.windbook.core.model.notes.ExportNote
import dev.kent.windbook.core.model.notes.NoteLocation
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Shown in place of a location when a note's stored anchor cannot be decoded; its quote and body still export. */
internal const val LOCATION_UNAVAILABLE = "(location unavailable)"

data class ExportChoice(val bookId: String, val title: String)

/** Pass `null` to [onChoose] for all books. */
@Composable
fun ExportNotesDialog(books: List<ExportChoice>, onChoose: (String?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.notes_export_title)) }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.notes_export_hint), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
            TextButton(onClick = { onChoose(null) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.notes_export_all)) }
            books.forEach { book -> TextButton(onClick = { onChoose(book.bookId) }, modifier = Modifier.fillMaxWidth()) { Text(book.title) } }
        }
    }, confirmButton = {}, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.notes_cancel)) } })
}

/** Books that have at least one note, in list order, for the export chooser. */
fun exportChoices(annotations: List<PdfTextAnnotation>): List<ExportChoice> =
    annotations.distinctBy { it.bookId }.map { ExportChoice(it.bookId, it.bookTitle) }
        .sortedWith(compareBy<ExportChoice> { it.title.lowercase(Locale.ROOT) }.thenBy { it.title })

/** Groups annotations (highlights and notes only) per book; [authors] maps book id to its author. */
fun exportBooks(annotations: List<PdfTextAnnotation>, authors: Map<String, String?>): List<ExportBook> =
    annotations.groupBy { it.bookId }.map { (bookId, items) ->
        ExportBook(items.first().bookTitle, authors[bookId], items.map { it.toExportNote() })
    }

private fun PdfTextAnnotation.toExportNote() = ExportNote(quote, body, color.name.lowercase(Locale.ROOT), exportLocation(), createdAt)

private fun PdfTextAnnotation.exportLocation(): NoteLocation = when {
    anchor != null -> NoteLocation.PdfPage(anchor!!.page + 1)
    epubAnchor != null -> NoteLocation.EpubPlace(epubAnchor!!.href, epubPercent(epubAnchor!!.locatorJson))
    else -> NoteLocation.EpubPlace(LOCATION_UNAVAILABLE, null)
}

/** Whole-book progress 0..100 from a Readium locator, preferring `totalProgression`; null when absent or unreadable. */
fun epubPercent(locatorJson: String): Int? = try {
    val locations = JSONObject(locatorJson).optJSONObject("locations")
    val fraction = listOf("totalProgression", "progression").firstNotNullOfOrNull { key ->
        locations?.takeIf { it.has(key) }?.optDouble(key)?.takeIf { it.isFinite() }
    }
    fraction?.let { Math.round(it * 100).toInt().coerceIn(0, 100) }
} catch (_: Exception) { null }

fun exportFileName(now: Long, zone: ZoneId): String =
    "Updraft-notes-" + DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(now).atZone(zone)) + ".md"

/**
 * Writes [markdown] to the freshly created document at [uri]. On any failure, including cancellation, the document is
 * deleted so no empty or partial file stays behind; returns whether the write succeeded.
 */
suspend fun writeMarkdownDocument(resolver: ContentResolver, uri: Uri, markdown: String): Boolean {
    try {
        resolver.openOutputStream(uri, "wt")?.use { it.write(markdown.toByteArray(Charsets.UTF_8)); it.flush() } ?: error("no stream")
        return true
    } catch (e: CancellationException) {
        withContext(NonCancellable) { discardDocument(resolver, uri) }
        throw e
    } catch (_: Exception) {
        withContext(NonCancellable) { discardDocument(resolver, uri) }
        return false
    }
}

internal fun discardDocument(resolver: ContentResolver, uri: Uri) {
    try { DocumentsContract.deleteDocument(resolver, uri) } catch (_: Exception) {}
}
