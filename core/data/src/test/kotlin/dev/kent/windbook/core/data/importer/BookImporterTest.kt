package dev.kent.windbook.core.data.importer

import androidx.room3.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.data.db.WindBookDatabase
import dev.kent.windbook.core.data.files.BookFileStore
import dev.kent.windbook.core.model.ExtractedMetadata
import dev.kent.windbook.core.model.MetadataExtractor
import dev.kent.windbook.testing.TestBooks
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.async
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookImporterTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: WindBookDatabase
    private lateinit var store: BookFileStore
    private var ids = 0
    private var metadata = MetadataExtractor { _, _ -> Result.success(ExtractedMetadata("Meta Title", "Meta Author", byteArrayOf(9, 9))) }

    @Before fun setUp() {
        db = WindBookDatabase.inMemory(ApplicationProvider.getApplicationContext(), AndroidSQLiteDriver())
        store = BookFileStore(tmp.newFolder("app"))
    }

    @After fun tearDown() = db.close()

    private fun importer(maxBytes: Long = 500L * 1024 * 1024) = BookImporter(
        dao = db.libraryDao(), files = store, metadata = { f, fmt -> metadata.extract(f, fmt) },
        clock = { 1_000L }, newId = { "id${++ids}" }, maxBytes = maxBytes,
    )

    private fun source(file: File, name: String? = file.name) = object : ImportSource {
        override val displayName = name
        override val sourceUri = "content://test/${file.name}"
        override fun open(): InputStream = file.inputStream()
    }

    @Test fun import_epub_storesBookCopyAndCover() = runTest {
        val result = importer().import(source(TestBooks.epub(tmp.root)))

        assertEquals(ImportResult.Imported("id1"), result)
        val book = db.libraryDao().findById("id1")!!
        assertEquals("Meta Title", book.title)
        assertEquals("Meta Author", book.author)
        assertEquals("EPUB", book.format)
        assertEquals("TO_READ", book.status)
        assertTrue(File(book.filePath!!).exists())
        val owned = db.sourceDao().forBook(book.id).single()
        assertEquals("OWNED", owned.kind)
        assertEquals(book.filePath, owned.localPath)
        assertEquals(book.sha256, owned.verifiedSha256)
        assertTrue(File(book.coverPath!!).exists())
        assertTrue(store.tempDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun fillMissingCovers_givesAnImportedBookItsCoverAndKeepsItsTitle() = runTest {
        metadata = MetadataExtractor { _, _ -> Result.success(ExtractedMetadata("Meta Title", null, null)) }
        importer().import(source(TestBooks.epub(tmp.root)))
        assertNull(db.libraryDao().findById("id1")!!.coverPath)

        metadata = MetadataExtractor { _, _ -> Result.success(ExtractedMetadata("Other Title", null, byteArrayOf(7))) }
        importer().fillMissingCovers()

        val book = db.libraryDao().findById("id1")!!
        assertEquals("Meta Title", book.title)
        assertEquals(listOf<Byte>(7), File(book.coverPath!!).readBytes().toList())
    }

    @Test fun fillMissingCovers_skipsAnUnreadableBookAndNeverReplacesACover() = runTest {
        importer().import(source(TestBooks.epub(tmp.root)))
        metadata = MetadataExtractor { _, _ -> Result.success(ExtractedMetadata("Second", null, null)) }
        importer().import(source(TestBooks.pdf(tmp.root)))
        importer().import(source(TestBooks.epub(tmp.newFolder(), title = "Third")))
        val broken = db.libraryDao().findById("id2")!!.filePath!!

        metadata = MetadataExtractor { file, _ ->
            if (file.path == broken) error("Unreadable") else Result.success(ExtractedMetadata("New", null, byteArrayOf(7)))
        }
        importer().fillMissingCovers()

        assertEquals(listOf<Byte>(9, 9), File(db.libraryDao().findById("id1")!!.coverPath!!).readBytes().toList())
        assertNull(db.libraryDao().findById("id2")!!.coverPath)
        assertNotNull(db.libraryDao().findById("id3")!!.coverPath)
    }

    @Test fun import_sourceRegistrationFailure_rollsBackBookAndCleansFiles() = runTest {
        db.useWriterConnection { connection ->
            connection.usePrepared("CREATE TRIGGER fail_source BEFORE INSERT ON book_sources BEGIN SELECT RAISE(ABORT, 'source failed'); END") { it.step() }
        }
        assertEquals(ImportResult.Failed(ImportError.UNREADABLE), importer().import(source(TestBooks.epub(tmp.root))))
        assertNull(db.libraryDao().findById("id1"))
        assertEquals(0, db.sourceDao().countOwned())
        assertTrue(store.booksDir.listFiles().orEmpty().isEmpty())
        assertTrue(store.coversDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun import_pdf_isDetectedByContentNotName() = runTest {
        val pdf = TestBooks.pdf(tmp.root, "weird-name.bin")
        assertEquals(ImportResult.Imported("id1"), importer().import(source(pdf)))
        assertEquals("PDF", db.libraryDao().findById("id1")!!.format)
    }

    @Test fun import_sameFileTwice_isDuplicate() = runTest {
        val file = TestBooks.epub(tmp.root)
        importer().import(source(file))
        assertEquals(ImportResult.Duplicate("id1"), importer().import(source(file)))
        assertEquals(1, store.booksDir.listFiles()!!.size)
    }

    @Test fun concurrentImportsOfSameBytes_keepOneCanonicalBookAndCleanLosingFiles() = runTest {
        val ready = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val entered = java.util.concurrent.atomic.AtomicInteger()
        val nextId = java.util.concurrent.atomic.AtomicInteger()
        val file = TestBooks.epub(tmp.root)
        val parallel = BookImporter(db.libraryDao(), store, MetadataExtractor { _, _ ->
            if (entered.incrementAndGet() == 2) ready.complete(Unit)
            release.await()
            Result.success(ExtractedMetadata("Synthetic", null, byteArrayOf(1)))
        }, newId = { "parallel-${nextId.incrementAndGet()}" })
        val first = async(kotlinx.coroutines.Dispatchers.IO) { parallel.import(source(file)) }
        val second = async(kotlinx.coroutines.Dispatchers.IO) { parallel.import(source(file)) }
        ready.await() // Both imports passed the initial canonical lookup before either commits.
        release.complete(Unit)
        val results = listOf(first.await(), second.await())
        assertEquals(1, results.count { it is ImportResult.Imported })
        assertEquals(1, results.count { it is ImportResult.Duplicate })
        assertEquals(1, db.libraryDao().allIdsIncludingHidden().size)
        assertEquals(1, db.sourceDao().countOwned())
        assertEquals(1, store.booksDir.listFiles()!!.size)
        assertEquals(1, store.coversDir.listFiles()!!.size)
        assertTrue(store.tempDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun import_afterDelete_revivesTombstonedBook() = runTest {
        val file = TestBooks.epub(tmp.root)
        importer().import(source(file))
        val old = db.libraryDao().findById("id1")!!
        db.libraryDao().softDelete("id1", now = 5)
        File(old.filePath!!).delete()

        val result = importer().import(source(file))

        assertEquals(ImportResult.Imported("id1"), result)
        val revived = db.libraryDao().findById("id1")!!
        assertNull(revived.deletedAt)
        assertTrue(File(revived.filePath!!).exists())
        assertEquals(1, db.sourceDao().countOwned())
        assertEquals(revived.filePath, db.sourceDao().forBook("id1").single().localPath)
    }

    private fun sha(file: File) = java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        .joinToString("") { "%02x".format(it) }

    /** A book a data-only backup restored: its row, reading data and cover survive, but it has no file and no source. */
    private suspend fun restoredWithoutFile(file: File, coverPath: String? = null) {
        db.libraryDao().insert(dev.kent.windbook.core.data.db.BookEntity("restored", "Restored title", "Restored author", "EPUB",
            null, 5, sha(file), coverPath, null, "READING", 11, 12, 13, null))
        db.libraryDao().upsertProgress(dev.kent.windbook.core.data.db.ReadingProgressEntity("restored", """{"href":"c.xhtml"}""", 0.4, 14))
    }

    @Test fun import_ofRestoredBookWithoutFile_attachesTheFileToThatBook() = runTest {
        val file = TestBooks.epub(tmp.root)
        restoredWithoutFile(file)

        val result = importer().import(source(file))

        assertEquals(ImportResult.Imported("restored"), result)
        assertEquals(0, ids) // no new book
        val book = db.libraryDao().findById("restored")!!
        assertEquals("Restored title", book.title)
        assertEquals("Restored author", book.author)
        assertEquals("READING", book.status)
        assertEquals(11L, book.addedAt)
        assertEquals(file.length(), book.fileSize)
        assertTrue(File(book.filePath!!).isFile)
        assertTrue(File(book.coverPath!!).isFile) // it had none, so the extracted cover is used
        val owned = db.sourceDao().forBook("restored").single()
        assertEquals("OWNED", owned.kind)
        assertEquals(book.filePath, owned.localPath)
        assertEquals(sha(file), owned.verifiedSha256)
        assertEquals(0.4, db.libraryDao().progress("restored")!!.progression, 0.0)
        assertTrue(store.tempDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun import_ofRestoredBookWithCover_keepsItsCover() = runTest {
        val file = TestBooks.epub(tmp.root)
        val cover = File(tmp.newFolder("restored-covers"), "restored.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        restoredWithoutFile(file, coverPath = cover.absolutePath)

        assertEquals(ImportResult.Imported("restored"), importer().import(source(file)))

        assertEquals(cover.absolutePath, db.libraryDao().findById("restored")!!.coverPath)
        assertTrue(store.coversDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun concurrentImportsOntoRestoredBook_keepTheAttachedFile() = runTest {
        val file = TestBooks.epub(tmp.root)
        restoredWithoutFile(file)
        val ready = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val entered = java.util.concurrent.atomic.AtomicInteger()
        val parallel = BookImporter(db.libraryDao(), store, MetadataExtractor { _, _ ->
            if (entered.incrementAndGet() == 2) ready.complete(Unit)
            release.await()
            Result.success(ExtractedMetadata("Synthetic", null, byteArrayOf(1)))
        }, newId = { error("No new book expected") })
        val first = async(kotlinx.coroutines.Dispatchers.IO) { parallel.import(source(file)) }
        val second = async(kotlinx.coroutines.Dispatchers.IO) { parallel.import(source(file)) }
        ready.await() // Both imports chose to attach before either commits.
        release.complete(Unit)
        val results = listOf(first.await(), second.await())

        assertEquals(1, results.count { it is ImportResult.Imported })
        assertEquals(1, results.count { it is ImportResult.Duplicate })
        val book = db.libraryDao().findById("restored")!!
        assertTrue(File(book.filePath!!).isFile)
        assertTrue(File(book.coverPath!!).isFile)
        assertEquals(book.filePath, db.sourceDao().forBook("restored").single().localPath)
        assertTrue(store.tempDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun import_ofSameShaAsFolderBookWithoutFile_staysDuplicate() = runTest {
        val file = TestBooks.epub(tmp.root)
        restoredWithoutFile(file)
        db.sourceDao().insert(dev.kent.windbook.core.data.db.BookSourceEntity("ext", "restored", "EXTERNAL",
            uri = "content://test/doc", authority = "test", documentId = "doc"))

        assertEquals(ImportResult.Duplicate("restored"), importer().import(source(file)))

        assertNull(db.libraryDao().findById("restored")!!.filePath)
        assertTrue(store.booksDir.listFiles().orEmpty().isEmpty())
        assertTrue(store.coversDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun import_blankMetadataTitle_fallsBackToFileName() = runTest {
        metadata = MetadataExtractor { _, _ -> Result.success(ExtractedMetadata("  ", null, null)) }
        importer().import(source(TestBooks.epub(tmp.root, name = "My Novel.epub")))
        val book = db.libraryDao().findById("id1")!!
        assertEquals("My Novel", book.title)
        assertNull(book.coverPath)
    }

    @Test fun import_withoutTitleOrDisplayName_usesUntitled() = runTest {
        metadata = MetadataExtractor { _, _ -> Result.success(ExtractedMetadata(null, null, null)) }
        importer().import(source(TestBooks.epub(tmp.root), name = null))
        assertEquals("Untitled", db.libraryDao().findById("id1")!!.title)
    }

    @Test fun import_textFile_isUnsupported() = runTest {
        val txt = tmp.newFile("notes.epub").apply { writeText("just text") }
        assertEquals(ImportResult.Failed(ImportError.UNSUPPORTED_FORMAT), importer().import(source(txt)))
        assertTrue(store.booksDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun import_zipThatIsNotEpub_isRejected() = runTest {
        val zip = TestBooks.zip(tmp.root, "photos.epub", mapOf("a.jpg" to ByteArray(3)))
        assertEquals(ImportResult.Failed(ImportError.NOT_AN_EPUB), importer().import(source(zip)))
    }

    @Test fun import_tooLarge_isRejectedWithoutCopy() = runTest {
        val result = importer(maxBytes = 100).import(source(TestBooks.epub(tmp.root)))
        assertEquals(ImportResult.Failed(ImportError.TOO_LARGE), result)
        assertTrue(store.tempDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun import_metadataFailure_isUnreadableAndCleansUp() = runTest {
        metadata = MetadataExtractor { _, _ -> Result.failure(IllegalStateException("bad")) }
        assertEquals(ImportResult.Failed(ImportError.UNREADABLE), importer().import(source(TestBooks.epub(tmp.root))))
        assertTrue(store.booksDir.listFiles().orEmpty().isEmpty())
        assertNull(db.libraryDao().findBySha("anything"))
    }

    @Test fun import_unreadableSource_isReadFailed() = runTest {
        val broken = object : ImportSource {
            override val displayName = "x.epub"
            override val sourceUri = null
            override fun open(): InputStream = throw java.io.FileNotFoundException("gone")
        }
        assertEquals(ImportResult.Failed(ImportError.READ_FAILED), importer().import(broken))
        assertNotNull(store)
    }
    @Test fun import_coverWriteFailure_failsAndLeavesNoBookFile() = runTest {
        // A plain file where the covers directory should be makes writeCover throw an IOException.
        store.coversDir.parentFile!!.mkdirs()
        store.coversDir.writeText("not a directory")

        val result = importer().import(source(TestBooks.epub(tmp.root)))

        assertTrue(result is ImportResult.Failed)
        assertTrue(store.booksDir.listFiles().orEmpty().isEmpty())
        assertNull(db.libraryDao().findById("id1"))
    }

    @Test fun import_sourceThrowsSecurityException_isReadFailed() = runTest {
        val denied = object : ImportSource {
            override val displayName = "x.epub"
            override val sourceUri = null
            override fun open(): InputStream = throw SecurityException("permission revoked")
        }
        assertEquals(ImportResult.Failed(ImportError.READ_FAILED), importer().import(denied))
    }
}
