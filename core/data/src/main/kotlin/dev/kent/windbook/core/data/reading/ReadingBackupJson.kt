package dev.kent.windbook.core.data.reading

import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.validate
import org.json.JSONArray
import org.json.JSONObject

internal data class ReadingBackup(
    val tests: List<TestEntity>,
    val attempts: List<AttemptEntity>,
    val answers: List<AnswerEntity>,
    val excluded: List<ExcludedQuestionEntity>,
)

/** Rows as arrays. Tests and attempts point into one list of payloads, because every attempt carries a whole test. */
internal object ReadingBackupJson {
    fun encode(backup: ReadingBackup): String {
        val payloads = (backup.tests.map { it.payload } + backup.attempts.map { it.testPayload }).distinct()
        val index = payloads.withIndex().associate { (index, payload) -> payload to index }
        return JSONObject()
            .put("payloads", JSONArray(payloads))
            .put("tests", JSONArray(backup.tests.map { JSONArray(listOf(index[it.payload], it.importedAt)) }))
            .put("attempts", JSONArray(backup.attempts.map {
                JSONArray(listOf(it.id, it.scope, index[it.testPayload], it.startedAt, it.submittedAt ?: JSONObject.NULL, it.usedMillis))
            }))
            .put("answers", JSONArray(backup.answers.map { JSONArray(listOf(it.attemptId, it.questionId, it.value)) }))
            .put("excluded", JSONArray(backup.excluded.map { JSONArray(listOf(it.testId, it.revision, it.questionId)) }))
            .toString()
    }

    /** Throws JSONException or IllegalArgumentException when any row could not be used here. */
    fun decode(text: String): ReadingBackup {
        val root = JSONObject(text)
        val payloads = root.getJSONArray("payloads").let { array -> List(array.length()) { array.getString(it) } }
        val tests = payloads.map { payload -> ReadingTestJson.decode(payload).also { require(validate(it) == null) { "Unusable test" } } }
        val attempts = root.rows("attempts") { row ->
            requireNotNull(Scope.decode(row.getString(1))) { "Unknown scope" }
            val test = row.getInt(2)
            require(test in tests.indices) { "Attempt without its test" }
            AttemptEntity(row.getString(0), tests[test].id, row.getString(1), payloads[test], row.getLong(3),
                if (row.isNull(4)) null else row.getLong(4), row.getLong(5))
        }
        val ids = attempts.mapTo(HashSet()) { it.id }
        return ReadingBackup(
            root.rows("tests") { row ->
                val test = row.getInt(0)
                require(test in tests.indices) { "Test without content" }
                TestEntity(tests[test].id, tests[test].revision, tests[test].title, payloads[test], row.getLong(1))
            },
            attempts,
            root.rows("answers") { row -> AnswerEntity(row.getString(0), row.getString(1), row.getString(2)).also { require(it.attemptId in ids) { "Stray answer" } } },
            root.rows("excluded") { row -> ExcludedQuestionEntity(row.getString(0), row.getInt(1), row.getString(2)) },
        )
    }

    private fun <T> JSONObject.rows(name: String, read: (JSONArray) -> T): List<T> =
        getJSONArray(name).let { array -> List(array.length()) { read(array.getJSONArray(it)) } }
}
