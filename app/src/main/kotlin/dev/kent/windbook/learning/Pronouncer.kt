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

/** One system TextToSpeech for the app; pronounces a word or short phrase with the chosen English accent. */
@Singleton
class Pronouncer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: LibraryPreferences,
) : PronunciationEngine {
    private val lock = Mutex()
    private var tts: TextToSpeech? = null
    private var lastText: String? = null
    private var lastRate: Float? = null
    private var lastAt: Long? = null

    override suspend fun speak(text: String): PronounceResult = lock.withLock {
        val phrase = text.trim()
        if (!isPronounceable(phrase)) return PronounceResult.TooLong
        val engine = engine() ?: return PronounceResult.NotReady
        val accent = preferences.accent.first()
        val voice = chooseVoice(engine.voices.orEmpty(), accent) ?: return PronounceResult.NoVoice(accent)
        val now = System.currentTimeMillis()
        val rate = nextSpeechRate(lastText, lastRate, lastAt, phrase, now)
        engine.voice = voice
        engine.setSpeechRate(rate)
        if (engine.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString()) != TextToSpeech.SUCCESS)
            return PronounceResult.NotReady
        lastText = phrase; lastRate = rate; lastAt = now
        PronounceResult.Spoken
    }

    private suspend fun engine(): TextToSpeech? {
        tts?.let { return it }
        val ready = CompletableDeferred<Boolean>()
        val created = withContext(Dispatchers.Main) { TextToSpeech(context) { status -> ready.complete(status == TextToSpeech.SUCCESS) } }
        return if (withTimeoutOrNull(3_000) { ready.await() } == true) created.also { tts = it }
        else { created.shutdown(); null }
    }
}
