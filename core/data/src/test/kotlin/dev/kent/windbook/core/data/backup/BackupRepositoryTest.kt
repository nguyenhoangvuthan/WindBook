package dev.kent.windbook.core.data.backup

import dev.kent.windbook.core.data.db.BookSourceEntity
import dev.kent.windbook.core.model.backup.CellValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
class BackupRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val devices = mutableListOf<Device>()

    private fun device(name: String, scope: CoroutineScope) = Device(File(tmp.root, name), scope).also { devices += it }

    @After fun close() = devices.forEach { it.close() }

    private fun entries(bytes: ByteArray): List<String> = ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        generateSequence { zip.nextEntry }.map { it.name }.toList()
    }

    @Test fun dataOnlyBackupNeverContainsBookFiles() = runTest {
        val a = device("a", backgroundScope)
        val (bookBytes, _) = populate(a)
        val out = ByteArrayOutputStream()

        val result = a.repo.write(out, includeBooks = false, appVersion = "0.1.18", languageTag = null)

        assertTrue("$result", result is BackupResult.Saved)
        result as BackupResult.Saved
        assertEquals(0, result.includedBookFiles)
        assertEquals(3, result.books)
        assertEquals(out.size().toLong(), result.bytes)
        val names = entries(out.toByteArray())
        assertTrue(names.none { it.startsWith("books/") })
        assertTrue("covers/b1.webp" in names)
        assertTrue("covers/b2.webp" in names)
        assertTrue(a.repo.estimate(includeBooks = true) - a.repo.estimate(includeBooks = false) >= bookBytes.size)

        // Restored elsewhere, the book has no file and no owned source: it opens in the Reconnect state.
        val b = device("b", backgroundScope)
        assertTrue(b.repo.restore(b.ready(out.toByteArray())) is RestoreResult.Restored)
        assertNull(b.db.libraryDao().findById("b1")!!.filePath)
        assertTrue(b.rows("book_sources").none { (it["kind"] as CellValue.Text).v == "OWNED" })
        assertTrue(b.files.booksDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun folderBooksAreNeverCopiedEvenWithIncludeBooks() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        // A folder book whose cached path lies outside the app's book store, and an owned-looking file without a hash.
        val outside = File(tmp.root, "elsewhere/b5.pdf").also { it.parentFile!!.mkdirs(); it.writeBytes("outside".toByteArray()) }
        a.db.libraryDao().insert(book("b5", format = "PDF", filePath = outside.absolutePath, sha = sha(outside.readBytes())))
        a.db.sourceDao().insert(BookSourceEntity("s5", "b5", "EXTERNAL", uri = "content://scan.test/document/b5",
            authority = "scan.test", documentId = "b5-doc"))
        val unhashed = a.bookFile("b6", "no hash".toByteArray())
        a.db.libraryDao().insert(book("b6", filePath = unhashed.absolutePath, sha = null))
        val out = ByteArrayOutputStream()

        val result = a.repo.write(out, includeBooks = true, appVersion = "0.1.18", languageTag = "en")

        assertTrue("$result", result is BackupResult.Saved)
        assertEquals(1, (result as BackupResult.Saved).includedBookFiles)
        assertEquals(listOf("books/b1.epub"), entries(out.toByteArray()).filter { it.startsWith("books/") })
    }

    @Test fun restoredArchivesLedgerIsDeviceLocal() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        a.prefs.markRestored("archive-from-elsewhere")
        assertEquals(setOf("archive-from-elsewhere"), a.prefs.restoredArchives.first())

        val snapshot = SnapshotCapture(a.db, a.store).capture("x", "0.1.18", null, 1)
        assertTrue(snapshot.preferences.none { it.key == "restored_archives" })

        val b = device("b", backgroundScope)
        val ready = b.ready(a.backupBytes(includeBooks = false))
        assertTrue(ready.archive.snapshot.preferences.none { it.key == "restored_archives" })
        assertFalse(ready.alreadyRestored)
        assertTrue(b.repo.restore(ready) is RestoreResult.Restored)
        assertEquals(setOf(ready.archive.snapshot.archiveId), b.prefs.restoredArchives.first())
    }

    @Test fun inspectRefusesGarbageAndLeavesNoScratch() = runTest {
        val b = device("b", backgroundScope)

        val result = b.repo.inspect(ByteArrayInputStream("not a zip at all".toByteArray()))

        assertEquals(InspectResult.Invalid(ArchiveProblem.CORRUPT), result)
        assertTrue(b.files.restoreDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun discardDeletesScratch() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        val b = device("b", backgroundScope)
        val ready = b.ready(a.backupBytes(includeBooks = true))
        assertTrue(ready.archive.scratch.exists())

        b.repo.discard(ready)

        assertTrue(b.files.restoreDir.listFiles().orEmpty().isEmpty())
        assertTrue(b.counts().values.all { it == 0 })
    }

    @Test fun failingOutputStreamIsReportedAsFailed() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        val broken = object : OutputStream() {
            var written = 0
            override fun write(b: Int) { if (++written > 100) throw IOException("Destination full") }
        }

        val result = a.repo.write(broken, includeBooks = true, appVersion = "0.1.18", languageTag = null)

        assertTrue("$result", result is BackupResult.Failed)
        assertTrue("${(result as BackupResult.Failed).error}", result.error is IOException)
    }
}
