package dev.kent.windbook.core.model.reading

/** What an attempt covers: a whole test in one hour, or an untimed exercise on one passage or one question type. */
sealed interface Scope {
    data object Full : Scope
    data class OnePassage(val id: String) : Scope
    data class OneType(val type: QuestionType) : Scope

    fun encode(): String = when (this) {
        Full -> "full"
        is OnePassage -> "passage:$id"
        is OneType -> "type:${type.name}"
    }

    companion object {
        fun decode(text: String): Scope? {
            val value = text.substringAfter(':')
            return when (text.substringBefore(':')) {
                "full" -> Full
                "passage" -> OnePassage(value)
                "type" -> QuestionType.entries.firstOrNull { it.name == value }?.let(::OneType)
                else -> null
            }
        }
    }
}

fun questionsFor(test: ReadingTest, scope: Scope): List<Question> = when (scope) {
    Scope.Full -> test.questions
    is Scope.OnePassage -> test.passages.filter { it.id == scope.id }.flatMap { it.questions }
    is Scope.OneType -> test.questions.filter { it.type == scope.type }
}

const val FULL_TEST_MILLIS = 3_600_000L

/** Time left in a full test. A clock that was moved back never gives more than the hour. */
fun remainingMillis(startedAt: Long, now: Long): Long = (startedAt + FULL_TEST_MILLIS - now).coerceIn(0, FULL_TEST_MILLIS)

/** Time left when an attempt that was already open for [usedMillis] is opened again: what is used stays used, whatever the clock says. */
fun remainingMillis(startedAt: Long, now: Long, usedMillis: Long): Long =
    minOf(remainingMillis(startedAt, now), FULL_TEST_MILLIS - usedMillis).coerceAtLeast(0)

/** [test] is the copy the attempt started with, so a corrected or deleted test never changes a result. */
data class Attempt(
    val id: String,
    val test: ReadingTest,
    val scope: Scope,
    val startedAt: Long,
    val submittedAt: Long?,
    /** Time the attempt was open on screen. */
    val usedMillis: Long,
    val answers: Map<String, String>,
) {
    val questions: List<Question> get() = questionsFor(test, scope)

    /** A full test runs by the clock, also while the app is closed; an exercise counts only the time it was open. */
    val timeUsed: Long
        get() = if (scope == Scope.Full && submittedAt != null) (submittedAt - startedAt).coerceIn(0, FULL_TEST_MILLIS) else usedMillis
}
