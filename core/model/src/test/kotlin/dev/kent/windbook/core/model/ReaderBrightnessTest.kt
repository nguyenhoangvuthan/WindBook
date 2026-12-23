package dev.kent.windbook.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderBrightnessTest {
    @Test fun thePhoneDecidesUnlessTheReaderSaysOtherwise() {
        assertNull(ReaderBrightness().window)
        assertEquals(0f, ReaderBrightness().dim, 0f)
        assertNull("the kept level must not leak through", ReaderBrightness(followPhone = true, level = 0).window)
        assertEquals(0f, ReaderBrightness(followPhone = true, level = 0).dim, 0f)
    }

    @Test fun theSliderNeverStepsBackAndEndsAtFullLight() {
        val all = (0..100).map { ReaderBrightness(false, it) }
        for ((a, b) in all.zipWithNext()) {
            assertTrue("${a.level}", b.window!! >= a.window!! && b.dim <= a.dim)
            assertTrue("each step does something: ${a.level}", b.window!! > a.window!! || b.dim < a.dim)
        }
        assertEquals(1f, all.last().window!!, 0f)
        assertEquals(0f, all.last().dim, 0f)
    }

    /** 0 would turn some screens off, and a page under more than 60 % black cannot be read. */
    @Test fun theDarkestPageCanStillBeRead() {
        val darkest = ReaderBrightness(false, 0)
        assertTrue(darkest.window!! > 0f)
        assertEquals(.6f, darkest.dim, .001f)
    }

    /** The black layer starts only where the phone's own light has reached its lowest. */
    @Test fun theLayerOnlyHelpsBelowTheMinimum() {
        for (level in 0..100) ReaderBrightness(false, level).let { if (it.dim > 0f) assertEquals(ReaderBrightness.MIN_WINDOW, it.window!!, 0f) }
    }

    @Test fun levelsOutsideTheSliderAreBroughtBack() {
        assertEquals(ReaderBrightness(false, 0).dim, ReaderBrightness(false, -5).dim, 0f)
        assertEquals(1f, ReaderBrightness(false, 500).window!!, 0f)
    }

    /** The slider shows the phone's own light while it decides, and never "darkest" for a phone at its minimum. */
    @Test fun thePhonesLightHasItsPlaceOnTheSlider() {
        for (level in 25..100) assertEquals(level, ReaderBrightness.levelOf(ReaderBrightness(false, level).window!!))
        assertEquals(25, ReaderBrightness.levelOf(0f))
        assertEquals(100, ReaderBrightness.levelOf(1f))
    }
}
