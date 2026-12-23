package dev.kent.windbook.testing

import dev.kent.windbook.core.model.reading.NoteKind
import dev.kent.windbook.core.model.reading.Passage
import dev.kent.windbook.core.model.reading.Question
import dev.kent.windbook.core.model.reading.QuestionType
import dev.kent.windbook.core.model.reading.ReadingTest
import dev.kent.windbook.core.model.reading.StudyNote

/** A small invented reading test: two passages, five questions, every question type. */
object TestReading {
    private val headings = listOf("Rising water", "A new wall", "The price of light")

    private fun question(id: String, type: QuestionType, prompt: String, answer: List<String>, evidence: String, options: List<String> = emptyList()) =
        Question(id, type, prompt, options, answer, evidence, "Explained $id", "Giải thích $id")

    val harbour = Passage(
        "harbour", "The harbour", "Invented harbour book",
        listOf("A storm broke the old wall in one night.", "After it, the keeper's hut stood empty for years."),
        listOf(
            question("h1", QuestionType.TFNG, "The wall was destroyed slowly.", listOf("FALSE"), "A storm broke the old wall in one night."),
            question("h2", QuestionType.CHOICE, "What broke the wall?", listOf("B"), "A storm broke the old wall", listOf("A ship", "Bad weather", "Time")),
            question("h3", QuestionType.COMPLETION, "Nobody lived in the ____ later.", listOf("keeper's hut", "hut"), "the keeper's hut stood empty for years"),
        ),
        listOf(
            StudyNote(NoteKind.WORD, "hut", "túp lều", "The keeper's hut stood empty."),
            StudyNote(NoteKind.PHRASE, "in one night", "chỉ trong một đêm", "A storm broke the old wall in one night."),
            StudyNote(NoteKind.GRAMMAR, "stand + adjective", "ở trong trạng thái nào đó", "The hut stood empty."),
        ),
    )
    val lamp = Passage(
        "lamp", "The lamp", "Invented lamp book",
        listOf("The sea came higher every winter.", "In 1850 a lamp cost 1,200 pounds."),
        listOf(
            question("l1", QuestionType.HEADING, "Paragraph B", listOf("C"), "In 1850 a lamp cost 1,200 pounds.", headings),
            question("l2", QuestionType.TFNG, "The lamp was made abroad.", listOf("NOT GIVEN"), ""),
        ),
        emptyList(),
    )
    val test = ReadingTest("reading-a", 1, "Reading test A", listOf(harbour, lamp))
}
