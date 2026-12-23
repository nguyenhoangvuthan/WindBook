package dev.kent.windbook.learning.grammar

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kent.windbook.core.data.learning.GrammarProgress
import dev.kent.windbook.core.data.learning.LessonProgress
import dev.kent.windbook.core.model.grammar.Lesson
import dev.kent.windbook.core.model.grammar.LessonStatus
import dev.kent.windbook.core.model.grammar.lessonStatus
import dev.kent.windbook.learning.reading.ReadingClock
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [lessons] is null until they are read; [now] decides which reviews are due. */
data class GrammarState(val lessons: List<Lesson>? = null, val progress: Map<String, LessonProgress> = emptyMap(), val now: Long = 0) {
    fun status(lessonId: String): LessonStatus = progress[lessonId].let { lessonStatus(it?.learnedAt, it?.reviewedAt, now) }
}

@HiltViewModel
class GrammarViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val progress: GrammarProgress,
    private val clock: ReadingClock,
) : ViewModel() {
    private val now = MutableStateFlow(clock.now())

    val state: StateFlow<GrammarState> =
        combine(flow { emit(GrammarLessons.read(context)) }.flowOn(Dispatchers.IO), progress.lessons, now, ::GrammarState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GrammarState())

    private val _notSaved = MutableStateFlow(false)
    val notSaved: StateFlow<Boolean> = _notSaved.asStateFlow()

    /** Reviews may have become due while another screen or app was open. */
    fun refresh() { now.value = clock.now() }

    fun passed(lessonId: String) {
        viewModelScope.launch {
            _notSaved.value = try {
                withContext(NonCancellable) { progress.passed(lessonId) } // Leaving the result at once must not lose it.
                false
            } catch (_: IOException) {
                true // Most likely no storage left.
            }
        }
    }
}
