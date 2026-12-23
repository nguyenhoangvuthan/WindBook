package dev.kent.windbook.core.model.backup

import java.security.MessageDigest

/** Read-only view of the database a restore will add to. [bookHasSource] tells whether any source row names the book. */
interface LocalState {
    fun row(table: String, key: List<CellValue>): Row?
    fun bookIdsWithSha(sha: String): List<String>
    fun folderIdForTree(treeUri: String): String?
    fun sourceExists(authority: String, documentId: String): Boolean
    fun bookHasSource(bookId: String): Boolean
}

/** Incoming book ids whose book file or cover is present in the archive. */
data class IncludedFiles(val bookFileFor: Set<String>, val coverFor: Set<String>)

enum class FileKind { BOOK, COVER }

/** A file the coordinator moves from the archive to the book that now has [targetBookId]. */
data class PlannedFile(val kind: FileKind, val incomingBookId: String, val targetBookId: String)

/**
 * What a restore adds. [needReconnect] counts new imported books that arrive without their file; [folderBooksToReconnect]
 * counts new books whose only sources are folder documents (choosing the same folder again brings them back);
 * [filesAttached] counts books already on this device, left without a file by an earlier restore, that receive the
 * file this archive includes.
 */
data class RestorePreview(
    val newBooks: Int,
    val reusedBooks: Int,
    val notes: Int,
    val bookmarks: Int,
    val words: Int,
    val renamed: Int,
    val keptLocal: Int,
    val needReconnect: Int,
    val possibleDuplicates: List<String>,
    val filesAttached: Int,
    val folderBooksToReconnect: Int,
    /** Reading tests and results that are not on this phone yet. */
    val readingTests: Int = 0,
    val readingResults: Int = 0,
)

/**
 * [inserts] are table/row pairs in parent-first order; paths of restored files are filled in by the coordinator.
 * [fills] are local book ids whose null `file_path` the coordinator sets to the moved book file. Filling a null path
 * replaces no local data, so it keeps the restore additive.
 */
data class RestorePlan(
    val inserts: List<Pair<String, Row>>,
    val files: List<PlannedFile>,
    val preview: RestorePreview,
    val fills: List<String> = emptyList(),
)

/** Stable replacement id for a row whose id is already used by a different local row. */
fun derivedId(archiveId: String, table: String, oldId: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest("$archiveId|$table|$oldId".toByteArray(Charsets.UTF_8))
    return "r" + digest.joinToString("") { "%02x".format(it) }.take(24)
}

/** Decides, without touching any database, which snapshot rows a restore adds and under which ids. */
fun planRestore(snapshot: BackupSnapshot, local: LocalState, files: IncludedFiles, now: Long): RestorePlan =
    RestorePlanner(snapshot, local, files, now).plan()

private class RestorePlanner(
    private val snapshot: BackupSnapshot,
    private val local: LocalState,
    private val files: IncludedFiles,
    private val now: Long,
) {
    private val inserts = mutableListOf<Pair<String, Row>>()
    private val planned = mutableListOf<PlannedFile>()
    private val duplicates = mutableListOf<String>()

    // Incoming ids of books this restore inserts (not reused); only these and filled books may receive an owned source.
    private val insertedBooks = HashSet<String>()

    // Incoming id -> local id of reused books that have no file, no source and are not hidden, whose file is included.
    private val filledBooks = LinkedHashMap<String, String>()

    // Incoming ids of filled books that already received an owned source from the archive.
    private val filledWithSource = HashSet<String>()

    // Incoming ids of inserted books that arrive without their file.
    private val withoutFile = mutableListOf<String>()

    // (table, column) -> incoming value -> value in the restored database.
    private val remapped = HashMap<Pair<String, String>, HashMap<String, String>>()

    // (table, column) -> incoming values whose rows were dropped, so every descendant is dropped too.
    private val dropped = HashMap<Pair<String, String>, HashSet<String>>()

    private var newBooks = 0
    private var reusedBooks = 0
    private var notes = 0
    private var bookmarks = 0
    private var words = 0
    private var renamed = 0
    private var keptLocal = 0

    fun plan(): RestorePlan {
        for (spec in BackupTables.DURABLE) {
            for (original in snapshot.tables[spec.name].orEmpty()) process(spec, original)
            if (spec.name == "book_sources") addMissingOwnedSources(spec)
        }
        // A new book without its file comes back by choosing its folder again when all its sources are folder documents;
        // otherwise (imported, or no source at all) by reconnecting the file itself.
        val kinds = snapshot.tables["book_sources"].orEmpty().groupBy({ text(it, "book_id") }, { text(it, "kind") })
        val folderBooks = withoutFile.count { id -> kinds[id].orEmpty().let { it.isNotEmpty() && it.all { k -> k == "EXTERNAL" } } }
        val preview = RestorePreview(
            newBooks, reusedBooks, notes, bookmarks, words, renamed, keptLocal, withoutFile.size - folderBooks,
            duplicates.toList(), filledBooks.size, folderBooks,
        )
        return RestorePlan(inserts.toList(), planned.toList(), preview, filledBooks.values.toList())
    }

    private fun text(row: Row, column: String): String? = (row[column] as? CellValue.Text)?.v

    private fun process(spec: TableSpec, original: Row) {
        if (spec.foreignKeys.any { fk -> text(original, fk.column)?.let { it in droppedValues(fk.table, fk.parentColumn) } == true }) {
            drop(spec, original)
            return
        }
        val row = remapForeignKeys(spec, original)

        if (spec.name == "folders") {
            val localId = text(row, "tree_uri")?.let(local::folderIdForTree)
            if (localId != null) {
                record(spec, original, row + ("id" to CellValue.Text(localId)))
                return
            }
        }
        if (spec.name == "book_sources" && text(row, "kind") == "OWNED") {
            // An owned source exists only beside a book file this restore moves in. The coordinator fills local_path
            // after the move. Otherwise the book stays in the Reconnect state and re-adding its file recreates the source.
            val bookId = text(original, "book_id")
            when {
                bookId != null && bookId in insertedBooks && bookId in files.bookFileFor -> insert(spec, original, row, renamedRow = false)
                bookId != null && bookId in filledBooks && filledWithSource.add(bookId) -> insertFresh(spec, original, row)
                else -> drop(spec, original)
            }
            return
        }
        if (spec.name == "book_sources" && sourceIsTaken(spec, row)) {
            drop(spec, original)
            return
        }

        val existing = local.row(spec.name, keyOf(spec, row))
        when {
            existing == null -> insert(spec, original, row, renamedRow = false)
            matches(spec, row, existing) -> reuse(spec, original, row, existing)
            spec.remappableId != null -> {
                val column = spec.remappableId
                val newId = derivedId(snapshot.archiveId, spec.name, text(original, column) ?: "")
                val moved = row + (column to CellValue.Text(newId))
                val clash = local.row(spec.name, keyOf(spec, moved))
                when {
                    clash == null -> insert(spec, original, moved, renamedRow = true)
                    matches(spec, moved, clash) -> reuse(spec, original, moved, clash)
                    else -> {
                        keptLocal++
                        drop(spec, original)
                    }
                }
            }
            else -> {
                keptLocal++
                record(spec, original, row)
            }
        }
    }

    private fun sourceIsTaken(spec: TableSpec, row: Row): Boolean {
        val authority = text(row, "authority") ?: return false
        val documentId = text(row, "document_id") ?: return false
        val sameId = local.row(spec.name, keyOf(spec, row))
        if (sameId != null && matches(spec, row, sameId)) return false
        return local.sourceExists(authority, documentId)
    }

    private fun matches(spec: TableSpec, incoming: Row, existing: Row): Boolean {
        if (incoming == existing) return true
        return when (spec.name) {
            "books" -> text(incoming, "sha256")?.let { it == text(existing, "sha256") } == true
            "book_sources" -> {
                val authority = text(incoming, "authority")
                val documentId = text(incoming, "document_id")
                authority != null && documentId != null &&
                    authority == text(existing, "authority") && documentId == text(existing, "document_id")
            }
            else -> false
        }
    }

    private fun insert(spec: TableSpec, original: Row, row: Row, renamedRow: Boolean) {
        val final = when (spec.name) {
            "books" -> prepareBook(original, row)
            "folders" -> row + ("disconnected_at" to CellValue.Integer(now))
            "book_sources" -> prepareSource(row)
            else -> row
        }
        if (renamedRow) renamed++
        when (spec.name) {
            "annotations" -> notes++
            "bookmarks" -> bookmarks++
            "vocabulary" -> words++
        }
        inserts += spec.name to final
        record(spec, original, final)
    }

    private fun prepareBook(original: Row, row: Row): Row {
        val incomingId = text(original, "id") ?: ""
        val targetId = text(row, "id") ?: incomingId
        newBooks++
        insertedBooks += incomingId
        if (incomingId in files.bookFileFor) planned += PlannedFile(FileKind.BOOK, incomingId, targetId) else withoutFile += incomingId
        if (incomingId in files.coverFor) planned += PlannedFile(FileKind.COVER, incomingId, targetId)
        val sha = text(row, "sha256")
        if (sha != null && local.bookIdsWithSha(sha).any { it != targetId }) {
            duplicates += text(row, "title") ?: incomingId
        }
        return row + mapOf("file_path" to CellValue.Null, "cover_path" to CellValue.Null)
    }

    private fun prepareSource(row: Row): Row = when (text(row, "kind")) {
        "EXTERNAL" -> row + ("availability" to CellValue.Text("DISCONNECTED"))
        "OWNED" -> row + ("local_path" to CellValue.Null)
        else -> row
    }

    private fun reuse(spec: TableSpec, original: Row, row: Row, local: Row) {
        if (spec.name == "books") {
            reusedBooks++
            planFill(original, row, local)
        }
        record(spec, original, row)
    }

    /**
     * A reused book that an earlier data-only restore left without its file (no path, no source, not hidden) receives
     * the file this archive includes. Only the null path is filled; every other local value stays.
     */
    private fun planFill(original: Row, row: Row, localBook: Row) {
        val incomingId = text(original, "id") ?: return
        val targetId = text(row, "id") ?: return
        if (incomingId !in files.bookFileFor) return
        if (text(localBook, "file_path") != null) return
        if ((localBook["deleted_at"] ?: CellValue.Null) != CellValue.Null) return
        if (local.bookHasSource(targetId)) return
        filledBooks[incomingId] = targetId
        planned += PlannedFile(FileKind.BOOK, incomingId, targetId)
    }

    /** Inserts an owned source for a filled book under its own id, or a derived one when that id is taken locally. */
    private fun insertFresh(spec: TableSpec, original: Row, row: Row) {
        // The file this source points at is moved in after its hash was checked, so it is available.
        val final = prepareSource(row) + ("availability" to CellValue.Text("AVAILABLE"))
        val id = freeSourceId(text(row, "id") ?: return drop(spec, original)) ?: return drop(spec, original)
        val placed = final + ("id" to CellValue.Text(id))
        inserts += spec.name to placed
        record(spec, original, placed)
    }

    private fun freeSourceId(id: String): String? {
        if (local.row("book_sources", listOf(CellValue.Text(id))) == null) return id
        val derived = derivedId(snapshot.archiveId, "book_sources", id)
        return derived.takeIf { local.row("book_sources", listOf(CellValue.Text(it))) == null }
    }

    /** A filled book whose archive carries no owned source gets one, shaped like the source a normal import writes. */
    private fun addMissingOwnedSources(spec: TableSpec) {
        val books = snapshot.tables["books"].orEmpty().associateBy { text(it, "id") }
        for ((incomingId, targetId) in filledBooks) {
            if (incomingId in filledWithSource) continue
            val book = books[incomingId] ?: continue
            val id = freeSourceId("owned:$targetId") ?: continue
            inserts += spec.name to linkedMapOf(
                "id" to CellValue.Text(id),
                "book_id" to CellValue.Text(targetId),
                "kind" to CellValue.Text("OWNED"),
                "local_path" to CellValue.Null,
                "size" to (book["file_size"] ?: CellValue.Null),
                "verified_sha256" to (book["sha256"] ?: CellValue.Null),
                "availability" to CellValue.Text("AVAILABLE"),
            )
        }
    }

    private fun drop(spec: TableSpec, original: Row) {
        for (column in spec.primaryKey) {
            text(original, column)?.let { dropped.getOrPut(spec.name to column) { HashSet() }.add(it) }
        }
    }

    private fun record(spec: TableSpec, original: Row, final: Row) {
        for (column in spec.primaryKey) {
            val old = text(original, column) ?: continue
            val new = text(final, column) ?: continue
            remapped.getOrPut(spec.name to column) { HashMap() }[old] = new
        }
    }

    private fun droppedValues(table: String, column: String): Set<String> = dropped[table to column].orEmpty()

    private fun remapForeignKeys(spec: TableSpec, row: Row): Row {
        var result = row
        for (fk in spec.foreignKeys) {
            val old = text(row, fk.column) ?: continue
            val new = remapped[fk.table to fk.parentColumn]?.get(old) ?: continue
            if (new != old) result = result + (fk.column to CellValue.Text(new))
        }
        return result
    }

    private fun keyOf(spec: TableSpec, row: Row): List<CellValue> = spec.primaryKey.map { row[it] ?: CellValue.Null }
}
