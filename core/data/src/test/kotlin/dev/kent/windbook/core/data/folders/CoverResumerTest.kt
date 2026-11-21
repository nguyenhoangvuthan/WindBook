package dev.kent.windbook.core.data.folders

import android.content.Context
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.room3.useReaderConnection
import dev.kent.windbook.core.data.db.*
import dev.kent.windbook.core.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CoverResumerTest {
    private lateinit var db: WindBookDatabase
    private lateinit var repo: FolderRepository
    private val failing = mutableSetOf<String>()
    private val access = TreeAccess { uri, _ ->
        val name = uri.substringAfterLast('/')
        if (name in failing) flow { throw SecurityException("Grant revoked") }
        else flowOf(TreeDocument(DocumentKey("resume.test", "$name-doc"), "$uri/document/$name-doc", "$name.epub", false, 10, 10))
    }
    @Before fun setup() {
        db = WindBookDatabase.inMemory(ApplicationProvider.getApplicationContext<Context>(), AndroidSQLiteDriver())
        repo = FolderRepository(db, { emptySet() }, {}, { _, _ -> error("No picker acquisition expected") }) { 99 }
    }
    @After fun close() = db.close()

    /** A folder whose previous scan was interrupted, so it needs a resume. */
    private suspend fun needy(name: String): String {
        val id = repo.save("content://resume.test/tree/$name", name, ScanOptions())
        db.folderDao().upsertRun(ScanRunEntity("old-$name", id, "{}", "INTERRUPTED", startedAt = 1))
        return id
    }
    private suspend fun runs(folder: String): List<String> = db.useReaderConnection { connection ->
        connection.usePrepared("SELECT state FROM scan_runs WHERE folder_id = ? ORDER BY rowid") { s ->
            s.bindText(1, folder); buildList { while (s.step()) add(s.getText(0)) }
        }
    }
    private suspend fun <T> real(block: suspend () -> T) = withContext(Dispatchers.Default) { withTimeout(10_000) { block() } }

    @Test fun resumesEachNeedyFolderInTurn() = runTest {
        val a = needy("a"); val b = needy("b")
        val order = mutableListOf<String>()
        lateinit var c: FolderScanCoordinator
        c = FolderScanCoordinator(repo, FolderScanner(access), backgroundScope, FolderBookEnricher { run ->
            val folder = db.folderDao().run(run)!!.folderId
            if (folder == b) assertNotEquals("RUNNING", runs(a).last())
            order.add(folder)
        })
        real { CoverResumer(repo, c).resume() }
        assertEquals(listOf(a, b), order)
        assertEquals(listOf("INTERRUPTED", "COMPLETE"), runs(a))
        assertEquals(listOf("INTERRUPTED", "COMPLETE"), runs(b))
    }

    @Test fun doesNothingWhileAScanIsRunning() = runTest {
        val a = needy("a"); val b = needy("b")
        val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val c = FolderScanCoordinator(repo, FolderScanner(access), backgroundScope, FolderBookEnricher { entered.complete(Unit); release.await() })
        c.start(a)
        real { entered.await() }
        real { CoverResumer(repo, c).resume() }
        assertEquals(listOf("INTERRUPTED"), runs(b))
        release.complete(Unit)
    }

    @Test fun manualScanStopsTheResumeQueue() = runTest {
        val a = needy("a"); val b = needy("b")
        val entered = CompletableDeferred<Unit>()
        val c = FolderScanCoordinator(repo, FolderScanner(access), backgroundScope, FolderBookEnricher { run ->
            if (db.folderDao().run(run)!!.folderId == a) { entered.complete(Unit); awaitCancellation() }
        })
        val resuming = async(Dispatchers.Default) { CoverResumer(repo, c).resume() }
        real { entered.await() }
        val manual = c.start(b)
        real { resuming.await() }
        real { c.observe(b).first { it.runId == manual && it.state != "RUNNING" } }
        assertEquals(listOf("INTERRUPTED", "INTERRUPTED"), runs(a))
        assertEquals(listOf("INTERRUPTED", "COMPLETE"), runs(b))
    }

    @Test fun failingFolderDoesNotBlockTheNext() = runTest {
        val a = needy("a"); val b = needy("b")
        failing += "a"
        val c = FolderScanCoordinator(repo, FolderScanner(access), backgroundScope)
        real { CoverResumer(repo, c).resume() }
        assertEquals("INCOMPLETE", runs(a).last())
        assertEquals(listOf("INTERRUPTED", "COMPLETE"), runs(b))
    }

    @Test fun secondCallWhileResumingReturnsImmediately() = runTest {
        val a = needy("a")
        val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val c = FolderScanCoordinator(repo, FolderScanner(access), backgroundScope, FolderBookEnricher { entered.complete(Unit); release.await() })
        val resumer = CoverResumer(repo, c)
        val first = async(Dispatchers.Default) { resumer.resume() }
        real { entered.await() }
        real { resumer.resume() }
        assertEquals(listOf("INTERRUPTED", "RUNNING"), runs(a))
        release.complete(Unit)
        real { first.await() }
        assertEquals(listOf("INTERRUPTED", "COMPLETE"), runs(a))
    }

    @Test fun folderIsResumedAtMostOncePerProcess() = runTest {
        // The no-op enricher never adds a cover, so the folder stays "needy" after its scan, like an unreadable book.
        val a = needy("a")
        val c = FolderScanCoordinator(repo, FolderScanner(access), backgroundScope)
        val resumer = CoverResumer(repo, c)
        real { resumer.resume() }
        assertEquals(listOf(a), repo.foldersNeedingCovers())
        real { resumer.resume() }
        assertEquals(listOf("INTERRUPTED", "COMPLETE"), runs(a))
    }

    @Test fun startIfIdleNeverInterruptsARunningScan() = runTest {
        val a = needy("a"); val b = needy("b")
        val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val c = FolderScanCoordinator(repo, FolderScanner(access), backgroundScope, FolderBookEnricher { entered.complete(Unit); release.await() })
        val manual = c.start(a)
        real { entered.await() }
        assertNull(c.startIfIdle(b))
        assertEquals(manual, c.activeRunId())
        assertEquals(listOf("INTERRUPTED"), runs(b))
        release.complete(Unit)
        real { c.join(manual) }
        assertNotNull(c.startIfIdle(b))
    }
}
