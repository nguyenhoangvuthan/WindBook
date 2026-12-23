package dev.kent.windbook.core.data.backup

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.room3.useReaderConnection
import dev.kent.windbook.core.data.AnnotationRepository
import dev.kent.windbook.core.data.db.AnnotationEntity
import dev.kent.windbook.core.data.db.FolderEntity
import dev.kent.windbook.core.data.folders.CoverResumer
import dev.kent.windbook.core.data.folders.FolderBookEnricher
import dev.kent.windbook.core.model.AnnotationColor
import dev.kent.windbook.core.model.ScanOptions
import dev.kent.windbook.core.model.backup.BackupTables
import dev.kent.windbook.core.model.backup.CellValue
import dev.kent.windbook.core.model.backup.PreferenceEntry
import dev.kent.windbook.core.model.backup.PreferenceType
import dev.kent.windbook.core.model.backup.Row
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class RestoreCoordinatorTest {
    @get:Rule val tmp = TemporaryFolder()
    private val devices = mutableListOf<Device>()

    private fun device(name: String, scope: kotlinx.coroutines.CoroutineScope, enricher: FolderBookEnricher = FolderBookEnricher { }) =
        Device(File(tmp.root, name), scope, enricher).also { devices += it }

    @After fun close() = devices.forEach { it.close() }

    private suspend fun <T> real(block: suspend () -> T) = withContext(Dispatchers.Default) { withTimeout(20_000) { block() } }

    private fun text(row: Row, column: String) = (row[column] as? CellValue.Text)?.v

    @Test fun backupThenRestoreIntoEmptyDatabaseReproducesAllDurableRows() = runTest {
        val a = device("a", backgroundScope)
        val (bookBytes, coverBytes) = populate(a)
        a.store.edit { it[stringPreferencesKey("sort")] = "TITLE" }
        val bytes = a.backupBytes(includeBooks = true)

        val b = device("b", backgroundScope)
        val result = real { b.repo.restore(b.ready(bytes)) }

        assertTrue("$result", result is RestoreResult.Restored)
        result as RestoreResult.Restored
        assertEquals("vi", result.appLanguageTag)
        assertEquals(3, result.preview.newBooks)
        val bookPath = File(b.files.booksDir, "b1.epub").absolutePath
        val coverPath = File(b.files.coversDir, "b1.webp").absolutePath
        val folderCoverPath = File(b.files.coversDir, "b2.webp").absolutePath
        for (spec in BackupTables.DURABLE) {
            val expected = a.rows(spec.name).map { row ->
                when (spec.name) {
                    "books" -> when (text(row, "id")) {
                        "b1" -> row + mapOf("file_path" to CellValue.Text(bookPath), "cover_path" to CellValue.Text(coverPath))
                        "b2" -> row + ("cover_path" to CellValue.Text(folderCoverPath))
                        else -> row
                    }
                    "folders" -> row + ("disconnected_at" to CellValue.Integer(NOW))
                    "book_sources" -> if (text(row, "kind") == "OWNED") row + ("local_path" to CellValue.Text(bookPath))
                        else row + ("availability" to CellValue.Text("DISCONNECTED"))
                    else -> row
                }
            }.toSet()
            assertEquals(spec.name, expected, b.rows(spec.name))
        }
        assertArrayEquals(bookBytes, File(bookPath).readBytes())
        assertArrayEquals(coverBytes, File(coverPath).readBytes())
        assertEquals("TITLE", b.store.data.first()[stringPreferencesKey("sort")])
        assertEquals(1, b.prefs.restoredArchives.first().size)
        // Scratch is gone after a restore.
        assertTrue(b.files.restoreDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun identicalArchiveTwiceIsAlreadyRestoredAndKeepsLocalEdits() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        val bytes = a.backupBytes(includeBooks = true)
        val b = device("b", backgroundScope)
        assertTrue(real { b.repo.restore(b.ready(bytes)) } is RestoreResult.Restored)
        AnnotationRepository(b.db) { 77 }.update("a1", AnnotationColor.PINK, "Edited locally")
        val before = BackupTables.DURABLE.associate { it.name to b.rows(it.name) }
        val filesBefore = b.libraryFiles()

        val again = b.ready(bytes)
        assertTrue(again.alreadyRestored)
        assertEquals(RestoreResult.AlreadyRestored, real { b.repo.restore(again) })

        assertEquals(before, BackupTables.DURABLE.associate { it.name to b.rows(it.name) })
        assertEquals(filesBefore, b.libraryFiles())
        assertEquals("Edited locally", b.db.annotationDao().find("a1")!!.body)
    }

    @Test fun laterArchiveWithBooksGivesTheFileToABookLeftWithoutIt() = runTest {
        val a = device("a", backgroundScope)
        val (bookBytes, _) = populate(a)
        val dataOnly = a.backupBytes(includeBooks = false)
        val withBooks = a.backupBytes(includeBooks = true)
        val b = device("b", backgroundScope)
        val first = b.ready(dataOnly)
        // b1 is imported (owned source), b3 has no source at all; b2 comes from a folder.
        assertEquals(2, first.preview.needReconnect)
        assertEquals(1, first.preview.folderBooksToReconnect)
        assertTrue(real { b.repo.restore(first) } is RestoreResult.Restored)
        assertNull(b.db.libraryDao().findById("b1")!!.filePath)
        assertTrue(b.db.sourceDao().forBook("b1").isEmpty())
        AnnotationRepository(b.db) { 77 }.update("a1", AnnotationColor.PINK, "Edited locally")
        val before = b.db.libraryDao().findById("b1")!!

        val second = b.ready(withBooks)
        assertEquals(1, second.preview.filesAttached)
        assertEquals(0, second.preview.needReconnect)
        assertEquals(0, second.preview.newBooks)
        assertTrue(real { b.repo.restore(second) } is RestoreResult.Restored)

        val filled = b.db.libraryDao().findById("b1")!!
        val path = File(b.files.booksDir, "b1.epub").absolutePath
        assertEquals(before.copy(filePath = path), filled) // only the missing path was filled
        assertArrayEquals(bookBytes, File(path).readBytes())
        val owned = b.db.sourceDao().forBook("b1").single()
        assertEquals("OWNED", owned.kind)
        assertEquals(path, owned.localPath)
        assertEquals("AVAILABLE", owned.availability)
        assertEquals("Edited locally", b.db.annotationDao().find("a1")!!.body)
        assertTrue(b.files.restoreDir.listFiles().orEmpty().isEmpty())

        // A third archive with the same book finds it complete and leaves it alone. (The locally edited note is kept
        // beside the incoming one for every different archive, ruling R9, so only books, sources and files are compared.)
        val books = b.rows("books")
        val sources = b.rows("book_sources")
        val files = b.libraryFiles()
        val third = b.ready(a.backupBytes(includeBooks = true))
        assertEquals(0, third.preview.filesAttached)
        assertTrue(real { b.repo.restore(third) } is RestoreResult.Restored)
        assertEquals(books, b.rows("books"))
        assertEquals(sources, b.rows("book_sources"))
        assertEquals(files, b.libraryFiles())
        assertEquals(filled, b.db.libraryDao().findById("b1"))
    }

    @Test fun failureDuringInsertRollsBackAndDeletesOnlyMovedFiles() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        val bytes = a.backupBytes(includeBooks = true)
        val b = device("b", backgroundScope)
        val localBook = b.bookFile("local", "local book".toByteArray())
        val localCover = b.coverFile("local.webp", "local cover".toByteArray())
        b.db.libraryDao().insert(book("local", filePath = localBook.absolutePath, coverPath = localCover.absolutePath))
        val counts = b.counts()
        val files = b.libraryFiles()
        val tables = mutableListOf<String>()
        val coordinator = b.coordinator { table ->
            tables += table
            if (tables.size == 3) throw IOException("Injected failure on $table")
        }

        val result = real { coordinator.restore(b.ready(bytes).archive) }

        assertTrue("$result", result is RestoreResult.Failed)
        assertEquals(3, tables.size)
        assertEquals(counts, b.counts())
        assertEquals(files, b.libraryFiles())
        assertTrue(b.prefs.restoredArchives.first().isEmpty())
    }

    @Test fun cancellationBeforeCommitLeavesLibraryUnchanged() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        val bytes = a.backupBytes(includeBooks = true)
        val b = device("b", backgroundScope)
        val counts = b.counts()
        val entered = CompletableDeferred<Unit>()
        val coordinator = b.coordinator { table -> if (table == "annotations") { entered.complete(Unit); awaitCancellation() } }
        val ready = b.ready(bytes)

        val job = launch(Dispatchers.Default) { coordinator.restore(ready.archive) }
        real { entered.await() }
        real { job.cancelAndJoin() }

        assertEquals(counts, b.counts())
        assertTrue(b.libraryFiles().isEmpty())
        assertTrue(b.prefs.restoredArchives.first().isEmpty())
        assertFalse(ready.archive.scratch.exists())
    }

    @Test fun cancellationDuringLastTableNeverSplitsRowsFromFiles() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        // The last table has no rows, so nothing after the cancellation suspends before the transaction ends.
        a.db.learningDao().deletePreparation("b1")
        val bytes = a.backupBytes(includeBooks = true)
        val b = device("b", backgroundScope)
        val ready = b.ready(bytes)
        val job = CompletableDeferred<kotlinx.coroutines.Job>()
        // Cancels the restore without suspending while the last table is being written.
        val coordinator = b.coordinator { table -> if (table == BackupTables.DURABLE.last().name) job.await().cancel() }
        val restoring = launch(Dispatchers.Default, start = kotlinx.coroutines.CoroutineStart.LAZY) { coordinator.restore(ready.archive) }
        job.complete(restoring)
        restoring.start()
        real { restoring.join() }

        val restored = b.db.libraryDao().findById("b1")
        if (restored == null) {
            assertTrue(b.counts().values.all { it == 0 })
            assertTrue(b.libraryFiles().isEmpty())
            assertTrue(b.prefs.restoredArchives.first().isEmpty())
        } else {
            // Committed: every row it points at has its file, and the restore is recorded as done.
            assertTrue(File(requireNotNull(restored.filePath)).isFile)
            assertTrue(File(requireNotNull(restored.coverPath)).isFile)
            val owned = b.rows("book_sources").single { text(it, "kind") == "OWNED" }
            assertTrue(File(requireNotNull(text(owned, "local_path"))).isFile)
            assertEquals(a.counts(), b.counts())
            assertEquals(setOf(ready.archive.snapshot.archiveId), b.prefs.restoredArchives.first())
        }
    }

    @Test fun wronglyTypedKnownPreferenceIsSkipped() = runTest {
        val b = device("b", backgroundScope)
        val snapshot = SnapshotCapture(b.db, b.store).capture("typed", "0.1.18", null, 1).copy(
            preferences = listOf(
                PreferenceEntry("sort", PreferenceType.INT, "3"),
                PreferenceEntry("scan_recursive", PreferenceType.STRING, "no"),
                PreferenceEntry("speaking_target_half_bands", PreferenceType.STRING, "13"),
                PreferenceEntry("reader_typography", PreferenceType.BOOLEAN, "true"),
                PreferenceEntry("layout", PreferenceType.STRING, "LIST"),
            ),
            tables = BackupTables.DURABLE.associate { it.name to emptyList() },
        )
        val out = ByteArrayOutputStream()
        BackupArchive().write(out, snapshot, emptyMap(), emptyMap())

        assertTrue(real { b.repo.restore(b.ready(out.toByteArray())) } is RestoreResult.Restored)

        assertEquals(dev.kent.windbook.core.model.LibrarySort.RECENT, b.prefs.sort.first())
        assertEquals(ScanOptions(), b.prefs.scanOptions.first())
        assertNull(b.prefs.speakingTarget.first())
        dev.kent.windbook.core.data.ReaderPreferencesRepository(b.store).typography.first()
        assertEquals(dev.kent.windbook.core.model.LibraryLayout.LIST, b.prefs.layout.first())
        val names = b.store.data.first().asMap().keys.map { it.name }.toSet()
        assertEquals(setOf("layout", "restored_archives"), names)
    }

    @Test fun runningScanIsStoppedAndJoinedBeforeRowsAreWritten() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        val bytes = a.backupBytes(includeBooks = false)
        val entered = CompletableDeferred<Unit>()
        val scanEnded = java.util.concurrent.atomic.AtomicBoolean(false)
        val b = device("b", backgroundScope, FolderBookEnricher {
            entered.complete(Unit)
            try { awaitCancellation() } finally {
                // A slow, non-cooperative cleanup: the restore must still wait for it.
                withContext(NonCancellable) { delay(200) }
                scanEnded.set(true)
            }
        })
        val folder = b.folders.save("content://scan.test/tree/local", "Local", ScanOptions())
        val run = b.scans.start(folder)
        real { entered.await() }

        var endedBeforeRows: Boolean? = null
        var activeBeforeRows: String? = "unset"
        var startBlocked: Boolean? = null
        val ready = b.ready(bytes)
        val result = real {
            b.coordinator { table ->
                if (table == "books") {
                    endedBeforeRows = scanEnded.get()
                    activeBeforeRows = b.scans.activeRunId()
                    // No new scan may start while rows are written.
                    val attempt = async(Dispatchers.Default) { b.scans.startIfIdle(folder) }
                    delay(150)
                    startBlocked = !attempt.isCompleted
                    attempt.cancel()
                }
            }.restore(ready.archive)
        }

        assertTrue("$result", result is RestoreResult.Restored)
        assertEquals(true, endedBeforeRows)
        assertNull(activeBeforeRows)
        assertEquals(true, startBlocked)
        val state = b.db.folderDao().run(run)
        assertEquals("INTERRUPTED", state!!.state)
        val after = b.counts() to b.db.folderDao().run(run)
        real { delay(300) }
        assertEquals(after, b.counts() to b.db.folderDao().run(run))
    }

    @Test fun restoredDisconnectedFolderIsNotResumedByCoverResumer() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        // The folder book still lacks a cover on the source device, so the folder would need covers if it were connected.
        a.db.libraryDao().insert(book("b4", format = "EPUB"))
        a.db.sourceDao().insert(dev.kent.windbook.core.data.db.BookSourceEntity("s4", "b4", "EXTERNAL", uri = "content://scan.test/document/b4",
            authority = "scan.test", documentId = "b4-doc", size = 1, mtime = 1))
        a.db.folderDao().upsertMembership(dev.kent.windbook.core.data.db.FolderMembershipEntity("f1", "s4", "b4.epub", "root-doc", "run-1", true))
        val bytes = a.backupBytes(includeBooks = false)
        val b = device("b", backgroundScope)

        assertTrue(real { b.repo.restore(b.ready(bytes)) } is RestoreResult.Restored)

        val restored: FolderEntity = b.db.folderDao().find("f1")!!
        assertNotNull(restored.disconnectedAt)
        assertTrue(b.folders.foldersNeedingCovers().isEmpty())
        real { CoverResumer(b.folders, b.scans).resume() }
        assertNull(b.scans.activeRunId())
        val runs = b.db.useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM scan_runs") { s -> s.step(); s.getInt(0) } }
        assertEquals(0, runs)
    }

    @Test fun localPreferenceWinsAndAbsentKeysAreFilled() = runTest {
        val b = device("b", backgroundScope)
        b.store.edit {
            it[stringPreferencesKey("pronunciation_accent")] = "AMERICAN"
            it[booleanPreferencesKey("tap_hint_seen")] = false
        }
        b.prefs.markRestored("earlier-archive")
        val snapshot = SnapshotCapture(b.db, b.store).capture("incoming", "0.1.18", "vi", 1).copy(
            preferences = listOf(
                PreferenceEntry("pronunciation_accent", PreferenceType.STRING, "BRITISH"),
                PreferenceEntry("tap_hint_seen", PreferenceType.BOOLEAN, "true"),
                PreferenceEntry("sort", PreferenceType.STRING, "TITLE"),
                PreferenceEntry("speaking_target_half_bands", PreferenceType.INT, "13"),
                PreferenceEntry("future_long", PreferenceType.LONG, "1234567890123"),
                PreferenceEntry("scan_extensions", PreferenceType.STRING_SET, """["PDF","EPUB"]"""),
                // A device-local ledger must never travel with an archive.
                PreferenceEntry("restored_archives", PreferenceType.STRING_SET, """["foreign-archive"]"""),
                PreferenceEntry("reader_brightness_follow_phone", PreferenceType.BOOLEAN, "false"),
                PreferenceEntry("reader_brightness_level", PreferenceType.INT, "0"),
            ),
            tables = BackupTables.DURABLE.associate { it.name to emptyList() },
        )
        val out = ByteArrayOutputStream()
        BackupArchive().write(out, snapshot, emptyMap(), emptyMap())

        assertTrue(real { b.repo.restore(b.ready(out.toByteArray())) } is RestoreResult.Restored)

        val prefs = b.store.data.first()
        assertEquals("AMERICAN", prefs[stringPreferencesKey("pronunciation_accent")])
        assertEquals(false, prefs[booleanPreferencesKey("tap_hint_seen")])
        assertEquals("TITLE", prefs[stringPreferencesKey("sort")])
        assertEquals(13, prefs[intPreferencesKey("speaking_target_half_bands")])
        assertEquals(1234567890123L, prefs[longPreferencesKey("future_long")])
        assertEquals(setOf("PDF", "EPUB"), prefs[stringSetPreferencesKey("scan_extensions")])
        assertEquals(setOf("earlier-archive", "incoming"), b.prefs.restoredArchives.first())
        assertEquals("a foreign dark screen is not restored", dev.kent.windbook.core.model.ReaderBrightness(), b.prefs.brightness.first())
    }

    @Test fun invalidAnnotationAnchorRejectsArchiveBeforeMutation() = runTest {
        val a = device("a", backgroundScope)
        populate(a)
        a.db.annotationDao().upsert(AnnotationEntity("bad", "b1", "sha", """{"version":1,"page":-3}""", "q", "GOLD", null, 1, 1))
        val bytes = a.backupBytes(includeBooks = true)
        val b = device("b", backgroundScope)
        b.store.edit { it[stringPreferencesKey("pronunciation_accent")] = "AMERICAN" }
        val counts = b.counts()
        val prefsBefore = b.store.data.first()

        val result = real { b.repo.restore(b.ready(bytes)) }

        assertTrue("$result", result is RestoreResult.Failed)
        assertEquals(counts, b.counts())
        assertTrue(b.libraryFiles().isEmpty())
        assertEquals(prefsBefore, b.store.data.first())
    }

    @Test fun unknownColumnRejectsArchiveBeforeMutation() = runTest {
        val b = device("b", backgroundScope)
        val tables = BackupTables.DURABLE.associate { it.name to emptyList<Row>() } + ("books" to listOf(
            mapOf("id" to CellValue.Text("x"), "title" to CellValue.Text("t"), "format" to CellValue.Text("EPUB"),
                "file_size" to CellValue.Integer(1), "status" to CellValue.Text("TO_READ"), "added_at" to CellValue.Integer(1),
                "updated_at" to CellValue.Integer(1), "evil\"); DROP TABLE books; --" to CellValue.Text("x")),
        ))
        val snapshot = SnapshotCapture(b.db, b.store).capture("bad-columns", "0.1.18", null, 1).copy(tables = tables)
        val out = ByteArrayOutputStream()
        BackupArchive().write(out, snapshot, emptyMap(), emptyMap())
        val counts = b.counts()

        val result = real { b.repo.restore(b.ready(out.toByteArray())) }

        assertTrue("$result", result is RestoreResult.Failed)
        assertEquals(counts, b.counts())
        assertTrue(b.prefs.restoredArchives.first().isEmpty())
    }

    @Test fun preexistingFileNameCollisionGetsDerivedName() = runTest {
        val a = device("a", backgroundScope)
        val (bookBytes, coverBytes) = populate(a)
        val bytes = a.backupBytes(includeBooks = true)
        val b = device("b", backgroundScope)
        val orphanBook = b.bookFile("b1", "orphan book".toByteArray())
        val orphanCover = b.coverFile("b1.webp", "orphan cover".toByteArray())

        assertTrue(real { b.repo.restore(b.ready(bytes)) } is RestoreResult.Restored)

        val restored = b.db.libraryDao().findById("b1")!!
        assertNotEquals(orphanBook.absolutePath, restored.filePath)
        assertNotEquals(orphanCover.absolutePath, restored.coverPath)
        val restoredBook = File(requireNotNull(restored.filePath))
        val restoredCover = File(requireNotNull(restored.coverPath))
        assertEquals(b.files.booksDir.absolutePath, restoredBook.parentFile!!.absolutePath)
        assertEquals(b.files.coversDir.absolutePath, restoredCover.parentFile!!.absolutePath)
        assertTrue(restoredBook.name.matches(Regex("r[0-9a-f]{24}\\.epub")))
        assertArrayEquals(bookBytes, restoredBook.readBytes())
        assertArrayEquals(coverBytes, restoredCover.readBytes())
        assertEquals("orphan book", orphanBook.readText())
        assertEquals("orphan cover", orphanCover.readText())
        val owned = b.rows("book_sources").single { text(it, "kind") == "OWNED" }
        assertEquals(restored.filePath, text(owned, "local_path"))
    }
}
