package dev.kent.windbook.core.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room3.useReaderConnection
import dev.kent.windbook.core.data.LibraryPreferences
import dev.kent.windbook.core.data.db.WindBookDatabase
import dev.kent.windbook.core.data.files.BookFileStore
import dev.kent.windbook.core.data.folders.FolderScanCoordinator
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.model.backup.BackupSnapshot
import dev.kent.windbook.core.model.backup.CellValue
import dev.kent.windbook.core.model.backup.IncludedFiles
import dev.kent.windbook.core.model.backup.RestorePreview
import dev.kent.windbook.core.model.backup.planRestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

sealed interface BackupResult {
    data class Saved(val bytes: Long, val books: Int, val includedBookFiles: Int) : BackupResult
    data class Failed(val error: Throwable) : BackupResult
}

sealed interface InspectResult {
    /** [archive] owns a scratch directory: pass it to [BackupRepository.restore] or [BackupRepository.discard]. */
    data class Ready(val archive: InspectedArchive, val preview: RestorePreview, val alreadyRestored: Boolean) : InspectResult
    data class Invalid(val problem: ArchiveProblem) : InspectResult
}

sealed interface RestoreResult {
    /** [appLanguageTag] is the language recorded in the backup; the app decides whether to apply it. */
    data class Restored(val preview: RestorePreview, val appLanguageTag: String?) : RestoreResult
    data object AlreadyRestored : RestoreResult
    data class Failed(val error: Throwable) : RestoreResult
}

/**
 * The app's single entry point for backups. Writing reads one consistent snapshot; book files are added only for
 * owned books (a file inside the book store whose bytes still match the book's SHA-256), never for folder books.
 * Inspecting copies the chosen document into `restore-tmp/<uuid>/` under the book store's root and validates it there.
 *
 * The app holds one instance per process. Its first inspection empties `restore-tmp/` before it creates its own
 * attempt: scratch found then was left by an earlier process (killed while a preview was open) because nothing in
 * this process can hold a preview yet. Later inspections never sweep, so a preview this process still holds is safe.
 */
class BackupRepository(
    private val db: WindBookDatabase,
    private val store: DataStore<Preferences>,
    private val files: BookFileStore,
    private val scans: FolderScanCoordinator,
    private val prefs: LibraryPreferences,
    private val reading: ReadingTestsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val archive = BackupArchive()
    private val coordinator = RestoreCoordinator(db, store, files, scans, prefs, reading, clock)
    private val swept = AtomicBoolean(false)

    /** Approximate archive size: the encoded snapshot plus every file [write] would add. */
    suspend fun estimate(includeBooks: Boolean): Long = withContext(Dispatchers.IO) {
        val snapshot = capture(appVersion = "", languageTag = null)
        val (books, covers) = filesFor(snapshot, includeBooks)
        SnapshotJson.encode(snapshot).toByteArray(Charsets.UTF_8).size.toLong() +
            books.values.sumOf { it.length() } + covers.values.sumOf { it.length() }
    }

    /**
     * Streams a new archive into [out], which the caller owns and closes. Any failure, including a destination that
     * fills up or is revoked halfway, is returned as [BackupResult.Failed] so the caller can delete its document.
     */
    suspend fun write(out: OutputStream, includeBooks: Boolean, appVersion: String, languageTag: String?): BackupResult =
        withContext(Dispatchers.IO) {
            try {
                val snapshot = capture(appVersion, languageTag)
                val (candidates, covers) = filesFor(snapshot, includeBooks)
                val books = matchingHash(snapshot, candidates)
                val counting = CountingOutputStream(out)
                archive.write(counting, snapshot, books, covers)
                counting.flush()
                BackupResult.Saved(counting.count, snapshot.tables["books"].orEmpty().size, books.size)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                BackupResult.Failed(e)
            }
        }

    /**
     * Copies [input] (bounded by free space) and validates it. An [InvalidArchiveException] maps to its reason. Any
     * other failure maps to [ArchiveProblem.NOT_ENOUGH_SPACE] when the volume is nearly full afterwards, otherwise to
     * [ArchiveProblem.CORRUPT] (an unreadable source document looks the same to the learner as a damaged file).
     * Every file this call created is deleted on failure.
     */
    suspend fun inspect(input: InputStream): InspectResult = withContext(Dispatchers.IO) {
        if (swept.compareAndSet(false, true)) files.restoreDir.listFiles()?.forEach { it.deleteRecursively() }
        val attempt = File(files.restoreDir, UUID.randomUUID().toString())
        try {
            if (!attempt.mkdirs()) throw IOException("Cannot create restore directory")
            val zip = File(attempt, "archive.zip")
            copyBounded(input, zip, files.usableBytes() - RESERVE_BYTES)
            val inspected = archive.inspect(zip, File(attempt, "content"), files.usableBytes())
            zip.delete()
            val snapshot = inspected.snapshot
            val (tests, results) = snapshot.readingTests?.let { reading.countNew(it) } ?: (0 to 0)
            val preview = db.useReaderConnection { c ->
                planRestore(snapshot, RoomLocalState.read(c), IncludedFiles(inspected.bookFiles.keys, inspected.coverFiles.keys), clock())
            }.preview.copy(readingTests = tests, readingResults = results)
            InspectResult.Ready(inspected, preview, snapshot.archiveId in prefs.restoredArchives.first())
        } catch (cancelled: CancellationException) {
            attempt.deleteRecursively()
            throw cancelled
        } catch (e: InvalidArchiveException) {
            attempt.deleteRecursively()
            InspectResult.Invalid(e.reason)
        } catch (e: Exception) {
            attempt.deleteRecursively()
            InspectResult.Invalid(if (files.usableBytes() < RESERVE_BYTES) ArchiveProblem.NOT_ENOUGH_SPACE else ArchiveProblem.CORRUPT)
        }
    }

    /** Restores [ready] and always deletes its scratch directory, whatever the outcome. */
    suspend fun restore(ready: InspectResult.Ready): RestoreResult = coordinator.restore(ready.archive)

    /** Drops an inspected archive the learner chose not to restore. */
    fun discard(ready: InspectResult.Ready) = RestoreCoordinator.deleteScratch(files, ready.archive)

    private suspend fun capture(appVersion: String, languageTag: String?): BackupSnapshot =
        SnapshotCapture(db, store).capture(UUID.randomUUID().toString(), appVersion, languageTag, clock())
            .copy(readingTests = reading.export())

    /** Book files only for owned books with a hash whose file exists in the book store; covers from the cover store. */
    private fun filesFor(snapshot: BackupSnapshot, includeBooks: Boolean): Pair<Map<String, File>, Map<String, File>> {
        val books = LinkedHashMap<String, File>()
        val covers = LinkedHashMap<String, File>()
        for (row in snapshot.tables["books"].orEmpty()) {
            val id = (row["id"] as? CellValue.Text)?.v ?: continue
            if (!SAFE_ID.matches(id)) continue
            if (includeBooks && row["sha256"] is CellValue.Text) {
                inside((row["file_path"] as? CellValue.Text)?.v, files.booksDir)
                    ?.takeIf { it.extension.lowercase() in BOOK_EXTENSIONS }
                    ?.let { books[id] = it }
            }
            inside((row["cover_path"] as? CellValue.Text)?.v, files.coversDir)?.let { covers[id] = it }
        }
        return books to covers
    }

    /**
     * Keeps only book files whose bytes still hash to their row's SHA-256. A file changed on disk since import is left
     * out, so the book travels as a book without its file instead of making restore refuse the whole archive.
     * This reads each included file once more before writing; backups with book files are rare and explicit.
     */
    private fun matchingHash(snapshot: BackupSnapshot, books: Map<String, File>): Map<String, File> {
        val shaById = snapshot.tables["books"].orEmpty().associate { row ->
            (row["id"] as? CellValue.Text)?.v to (row["sha256"] as? CellValue.Text)?.v?.lowercase()
        }
        return books.filter { (id, file) -> shaById[id] != null && sha256(file) == shaById[id] }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun inside(path: String?, dir: File): File? {
        val file = path?.let(::File)?.takeIf { it.isFile } ?: return null
        return file.takeIf { it.canonicalFile.parentFile == dir.canonicalFile }
    }

    private fun copyBounded(input: InputStream, target: File, maxBytes: Long) {
        if (maxBytes <= 0) throw InvalidArchiveException(ArchiveProblem.NOT_ENOUGH_SPACE)
        target.outputStream().buffered().use { out ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) throw InvalidArchiveException(ArchiveProblem.NOT_ENOUGH_SPACE, "Backup is larger than the free space")
                out.write(buffer, 0, read)
            }
        }
    }

    private class CountingOutputStream(out: OutputStream) : FilterOutputStream(out) {
        var count = 0L
            private set
        override fun write(b: Int) { out.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
    }

    private companion object {
        const val RESERVE_BYTES = 64L shl 20
        val SAFE_ID = Regex("[A-Za-z0-9_-]+")
        val BOOK_EXTENSIONS = setOf("epub", "pdf", "txt")
    }
}
