package dev.kent.windbook.learning.speaking

import android.content.Context
import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kent.windbook.core.data.LibraryPreferences
import dev.kent.windbook.core.data.learning.*
import dev.kent.windbook.core.model.*
import dev.kent.windbook.learning.LearningTarget
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal data class SpeakingState(
    val target: LearningTarget? = null,
    val band: Int? = null,
    val turn: SpeakingPractice = SpeakingPractice(),
    val startedAt: Long = 0,
    val recording: Boolean = false,
    val audioFailed: Boolean = false,
    val recordings: Int = 0,
    val otherVisible: Boolean = false,
    val answerVisible: Boolean = false,
    val answer: String? = null,
    val busy: Boolean = false,
    val failure: AiFailure? = null,
)

@HiltViewModel
internal class SpeakingViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: LibraryPreferences,
    private val saved: SavedStateHandle,
) : ViewModel() {
    var state by mutableStateOf(SpeakingState())
        private set
    private val audio = SpeakingAudio(context)
    private var request: Job? = null
    private var generation = 0L
    private var preferenceWrite: Job? = null
    internal var clock: () -> Long = SystemClock::elapsedRealtime
    internal var fetch: suspend (String, String, Int) -> String = { quote, task, band ->
        val key = withContext(Dispatchers.IO) { GeminiKeyStore(context).read() } ?: throw GeminiException(AiFailure.KEY)
        GeminiClient().generate(key, speakingRequest(quote, task, band), SPEAKING_SYSTEM, maxTokens = 1024).text
    }

    internal var beginRecording: () -> Boolean = audio::start

    init {
        saved.get<Bundle>("speaking_anchor")?.practiceTarget()?.let(::open)
    }

    fun open(target: LearningTarget) {
        if (state.target == target) return
        close()
        saved["speaking_anchor"] = target.savedAnchor()
        state = SpeakingState(target = target)
        val token = generation
        viewModelScope.launch {
            preferenceWrite?.join()
            val saved = prefs.speakingTarget.first()
            if (token == generation && state.band == null) state = state.copy(band = saved)
        }
    }

    fun choose(band: Int) {
        if (speakingFamily(band) == null || state.target == null || state.band == band) return
        val target = state.target ?: return
        close()
        saved["speaking_anchor"] = target.savedAnchor()
        state = SpeakingState(target = target, band = band)
        preferenceWrite = viewModelScope.launch { prefs.setSpeakingTarget(band) }
    }

    fun start(record: Boolean) {
        if (state.band == null || state.target == null || state.turn.phase == PracticePhase.SPEAK) return
        audio.stopPlayback()
        if (record && !beginRecording()) {
            cancelRequest()
            state = state.copy(audioFailed = true, busy = false)
            return
        }
        cancelRequest()
        state = state.copy(turn = state.turn.startTurn(), startedAt = clock(), recording = record,
            audioFailed = false, otherVisible = false, answerVisible = false, busy = false, failure = null)
    }

    fun finish() {
        if (state.turn.phase != PracticePhase.SPEAK) return
        if (state.recording && !audio.stop(true)) {
            state = state.copy(turn = state.turn.cancelTurn(), recording = false, audioFailed = true)
            return
        }
        state = state.copy(turn = state.turn.finishTurn(), recording = false, recordings = audio.count)
    }

    fun interrupt() {
        audio.stopPlayback()
        if (state.turn.phase != PracticePhase.SPEAK) return
        audio.stop(false)
        state = state.copy(turn = state.turn.cancelTurn(), recording = false)
    }

    fun play(index: Int) {
        if (state.turn.canOpenExamples) state = state.copy(audioFailed = !audio.play(index))
    }

    fun otherTopic() {
        if (state.turn.canOpenExamples) state = state.copy(otherVisible = !state.otherVisible)
    }

    fun passage() {
        val target = state.target ?: return
        val band = state.band ?: return
        if (!state.turn.canOpenExamples || state.busy) return
        if (state.answer != null) {
            state = state.copy(answerVisible = !state.answerVisible)
            return
        }
        val token = generation
        state = state.copy(busy = true, failure = null)
        request = viewModelScope.launch {
            try {
                val result = fetch(target.quote, speakingPrompt(context, band).englishPrompt, band)
                if (generation == token) state = state.copy(answer = result, answerVisible = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == token) state = state.copy(failure = (e as? GeminiException)?.reason ?: AiFailure.RESPONSE)
            } finally {
                if (generation == token) state = state.copy(busy = false)
            }
        }
    }

    private fun cancelRequest() {
        generation++
        request?.cancel()
        request = null
    }

    fun close() {
        saved.remove<Bundle>("speaking_anchor")
        cancelRequest()
        audio.clear()
        state = SpeakingState()
    }

    override fun onCleared() = close()
}
