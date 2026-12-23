package dev.kent.windbook.learning.reading

import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.data.reading.ReadingTestJson
import dev.kent.windbook.core.data.reading.ReadingTestsDatabase
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.model.reading.FULL_TEST_MILLIS
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.testing.MainDispatcherRule
import dev.kent.windbook.testing.TestReading
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReadingAttemptViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var db: ReadingTestsDatabase
    private lateinit var repo: ReadingTestsRepository
    private val clock = object : ReadingClock {
        var wall = 1_000_000_000L
        var running = 50_000L
        override fun now() = wall
        override fun elapsed() = running
        fun pass(millis: Long) { wall += millis; running += millis }
    }

    @Before fun setUp() = runTest {
        db = ReadingTestsDatabase.open(ApplicationProvider.getApplicationContext(), File(tmp.root, "r.db").path, AndroidSQLiteDriver())
        repo = ReadingTestsRepository(db, clock::now)
        repo.import(ReadingTestJson.encodeFile(listOf(TestReading.test)).byteInputStream())
    }
    @After fun close() = db.close()

    private suspend fun open(id: String) =
        ReadingAttemptViewModel(id, repo, clock, CoroutineScope(SupervisorJob() + Dispatchers.IO)).also { vm -> vm.state.first { it !is ReadingAttemptState.Loading } }
    private fun ReadingAttemptViewModel.millis() = (state.value as ReadingAttemptState.Open).millis

    @Test fun answersAreSavedInTheOrderGiven() = runTest {
        val id = repo.start("reading-a", Scope.OnePassage("harbour"))!!
        val vm = open(id)
        for (typed in listOf("k", "ke", "kee", "keeper's hut")) vm.answer("h3", typed)
        vm.answer("h1", "TRUE")
        vm.answer("h1", "FALSE")
        assertEquals("FALSE", (vm.state.value as ReadingAttemptState.Open).answers["h1"])
        val saved = repo.attempt(id).first { it!!.answers["h1"] == "FALSE" }!!
        assertEquals(mapOf("h3" to "keeper's hut", "h1" to "FALSE"), saved.answers)
        assertEquals(saved.answers, (open(id).state.value as ReadingAttemptState.Open).answers)
    }

    @Test fun aFullTestCountsDownAndSubmitsItselfAtZero() = runTest {
        val id = repo.start("reading-a", Scope.Full)!!
        clock.pass(60_000)
        val vm = open(id)
        assertEquals(FULL_TEST_MILLIS - 60_000, vm.millis())
        vm.answer("h1", "FALSE")
        clock.pass(1_000)
        vm.tick()
        assertEquals(FULL_TEST_MILLIS - 61_000, vm.millis())
        repo.attempt(id).first { it!!.answers.isNotEmpty() }
        clock.pass(FULL_TEST_MILLIS)
        vm.tick()
        vm.state.first { it is ReadingAttemptState.Finished }
        val attempt = repo.attempt(id).first()!!
        assertEquals(FULL_TEST_MILLIS, attempt.timeUsed)
        assertEquals(mapOf("h1" to "FALSE"), attempt.answers)
    }

    @Test fun movingTheClockBackDoesNotStopTheTest() = runTest {
        val vm = open(repo.start("reading-a", Scope.Full)!!)
        clock.wall -= 86_400_000
        clock.running += 600_000
        vm.tick()
        assertEquals(FULL_TEST_MILLIS - 600_000, vm.millis())
        clock.running += FULL_TEST_MILLIS
        vm.tick()
        vm.state.first { it is ReadingAttemptState.Finished }
    }

    @Test fun anAttemptWhoseHourPassedOpensItsResult() = runTest {
        val id = repo.start("reading-a", Scope.Full)!!
        clock.pass(FULL_TEST_MILLIS + 5)
        assertEquals(ReadingAttemptState.Finished, open(id).state.value)
    }

    @Test fun anExerciseCountsOnlyTheTimeItIsOnScreen() = runTest {
        val id = repo.start("reading-a", Scope.OnePassage("lamp"))!!
        val vm = open(id)
        clock.pass(5_000)
        vm.onShown()
        clock.pass(3_000)
        vm.tick()
        assertEquals(3_000L, vm.millis())
        clock.pass(500)
        vm.onHidden()
        clock.pass(86_400_000)
        vm.onShown()
        clock.pass(1_000)
        vm.onHidden()
        assertEquals(4_500L, repo.attempt(id).first { it!!.usedMillis == 4_500L }!!.usedMillis)
        assertNull(repo.attempt(id).first()!!.submittedAt)
        assertEquals(4_500L, open(id).millis())
    }

    @Test fun submittingSavesTheLastAnswerFirst() = runTest {
        val id = repo.start("reading-a", Scope.OnePassage("harbour"))!!
        val vm = open(id)
        vm.answer("h2", "B")
        vm.submit()
        vm.submit()
        vm.state.first { it is ReadingAttemptState.Finished }
        val attempt = repo.attempt(id).first()!!
        assertEquals(mapOf("h2" to "B"), attempt.answers)
        assertFalse(attempt.submittedAt == null)
    }

    @Test fun aDiscardedAttemptIsGone() = runTest {
        assertEquals(ReadingAttemptState.Missing, open("nothing").state.value)
    }
}
