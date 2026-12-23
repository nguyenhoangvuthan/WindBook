package dev.kent.windbook.learning.grammar

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.data.learning.GrammarProgress
import dev.kent.windbook.core.model.grammar.LessonStatus
import dev.kent.windbook.core.model.grammar.REVIEW_AFTER_MILLIS
import dev.kent.windbook.learning.reading.ReadingClock
import dev.kent.windbook.testing.MainDispatcherRule
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GrammarViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    @get:Rule val tmp = TemporaryFolder()
    private var now = 0L
    private val clock = object : ReadingClock {
        override fun now() = now
        override fun elapsed() = now
    }

    private fun viewModel(store: DataStore<Preferences>) =
        GrammarViewModel(ApplicationProvider.getApplicationContext<Application>(), GrammarProgress(store) { now }, clock)

    @Test fun passingALessonShowsItAsLearnedAndLaterAsDue() = runTest {
        val vm = viewModel(PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "p.preferences_pb") })
        val lesson = vm.state.first { it.lessons != null }.lessons!!.first()
        assertEquals(LessonStatus.NEW, vm.state.value.status(lesson.id))
        vm.passed(lesson.id)
        assertEquals(LessonStatus.LEARNED, vm.state.first { it.progress.isNotEmpty() }.status(lesson.id))
        now = REVIEW_AFTER_MILLIS
        vm.refresh()
        vm.state.first { it.status(lesson.id) == LessonStatus.REVIEW_DUE }
    }

    @Test fun aResultThatCannotBeStoredIsReported() = runTest {
        val real = PreferenceDataStoreFactory.create(scope = backgroundScope) { File(tmp.root, "q.preferences_pb") }
        val full = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = real.data
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = throw IOException("No space left")
        }
        val vm = viewModel(full)
        vm.passed("b1-01-x")
        vm.notSaved.first { it }
    }
}
