package dev.kent.windbook.learning.reading

import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.data.reading.ImportOutcome
import dev.kent.windbook.core.data.reading.ReadingTestsDatabase
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.model.reading.builtInNumber
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The file of tests that is really shipped. */
@RunWith(RobolectricTestRunner::class)
class BuiltInTestsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun theShippedTestsAreCompleteAndAccepted() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val db = ReadingTestsDatabase.open(context, File(tmp.root, "r.db").path, AndroidSQLiteDriver())
        try {
            val repository = ReadingTestsRepository(db) { 0 }
            val outcome = context.assets.open("learn/reading-tests.json").use { repository.import(it) }
            val tests = repository.tests.first().sortedBy { it.builtInNumber }
            assertTrue("${tests.size} tests", tests.size >= 6)
            assertEquals(ImportOutcome.Added(tests.size, 0, 0), outcome)
            assertEquals(List(tests.size) { "updraft-${it + 1}" }, tests.map { it.id })
            for (test in tests) {
                assertEquals(test.id, 3, test.passages.size)
                assertEquals(test.id, 40, test.questions.size)
                for (passage in test.passages) {
                    assertNotNull("${passage.id}: ${passage.source}", topicRes(passage.source))
                    assertEquals(passage.id, 21, passage.notes.size)
                }
                assertTrue(test.id, test.questions.all { it.explainEn.isNotBlank() && it.explainVi.isNotBlank() })
            }
        } finally {
            db.close()
        }
    }
}
