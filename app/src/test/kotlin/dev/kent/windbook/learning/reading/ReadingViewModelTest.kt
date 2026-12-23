package dev.kent.windbook.learning.reading

import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import dev.kent.windbook.core.data.reading.ReadingTestJson
import dev.kent.windbook.core.data.reading.ReadingTestsDatabase
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.model.reading.ReadingTest
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.Score
import dev.kent.windbook.testing.MainDispatcherRule
import dev.kent.windbook.testing.TestReading
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    private val builtIn = TestReading.test.copy(id = "updraft-1")

    @Before fun setUp() {
        db = ReadingTestsDatabase.open(ApplicationProvider.getApplicationContext(), File(tmp.root, "r.db").path, AndroidSQLiteDriver())
        repo = ReadingTestsRepository(db) { now }
    }
    @After fun close() = db.close()

    private fun file(vararg tests: ReadingTest) = ReadingTestJson.encodeFile(tests.toList()).byteInputStream()
    private fun viewModel(vararg tests: ReadingTest) = ReadingViewModel(repo) { file(*tests) }
    private suspend fun ReadingViewModel.loaded() = state.first { !it.tests.isNullOrEmpty() }

    @Test fun theBuiltInTestsAppearByThemselves() = runTest {
        val second = builtIn.copy(id = "updraft-2")
        val vm = viewModel(builtIn, second)
        assertEquals(listOf(builtIn, second), vm.state.mapNotNull { it.tests }.first().sortedBy { it.id })
    }

    @Test fun openingAgainAddsNothing() = runTest {
        viewModel(builtIn).loaded()
        assertEquals(listOf(builtIn), viewModel(builtIn).loaded().tests)
    }

    @Test fun earlierImportedTestsStay() = runTest {
        repo.import(file(TestReading.test))
        repo.submit(repo.start("reading-a", Scope.Full)!!)
        val state = viewModel(builtIn).state.first { it.tests?.size == 2 && it.finished.isNotEmpty() }
        assertEquals(setOf("reading-a", "updraft-1"), state.tests!!.mapTo(HashSet()) { it.id })
        assertEquals("reading-a", state.finished.single().first.test.id)
    }

    @Test fun aCorrectedTestDoesNotChangeAnUnfinishedAttempt() = runTest {
        repo.import(file(builtIn))
        repo.start("updraft-1", Scope.OnePassage("harbour"))
        val corrected = builtIn.copy(revision = 2, title = "Corrected")
        val state = viewModel(corrected).state.first { it.tests?.single()?.revision == 2 && it.unfinished.isNotEmpty() }
        assertEquals(builtIn, state.unfinished.single().test)
        assertEquals(listOf(corrected), state.tests)
    }

    @Test fun aFailureKeepsStoredTests() = runTest {
        val broken = BuiltInTests { throw IOException("no space") }
        val empty = ReadingViewModel(repo, broken).state.first { it.tests != null }
        assertEquals(emptyList<Any>(), empty.tests)
        assertTrue(empty.unavailable)
        repo.import(file(TestReading.test))
        val stored = ReadingViewModel(repo, broken).loaded()
        assertEquals(listOf(TestReading.test), stored.tests)
        assertFalse(stored.unavailable)
    }

    @Test fun aFailedLoadIsTriedAgainOnTheNextVisit() = runTest {
        var full = true
        val vm = ReadingViewModel(repo) { if (full) throw IOException("no space") else file(builtIn) }
        assertTrue(vm.state.first { it.tests != null }.unavailable)
        full = false
        vm.refresh()
        val state = vm.loaded()
        assertEquals(listOf(builtIn), state.tests)
        assertFalse(state.unavailable)
    }

    @Test fun aDatabaseThatCannotBeOpenedShowsTheMessageAndRecovers() = runTest {
        val folder = File(tmp.root, "blocked").apply { writeText("a file where the folder should be") }
        val blocked = ReadingTestsDatabase.open(ApplicationProvider.getApplicationContext(), File(folder, "r.db").path, AndroidSQLiteDriver())
        try {
            val vm = ReadingViewModel(ReadingTestsRepository(blocked) { now }) { file(builtIn) }
            vm.refresh()
            assertTrue(vm.state.first { it.tests != null }.unavailable)
            folder.delete()
            folder.mkdir()
            vm.refresh()
            assertEquals(listOf(builtIn), vm.loaded().tests)
        } finally {
            blocked.close()
        }
    }

    @Test fun aDamagedAssetCountsAsUnavailable() = runTest {
        assertTrue(ReadingViewModel(repo) { "{".byteInputStream() }.state.first { it.tests != null }.unavailable)
    }

    @Test fun startingOpensTheAttempt() = runTest {
        val vm = viewModel(builtIn)
        vm.loaded()
        vm.opened.test {
            vm.start("updraft-1", Scope.Full)
            val opened = awaitItem()
            assertEquals(repo.attempts.first().single().id, opened)
        }
    }

    @Test fun anAttemptWhoseHourPassedMovesToTheResults() = runTest {
        val vm = viewModel(builtIn)
        vm.loaded()
        val id = repo.start("updraft-1", Scope.Full)!!
        repo.answer(id, "h1", "FALSE")
        repo.answer(id, "h2", "A")
        repo.setExcluded(builtIn, "h2", true)
        assertEquals(id, vm.state.first { it.unfinished.isNotEmpty() }.unfinished.single().id)
        now = 3_600_001
        vm.refresh()
        val state = vm.state.first { it.finished.isNotEmpty() }
        assertEquals(emptyList<Any>(), state.unfinished)
        assertEquals(Score(1, 4), state.finished.single().second)
    }
}
