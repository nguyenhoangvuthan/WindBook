package dev.kent.windbook.core.model.reading

/** Marks one answer. A completion ignores case, spacing, punctuation and the kind of quotes and hyphens typed. */
fun isCorrect(question: Question, answer: String?): Boolean {
    if (answer.isNullOrBlank()) return false
    if (question.type != QuestionType.COMPLETION) return answer in question.answers
    val typed = normalized(answer)
    return typed.isNotEmpty() && question.answers.any { normalized(it) == typed }
}

/** [total] is 0 when every question was left out; there is nothing to divide by then. */
data class Score(val correct: Int, val total: Int)

/** Scores [answers] by question id, leaving out the ids in [excluded]. */
fun score(questions: List<Question>, answers: Map<String, String>, excluded: Set<String>): Score {
    val counted = questions.filter { it.id !in excluded }
    return Score(counted.count { isCorrect(it, answers[it.id]) }, counted.size)
}
