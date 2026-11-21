package dev.kent.windbook.learning

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import dev.kent.windbook.core.model.Accent
import java.util.Locale
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.kent.windbook.core.data.LibraryPreferences
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PronouncerTest {
    @get:Rule val tmp = TemporaryFolder()

    private class FakeBackend(override val voices: Set<Voice>?, val voiceResult: Int = TextToSpeech.SUCCESS) : SpeechBackend {
        val spoken = mutableListOf<String>()
        var shutdown = false
        override fun setVoice(voice: Voice) = voiceResult
        override fun setSpeechRate(rate: Float) {}
        override fun speak(text: String): Int { spoken += text; return TextToSpeech.SUCCESS }
        override fun shutdown() { shutdown = true }
    }
    private fun voice(name: String, tag: String, quality: Int, network: Boolean = false, installed: Boolean = true, latency: Int = Voice.LATENCY_NORMAL) =
        Voice(name, Locale.forLanguageTag(tag), quality, latency, network,
            if (installed) emptySet() else setOf(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))

    @Test fun choosesBestOfflineVoiceForAccent() {
        val best = voice("gb-high", "en-GB", Voice.QUALITY_VERY_HIGH)
        val voices = listOf(voice("gb-normal", "en-GB", Voice.QUALITY_HIGH), best, voice("us-high", "en-US", Voice.QUALITY_VERY_HIGH))
        assertEquals(best, chooseVoice(voices, Accent.BRITISH))
        assertEquals("us-high", chooseVoice(voices, Accent.AMERICAN)?.name)
    }

    @Test fun prefersLowerLatencyAtEqualQuality() {
        val fast = voice("fast", "en-US", Voice.QUALITY_HIGH, latency = Voice.LATENCY_LOW)
        assertEquals(fast, chooseVoice(listOf(voice("slow", "en-US", Voice.QUALITY_HIGH, latency = Voice.LATENCY_HIGH), fast), Accent.AMERICAN))
    }

    @Test fun rejectsVietnameseAndNetworkOnlyVoices() {
        val voices = listOf(voice("vi", "vi-VN", Voice.QUALITY_VERY_HIGH), voice("gb-net", "en-GB", Voice.QUALITY_VERY_HIGH, network = true),
            voice("gb-missing", "en-GB", Voice.QUALITY_VERY_HIGH, installed = false), voice("us", "en-US", Voice.QUALITY_VERY_HIGH))
        assertNull(chooseVoice(voices, Accent.BRITISH))
    }

    @Test fun lostEngineIsRecreatedOnceInsteadOfReportingAMissingVoice() = runTest {
        val prefs = LibraryPreferences(PreferenceDataStoreFactory.create(scope = backgroundScope) { java.io.File(tmp.root, "a.preferences_pb") })
        val lost = FakeBackend(voices = null)
        val fresh = FakeBackend(setOf(voice("gb", "en-GB", Voice.QUALITY_HIGH)))
        val queue = ArrayDeque(listOf(lost, fresh))
        val pronouncer = Pronouncer(prefs) { queue.removeFirstOrNull() }
        assertEquals(PronounceResult.Spoken, pronouncer.speak("account"))
        assertEquals(true, lost.shutdown)
        assertEquals(listOf("account"), fresh.spoken)
    }

    @Test fun rejectedVoiceIsNeverSpokenWithAnother() = runTest {
        val prefs = LibraryPreferences(PreferenceDataStoreFactory.create(scope = backgroundScope) { java.io.File(tmp.root, "b.preferences_pb") })
        val backends = List(3) { FakeBackend(setOf(voice("gb", "en-GB", Voice.QUALITY_HIGH)), voiceResult = TextToSpeech.ERROR) }
        val queue = ArrayDeque(backends)
        val pronouncer = Pronouncer(prefs) { queue.removeFirstOrNull() }
        assertEquals(PronounceResult.NotReady, pronouncer.speak("account"))
        assertEquals(emptyList<String>(), backends.flatMap { it.spoken })
    }
}
