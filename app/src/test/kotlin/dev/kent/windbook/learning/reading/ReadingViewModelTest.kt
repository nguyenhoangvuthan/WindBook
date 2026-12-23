package dev.kent.windbook.learning.reading

import android.net.Uri
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import dev.kent.windbook.core.data.reading.ImportOutcome
import dev.kent.windbook.core.data.reading.ReadingTestJson
import dev.kent.windbook.core.data.reading.ReadingTestsDatabase
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.data.reading.Reason
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.Score
import dev.kent.windbook.testing.MainDispatcherRule
import dev.kent.windbook.testing.TestReading
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReadingViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var db: ReadingTestsDatabase
    private lateinit var repo: ReadingTestsRepository
    private var now = 0L
    private val uri = Uri.parse("content://test/file")

    @Before fun setUp() {
        db = ReadingTestsDatabase.open(ApplicationProvider.getApplicationContext(), File(tmp.root, "r.db").path, AndroidSQLiteDriver())
        repo = ReadingTestsRepository(db) { now }
    }
    @After fun close() = db.close()

    private fun viewModel(file: TestFileOpener = TestFileOpener { ReadingTestJson.encodeFile(listOf(TestReading.test)).byteInputStream() }) =
        ReadingViewModel(repo, file)

    @Test fun importingReportsTheOutcomeAndShowsTheTest() = runTest {
        val vm = viewModel()
        vm.import(uri)
        assertEquals(ImportOutcome.Added(1, 0, 0), vm.outcome.first { it != null })
        assertEquals(listOf(TestReading.test), vm.state.first { !it.tests.isNullOrEmpty() }.tests)
        vm.dismissOutcome()
        assertEquals(null, vm.outcome.value)
    }

    @Test fun aFileThatCannotBeOpenedIsReported() = runTest {
        val vm = viewModel { throw FileNotFoundException("gone") }
        vm.import(uri)
        assertEquals(ImportOutcome.Rejected(Reason.DAMAGED), vm.outcome.first { it != null })
    }

    @Test fun startingOpensTheAttempt() = runTest {
        val vm = viewModel()
        vm.import(uri)
        vm.outcome.first { it != null }
        vm.opened.test {
            vm.start("reading-a", Scope.Full)
            val opened = awaitItem()
            assertEquals(repo.attempts.first().single().id, opened)
        }
    }

    @Test fun anAttemptWhoseHourPassedMovesToTheResults() = runTest {
        val vm = viewModel()
        vm.import(uri)
        vm.outcome.first { it != null }
        val id = repo.start("reading-a", Scope.Full)!!
        repo.answer(id, "h1", "FALSE")
        repo.answer(id, "h2", "A")
        repo.setExcluded(TestReading.test, "h2", true)
        assertEquals(id, vm.state.first { it.unfinished.isNotEmpty() }.unfinished.single().id)
        now = 3_600_001
        vm.refresh()
        val state = vm.state.first { it.finished.isNotEmpty() }
        assertEquals(emptyList<Any>(), state.unfinished)
        assertEquals(Score(1, 4), state.finished.single().second)
    }
}
