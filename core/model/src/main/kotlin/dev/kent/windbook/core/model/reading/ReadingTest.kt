package dev.kent.windbook.core.model.reading

enum class QuestionType { TFNG, CHOICE, COMPLETION, HEADING }

enum class NoteKind { WORD, PHRASE, GRAMMAR }

/**
 * [answers] holds one of [STATEMENT_ANSWERS] for TFNG, one option letter for CHOICE and HEADING, and every accepted
 * wording for COMPLETION, whose [prompt] contains one [GAP]. [evidence] is the sentence that proves the key; only a
 * NOT GIVEN statement has none. All HEADING questions of a passage share one list of [options].
 */
data class Question(
    val id: String,
    val type: QuestionType,
    val prompt: String,
    val options: List<String>,
    val answers: List<String>,
    val evidence: String,
    val explainEn: String,
    val explainVi: String,
)

data class StudyNote(val kind: NoteKind, val text: String, val meaningVi: String, val sentence: String)

data class Passage(
    val id: String,
    val title: String,
    val source: String,
    val paragraphs: List<String>,
    val questions: List<Question>,
    val notes: List<StudyNote>,
)

data class ReadingTest(val id: String, val revision: Int, val title: String, val passages: List<Passage>) {
    val questions: List<Question> get() = passages.flatMap { it.questions }
}

/** 7 for `updraft-7`, a test that comes with the app, or null for one the reader imported. */
val ReadingTest.builtInNumber: Int? get() = Regex("updraft-(\\d+)").matchEntire(id)?.let { it.groupValues[1].toIntOrNull() }

const val GAP = "____"
val STATEMENT_ANSWERS = listOf("TRUE", "FALSE", "NOT GIVEN")

/** The letter of the paragraph or option at [index]: A, B, C… */
fun letter(index: Int): String = ('A' + index).toString()

/** Why [test] cannot be used, for the log and tests, or null when it is sound. */
fun validate(test: ReadingTest): String? {
    if (test.id.isBlank() || test.title.isBlank()) return "test without id or title"
    if (test.revision < 1) return "revision ${test.revision}"
    if (test.passages.isEmpty()) return "no passages"
    if (test.passages.distinctBy { it.id }.size != test.passages.size) return "repeated passage id"
    if (test.questions.distinctBy { it.id }.size != test.questions.size) return "repeated question id"
    return test.passages.firstNotNullOfOrNull(::validatePassage)
}

private fun validatePassage(passage: Passage): String? {
    if (passage.id.isBlank() || passage.title.isBlank()) return "passage without id or title"
    if (passage.paragraphs.isEmpty() || passage.paragraphs.any { it.isBlank() }) return "${passage.id}: empty text"
    if (passage.questions.isEmpty()) return "${passage.id}: no questions"
    if (passage.questions.filter { it.type == QuestionType.HEADING }.distinctBy { it.options }.size > 1) return "${passage.id}: several heading lists"
    if (passage.notes.any { it.text.isBlank() || it.meaningVi.isBlank() }) return "${passage.id}: blank note"
    return passage.questions.firstNotNullOfOrNull { question -> problem(question, passage)?.let { "${question.id}: $it" } }
}

private fun problem(question: Question, passage: Passage): String? {
    if (question.id.isBlank() || question.prompt.isBlank()) return "no id or prompt"
    if (question.explainEn.isBlank() || question.explainVi.isBlank()) return "no explanation"
    val key = question.answers.singleOrNull()
    when (question.type) {
        QuestionType.TFNG -> if (key !in STATEMENT_ANSWERS) return "unknown key"
        QuestionType.CHOICE, QuestionType.HEADING -> {
            val options = question.options.map(::normalized)
            if (options.size !in 2..26 || options.any { it.isEmpty() } || options.distinct().size != options.size) return "unusable options"
            if (key !in options.indices.map(::letter)) return "key outside the options"
            if (question.type == QuestionType.HEADING && headingParagraph(question) !in passage.paragraphs.indices) return "no such paragraph"
        }
        QuestionType.COMPLETION -> {
            if (question.prompt.split(GAP).size != 2) return "needs one gap"
            if (question.answers.isEmpty() || question.answers.any { normalized(it).isEmpty() }) return "blank key"
        }
    }
    val needsEvidence = key != "NOT GIVEN" || question.type != QuestionType.TFNG
    return if (needsEvidence && findEvidence(passage, question.evidence) == null) "evidence is not in the text" else null
}

/** The index of the paragraph a HEADING question asks about, or -1. */
fun headingParagraph(question: Question): Int =
    Regex("Paragraph ([A-Z])").matchEntire(question.prompt)?.let { it.groupValues[1][0] - 'A' } ?: -1

/** Characters [start] until [end] of paragraph number [paragraph]. */
data class Evidence(val paragraph: Int, val start: Int, val end: Int)

/** Finds [evidence] in one paragraph, ignoring case, punctuation and the kind of quotes and dashes used. */
fun findEvidence(passage: Passage, evidence: String): Evidence? {
    val wanted = words(evidence).map { it.text }
    if (wanted.isEmpty()) return null
    passage.paragraphs.forEachIndexed { index, paragraph ->
        val words = words(paragraph)
        for (first in 0..words.size - wanted.size) {
            if (wanted.indices.all { words[first + it].text == wanted[it] }) {
                return Evidence(index, words[first].start, words[first + wanted.size - 1].end)
            }
        }
    }
    return null
}

internal data class Word(val text: String, val start: Int, val end: Int)

private val WORD = Regex("""\d{1,3}(?:,\d{3})+(?!\d)|[\p{L}\p{M}\p{N}]+(?:'\p{L}+)*""")

/** Words in lower case with their place in [text]. Every replacement keeps the length, so places stay right. */
internal fun words(text: String): List<Word> =
    WORD.findAll(text.replace(Regex("[\u2018\u2019\u02BC]"), "'")).map { match ->
        Word(match.value.lowercase().replace(",", ""), match.range.first, match.range.last + 1)
    }.toList()

internal fun normalized(text: String): String = words(text).joinToString(" ") { it.text }
