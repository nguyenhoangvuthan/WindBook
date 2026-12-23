package dev.kent.windbook.core.data.backup

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.kent.windbook.core.data.learning.GrammarProgress
import dev.kent.windbook.core.data.learning.LessonProgress
import dev.kent.windbook.core.model.grammar.REVIEW_AFTER_MILLIS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class GrammarProgressTest {
    @get:Rule val tmp = TemporaryFolder()
    private val devices = mutableListOf<Device>()
    private var now = 1_000L

    private fun device(name: String, scope: CoroutineScope) = Device(File(tmp.root, name), scope).also { devices += it }
    private fun Device.grammar() = GrammarProgress(store) { now }
    @After fun close() = devices.forEach { it.close() }

    @Test fun aLessonIsLearnedOnceAndReviewedOnlyAfterThreeDays() = runTest {
        val grammar = device("a", backgroundScope).grammar()
        assertEquals(emptyMap<String, LessonProgress>(), grammar.lessons.first())
        grammar.passed("b1-01-x")
        now += REVIEW_AFTER_MILLIS - 1
        grammar.passed("b1-01-x")
        assertEquals(mapOf("b1-01-x" to LessonProgress(1_000, null)), grammar.lessons.first())
        now += 1
        grammar.passed("b1-01-x")
        val reviewed = mapOf("b1-01-x" to LessonProgress(1_000, now))
        assertEquals(reviewed, grammar.lessons.first())
        now += REVIEW_AFTER_MILLIS
        grammar.passed("b1-01-x")
        assertEquals(reviewed, grammar.lessons.first())
    }

    @Test fun aBackupAddsLessonsAndKeepsWhatIsHere() = runTest {
        val a = device("a", backgroundScope)
        a.grammar().passed("b1-01-x")
        a.grammar().passed("c1-01-y")
        now += REVIEW_AFTER_MILLIS
        a.grammar().passed("b1-01-x")
        val bytes = a.backupBytes(false)
        val b = device("b", backgroundScope)
        now += 5
        b.grammar().passed("b1-01-x")
        b.grammar().passed("b2-01-z")
        assertTrue(b.repo.restore(b.ready(bytes)) is RestoreResult.Restored)
        assertEquals(
            mapOf("b1-01-x" to LessonProgress(now, now - 5), "c1-01-y" to LessonProgress(1_000, null), "b2-01-z" to LessonProgress(now, null)),
            b.grammar().lessons.first(),
        )
    }

    /** 0.1.22 reads format 2 and keeps preference keys it does not know. */
    @Test fun aBackupStaysReadableForTheEarlierVersion() = runTest {
        val a = device("a", backgroundScope)
        a.grammar().passed("b1-01-x")
        val snapshot = a.ready(a.backupBytes(false)).archive.snapshot
        assertEquals(2, snapshot.formatVersion)
        assertEquals("1000", snapshot.preferences.single { it.key == "grammar_learned_b1-01-x" }.value)
    }

    @Test fun aValueOfAnotherTypeIsIgnored() = runTest {
        val a = device("a", backgroundScope)
        a.store.edit { it[stringPreferencesKey("grammar_learned_b1-01-x")] = "yes" }
        assertEquals(emptyMap<String, LessonProgress>(), a.grammar().lessons.first())
        a.grammar().passed("b1-01-x")
        assertEquals(mapOf("b1-01-x" to LessonProgress(1_000, null)), a.grammar().lessons.first())
    }
}
