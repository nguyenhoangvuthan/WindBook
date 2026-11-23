package dev.kent.windbook.learning.speaking

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SpeakingPromptsTest {
    @Test fun allSixFamiliesHaveLocalizedSupportAndTwoEnglishExamples() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        fun localized(tag: String) = base.createConfigurationContext(Configuration(base.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(tag))
        })
        for (band in listOf(3,8,10,12,14,18)) {
            val en = speakingPrompt(localized("en"), band)
            val vi = speakingPrompt(localized("vi"), band)
            assertNotEquals(en.prompt, vi.prompt)
            assertEquals(en.prompt, vi.englishPrompt)
            assertTrue(vi.hints.size >= 2)
            assertEquals(2, vi.examples.distinct().size)
            assertEquals(en.examples, vi.examples)
            assertTrue(en.examples.all { it.isNotBlank() })
        }
    }
}
