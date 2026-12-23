package dev.kent.windbook.learning.reading

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kent.windbook.core.data.reading.ImportOutcome
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.data.reading.Reason
import dev.kent.windbook.core.model.reading.Attempt
import dev.kent.windbook.core.model.reading.ReadingTest
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.Score
import dev.kent.windbook.core.model.reading.score
import java.io.InputStream
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens the document the reader picked; throws when it is gone or access was withdrawn. */
fun interface TestFileOpener {
    fun open(uri: Uri): InputStream
}

data class ReadingHomeState(
    /** Null until the tests were read once, so nothing is called empty too early. */
    val tests: List<ReadingTest>? = null,
    val unfinished: List<Attempt> = emptyList(),
    /** Newest first. */
    val finished: List<Pair<Attempt, Score>> = emptyList(),
)

@HiltViewModel
class ReadingViewModel @Inject constructor(
    private val repository: ReadingTestsRepository,
    private val files: TestFileOpener,
) : ViewModel() {
    val state: StateFlow<ReadingHomeState> = combine(repository.tests, repository.attempts, repository.excluded) { tests, attempts, excluded ->
        val (finished, unfinished) = attempts.partition { it.submittedAt != null }
        ReadingHomeState(tests, unfinished, finished.map { it to score(it.questions, it.answers, excluded.of(it.test)) })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReadingHomeState())

    private val _outcome = MutableStateFlow<ImportOutcome?>(null)
    val outcome: StateFlow<ImportOutcome?> = _outcome.asStateFlow()

    private val _opened = Channel<String>(Channel.BUFFERED)
    /** Ids of attempts to show. */
    val opened: Flow<String> = _opened.receiveAsFlow()

    /** Full tests whose hour passed while the app was closed become results. */
    fun refresh() { viewModelScope.launch { repository.submitExpired() } }

    fun import(uri: Uri) {
        viewModelScope.launch {
            _outcome.value = try {
                withContext(Dispatchers.IO) { files.open(uri).use { repository.import(it) } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ImportOutcome.Rejected(Reason.DAMAGED)
            }
        }
    }

    fun dismissOutcome() { _outcome.value = null }

    fun start(testId: String, scope: Scope) {
        viewModelScope.launch { repository.start(testId, scope)?.let { _opened.send(it) } }
    }

    fun discard(attemptId: String) { viewModelScope.launch { repository.discard(attemptId) } }

    fun deleteTest(testId: String) { viewModelScope.launch { repository.deleteTest(testId) } }
}
