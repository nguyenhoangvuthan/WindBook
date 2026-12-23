package dev.kent.windbook.reader

import dev.kent.windbook.core.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderTypographyAdapterTest {
    @OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)
    @Test fun percentageUsesReadiumMultiplierAndPublisherResetClearsOverride() {
        assertEquals(1.5,typographyPreferences(ReaderTypography(size=150),false).fontSize!!,0.0001)
        assertEquals(.8,typographyPreferences(ReaderTypography(size=80),false).fontSize!!,0.0001)
        assertNull(typographyPreferences(ReaderTypography(),false).fontSize)
    }

    @Test fun cleanLayoutIsTheDefaultAndSetsAppSpacing() {
        val prefs=typographyPreferences(ReaderTypography(),false)
        assertEquals(false,prefs.publisherStyles)
        assertEquals(org.readium.r2.navigator.preferences.TextAlign.JUSTIFY,prefs.textAlign)
        assertEquals(1.5,prefs.lineHeight!!,0.0001)
        assertEquals(.5,prefs.paragraphSpacing!!,0.0001)
        assertEquals(0.0,prefs.paragraphIndent!!,0.0001)
        assertEquals(true,prefs.hyphens)
    }
    @Test fun explicitLineHeightWinsInCleanLayoutAndZeroFallsBackToTheAppDefault() {
        assertEquals(1.8,typographyPreferences(ReaderTypography(lineHeight=1.8),false).lineHeight!!,0.0001)
        assertEquals(1.5,typographyPreferences(ReaderTypography(lineHeight=0.0),false).lineHeight!!,0.0001)
    }
    @Test fun leftAlignmentOnlyChangesCleanLayout() {
        assertEquals(org.readium.r2.navigator.preferences.TextAlign.START,typographyPreferences(ReaderTypography(align=ReaderAlign.LEFT),false).textAlign)
        assertEquals(org.readium.r2.navigator.preferences.TextAlign.JUSTIFY,typographyPreferences(ReaderTypography(align=ReaderAlign.JUSTIFY),false).textAlign)
        assertNull(typographyPreferences(ReaderTypography(align=ReaderAlign.LEFT,originalLayout=true),false).textAlign)
    }
    @Test fun softDarkIsADarkThemeWithWarmColoursOfItsOwn() {
        for(systemDark in listOf(true,false)) {
            val prefs=typographyPreferences(ReaderTypography(colors=ReaderColors.SOFT_DARK),systemDark)
            assertEquals(org.readium.r2.navigator.preferences.Theme.DARK,prefs.theme)
            assertEquals(0xFF211D19.toInt(),prefs.backgroundColor!!.int)
            assertEquals(0xFFD9CEBC.toInt(),prefs.textColor!!.int)
            assertEquals("the space around the page has the page's colour",0xFF211D19.toInt(),readerPageBackground(ReaderTypography(colors=ReaderColors.SOFT_DARK),systemDark))
        }
        for(colors in listOf(null,ReaderColors.SYSTEM,ReaderColors.PAPER,ReaderColors.SEPIA,ReaderColors.DARK)) {
            val prefs=typographyPreferences(ReaderTypography(colors=colors),true)
            assertNull(prefs.backgroundColor);assertNull(prefs.textColor)
        }
    }
    @Test fun softDarkKeepsTextLinksAndHighlightsReadable() {
        val page=0xFF211D19.toInt();val text=0xFFD9CEBC.toInt()
        assertTrue(contrast(text,page)>=7.0)
        assertTrue("Readium's night link colour, used with the original formatting",contrast(0xFF63CAFF.toInt(),page)>=4.5)
        val alpha=highlightAlpha(ReaderColors.SOFT_DARK)
        for(hex in HIGHLIGHT_COLORS) {
            val mark=androidx.core.graphics.ColorUtils.compositeColors((alpha.toInt(16) shl 24) or (android.graphics.Color.parseColor(hex) and 0xFFFFFF),page)
            assertTrue("text on $hex: ${contrast(text,mark)}",contrast(text,mark)>=4.5)
            assertTrue("$hex is still visible on the page: ${contrast(mark,page)}",contrast(mark,page)>=1.25)
        }
        assertEquals("other colours keep the highlight they had","80",highlightAlpha(ReaderColors.DARK))
        assertEquals("80",highlightAlpha(null))
    }
    @Test fun smallPrintOnThePageStaysReadableOnEveryColour() {
        for(colors in ReaderColors.entries) for(dark in listOf(false,true)) {
            val value=ReaderTypography(colors=colors)
            val page=readerPageBackground(value,dark)
            val print=androidx.core.graphics.ColorUtils.setAlphaComponent(readerPageText(value,dark),(255*SMALL_PRINT_ALPHA).toInt())
            assertTrue("$colors dark=$dark ${contrast(print,page)}",contrast(print,page)>=4.5)
        }
    }
    private fun contrast(a: Int,b: Int)=androidx.core.graphics.ColorUtils.calculateContrast(a,b)
    @Test fun originalLayoutLeavesPublisherStylesAlone() {
        val prefs=typographyPreferences(ReaderTypography(originalLayout=true),false)
        assertNull(prefs.publisherStyles)
        assertNull(prefs.textAlign)
        assertNull(prefs.lineHeight)
        assertNull(prefs.paragraphSpacing)
        assertNull(prefs.paragraphIndent)
        assertNull(prefs.hyphens)
        assertNull(typographyPreferences(ReaderTypography(originalLayout=true),false).fontSize)
    }
}
