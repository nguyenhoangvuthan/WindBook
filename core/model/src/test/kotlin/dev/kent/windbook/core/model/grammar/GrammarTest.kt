package dev.kent.windbook.core.model.grammar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GrammarTest {
    private val both = Bilingual("Because.", "Vì vậy.")
    private val choice = Exercise("c", ExerciseKind.CHOICE, "Which sentence is correct?", "", "",
        listOf("My aunt, who lives in Hue, paints.", "My aunt who lives in Hue, paints.", "My aunt, that lives in Hue, paints."),
        listOf("My aunt, who lives in Hue, paints."), both)
    private val gap = Exercise("g", ExerciseKind.GAP, "She $BLANK here since 2019.", "", "live", emptyList(), listOf("has lived", "has been living"), both)
    private val correct = Exercise("k", ExerciseKind.CORRECT, "If I would have known, I would have come.", "would have known", "", emptyList(), listOf("had known"), both)

    private fun gapFor(vararg answers: String) = gap.copy(answers = answers.toList())

    @Test fun aChoiceIsMarkedAsWrittenBecauseCommasCanBeTheQuestion() {
        assertTrue(isRight(choice, choice.options[0]))
        assertFalse(isRight(choice, choice.options[1]))
        assertFalse(isRight(choice, choice.options[2]))
    }

    @Test fun typedAnswersIgnoreCaseSpacingAndPunctuation() {
        for (typed in listOf("has lived", " HAS  lived. ", "Has been living,")) assertTrue(typed, isRight(gap, typed))
        for (typed in listOf("", "  ", "...", "lived", "has live", "has been lived")) assertFalse(typed, isRight(gap, typed))
        assertTrue(isRight(gapFor("rains, we will stay"), "rains we will stay"))
    }

    @Test fun contractionsEqualTheirFullForms() {
        val pairs = listOf(
            "had not seen" to "hadn’t seen", "will not" to "won't", "cannot" to "can't", "can not" to "cannot", "shall not" to "shan't",
            "he is late" to "he's late", "he has left" to "he's left", "I would go" to "I'd go", "I had gone" to "I'd gone",
            "they are" to "they're", "we have" to "we've", "I am" to "I'm", "she will" to "she'll", "let us" to "let's",
        )
        for ((full, short) in pairs) {
            assertTrue("$short for $full", isRight(gapFor(full), short))
            assertTrue("$full for $short", isRight(gapFor(short), full))
        }
    }

    @Test fun aPossessiveIsNotAContraction() {
        assertFalse(isRight(gapFor("the teacher is"), "the teacher's"))
        assertFalse(isRight(gapFor("its"), "it's"))
        assertTrue(isRight(gapFor("the teacher's"), "the teacher’s"))
    }

    @Test fun neighbouringWordsAndTheWholeSentenceAreAcceptedWhenTheyAreRight() {
        for (typed in listOf("had known", "If I had known", "I'd known", "If I had known, I would have come.", "had known I'd have come")) {
            assertTrue(typed, isRight(correct, typed))
        }
        for (typed in listOf("would have known", "have known", "If I had known, I would come", "If I would have known, I would have come", "known", "I would have come")) {
            assertFalse(typed, isRight(correct, typed))
        }
        assertTrue(isRight(gap, "She has lived here since 2019"))
    }

    private val lesson = Lesson(
        "b1-01-present-perfect", GrammarLevel.B1, both, "have + past participle", listOf(both),
        List(4) { Example("Example $it.", "Ví dụ $it.") }, List(2) { Mistake("wrong $it", "right $it", both) },
        List(8) { index -> listOf(choice, gap, correct)[index % 3].copy(id = "b1-01-present-perfect-${index + 1}") },
    )
    private fun with(change: (Exercise) -> Exercise, index: Int) =
        lesson.copy(exercises = lesson.exercises.mapIndexed { i, exercise -> if (i == index) change(exercise) else exercise })

    @Test fun aSoundLessonIsAccepted() = assertNull(validate(lesson))

    @Test fun unusableLessonsAreRefused() {
        val broken = mapOf(
            "id of another level" to lesson.copy(id = "b2-01-present-perfect"),
            "blank title" to lesson.copy(title = both.copy(vi = " ")),
            "no pattern" to lesson.copy(pattern = ""),
            "no rule" to lesson.copy(rule = emptyList()),
            "three examples" to lesson.copy(examples = lesson.examples.drop(1)),
            "one mistake" to lesson.copy(mistakes = lesson.mistakes.drop(1)),
            "mistake without a difference" to lesson.copy(mistakes = List(2) { Mistake("same", "same", both) }),
            "seven exercises" to lesson.copy(exercises = lesson.exercises.drop(1)),
            "repeated exercise id" to lesson.copy(exercises = List(8) { lesson.exercises[0] }),
            "no explanation" to with({ it.copy(explain = both.copy(en = "")) }, 0),
            "key that is no option" to with({ it.copy(answers = listOf("Something else")) }, 0),
            "two keys of a choice" to with({ it.copy(answers = it.options.take(2)) }, 0),
            "repeated option" to with({ it.copy(options = it.options + it.options[1]) }, 0),
            "two options" to with({ it.copy(options = it.options.take(2)) }, 0),
            "two gaps" to with({ it.copy(prompt = "$BLANK and $BLANK") }, 1),
            "no hint" to with({ it.copy(hint = "") }, 1),
            "blank answer" to with({ it.copy(answers = listOf("has lived", "-")) }, 1),
            "wrong words not in the sentence" to with({ it.copy(wrong = "had knew") }, 2),
            "wrong words twice" to with({ it.copy(wrong = "would have") }, 2),
            "the error itself is accepted" to with({ it.copy(answers = listOf("Would have known")) }, 2),
        )
        for ((name, value) in broken) assertNotNull(name, validate(value))
    }

    @Test fun aLessonIsLearnedAtSevenOfEightAndDueThreeDaysLater() {
        assertFalse(isPassed(6, 8))
        assertTrue(isPassed(7, 8))
        val day = 86_400_000L
        assertEquals(LessonStatus.NEW, lessonStatus(null, null, 0))
        assertEquals(LessonStatus.LEARNED, lessonStatus(10, null, 10 + 3 * day - 1))
        assertEquals(LessonStatus.REVIEW_DUE, lessonStatus(10, null, 10 + 3 * day))
        assertEquals(LessonStatus.REVIEWED, lessonStatus(10, 20, 10 + 30 * day))
        assertEquals("a clock that was moved back", LessonStatus.LEARNED, lessonStatus(10 * day, null, 0))
    }

    @Test fun theNextLessonIsTheFirstOneDueThenTheFirstNewOne() {
        val lessons = List(3) { lesson.copy(id = "b1-0${it + 1}-x") }
        val (a, b, c) = lessons
        assertEquals(a, nextLesson(lessons) { LessonStatus.NEW })
        assertEquals(b, nextLesson(lessons) { if (it == a.id) LessonStatus.LEARNED else LessonStatus.NEW })
        assertEquals(c, nextLesson(lessons) { if (it == c.id) LessonStatus.REVIEW_DUE else LessonStatus.NEW })
        assertNull(nextLesson(lessons) { LessonStatus.REVIEWED })
    }

    /** Every 'd has two readings; a pasted page of them must not be read in every combination. */
    @Test(timeout = 5000) fun aPastedPageOfContractionsIsSimplyWrong() {
        assertFalse(isRight(gap, "I'd ".repeat(24)))
        assertFalse(isRight(gap, "I'd ".repeat(20_000)))
    }
}
