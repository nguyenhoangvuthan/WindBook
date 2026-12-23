package dev.kent.windbook.learning.reading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kent.windbook.core.data.reading.ReadingTestsRepository
import dev.kent.windbook.core.model.reading.Attempt
import dev.kent.windbook.core.model.reading.Scope
import dev.kent.windbook.core.model.reading.remainingMillis
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [now] is the phone's clock, which the owner can change; [elapsed] only ever runs forward. */
interface ReadingClock {
    fun now(): Long
    fun elapsed(): Long
}

sealed interface ReadingAttemptState {
    data object Loading : ReadingAttemptState
    data object Missing : ReadingAttemptState

    /** [millis] is the time left in a full test and the time used in an exercise. */
    data class Open(
        val attempt: Attempt,
        val answers: Map<String, String>,
        val millis: Long,
        /** The last save failed, for example because storage is full. */
        val notSaved: Boolean = false,
    ) : ReadingAttemptState

    /** Submitted: the result can be shown. */
    data object Finished : ReadingAttemptState
}

@HiltViewModel(assistedFactory = ReadingAttemptViewModel.Factory::class)
class ReadingAttemptViewModel @AssistedInject constructor(
    @Assisted private val attemptId: String,
    private val repository: ReadingTestsRepository,
    private val clock: ReadingClock,
    writeScope: CoroutineScope,
) : ViewModel() {
    private val _state = MutableStateFlow<ReadingAttemptState>(ReadingAttemptState.Loading)
    val state: StateFlow<ReadingAttemptState> = _state.asStateFlow()

    /** One writer keeps the order of answers. It outlives this screen, so leaving never loses the last one. */
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private var ticking: Job? = null
    private var submitting = false

    private var openedAt = 0L
    private var leftWhenOpened = 0L
    /** When the time on screen was last counted, or null while hidden. */
    private var countedAt: Long? = null
    private var unsavedTime = 0L

    init {
        writeScope.launch { for (write in writes) save(write) }
        viewModelScope.launch {
            repository.submitExpired()
            val attempt = repository.attempt(attemptId).first()
            _state.value = when {
                attempt == null -> ReadingAttemptState.Missing
                attempt.submittedAt != null -> ReadingAttemptState.Finished
                else -> {
                    openedAt = clock.elapsed()
                    leftWhenOpened = remainingMillis(attempt.startedAt, clock.now(), attempt.usedMillis)
                    ReadingAttemptState.Open(attempt, attempt.answers, if (attempt.scope == Scope.Full) leftWhenOpened else attempt.usedMillis)
                }
            }
        }
    }

    fun answer(questionId: String, value: String) {
        if (submitting || _state.value !is ReadingAttemptState.Open) return
        updateOpen { it.copy(answers = it.answers + (questionId to value)) }
        writes.trySend { repository.answer(attemptId, questionId, value) }
    }

    /** After a failed save every answer on screen is written again with the next one. */
    private suspend fun save(write: suspend () -> Unit): Result<Unit> = runCatching {
        val open = _state.value as? ReadingAttemptState.Open
        if (open?.notSaved == true) repository.answer(attemptId, open.answers)
        write()
    }.also { result -> updateOpen { it.copy(notSaved = result.isFailure) } }

    private fun updateOpen(change: (ReadingAttemptState.Open) -> ReadingAttemptState.Open) =
        _state.update { if (it is ReadingAttemptState.Open) change(it) else it }

    fun onShown() {
        countedAt = clock.elapsed()
        ticking?.cancel()
        ticking = viewModelScope.launch {
            while (true) {
                tick()
                delay(1_000)
            }
        }
    }

    fun onHidden() {
        ticking?.cancel()
        tick()
        countedAt = null
        saveTime()
    }

    /** Updates the time shown; a full test submits itself when nothing is left. */
    internal fun tick() {
        val open = _state.value as? ReadingAttemptState.Open ?: return
        val elapsed = clock.elapsed()
        val shown = countTime(elapsed)
        if (unsavedTime >= SAVE_TIME_EVERY) saveTime()
        if (open.attempt.scope == Scope.Full) {
            // The running clock still ends the test when the phone's clock was moved back.
            val left = minOf(remainingMillis(open.attempt.startedAt, clock.now()), leftWhenOpened - (elapsed - openedAt)).coerceAtLeast(0)
            updateOpen { it.copy(millis = left) }
            if (left == 0L) submit()
        } else {
            updateOpen { it.copy(millis = it.millis + shown) }
        }
    }

    private fun countTime(elapsed: Long): Long {
        val shown = countedAt?.let { elapsed - it } ?: 0
        if (countedAt != null) countedAt = elapsed
        unsavedTime += shown
        return shown
    }

    fun submit() {
        val open = _state.value as? ReadingAttemptState.Open ?: return
        if (submitting) return
        submitting = true
        countTime(clock.elapsed())
        saveTime()
        val submitted = CompletableDeferred<Result<Unit>>()
        writes.trySend { runCatching { repository.submit(attemptId, open.answers) }.also(submitted::complete).getOrThrow() }
        viewModelScope.launch {
            submitted.await().onSuccess { _state.value = ReadingAttemptState.Finished }.onFailure { submitting = false }
        }
    }

    private fun saveTime() {
        val millis = unsavedTime
        unsavedTime = 0
        if (millis > 0) writes.trySend { repository.addTime(attemptId, millis) }
    }

    override fun onCleared() { writes.close() }

    @AssistedFactory interface Factory { fun create(attemptId: String): ReadingAttemptViewModel }

    private companion object { const val SAVE_TIME_EVERY = 10_000L }
}
