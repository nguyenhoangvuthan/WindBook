package dev.kent.windbook.learning.reading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kent.windbook.core.data.reading.ImportOutcome
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.model.reading.Attempt
import dev.kent.windbook.core.model.reading.ReadingTest
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.Score
import dev.kent.windbook.core.model.reading.score
import java.io.InputStream
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens the file of tests that comes with the app. */
fun interface BuiltInTests {
    fun open(): InputStream
}

data class ReadingHomeState(
    /** Null until there are tests to show, or none could be loaded. */
    val tests: List<ReadingTest>? = null,
    val unfinished: List<Attempt> = emptyList(),
    /** Newest first. */
    val finished: List<Pair<Attempt, Score>> = emptyList(),
    /** The tests of the app could not be stored and there are no others. */
    val unavailable: Boolean = false,
)

@HiltViewModel
class ReadingViewModel @Inject constructor(
    private val repository: ReadingTestsRepository,
    private val builtIn: BuiltInTests,
) : ViewModel() {
    private val failed = MutableStateFlow(false)
    /** Raised to read the database again: a flow that failed once stays ended. */
    private val visit = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<ReadingHomeState> = visit.flatMapLatest {
        combine(repository.tests, repository.attempts, repository.excluded, failed) { tests, attempts, excluded, failed ->
            val (finished, unfinished) = attempts.partition { it.submittedAt != null }
            ReadingHomeState(
                tests.takeIf { it.isNotEmpty() || failed }, unfinished,
                finished.map { it to score(it.questions, it.answers, excluded.of(it.test)) }, unavailable = failed && tests.isEmpty(),
            )
        }.catch { emit(ReadingHomeState(tests = emptyList(), unavailable = true)) } // The database cannot even be created.
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReadingHomeState())

    private val _opened = Channel<String>(Channel.BUFFERED)
    /** Ids of attempts to show. */
    val opened: Flow<String> = _opened.receiveAsFlow()

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        failed.value = try {
            withContext(Dispatchers.IO) { builtIn.open().use { repository.import(it) } } is ImportOutcome.Rejected
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            true // Most likely no storage left. Tests stored earlier still work.
        }
    }

    /** Full tests whose hour passed while the app was closed become results, and tests that could not be loaded are tried again. */
    fun refresh() {
        viewModelScope.launch {
            if (failed.value) {
                load()
                if (!failed.value) visit.value++
            }
            try {
                repository.submitExpired()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // No storage left. The attempt is submitted on a later visit.
            }
        }
    }

    fun start(testId: String, scope: Scope) {
        viewModelScope.launch { repository.start(testId, scope)?.let { _opened.send(it) } }
    }

    fun discard(attemptId: String) { viewModelScope.launch { repository.discard(attemptId) } }

    fun deleteTest(testId: String) { viewModelScope.launch { repository.deleteTest(testId) } }
}
