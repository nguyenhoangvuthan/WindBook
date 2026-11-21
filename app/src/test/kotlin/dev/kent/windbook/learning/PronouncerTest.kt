package dev.kent.windbook.learning

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import dev.kent.windbook.core.model.Accent
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PronouncerTest {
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
}
