package dev.kent.windbook.core.data.reading

import androidx.room3.withReadTransaction
import androidx.room3.withWriteTransaction
import dev.kent.windbook.core.model.reading.Attempt
import dev.kent.windbook.core.model.reading.FULL_TEST_MILLIS
import dev.kent.windbook.core.model.reading.ReadingTest
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.questionsFor
import dev.kent.windbook.core.model.reading.remainingMillis
import dev.kent.windbook.core.model.reading.validate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed interface ImportOutcome {
    /** [tests] are new, [updated] had a higher revision, [unchanged] were already here. */
    data class Added(val tests: Int, val updated: Int, val unchanged: Int) : ImportOutcome
    data class Rejected(val reason: Reason) : ImportOutcome
}

enum class Reason { NOT_A_TEST_FILE, NEWER_FORMAT, DAMAGED, TOO_LARGE }

private class RejectedFile(val reason: Reason) : Exception()

/** Questions left out of every score because the reader called their key wrong. */
class Exclusions(private val rows: List<ExcludedQuestionEntity> = emptyList()) {
    /** Question ids for this revision of [test]. */
    fun of(test: ReadingTest): Set<String> =
        rows.filter { it.testId == test.id && it.revision == test.revision }.mapTo(HashSet()) { it.questionId }
}

/** Reading tests imported from one file, and the reader's attempts at them. */
class ReadingTestsRepository(private val db: ReadingTestsDatabase, private val clock: () -> Long = System::currentTimeMillis) {
    private val dao = db.dao()

    /** Attempts repeat the same few payloads, and every saved answer emits them again. */
    private val decoded = ConcurrentHashMap<String, ReadingTest>()

    val tests: Flow<List<ReadingTest>> = dao.tests().map { rows -> rows.map { decode(it.payload) } }.flowOn(Dispatchers.IO)

    /** Newest first. */
    val attempts: Flow<List<Attempt>> = dao.attempts().map { rows -> rows.mapNotNull(::toAttempt) }.flowOn(Dispatchers.IO)

    fun attempt(id: String): Flow<Attempt?> = dao.attempt(id).map { row -> row?.let(::toAttempt) }.flowOn(Dispatchers.IO)

    /** Checks the whole file before saving anything. A test already here is replaced only by a higher revision. */
    suspend fun import(input: InputStream): ImportOutcome = withContext(Dispatchers.IO) {
        val tests = try {
            parse(readLimited(input))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: RejectedFile) {
            return@withContext ImportOutcome.Rejected(e.reason)
        } catch (_: Exception) {
            return@withContext ImportOutcome.Rejected(Reason.DAMAGED)
        }
        var added = 0
        var updated = 0
        db.withWriteTransaction {
            for (test in tests) {
                val present = dao.test(test.id)
                if (present != null && present.revision >= test.revision) continue
                dao.upsertTest(TestEntity(test.id, test.revision, test.title, ReadingTestJson.encode(test), clock()))
                if (present == null) added++ else updated++
            }
        }
        ImportOutcome.Added(added, updated, tests.size - added - updated)
    }

    /** Starts an attempt, or returns the unfinished one on the same test and scope. Null when there is nothing to answer. */
    suspend fun start(testId: String, scope: Scope): String? {
        submitExpired()
        return db.withWriteTransaction {
            val test = dao.test(testId) ?: return@withWriteTransaction null
            dao.unfinished(testId, scope.encode())?.let { return@withWriteTransaction it }
            if (questionsFor(decode(test.payload), scope).isEmpty()) return@withWriteTransaction null
            val id = UUID.randomUUID().toString()
            dao.insertAttempt(AttemptEntity(id, testId, scope.encode(), test.payload, clock(), null, 0))
            id
        }
    }

    /** Saves one answer; a blank one is removed. Nothing changes after the attempt was submitted or its hour ran out. */
    suspend fun answer(attemptId: String, questionId: String, value: String) = answer(attemptId, mapOf(questionId to value))

    suspend fun answer(attemptId: String, answers: Map<String, String>) {
        db.withWriteTransaction {
            val attempt = dao.findAttempt(attemptId) ?: return@withWriteTransaction
            if (attempt.submittedAt != null) return@withWriteTransaction
            if (attempt.scope == Scope.Full.encode() && remainingMillis(attempt.startedAt, clock()) == 0L) return@withWriteTransaction
            write(attemptId, answers)
        }
    }

    private suspend fun write(attemptId: String, answers: Map<String, String>) {
        for ((questionId, value) in answers) {
            if (value.isBlank()) dao.deleteAnswer(attemptId, questionId)
            else dao.upsertAnswer(AnswerEntity(attemptId, questionId, value))
        }
    }

    suspend fun addTime(attemptId: String, millis: Long) {
        if (millis > 0) dao.addTime(attemptId, millis)
    }

    /** Ends the attempt with [answers], everything given on screen, so an answer that could not be saved earlier still counts. */
    suspend fun submit(attemptId: String, answers: Map<String, String> = emptyMap()) {
        db.withWriteTransaction {
            val attempt = dao.findAttempt(attemptId) ?: return@withWriteTransaction
            if (attempt.submittedAt != null) return@withWriteTransaction
            write(attemptId, answers)
            val end = attempt.startedAt + FULL_TEST_MILLIS
            val full = attempt.scope == Scope.Full.encode()
            dao.submit(attemptId, if (full) clock().coerceIn(minOf(attempt.startedAt + attempt.usedMillis, end), end) else clock())
        }
    }

    /** Ends every full test whose hour has passed, as of the end of that hour. */
    suspend fun submitExpired() = dao.submitExpired(clock(), FULL_TEST_MILLIS)

    suspend fun discard(attemptId: String) = dao.deleteAttempt(attemptId)

    suspend fun deleteTest(id: String) = dao.deleteTest(id)

    val excluded: Flow<Exclusions> = dao.excluded().map(::Exclusions)

    suspend fun setExcluded(test: ReadingTest, questionId: String, excluded: Boolean) {
        if (excluded) dao.exclude(ExcludedQuestionEntity(test.id, test.revision, questionId))
        else dao.include(test.id, test.revision, questionId)
    }

    /** Everything in this database as one text for a backup. */
    suspend fun export(): String = db.withReadTransaction {
        ReadingBackupJson.encode(ReadingBackup(dao.allTests(), dao.allAttempts(), dao.allAnswers(), dao.allExcluded()))
    }

    /** How many tests and submitted or unfinished attempts [merge] would add. Throws when [backup] could not be merged. */
    suspend fun countNew(backup: String): Pair<Int, Int> {
        val incoming = ReadingBackupJson.decode(backup)
        return db.withReadTransaction {
            incoming.tests.count { dao.test(it.id) == null } to incoming.attempts.count { dao.findAttempt(it.id) == null }
        }
    }

    /** Adds what is missing here and keeps everything already present; merging the same text again changes nothing. */
    suspend fun merge(backup: String) {
        val incoming = ReadingBackupJson.decode(backup)
        val answers = incoming.answers.groupBy { it.attemptId }
        db.withWriteTransaction {
            incoming.tests.forEach { dao.addTest(it) }
            for (attempt in incoming.attempts) {
                if (dao.addAttempt(attempt) != -1L) answers[attempt.id].orEmpty().forEach { dao.upsertAnswer(it) }
            }
            incoming.excluded.forEach { dao.exclude(it) }
        }
    }

    private fun decode(payload: String): ReadingTest = decoded.getOrPut(payload) { ReadingTestJson.decode(payload) }

    private fun toAttempt(row: AttemptRow): Attempt? {
        val scope = Scope.decode(row.attempt.scope) ?: return null
        return Attempt(row.attempt.id, decode(row.attempt.testPayload), scope, row.attempt.startedAt, row.attempt.submittedAt,
            row.attempt.usedMillis, row.answers.associate { it.questionId to it.value })
    }

    private fun readLimited(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (out.size() + read > MAX_BYTES) throw RejectedFile(Reason.TOO_LARGE)
            out.write(buffer, 0, read)
        }
        return out.toString("UTF-8").removePrefix("\uFEFF")
    }

    private fun parse(text: String): List<ReadingTest> {
        val root = try {
            JSONObject(text)
        } catch (_: JSONException) {
            throw RejectedFile(if (LOOKS_LIKE_TESTS.containsMatchIn(text.take(1_000))) Reason.DAMAGED else Reason.NOT_A_TEST_FILE)
        } catch (_: StackOverflowError) {
            throw RejectedFile(Reason.DAMAGED) // Nested far deeper than any real file.
        }
        if (!root.has("format") || !root.has("tests")) throw RejectedFile(Reason.NOT_A_TEST_FILE)
        if (root.getInt("format") > ReadingTestJson.FORMAT) throw RejectedFile(Reason.NEWER_FORMAT)
        val array = root.getJSONArray("tests")
        val tests = List(array.length()) { ReadingTestJson.decode(array.getJSONObject(it)) }
        if (tests.isEmpty() || tests.distinctBy { it.id }.size != tests.size || tests.any { validate(it) != null }) {
            throw RejectedFile(Reason.DAMAGED)
        }
        return tests
    }

    private companion object {
        const val MAX_BYTES = 20 * 1024 * 1024
        val LOOKS_LIKE_TESTS = Regex("^\\s*\\{[^{}]*\"(format|tests)\"\\s*:")
    }
}
