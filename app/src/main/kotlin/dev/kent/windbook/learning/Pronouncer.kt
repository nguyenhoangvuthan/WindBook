package dev.kent.windbook.learning

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kent.windbook.core.data.LibraryPreferences
import dev.kent.windbook.core.model.Accent
import dev.kent.windbook.core.model.isPronounceable
import dev.kent.windbook.core.model.nextSpeechRate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface PronounceResult {
    data object Spoken : PronounceResult
    data object TooLong : PronounceResult
    data object NotReady : PronounceResult
    data class NoVoice(val accent: Accent) : PronounceResult
}

interface PronunciationEngine {
    suspend fun speak(text: String): PronounceResult
}

/**
 * Offline English voice for the accent: same language and country, no network synthesis, installed; highest quality
 * first, then lowest latency. Never falls back to the other accent or another language.
 */
fun chooseVoice(voices: Collection<Voice>, accent: Accent): Voice? {
    val target = java.util.Locale.forLanguageTag(accent.languageTag)
    return voices.filter {
        it.locale.language == target.language && it.locale.country == target.country && !it.isNetworkConnectionRequired &&
            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
    }.sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.latency }).firstOrNull()
}

/** The few TextToSpeech calls the pronouncer needs; a seam so recovery can be tested without a real engine. */
interface SpeechBackend {
    val voices: Set<Voice>?
    fun setVoice(voice: Voice): Int
    fun setSpeechRate(rate: Float)
    fun speak(text: String): Int
    fun shutdown()
}

private class TtsBackend(private val tts: TextToSpeech) : SpeechBackend {
    override val voices: Set<Voice>? get() = tts.voices
    override fun setVoice(voice: Voice) = tts.setVoice(voice)
    override fun setSpeechRate(rate: Float) { tts.setSpeechRate(rate) }
    override fun speak(text: String) = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
    override fun shutdown() = tts.shutdown()
}

private suspend fun createTts(context: Context): SpeechBackend? {
    val ready = CompletableDeferred<Boolean>()
    val created = withContext(Dispatchers.Main) { TextToSpeech(context) { status -> ready.complete(status == TextToSpeech.SUCCESS) } }
    return if (withTimeoutOrNull(3_000) { ready.await() } == true) TtsBackend(created) else { created.shutdown(); null }
}

/**
 * One system TextToSpeech for the app; pronounces a word or short phrase with the chosen English accent. When the
 * engine process has died (no voice list) or refuses a call, the engine is recreated once; when the English voice
 * cannot be set, nothing is spoken rather than risk the engine's default (possibly Vietnamese) voice.
 */
@Singleton
class Pronouncer internal constructor(
    private val preferences: LibraryPreferences,
    private val backends: suspend () -> SpeechBackend?,
) : PronunciationEngine {
    @Inject constructor(@ApplicationContext context: Context, preferences: LibraryPreferences) : this(preferences, { createTts(context) })

    private val lock = Mutex()
    private var engine: SpeechBackend? = null
    private var lastText: String? = null
    private var lastRate: Float? = null
    private var lastAt: Long? = null

    override suspend fun speak(text: String): PronounceResult = lock.withLock {
        val phrase = text.trim()
        if (!isPronounceable(phrase)) return PronounceResult.TooLong
        val accent = preferences.accent.first()
        repeat(2) {
            val current = engine ?: backends()?.also { engine = it } ?: return PronounceResult.NotReady
            val voices = current.voices
            if (voices.isNullOrEmpty()) { reset(); return@repeat }
            val voice = chooseVoice(voices, accent) ?: return PronounceResult.NoVoice(accent)
            if (current.setVoice(voice) != TextToSpeech.SUCCESS) { reset(); return@repeat }
            val now = System.currentTimeMillis()
            val rate = nextSpeechRate(lastText, lastRate, lastAt, phrase, now)
            current.setSpeechRate(rate)
            if (current.speak(phrase) != TextToSpeech.SUCCESS) { reset(); return@repeat }
            lastText = phrase; lastRate = rate; lastAt = now
            return PronounceResult.Spoken
        }
        PronounceResult.NotReady
    }

    private fun reset() {
        engine?.shutdown()
        engine = null
    }
}
