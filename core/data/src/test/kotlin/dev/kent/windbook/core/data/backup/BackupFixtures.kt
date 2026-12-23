package dev.kent.windbook.core.data.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room3.useReaderConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.data.LibraryPreferences
import dev.kent.windbook.core.data.db.*
import dev.kent.windbook.core.data.files.BookFileStore
import dev.kent.windbook.core.data.reading.ReadingTestsDatabase
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.data.folders.FolderBookEnricher
import dev.kent.windbook.core.data.folders.FolderRepository
import dev.kent.windbook.core.data.folders.FolderScanCoordinator
import dev.kent.windbook.core.data.folders.FolderScanner
import dev.kent.windbook.core.data.folders.TreeAccess
import dev.kent.windbook.core.data.folders.TreeDocument
import dev.kent.windbook.core.model.DocumentKey
import dev.kent.windbook.core.model.backup.BackupTables
import dev.kent.windbook.core.model.backup.Row
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.flowOf
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

internal const val NOW = 5_000L

internal const val PDF_ANCHOR =
    """{"version":1,"page":2,"width":400.0,"height":600.0,"quote":"Tiếng Việt","rects":[[0.1,0.2,0.5,0.3]]}"""
internal const val EPUB_ANCHOR =
    """{"version":1,"href":"chapter.xhtml","locator":"{\"href\":\"chapter.xhtml\",\"type\":\"application/xhtml+xml\",\"text\":{\"highlight\":\"A sentence\"}}","quote":"A sentence","before":"","after":""}"""

internal fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** One synthetic app install: its own in-memory database, file store, preference store and scan coordinator. */
internal class Device(
    root: File,
    scope: CoroutineScope,
    enricher: FolderBookEnricher = FolderBookEnricher { },
) {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    val db: WindBookDatabase = WindBookDatabase.inMemory(context, AndroidSQLiteDriver())
    val files = BookFileStore(File(root, "files"))
    val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) { File(root, "library.preferences_pb") }
    val prefs = LibraryPreferences(store)
    val folders = FolderRepository(db, { emptySet() }, {}, { _, _ -> error("No picker acquisition expected") }) { 99 }
    private val access = TreeAccess { uri, _ ->
        val name = uri.substringAfterLast('/')
        flowOf(TreeDocument(DocumentKey("scan.test", "$name-doc"), "$uri/document/$name-doc", "$name.epub", false, 10, 10))
    }
    val scans = FolderScanCoordinator(folders, FolderScanner(access), scope, enricher)
    val readingDb: ReadingTestsDatabase =
        ReadingTestsDatabase.open(context, File(root.also { it.mkdirs() }, "reading.db").path, AndroidSQLiteDriver())
    val reading = ReadingTestsRepository(readingDb) { NOW }
    val repo = BackupRepository(db, store, files, scans, prefs, reading) { NOW }

    fun coordinator(beforeTable: suspend (String) -> Unit) =
        RestoreCoordinator(db, store, files, scans, prefs, reading, { NOW }, beforeTable)

    fun bookFile(id: String, bytes: ByteArray, ext: String = "epub"): File =
        File(files.booksDir, "$id.$ext").also { it.parentFile!!.mkdirs(); it.writeBytes(bytes) }

    fun coverFile(name: String, bytes: ByteArray): File =
        File(files.coversDir, name).also { it.parentFile!!.mkdirs(); it.writeBytes(bytes) }

    suspend fun rows(table: String): Set<Row> = SnapshotCapture(db, store).capture("x", "t", null, 0).tables.getValue(table).toSet()

    suspend fun counts(): Map<String, Int> = db.useReaderConnection { c ->
        BackupTables.DURABLE.associate { spec ->
            spec.name to c.usePrepared("SELECT COUNT(*) FROM `${spec.name}`") { s -> s.step(); s.getInt(0) }
        }
    }

    suspend fun backupBytes(includeBooks: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        val result = repo.write(out, includeBooks, "0.1.18", "vi")
        check(result is BackupResult.Saved) { "Backup failed: $result" }
        return out.toByteArray()
    }

    suspend fun ready(bytes: ByteArray): InspectResult.Ready {
        val result = repo.inspect(ByteArrayInputStream(bytes))
        check(result is InspectResult.Ready) { "Inspect failed: $result" }
        return result
    }

    fun libraryFiles(): Map<String, String> =
        listOf(files.booksDir, files.coversDir).flatMap { dir -> dir.listFiles().orEmpty().map { "${dir.name}/${it.name}" to sha(it.readBytes()) } }.toMap()

    fun close() {
        db.close()
        readingDb.close()
    }
}

internal fun book(
    id: String,
    format: String = "EPUB",
    filePath: String? = null,
    sha: String? = "sha-$id",
    coverPath: String? = null,
    title: String = "Synthetic $id",
) = BookEntity(id, title, "Tác giả", format, filePath, 10, sha, coverPath, null, "TO_READ", 1, 2, 3, null)

/** Fills every durable table of [device] with synthetic rows. Returns the owned book and cover bytes. */
internal suspend fun populate(device: Device): Pair<ByteArray, ByteArray> {
    val bookBytes = "synthetic epub bytes Tiếng Việt".toByteArray()
    val coverBytes = "synthetic webp".toByteArray()
    val folderCover = "folder cover".toByteArray()
    val owned = device.bookFile("b1", bookBytes)
    val cover = device.coverFile("b1.webp", coverBytes)
    val externalCover = device.coverFile("folder-b2.webp", folderCover)
    val db = device.db
    db.libraryDao().insert(book("b1", filePath = owned.absolutePath, sha = sha(bookBytes), coverPath = cover.absolutePath))
    db.libraryDao().insert(book("b2", format = "PDF", coverPath = externalCover.absolutePath))
    db.libraryDao().insert(book("b3", format = "TXT", sha = null))
    db.libraryDao().upsertProgress(ReadingProgressEntity("b1", """{"href":"c.xhtml","futureKey":1}""", 0.25, 4))
    db.bookPreferencesDao().upsert(BookPreferencesEntity("b1", """{"pdfZoom":1.5,"futureKey":{"x":[1]}}""", 5))
    db.sourceDao().upsertTextProgress(TextReadingStateEntity("b3", "UTF-8", "{}", 0.5, 6))
    db.folderDao().upsert(FolderEntity("f1", "content://scan.test/tree/books", "Books", """["EPUB","PDF"]""", true, null, 7))
    db.sourceDao().insert(BookSourceEntity("s1", "b1", "OWNED", localPath = owned.absolutePath, verifiedSha256 = sha(bookBytes), availability = "AVAILABLE"))
    db.sourceDao().insert(BookSourceEntity("s2", "b2", "EXTERNAL", uri = "content://scan.test/document/b2", authority = "scan.test",
        documentId = "b2-doc", size = 10, mtime = 11, verifiedSha256 = "sha-b2", availability = "AVAILABLE"))
    db.folderDao().upsertMembership(FolderMembershipEntity("f1", "s2", "b2.pdf", "root-doc", "run-1", true))
    db.annotationDao().upsert(AnnotationEntity("a1", "b1", sha(bookBytes), PDF_ANCHOR, "Tiếng Việt", "GOLD", "Ghi chú 🌿", 8, 9))
    db.annotationDao().upsert(AnnotationEntity("a2", "b1", sha(bookBytes), EPUB_ANCHOR, "A sentence", "BLUE", null, 8, 9, "EPUB_TEXT"))
    db.annotationDao().upsert(AnnotationEntity("a3", "b1", sha(bookBytes), "{}", "q", "GOLD", null, 8, 9, "FUTURE_KIND"))
    db.bookmarkDao().upsert(BookmarkEntity("m1", "b1", sha(bookBytes), "{}", 0.3, "Đánh dấu", null, 10, 11))
    db.learningDao().insertAnswer(LearningAnswerEntity("l1", "a1", sha(bookBytes), "model", 2, "c1", """{"meaning":"nghĩa"}""", 12))
    db.learningDao().insertWord(VocabularyEntity("v1", "l1", "word", "từ", 13))
    db.learningDao().upsertPreparation(LearningPreparationEntity("b1", sha(bookBytes), "model", 1, 1, false))
    db.learningDao().upsertSummary(LearningSummaryEntity("b1", 0, "c.xhtml", "Tóm tắt"))
    return bookBytes to coverBytes
}
