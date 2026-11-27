package dev.kent.windbook.core.model.backup

import java.security.MessageDigest

/** Read-only view of the database a restore will add to. */
interface LocalState {
    fun row(table: String, key: List<CellValue>): Row?
    fun bookIdsWithSha(sha: String): List<String>
    fun folderIdForTree(treeUri: String): String?
    fun sourceExists(authority: String, documentId: String): Boolean
}

/** Incoming book ids whose book file or cover is present in the archive. */
data class IncludedFiles(val bookFileFor: Set<String>, val coverFor: Set<String>)

enum class FileKind { BOOK, COVER }

/** A file the coordinator moves from the archive to the book that now has [targetBookId]. */
data class PlannedFile(val kind: FileKind, val incomingBookId: String, val targetBookId: String)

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
)

/** [inserts] are table/row pairs in parent-first order; paths of restored files are filled in by the coordinator. */
data class RestorePlan(val inserts: List<Pair<String, Row>>, val files: List<PlannedFile>, val preview: RestorePreview)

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

    // Incoming ids of books this restore inserts (not reused); only these may receive an owned source.
    private val insertedBooks = HashSet<String>()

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
    private var needReconnect = 0

    fun plan(): RestorePlan {
        for (spec in BackupTables.DURABLE) {
            for (original in snapshot.tables[spec.name].orEmpty()) process(spec, original)
        }
        val preview = RestorePreview(
            newBooks, reusedBooks, notes, bookmarks, words, renamed, keptLocal, needReconnect, duplicates.toList(),
        )
        return RestorePlan(inserts.toList(), planned.toList(), preview)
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
            if (bookId != null && bookId in insertedBooks && bookId in files.bookFileFor) {
                insert(spec, original, row, renamedRow = false)
            } else {
                drop(spec, original)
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
            matches(spec, row, existing) -> reuse(spec, original, row)
            spec.remappableId != null -> {
                val column = spec.remappableId
                val newId = derivedId(snapshot.archiveId, spec.name, text(original, column) ?: "")
                val moved = row + (column to CellValue.Text(newId))
                val clash = local.row(spec.name, keyOf(spec, moved))
                when {
                    clash == null -> insert(spec, original, moved, renamedRow = true)
                    matches(spec, moved, clash) -> reuse(spec, original, moved)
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
        if (incomingId in files.bookFileFor) planned += PlannedFile(FileKind.BOOK, incomingId, targetId) else needReconnect++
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

    private fun reuse(spec: TableSpec, original: Row, row: Row) {
        if (spec.name == "books") reusedBooks++
        record(spec, original, row)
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
