package dev.kent.windbook.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PagesLeftTest {
    @Test fun countsThePagesAfterTheOneShown() {
        assertEquals(PagePlace(10, 0), parsePagePlace("\"4114,411.43,0\""))
        assertEquals(9, PagePlace(10, 0).left)
        assertEquals(0, parsePagePlace("4114,411.43,3703")!!.left)
        assertEquals(0, parsePagePlace("411,411.43,0")!!.left)
    }

    /** A long section would drift by whole pages with the rounded `innerWidth` of 411. */
    @Test fun longSectionsDoNotDrift() {
        assertEquals(PagePlace(1401, 700), parsePagePlace("576418,411.4286,288000"))
    }

    @Test fun anythingUnmeasuredIsUnknown() {
        for (bad in listOf(null, "null", "", "a,b,c", "100,0,0", "0,411,0", "NaN,411,0", "100,411")) assertNull(bad, parsePagePlace(bad))
    }

    @Test fun aPlaceIsKnownOnceTwoSamplesAgreeAndStaysWatchedUntilItRests() {
        val sampling = PageSampling(restMillis = 600)
        assertNull(sampling.observe(0, PagePlace(4, 0)))
        assertEquals(PagePlace(4, 0), sampling.observe(150, PagePlace(4, 0)))
        assertEquals("a late re-flow is unknown until it repeats", null, sampling.observe(300, PagePlace(5, 0)))
        assertEquals(PagePlace(5, 0), sampling.observe(450, PagePlace(5, 0)))
        assertEquals(false, sampling.rested(800))
        assertEquals(true, sampling.rested(950))
        assertNull(sampling.observe(1000, null))
        assertEquals(false, sampling.rested(5000))
    }
}
