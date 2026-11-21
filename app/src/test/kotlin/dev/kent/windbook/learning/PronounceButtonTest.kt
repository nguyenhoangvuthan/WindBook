package dev.kent.windbook.learning

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kent.windbook.core.model.Accent
import dev.kent.windbook.testing.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PronounceButtonTest {
    @get:Rule val main = MainDispatcherRule()
    @get:Rule val compose = createComposeRule()
    private val spoken = mutableListOf<String>()
    private fun engine(result: PronounceResult) = object : PronunciationEngine {
        override suspend fun speak(text: String): PronounceResult { spoken += text; return result }
    }

    @Test fun speaksTheSelectedPhrase() {
        val vm = PronunciationViewModel(engine(PronounceResult.Spoken))
        compose.setContent { PronounceButton("take into account", viewModel = vm) }
        compose.onNodeWithText("Pronounce").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(listOf("take into account"), spoken)
    }

    @Test fun disabledForLongSelection() {
        val vm = PronunciationViewModel(engine(PronounceResult.Spoken))
        compose.setContent { PronounceButton("one two three four five six seven eight nine", viewModel = vm) }
        compose.onNodeWithText("Pronounce").assertIsNotEnabled()
        compose.onNodeWithText("Select a word or a short phrase (up to 8 words) to pronounce.").assertIsDisplayed()
    }

    @Test fun missingVoiceShowsInstallDialog() {
        val vm = PronunciationViewModel(engine(PronounceResult.NoVoice(Accent.BRITISH)))
        compose.setContent { PronounceButton("account", viewModel = vm) }
        compose.onNodeWithText("Pronounce").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("No offline British English voice is installed. Install one to hear pronunciations.").assertIsDisplayed()
        compose.onNodeWithText("Install voice").assertIsDisplayed()
    }

    @Test fun unavailableEngineShowsAMessage() {
        val vm = PronunciationViewModel(engine(PronounceResult.NotReady))
        compose.setContent { PronounceButton("account", viewModel = vm) }
        compose.onNodeWithText("Pronounce").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("The speech engine is not available. Check that a text-to-speech engine is installed, then try again.").assertIsDisplayed()
    }
}
