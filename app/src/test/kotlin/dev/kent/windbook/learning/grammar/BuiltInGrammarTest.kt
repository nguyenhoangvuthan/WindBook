package dev.kent.windbook.learning.grammar

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.model.grammar.ExerciseKind
import dev.kent.windbook.core.model.grammar.GrammarLevel
import dev.kent.windbook.core.model.grammar.isRight
import dev.kent.windbook.core.model.grammar.sentenceWith
import dev.kent.windbook.core.model.grammar.validate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The lessons that are really shipped. */
@RunWith(RobolectricTestRunner::class)
class BuiltInGrammarTest {
    private val lessons = GrammarLessons.read(ApplicationProvider.getApplicationContext<Application>())

    @Test fun everyLessonIsUsable() {
        for (lesson in lessons) assertNull(validate(lesson))
        assertEquals(lessons.size, lessons.distinctBy { it.id }.size)
        assertEquals(lessons.map { it.id }.sorted(), lessons.map { it.id })
        assertEquals(GrammarLevel.entries.associateWith { 6 }, lessons.groupingBy { it.level }.eachCount())
    }

    /** Right answers that a reviewer typed and the first version refused. */
    @Test fun otherRightAnswersAreAccepted() {
        val also = mapOf(
            "wide" to listOf("slightly wider", "a little wider", "a lot wider", "even wider"),
            "more easier" to listOf("slightly easier", "a little easier", "a lot easier", "even easier"),
            "very" to listOf("slightly", "a little", "a bit"),
            "bad" to listOf("slightly worse", "a little worse", "a lot worse"),
            "Despite" to listOf("Despite the fact that", "In spite of the fact that"),
            "due to" to listOf("due to the fact that"),
            "many informations" to listOf("information", "a great deal of information"),
            "said" to listOf("ordered", "reminded", "encouraged"),
            "did I speak" to listOf("I speak", "I can speak"),
        )
        val exercises = lessons.filter { it.id.take(5) in setOf("b1-02", "b1-06", "b2-03", "b2-06") }.flatMap { it.exercises }
        val refused = also.flatMap { (asked, answers) ->
            val exercise = exercises.first { it.hint == asked || it.kind == ExerciseKind.CORRECT && it.wrong == asked }
            answers.filterNot { isRight(exercise, it) }
        }
        assertEquals(emptyList<String>(), refused)
    }

    @Test fun everyKeyPassesAndEveryOriginalErrorFails() {
        for (exercise in lessons.flatMap { it.exercises }) {
            for (key in exercise.answers) {
                assertTrue("${exercise.id}: $key", isRight(exercise, key))
                if (exercise.kind != ExerciseKind.CHOICE) assertTrue("${exercise.id}: whole sentence", isRight(exercise, sentenceWith(exercise, key)))
            }
            when (exercise.kind) {
                ExerciseKind.CHOICE -> for (option in exercise.options - exercise.answers) assertFalse("${exercise.id}: $option", isRight(exercise, option))
                ExerciseKind.GAP -> assertFalse("${exercise.id}: the hint is no answer", isRight(exercise, exercise.hint))
                ExerciseKind.CORRECT -> for (error in listOf(exercise.wrong, exercise.prompt)) assertFalse("${exercise.id}: $error", isRight(exercise, error))
            }
        }
    }
}
