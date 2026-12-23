package dev.kent.windbook.core.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.room3.PooledConnection
import androidx.room3.useReaderConnection
import androidx.room3.withWriteTransaction
import dev.kent.windbook.core.data.AnnotationAnchors
import dev.kent.windbook.core.data.LibraryPreferences
import dev.kent.windbook.core.data.ReaderPreferencesRepository
import dev.kent.windbook.core.data.db.WindBookDatabase
import dev.kent.windbook.core.data.files.BookFileStore
import dev.kent.windbook.core.data.folders.FolderScanCoordinator
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.model.backup.BackupSnapshot
import dev.kent.windbook.core.model.backup.BackupTables
import dev.kent.windbook.core.model.backup.CellValue
import dev.kent.windbook.core.model.backup.FileKind
import dev.kent.windbook.core.model.backup.IncludedFiles
import dev.kent.windbook.core.model.backup.LocalState
import dev.kent.windbook.core.model.backup.PlannedFile
import dev.kent.windbook.core.model.backup.PreferenceEntry
import dev.kent.windbook.core.model.backup.PreferenceType
import dev.kent.windbook.core.model.backup.RestorePlan
import dev.kent.windbook.core.model.backup.RestorePreview
import dev.kent.windbook.core.model.backup.Row
import dev.kent.windbook.core.model.backup.derivedId
import dev.kent.windbook.core.model.backup.planRestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files

/**
 * The local database as the restore planner sees it, read in full from the connection that will write the restore,
 * inside the same write transaction, so the plan matches exactly what the inserts meet. It holds the same rows a
 * backup snapshot of this device would, so its memory use is bounded the same way.
 */
internal class RoomLocalState private constructor(
    private val byKey: Map<String, Map<List<CellValue>, Row>>,
    private val idsBySha: Map<String, List<String>>,
    private val folderByTree: Map<String, String>,
    private val sources: Set<Pair<String, String>>,
    private val booksWithSources: Set<String>,
) : LocalState {
    override fun row(table: String, key: List<CellValue>): Row? = byKey[table]?.get(key)
    override fun bookIdsWithSha(sha: String): List<String> = idsBySha[sha].orEmpty()
    override fun folderIdForTree(treeUri: String): String? = folderByTree[treeUri]
    override fun sourceExists(authority: String, documentId: String): Boolean = (authority to documentId) in sources
    override fun bookHasSource(bookId: String): Boolean = bookId in booksWithSources

    companion object {
        suspend fun read(connection: PooledConnection): RoomLocalState {
            val tables = BackupTables.DURABLE.associate { spec -> spec.name to connection.readTable(spec.name) }
            val byKey = BackupTables.DURABLE.associate { spec ->
                spec.name to tables.getValue(spec.name).associateBy { row -> spec.primaryKey.map { row[it] ?: CellValue.Null } }
            }
            val books = tables.getValue("books")
            val idsBySha = books.mapNotNull { row -> row.text("sha256")?.let { sha -> sha to row.text("id").orEmpty() } }
                .groupBy({ it.first }, { it.second })
            val folderByTree = tables.getValue("folders").mapNotNull { row ->
                val tree = row.text("tree_uri") ?: return@mapNotNull null
                tree to row.text("id").orEmpty()
            }.toMap()
            val sources = tables.getValue("book_sources").mapNotNull { row ->
                val authority = row.text("authority") ?: return@mapNotNull null
                val documentId = row.text("document_id") ?: return@mapNotNull null
                authority to documentId
            }.toSet()
            val booksWithSources = tables.getValue("book_sources").mapNotNullTo(HashSet()) { it.text("book_id") }
            return RoomLocalState(byKey, idsBySha, folderByTree, sources, booksWithSources)
        }
    }
}

private fun Row.text(column: String): String? = (this[column] as? CellValue.Text)?.v

/**
 * Adds a validated archive to the library: atomically, additively and at most once per archive id.
 *
 * Order: ledger check, validation of every incoming row (schema and annotation anchors) before anything changes,
 * then, with every folder scan stopped and blocked, one write transaction that re-plans against the current rows,
 * moves the archive's files into the book store and inserts the rows. Any failure rolls the transaction back and
 * deletes exactly the files this restore moved. After the commit, absent preference keys and the ledger entry are
 * written in one DataStore edit. The archive's scratch directory is always deleted when [restore] ends.
 *
 * [beforeTable] runs inside the transaction before each durable table's rows are inserted; tests use it to inject
 * failures and cancellation.
 */
internal class RestoreCoordinator(
    private val db: WindBookDatabase,
    private val store: DataStore<Preferences>,
    private val files: BookFileStore,
    private val scans: FolderScanCoordinator,
    private val prefs: LibraryPreferences,
    private val reading: ReadingTestsRepository,
    private val clock: () -> Long,
    private val beforeTable: suspend (String) -> Unit = {},
) {
    suspend fun restore(archive: InspectedArchive): RestoreResult = withContext(Dispatchers.IO) {
        try {
            val snapshot = archive.snapshot
            if (snapshot.archiveId in prefs.restoredArchives.first()) return@withContext RestoreResult.AlreadyRestored
            val schema = db.useReaderConnection { c -> BackupTables.DURABLE.associate { it.name to c.liveColumns(it.name) } }
            validate(snapshot, schema)
            // A separate database, so it cannot join the transaction below. It goes first and only adds missing rows:
            // if the restore stops after it, running the same archive again finishes the work.
            snapshot.readingTests?.let { reading.merge(it) }
            val caller = currentCoroutineContext().job
            // From the first file move until the preferences are merged nothing may be cancelled from outside: a
            // cancellation that lands after COMMIT would otherwise delete files that committed rows point at. The
            // caller's cancellation is honoured cooperatively inside the transaction instead, before it commits.
            val preview = scans.withScansStopped {
                withContext(NonCancellable) {
                    commit(archive, schema, caller).also {
                        store.edit { mergePreferences(it, snapshot) }
                        db.invalidationTracker.refreshAsync()
                    }
                }
            }
            RestoreResult.Restored(preview, snapshot.appLanguageTag)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            RestoreResult.Failed(e)
        } finally {
            deleteScratch(files, archive)
        }
    }

    /**
     * Runs in a non-cancellable context. [caller] is checked before the files move, before each table and once more
     * after the last one; past that final check the transaction always commits.
     */
    private suspend fun commit(archive: InspectedArchive, schema: Map<String, List<LiveColumn>>, caller: Job): RestorePreview {
        val moved = ArrayList<File>()
        try {
            return db.withWriteTransaction {
                val local = RoomLocalState.read(this)
                val included = IncludedFiles(archive.bookFiles.keys, archive.coverFiles.keys)
                val plan = planRestore(archive.snapshot, local, included, clock())
                caller.ensureActive()
                val paths = moveFiles(archive, plan.files, moved)
                val rows = withPaths(plan, paths)
                fillMissingFiles(plan, paths)
                val byTable = rows.groupBy({ it.first }, { it.second })
                for (spec in BackupTables.DURABLE) {
                    caller.ensureActive()
                    // The test hook may suspend; it runs as the caller's child so the caller's cancellation reaches it.
                    withContext(caller) { beforeTable(spec.name) }
                    val columns = schema.getValue(spec.name).mapTo(HashSet()) { it.name }
                    for (row in byTable[spec.name].orEmpty()) insert(spec.name, row, columns)
                }
                caller.ensureActive()
                plan.preview
            }
        } catch (t: Throwable) {
            // Normally the transaction has rolled back. Should it have committed anyway, a file a committed row
            // points at is kept; only files nothing references are removed.
            for (file in moved) if (!referenced(file.absolutePath)) file.delete()
            throw t
        }
    }

    private suspend fun referenced(path: String): Boolean = db.useReaderConnection { c ->
        c.usePrepared(
            "SELECT EXISTS(SELECT 1 FROM books WHERE file_path = ?1 OR cover_path = ?1) " +
                "OR EXISTS(SELECT 1 FROM book_sources WHERE local_path = ?1)",
        ) { s ->
            s.bindText(1, path)
            s.step() && s.getLong(0) != 0L
        }
    }

    /** Moves each planned file to `<target book id>.<ext>`; a taken name is never replaced but derived again. */
    private fun moveFiles(archive: InspectedArchive, planned: List<PlannedFile>, moved: MutableList<File>): Map<Pair<FileKind, String>, String> {
        val paths = HashMap<Pair<FileKind, String>, String>()
        for (file in planned) {
            val (source, dir) = when (file.kind) {
                FileKind.BOOK -> archive.bookFiles[file.incomingBookId] to files.booksDir
                FileKind.COVER -> archive.coverFiles[file.incomingBookId] to files.coversDir
            }
            requireNotNull(source) { "Planned ${file.kind} has no extracted file" }
            dir.mkdirs()
            var name = file.targetBookId
            while (true) {
                val target = File(dir, "$name.${source.extension}")
                try {
                    Files.move(source.toPath(), target.toPath())
                    moved += target
                    paths[file.kind to file.targetBookId] = target.absolutePath
                    break
                } catch (_: FileAlreadyExistsException) {
                    name = derivedId(archive.snapshot.archiveId, dir.name, name)
                }
            }
        }
        return paths
    }

    /** Points restored books and their owned sources at the moved files (planner rule R8). */
    private fun withPaths(plan: RestorePlan, paths: Map<Pair<FileKind, String>, String>): List<Pair<String, Row>> =
        plan.inserts.map { (table, row) ->
            table to when {
                table == "books" -> {
                    val id = row.text("id").orEmpty()
                    var result = row
                    paths[FileKind.BOOK to id]?.let { result = result + ("file_path" to CellValue.Text(it)) }
                    paths[FileKind.COVER to id]?.let { result = result + ("cover_path" to CellValue.Text(it)) }
                    result
                }
                table == "book_sources" && row.text("kind") == "OWNED" -> {
                    val path = paths[FileKind.BOOK to row.text("book_id").orEmpty()]
                        ?: error("An owned source can only be restored beside its book file")
                    row + ("local_path" to CellValue.Text(path))
                }
                else -> row
            }
        }

    /**
     * Gives each planned book its moved file. Only a null path is set, so no local value is ever replaced; the plan was
     * made in this same transaction, so the row is still pathless here.
     */
    private suspend fun PooledConnection.fillMissingFiles(plan: RestorePlan, paths: Map<Pair<FileKind, String>, String>) {
        for (bookId in plan.fills) {
            val path = paths[FileKind.BOOK to bookId] ?: error("A filled book has no moved file")
            usePrepared("UPDATE books SET file_path = ?1 WHERE id = ?2 AND file_path IS NULL") { s ->
                s.bindText(1, path)
                s.bindText(2, bookId)
                s.step()
            }
        }
    }

    private suspend fun PooledConnection.insert(table: String, row: Row, live: Set<String>) {
        val columns = row.keys.toList()
        for (column in columns) if (column !in live) throw InvalidSnapshotException("$table has no column $column")
        val sql = "INSERT INTO ${quoteIdentifier(table)} (${columns.joinToString { quoteIdentifier(it) }}) " +
            "VALUES (${columns.joinToString { "?" }})"
        usePrepared(sql) { s ->
            columns.forEachIndexed { i, column -> s.bindCell(i + 1, row.getValue(column)) }
            s.step()
        }
    }

    private fun mergePreferences(target: MutablePreferences, snapshot: BackupSnapshot) {
        val present = target.asMap().keys.mapTo(HashSet()) { it.name }
        for (entry in snapshot.preferences) {
            if (entry.key == LibraryPreferences.RESTORED_ARCHIVES_KEY || entry.key in present) continue
            write(target, entry)
        }
        target[LibraryPreferences.RESTORED_ARCHIVES] = target[LibraryPreferences.RESTORED_ARCHIVES].orEmpty() + snapshot.archiveId
    }

    /**
     * Writes one absent key with its recorded type. A key this app already reads keeps the type it reads it with:
     * an entry that records another type is skipped, because typed DataStore reads are unchecked casts and a wrong
     * type would crash every read. A value that does not parse is skipped too, never guessed.
     */
    private fun write(target: MutablePreferences, entry: PreferenceEntry) {
        val expected = KNOWN_PREFERENCE_TYPES[entry.key]
        if (expected != null && expected != entry.type) return
        val v = entry.value
        when (entry.type) {
            PreferenceType.STRING -> target[stringPreferencesKey(entry.key)] = v
            PreferenceType.INT -> v.toIntOrNull()?.let { target[intPreferencesKey(entry.key)] = it }
            PreferenceType.LONG -> v.toLongOrNull()?.let { target[longPreferencesKey(entry.key)] = it }
            PreferenceType.FLOAT -> v.toFloatOrNull()?.let { target[floatPreferencesKey(entry.key)] = it }
            PreferenceType.DOUBLE -> v.toDoubleOrNull()?.let { target[doublePreferencesKey(entry.key)] = it }
            PreferenceType.BOOLEAN -> v.toBooleanStrictOrNull()?.let { target[booleanPreferencesKey(entry.key)] = it }
            PreferenceType.STRING_SET -> runCatching { JSONArray(v).let { a -> (0 until a.length()).mapTo(HashSet()) { a.getString(it) } } }
                .getOrNull()?.let { target[stringSetPreferencesKey(entry.key)] = it }
        }
    }

    companion object {
        /** Every preference key the app reads from the library store, with the type it reads. */
        private val KNOWN_PREFERENCE_TYPES: Map<String, PreferenceType> by lazy {
            LibraryPreferences.KEY_TYPES + ReaderPreferencesRepository.KEY_TYPES
        }

        /**
         * Rejects, before any mutation, an archive whose rows name a column this database lacks, omit a required
         * column, or carry an annotation anchor the existing parsers cannot read. Unknown future anchor kinds pass,
         * as [dev.kent.windbook.core.data.AnnotationRepository] already tolerates them.
         */
        fun validate(snapshot: BackupSnapshot, schema: Map<String, List<LiveColumn>>) {
            for (spec in BackupTables.DURABLE) {
                val live = schema.getValue(spec.name)
                val names = live.mapTo(HashSet()) { it.name }
                val required = live.filter { it.notNull && !it.hasDefault }.map { it.name }
                for (row in snapshot.tables[spec.name].orEmpty()) {
                    row.keys.firstOrNull { it !in names }?.let { throw InvalidSnapshotException("${spec.name} has no column $it") }
                    required.firstOrNull { row[it] == null || row[it] == CellValue.Null }
                        ?.let { throw InvalidSnapshotException("${spec.name} row lacks required $it") }
                }
            }
            for (row in snapshot.tables["annotations"].orEmpty()) {
                val anchor = row.text("anchor_json") ?: throw InvalidSnapshotException("Annotation without anchor")
                val valid = when (row.text("kind") ?: "PDF_TEXT") {
                    "PDF_TEXT" -> AnnotationAnchors.decodePdf(anchor) != null
                    "EPUB_TEXT" -> AnnotationAnchors.decodeEpub(anchor) != null
                    else -> true
                }
                if (!valid) throw InvalidSnapshotException("Annotation ${row.text("id")} has an unreadable anchor")
            }
        }

        /** Deletes the attempt directory that holds [archive]'s scratch, or the scratch alone outside the restore area. */
        fun deleteScratch(files: BookFileStore, archive: InspectedArchive) {
            val scratch = archive.scratch
            val attempt = scratch.parentFile
            if (attempt != null && attempt.parentFile?.canonicalFile == files.restoreDir.canonicalFile) attempt.deleteRecursively()
            else scratch.deleteRecursively()
        }
    }
}
