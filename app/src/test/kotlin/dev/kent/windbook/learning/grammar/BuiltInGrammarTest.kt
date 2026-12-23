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
        assertTrue(lessons.isNotEmpty())
        for (lesson in lessons) assertNull(validate(lesson))
        assertEquals(lessons.size, lessons.distinctBy { it.id }.size)
        assertEquals(lessons.map { it.id }.sorted(), lessons.map { it.id })
        assertEquals(GrammarLevel.entries, lessons.map { it.level }.distinct())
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
