package dev.kent.windbook.reader

import android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.kent.windbook.core.model.ReaderBrightness
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderLightTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val window get() = compose.runOnIdle { compose.activity.window.attributes.screenBrightness }
    private val dark = ReaderBrightness(false, 0)
    private val bright = ReaderBrightness(false, 100)

    @Test fun onlyTheReaderHasItsOwnLight() {
        var open by mutableStateOf(false)
        var value by mutableStateOf<ReaderBrightness?>(null)
        compose.setContent { if (open) ReaderLight(value) }
        compose.runOnIdle { open = true }
        assertEquals("unknown yet: untouched", BRIGHTNESS_OVERRIDE_NONE, window, 0f)
        compose.runOnIdle { value = bright }
        assertEquals(1f, window, 0f)
        compose.runOnIdle { value = ReaderBrightness() }
        assertEquals("the phone takes over at once", BRIGHTNESS_OVERRIDE_NONE, window, 0f)
        compose.runOnIdle { value = dark }
        assertEquals(dark.window!!, window, 0f)
        compose.runOnIdle { open = false }
        assertEquals("leaving gives the light back", BRIGHTNESS_OVERRIDE_NONE, window, 0f)
    }

    /** While one book replaces another both readers are composed; the one that leaves must not undo the one that stays. */
    @Test fun theReaderThatLeavesDoesNotUndoTheOneThatStays() {
        var readers by mutableStateOf(listOf("a"))
        var value by mutableStateOf(dark)
        compose.setContent { readers.forEach { key(it) { ReaderLight(value) } } }
        assertEquals(dark.window!!, window, 0f)
        compose.runOnIdle { readers = listOf("a", "b") }
        compose.runOnIdle { value = bright }
        compose.runOnIdle { readers = listOf("b") }
        assertEquals(1f, window, 0f)
        compose.runOnIdle { readers = emptyList() }
        assertEquals(BRIGHTNESS_OVERRIDE_NONE, window, 0f)
    }

    @Test fun theDarkLayerLetsTouchesThroughAndSaysNothing() {
        var taps = 0
        compose.setContent {
            Box(Modifier.fillMaxSize().clickable { taps++ })
            ReaderLight(dark)
        }
        compose.onNodeWithTag(READER_DIM_TAG).assertIsDisplayed()
        compose.onRoot().performTouchInput { click(center) }
        assertEquals(1, taps)
    }

    @Test fun noLayerAboveTheMinimum() {
        compose.setContent { ReaderLight(bright) }
        compose.onNodeWithTag(READER_DIM_TAG).assertDoesNotExist()
    }

    private val darkIcons get() = compose.runOnIdle {
        androidx.core.view.WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView).isAppearanceLightStatusBars
    }

    @Test fun statusIconsSuitThePageAndGoBackWithTheReader() {
        var readers by mutableStateOf(listOf("a"))
        var page by mutableStateOf<Int?>(0xFF211D19.toInt())
        compose.setContent { readers.forEach { key(it) { ReaderStatusIcons(page) } } }
        assertEquals("light icons on a dark page", false, darkIcons)
        compose.runOnIdle { page = 0xFFFAF4E8.toInt() }
        assertEquals(true, darkIcons)
        compose.runOnIdle { page = 0xFF000000.toInt() }
        compose.runOnIdle { readers = listOf("a", "b") }
        compose.runOnIdle { readers = listOf("b") }
        assertEquals("the reader that leaves does not undo the one that stays", false, darkIcons)
        compose.runOnIdle { page = null }
        assertEquals("no page colour: the app's own light theme", true, darkIcons)
        compose.runOnIdle { page = 0xFF000000.toInt() }
        compose.runOnIdle { readers = emptyList() }
        assertEquals(true, darkIcons)
    }

    @Test fun aTouchThatChangesNothingKeepsNoOldLight() {
        val kept = mutableListOf<Int>()
        var value by mutableStateOf(ReaderBrightness(false, 50))
        compose.setContent { ReaderBrightnessControls(value) { new, keep -> value = new; if (keep) kept += new.level } }
        val slider = compose.onNode(hasSetTextAction().not() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.SetProgress))
        slider.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(10f) }
        compose.runOnIdle { assertEquals(listOf(10), kept); value = ReaderBrightness(false, 50) }
        slider.performTouchInput { click(center) }
        compose.runOnIdle { assertEquals("still 50", 50, value.level); assertEquals(false, 10 in kept.drop(1)) }
    }
}
