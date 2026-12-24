package dev.kent.windbook.core.model.grammar

import dev.kent.windbook.core.model.reading.words

/** Far more than any sentence of a lesson needs; a pasted page must not use up the memory. */
private const val LONGEST_ANSWER = 400
private const val MOST_READINGS = 256

/**
 * Marks one answer. A choice counts as written, so commas can be the question. Typed answers ignore case, spacing and
 * punctuation, and a contraction equals its full form. Typing right words around the answer, or the whole sentence, is fine.
 */
fun isRight(exercise: Exercise, typed: String): Boolean {
    if (exercise.kind == ExerciseKind.CHOICE) return typed in exercise.answers
    if (typed.length > LONGEST_ANSWER) return false
    val given = forms(typed).filter { it.isNotEmpty() }
    return exercise.answers.any { answer ->
        val answers = forms(answer)
        val sentences = forms(sentenceWith(exercise, answer))
        given.any { text -> answers.any { it == text || it within text } && (text in answers || sentences.any { text within it }) }
    }
}

/** The whole right sentence of a GAP or CORRECT exercise when [answer] is put in its place. */
fun sentenceWith(exercise: Exercise, answer: String): String =
    exercise.prompt.replace(if (exercise.kind == ExerciseKind.GAP) BLANK else exercise.wrong, answer)

private infix fun String.within(text: String): Boolean = " $this " in " $text "

/** [text] in lower case without punctuation, once for every way its contractions can be read. */
internal fun forms(text: String): Set<String> {
    val words = words(text).map { it.text }
    return words.fold(listOf(emptyList<String>())) { read, word -> readings(word).flatMap { reading -> read.map { it + reading } }.take(MOST_READINGS) }
        .mapTo(LinkedHashSet()) { it.joinToString(" ") }
}

private val PRONOUNS = setOf("he", "she", "it", "that", "there", "here", "who", "what", "where", "when", "how")

private fun readings(word: String): List<String> {
    val stem = word.substringBeforeLast('\'')
    return when {
        word == "cannot" || word == "can't" -> listOf("can not")
        word == "won't" -> listOf("will not")
        word == "shan't" -> listOf("shall not")
        word == "let's" -> listOf("let us")
        word.endsWith("n't") -> listOf(word.dropLast(3) + " not")
        word.endsWith("'m") -> listOf("$stem am")
        word.endsWith("'re") -> listOf("$stem are")
        word.endsWith("'ve") -> listOf("$stem have")
        word.endsWith("'ll") -> listOf("$stem will")
        word.endsWith("'d") -> listOf("$stem had", "$stem would")
        word.endsWith("'s") && stem in PRONOUNS -> listOf("$stem is", "$stem has")
        else -> listOf(word)
    }
}
