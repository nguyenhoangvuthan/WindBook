package dev.kent.windbook.core.data.reading

import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.model.reading.FULL_TEST_MILLIS
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.core.model.reading.ReadingTest
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.testing.TestReading
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
class ReadingTestsRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var file: File
    private lateinit var db: ReadingTestsDatabase
    private lateinit var repo: ReadingTestsRepository
    private var now = 1_000_000L
    private val test = TestReading.test

    private fun open() {
        db = ReadingTestsDatabase.open(ApplicationProvider.getApplicationContext(), file.path, AndroidSQLiteDriver())
        repo = ReadingTestsRepository(db) { now }
    }

    @Before fun setUp() { file = File(tmp.root, "reading.db"); open() }
    @After fun close() = db.close()

    private fun pack(vararg tests: ReadingTest) = ReadingTestJson.encodeFile(tests.toList())
    private suspend fun import(text: String) = repo.import(text.byteInputStream())
    private fun rejected(reason: Reason) = ImportOutcome.Rejected(reason)

    @Test fun aFileIsStoredExactlyAsWritten() = runTest {
        assertEquals(ImportOutcome.Added(1, 0, 0), import(pack(test)))
        assertEquals(listOf(test), repo.tests.first())
    }

    @Test fun theFormatWrittenByTheComputerIsRead() = runTest {
        val written = """{"format": 1, "tests": [{"id": "t", "revision": 2, "title": "T", "passages": [{"id": "p", "title": "P", "source": "S",
            "paragraphs": ["The keeper’s hut stood empty."], "questions": [{"id": "q", "type": "COMPLETION", "prompt": "The ____ was empty.",
            "options": [], "answers": ["hut"], "evidence": "The keeper's hut stood empty.", "explain": {"en": "E", "vi": "V"}}],
            "notes": [{"kind": "WORD", "text": "hut", "meaning_vi": "lều", "sentence": "The hut."}]}]}]}"""
        assertEquals(ImportOutcome.Added(1, 0, 0), import("\uFEFF$written"))
        val question = repo.tests.first().single().questions.single()
        assertEquals("E" to "V", question.explainEn to question.explainVi)
        assertEquals("lều", repo.tests.first().single().passages.single().notes.single().meaningVi)
    }

    @Test fun onlyAHigherRevisionReplacesATest() = runTest {
        import(pack(test.copy(revision = 2)))
        assertEquals(ImportOutcome.Added(0, 0, 1), import(pack(test.copy(revision = 2, title = "Same"))))
        assertEquals(ImportOutcome.Added(0, 0, 1), import(pack(test.copy(revision = 1, title = "Older"))))
        assertEquals("Reading test A", repo.tests.first().single().title)
        assertEquals(ImportOutcome.Added(1, 1, 0), import(pack(test.copy(revision = 3, title = "Newer"), test.copy(id = "b"))))
        assertEquals(setOf("Newer", "Reading test A"), repo.tests.first().map { it.title }.toSet())
    }

    @Test fun anUnusableFileChangesNothingAndSaysWhy() = runTest {
        val whole = pack(test)
        assertEquals(rejected(Reason.NOT_A_TEST_FILE), import("just some text"))
        assertEquals(rejected(Reason.NOT_A_TEST_FILE), import(""))
        assertEquals(rejected(Reason.NOT_A_TEST_FILE), import("""{"name": "something else"}"""))
        assertEquals(rejected(Reason.NOT_A_TEST_FILE), repo.import(byteArrayOf(0x50, 0x4B, 3, 4, -1, -2).inputStream()))
        assertEquals(rejected(Reason.NEWER_FORMAT), import(JSONObject(whole).put("format", 2).toString()))
        assertEquals(rejected(Reason.DAMAGED), import(whole.dropLast(200)))
        assertEquals(rejected(Reason.DAMAGED), import("""{"format": 1, "tests": []}"""))
        assertEquals(rejected(Reason.DAMAGED), import("""{"format": 1, "tests": """ + "[".repeat(200_000)))
        assertEquals(rejected(Reason.DAMAGED), import(pack(test, test)))
        assertEquals(rejected(Reason.DAMAGED), import(whole.replace("\"CHOICE\"", "\"ESSAY\"")))
        val broken = test.copy(id = "broken", passages = listOf(TestReading.lamp, TestReading.lamp))
        assertEquals(rejected(Reason.DAMAGED), import(pack(test, broken)))
        assertEquals(rejected(Reason.DAMAGED), repo.import(object : InputStream() {
            override fun read(): Int = throw IOException("revoked")
        }))
        assertEquals(emptyList<ReadingTest>(), repo.tests.first())
    }

    @Test fun anEndlessFileIsRefusedWithoutReadingItAll() = runTest {
        var served = 0L
        val endless = object : InputStream() {
            override fun read(): Int { served++; return ' '.code }
            override fun read(b: ByteArray, off: Int, len: Int): Int { served += len; b.fill(32, off, off + len); return len }
        }
        assertEquals(rejected(Reason.TOO_LARGE), repo.import(endless))
        assertTrue(served < 25_000_000)
    }

    @Test fun answersSurviveReopeningTheApp() = runTest {
        import(pack(test))
        val id = repo.start(test.id, Scope.OnePassage("harbour"))!!
        repo.answer(id, "h1", "FALSE")
        repo.answer(id, "h2", "A")
        repo.answer(id, "h2", "B")
        repo.answer(id, "h3", "hut")
        repo.answer(id, "h3", " ")
        repo.addTime(id, 1_500)
        repo.addTime(id, 500)
        db.close()
        open()
        val attempt = repo.attempts.first().single()
        assertEquals(mapOf("h1" to "FALSE", "h2" to "B"), attempt.answers)
        assertEquals(Scope.OnePassage("harbour"), attempt.scope)
        assertEquals(2_000L, attempt.usedMillis)
        assertNull(attempt.submittedAt)
        assertEquals(attempt, repo.attempt(id).first())
    }

    @Test fun anAttemptKeepsTheTestItStartedWith() = runTest {
        import(pack(test))
        val id = repo.start(test.id, Scope.Full)!!
        val corrected = test.copy(revision = 2, passages = listOf(TestReading.harbour.copy(
            questions = TestReading.harbour.questions.map { if (it.id == "h2") it.copy(answers = listOf("C")) else it }), TestReading.lamp))
        assertEquals(ImportOutcome.Added(0, 1, 0), import(pack(corrected)))
        assertEquals(test, repo.attempts.first().single().test)
        repo.answer(id, "h2", "B")
        repo.submit(id)
        repo.deleteTest(test.id)
        assertEquals(emptyList<ReadingTest>(), repo.tests.first())
        assertEquals(test, repo.attempts.first().single().test)
        assertEquals("B", repo.attempts.first().single().answers["h2"])
    }

    @Test fun startingTwiceResumesTheUnfinishedAttempt() = runTest {
        import(pack(test))
        val id = repo.start(test.id, Scope.Full)
        assertEquals(id, repo.start(test.id, Scope.Full))
        assertNotEquals(id, repo.start(test.id, Scope.OneType(QuestionType.TFNG)))
        repo.submit(id!!)
        assertNotEquals(id, repo.start(test.id, Scope.Full))
        assertNull(repo.start("gone", Scope.Full))
        assertNull(repo.start(test.id, Scope.OnePassage("gone")))
    }

    @Test fun submittingTwiceKeepsTheFirstTimeAndClosesTheAnswers() = runTest {
        import(pack(test))
        val id = repo.start(test.id, Scope.Full)!!
        now += 60_000
        repo.submit(id)
        now += 60_000
        repo.submit(id)
        repo.answer(id, "h1", "TRUE")
        repo.addTime(id, 10)
        val attempt = repo.attempts.first().single()
        assertEquals(1_060_000L, attempt.submittedAt)
        assertEquals(emptyMap<String, String>(), attempt.answers)
        assertEquals(0L, attempt.usedMillis)
    }

    @Test fun aFullTestEndsAfterItsHourEvenWhenTheAppWasClosed() = runTest {
        import(pack(test))
        val full = repo.start(test.id, Scope.Full)!!
        val exercise = repo.start(test.id, Scope.OnePassage("lamp"))!!
        repo.answer(full, "h1", "FALSE")
        now += FULL_TEST_MILLIS - 1
        repo.submitExpired()
        assertNull(repo.attempt(full).first()!!.submittedAt)
        now += 86_400_000
        repo.answer(full, "h2", "B")
        repo.submitExpired()
        val attempt = repo.attempt(full).first()!!
        assertEquals(1_000_000L + FULL_TEST_MILLIS, attempt.submittedAt)
        assertEquals(mapOf("h1" to "FALSE"), attempt.answers)
        assertNull(repo.attempt(exercise).first()!!.submittedAt)
        assertNotEquals(full, repo.start(test.id, Scope.Full))
    }

    @Test fun startingAfterTheHourBeginsANewAttempt() = runTest {
        import(pack(test))
        val old = repo.start(test.id, Scope.Full)!!
        now += FULL_TEST_MILLIS
        assertNotEquals(old, repo.start(test.id, Scope.Full))
        assertEquals(now, repo.attempt(old).first()!!.submittedAt)
    }

    @Test fun discardingRemovesTheAttempt() = runTest {
        import(pack(test))
        val id = repo.start(test.id, Scope.Full)!!
        repo.answer(id, "h1", "TRUE")
        repo.discard(id)
        assertEquals(emptyList<Any>(), repo.attempts.first())
        assertNull(repo.attempt(id).first())
    }

    @Test fun aRejectedKeyBelongsToOneRevision() = runTest {
        repo.setExcluded(test, "h1", true)
        repo.setExcluded(test, "h1", true)
        repo.setExcluded(test, "h2", true)
        repo.setExcluded(test, "h2", false)
        assertEquals(setOf("h1"), repo.excluded.first().of(test))
        assertEquals(emptySet<String>(), repo.excluded.first().of(test.copy(revision = 2)))
    }

    @Test fun aFullTestUsedForAnHourEndsEvenWhenTheClockSaysOtherwise() = runTest {
        repo.import(ReadingTestJson.encodeFile(listOf(TestReading.test)).byteInputStream())
        val id = repo.start("reading-a", Scope.Full)!!
        repo.addTime(id, FULL_TEST_MILLIS - 1)
        repo.submitExpired()
        assertNull(repo.attempt(id).first()!!.submittedAt)
        repo.addTime(id, 1)
        repo.submitExpired()
        assertEquals(FULL_TEST_MILLIS, repo.attempt(id).first()!!.timeUsed)
    }
}
