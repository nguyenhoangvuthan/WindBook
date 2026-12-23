package dev.kent.windbook.core.model.reading

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingRulesTest {
    private val headings = listOf("Rising water", "A new wall", "The keeper’s lamp")

    private fun question(
        id: String, type: QuestionType, answers: List<String>, prompt: String = "Prompt",
        options: List<String> = emptyList(), evidence: String = "the keeper’s hut stood empty",
    ) = Question(id, type, prompt, options, answers, evidence, "Because.", "Vì vậy.")

    private val statement = question("a1", QuestionType.TFNG, listOf("TRUE"))
    private val notGiven = question("a2", QuestionType.TFNG, listOf("NOT GIVEN"), evidence = "")
    private val choice = question("a3", QuestionType.CHOICE, listOf("B"), options = listOf("One", "Two", "Three"))
    private val gap = question("a4", QuestionType.COMPLETION, listOf("keeper's hut", "low-lying hut"), prompt = "The ____ was empty.")
    private val heading = question("b1", QuestionType.HEADING, listOf("C"), prompt = "Paragraph B", options = headings,
        evidence = "In 1850 the lamp cost 1,200 pounds")

    private val harbour = Passage("p1", "Harbour", "Invented", listOf("After the storm, the keeper's hut stood empty."),
        listOf(statement, notGiven, choice, gap), listOf(StudyNote(NoteKind.WORD, "hut", "túp lều", "The hut stood empty.")))
    private val lamp = Passage("p2", "Lamp", "Invented too", listOf("Water rose.", "In 1850 the lamp cost 1,200 pounds."), listOf(heading), emptyList())
    private val test = ReadingTest("t1", 1, "Test 1", listOf(harbour, lamp))

    private fun with(question: Question) = test.copy(passages = listOf(harbour.copy(questions = listOf(question)), lamp))

    @Test fun onlyBuiltInTestsHaveANumber() {
        assertEquals(7, test.copy(id = "updraft-7").builtInNumber)
        for (id in listOf("reading-1", "updraft-", "updraft-x", "my-updraft-2")) assertNull(id, test.copy(id = id).builtInNumber)
    }

    @Test fun lettersAndStatementsNeedTheExactKey() {
        assertTrue(isCorrect(statement, "TRUE"))
        assertFalse(isCorrect(statement, "NOT GIVEN"))
        assertTrue(isCorrect(notGiven, "NOT GIVEN"))
        assertTrue(isCorrect(choice, "B"))
        assertFalse(isCorrect(choice, "C"))
        assertTrue(isCorrect(heading, "C"))
    }

    @Test fun aCompletionIgnoresTypingDetails() {
        for (typed in listOf("keeper's hut", "Keeper’s  Hut", " keeper's hut. ", "keeperʼs hut", "low-lying hut", "low‑lying hut", "low lying hut")) {
            assertTrue(typed, isCorrect(gap, typed))
        }
        for (typed in listOf("hut", "keepers hut", "the keeper's hut", "keeper's huts")) assertFalse(typed, isCorrect(gap, typed))
        assertTrue(isCorrect(gap.copy(answers = listOf("1,200 pounds")), "1200 pounds"))
        assertFalse(isCorrect(gap.copy(answers = listOf("2.5 metres")), "25 metres"))
    }

    @Test fun anEmptyAnswerIsWrong() {
        for (question in test.questions) for (answer in listOf(null, "", "  ", "...")) assertFalse(isCorrect(question, answer))
    }

    @Test fun aScopeSelectsQuestionsInTestOrder() {
        assertEquals(listOf("a1", "a2", "a3", "a4", "b1"), questionsFor(test, Scope.Full).map { it.id })
        assertEquals(listOf("b1"), questionsFor(test, Scope.OnePassage("p2")).map { it.id })
        assertEquals(listOf("a1", "a2"), questionsFor(test, Scope.OneType(QuestionType.TFNG)).map { it.id })
        assertEquals(emptyList<Question>(), questionsFor(test, Scope.OnePassage("gone")))
    }

    @Test fun theScoreLeavesOutExcludedQuestions() {
        val answers = mapOf("a1" to "TRUE", "a2" to "FALSE", "a3" to "B")
        assertEquals(Score(2, 5), score(test.questions, answers, emptySet()))
        assertEquals(Score(1, 4), score(test.questions, answers, setOf("a1")))
        assertEquals(Score(0, 0), score(test.questions, answers, test.questions.map { it.id }.toSet()))
    }

    @Test fun aFullTestLastsOneHourWhateverTheClockDoes() {
        val start = 1_000_000_000L
        assertEquals(3_600_000L, remainingMillis(start, start))
        assertEquals(3_600_000L, remainingMillis(start, start - 86_400_000))
        assertEquals(60_000L, remainingMillis(start, start + 59 * 60_000L))
        assertEquals(0L, remainingMillis(start, start + 61 * 60_000L))
    }

    @Test fun timeUsedIsTheClockForAFullTestAndOpenTimeForAnExercise() {
        val full = Attempt("x", test, Scope.Full, startedAt = 1_000, submittedAt = 61_000, usedMillis = 5, answers = emptyMap())
        assertEquals(60_000L, full.timeUsed)
        assertEquals(FULL_TEST_MILLIS, full.copy(submittedAt = 90_000_000).timeUsed)
        assertEquals(0L, full.copy(submittedAt = 0).timeUsed)
        assertEquals(5L, full.copy(scope = Scope.OnePassage("p1")).timeUsed)
    }

    @Test fun evidenceIsFoundInItsParagraph() {
        assertEquals("the lamp cost 1,200 pounds", findEvidence(lamp, "The lamp cost 1,200 pounds.")!!.let {
            assertEquals(1, it.paragraph)
            lamp.paragraphs[it.paragraph].substring(it.start, it.end)
        })
        assertEquals("the keeper's hut", findEvidence(harbour, "the keeper’s hut")!!.let { harbour.paragraphs[0].substring(it.start, it.end) })
        assertNull(findEvidence(lamp, "Water rose. In 1850"))
        assertNull(findEvidence(lamp, "lamp cost 1,200 pound"))
        assertNull(findEvidence(lamp, ""))
    }

    @Test fun aSoundTestIsValid() = assertNull(validate(test))

    @Test fun anUnsoundTestIsRefused() {
        val bad = mapOf(
            "blank id" to test.copy(id = " "),
            "revision" to test.copy(revision = 0),
            "no passages" to test.copy(passages = emptyList()),
            "no questions" to test.copy(passages = listOf(harbour.copy(questions = emptyList()))),
            "no text" to test.copy(passages = listOf(harbour.copy(paragraphs = emptyList()), lamp)),
            "repeated passage" to test.copy(passages = listOf(harbour, lamp.copy(id = "p1"))),
            "repeated question" to test.copy(passages = listOf(harbour, lamp.copy(questions = listOf(heading.copy(id = "a1"))))),
            "unknown statement key" to with(statement.copy(answers = listOf("MAYBE"))),
            "two statement keys" to with(statement.copy(answers = listOf("TRUE", "FALSE"))),
            "key outside options" to with(choice.copy(answers = listOf("D"))),
            "key is not a letter" to with(choice.copy(answers = listOf("Two"))),
            "repeated option" to with(choice.copy(options = listOf("One", "Two", "two "))),
            "no gap" to with(gap.copy(prompt = "The hut was empty.")),
            "two gaps" to with(gap.copy(prompt = "The ____ was ____.")),
            "blank completion key" to with(gap.copy(answers = listOf("."))),
            "no completion key" to with(gap.copy(answers = emptyList())),
            "evidence elsewhere" to with(statement.copy(evidence = "the hut was full of people")),
            "evidence missing" to with(statement.copy(evidence = "")),
            "no explanation" to with(statement.copy(explainVi = " ")),
            "heading for no paragraph" to test.copy(passages = listOf(harbour, lamp.copy(questions = listOf(heading.copy(prompt = "Paragraph C"))))),
            "headings differ" to test.copy(passages = listOf(harbour, lamp.copy(questions =
                listOf(heading, heading.copy(id = "b2", prompt = "Paragraph A", options = headings.reversed()))))),
            "blank note" to test.copy(passages = listOf(harbour.copy(notes = listOf(StudyNote(NoteKind.WORD, "hut", "", "The hut."))), lamp)),
        )
        for ((name, broken) in bad) assertNotNull(name, validate(broken))
    }

    @Test fun aScopeSurvivesStorage() {
        for (scope in listOf(Scope.Full, Scope.OnePassage("p:1"), Scope.OneType(QuestionType.HEADING))) {
            assertEquals(scope, Scope.decode(scope.encode()))
        }
        assertNull(Scope.decode("type:ESSAY"))
        assertNull(Scope.decode("other"))
    }
}
