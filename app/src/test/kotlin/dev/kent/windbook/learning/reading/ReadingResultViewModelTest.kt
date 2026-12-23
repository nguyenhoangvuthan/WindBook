package dev.kent.windbook.learning.reading

import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.data.reading.ReadingTestJson
import dev.kent.windbook.core.data.reading.ReadingTestsDatabase
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.Score
import dev.kent.windbook.testing.MainDispatcherRule
import dev.kent.windbook.testing.TestReading
import java.io.File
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
class ReadingResultViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var db: ReadingTestsDatabase
    private lateinit var repo: ReadingTestsRepository
    private var now = 1_000L

    @Before fun setUp() {
        db = ReadingTestsDatabase.open(ApplicationProvider.getApplicationContext(), File(tmp.root, "r.db").path, AndroidSQLiteDriver())
        repo = ReadingTestsRepository(db) { now }
    }
    @After fun close() = db.close()

    private suspend fun attempt(scope: Scope, vararg answers: Pair<String, String>): String {
        val id = repo.start("reading-a", scope)!!
        now += 1_000
        for ((question, answer) in answers) repo.answer(id, question, answer)
        repo.submit(id)
        return id
    }

    @Test fun aWrongKeyChangesThisAndEarlierScores() = runTest {
        repo.import(ReadingTestJson.encodeFile(listOf(TestReading.test)).byteInputStream())
        val other = attempt(Scope.OnePassage("lamp"))
        val earlier = attempt(Scope.Full, "h1" to "FALSE", "h2" to "B")
        val id = attempt(Scope.Full, "h1" to "FALSE")
        val open = repo.start("reading-a", Scope.Full)
        val vm = ReadingResultViewModel(id, repo)
        val first = vm.state.first { it != null }!!
        assertEquals(id, first.attempt.id)
        assertEquals(listOf(earlier to Score(2, 5)), first.earlier.map { it.first.id to it.second })
        vm.setExcluded("h2", true)
        val second = vm.state.first { it!!.excluded.isNotEmpty() }!!
        assertEquals(setOf("h2"), second.excluded)
        assertEquals(Score(1, 4), second.earlier.single().second)
        assertEquals(true, other != open)
    }
}
