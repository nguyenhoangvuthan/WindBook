package dev.kent.windbook.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReaderControlsUiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun contentsAndOverflowActionsAreReachable() {
        var opened=0
        compose.setContent {ReaderOverlay(true,"Book",null,.5,false,{}, {},onContents={opened++})}
        compose.onNodeWithContentDescription("Contents").performClick()
        assertEquals(1,opened)
        compose.onNodeWithContentDescription("More reading options").performClick()
        compose.onNodeWithText("Bookmark this location").assertIsDisplayed()
        compose.onNodeWithText("Search in book").assertIsDisplayed()
        // Aa moved to the top bar; it must not be duplicated in the menu.
        compose.onNodeWithText("Reading appearance (Aa)").assertDoesNotExist()
    }
    @Test fun contentsOpenAtTheCurrentEntryAndMarkOnlyThatOne() {
        val entries=(1..80).map {dev.kent.windbook.core.model.ContentsEntry("e$it",if(it%2==0) "Exercises" else "Chapter $it",page=it)}
        compose.setContent {ReaderContentsList(entries,"e60") {}}
        compose.onNode(isSelected()).assertIsDisplayed().assertTextContains("Exercises")
        compose.onAllNodes(isSelected()).assertCountEquals(1)
        compose.onNodeWithText("Chapter 1").assertDoesNotExist()
    }
    /** The closed drawer stays composed, so a second opening must not keep the scroll position of the first. */
    @Test fun everyOpeningOfTheContentsShowsTheCurrentEntry() {
        val entries=(1..80).map {dev.kent.windbook.core.model.ContentsEntry("e$it","Chapter $it",page=it)}
        var opening by mutableStateOf(1)
        var current by mutableStateOf("e2")
        compose.setContent {ReaderContentsList(entries,current,opening) {}}
        compose.onNode(isSelected()).assertIsDisplayed()
        compose.runOnIdle {opening=2;current="e60"}
        compose.onNode(isSelected()).assertIsDisplayed().assertTextContains("Chapter 60")
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.runOnIdle {opening=3}
        compose.onNode(isSelected()).assertIsDisplayed()
    }
    @Test fun contentsWithoutACurrentEntryOpenAtTheTop() {
        compose.setContent {ReaderContentsList(listOf(dev.kent.windbook.core.model.ContentsEntry("a","Chapter 1",page=1)),null) {}}
        compose.onNodeWithText("Chapter 1").assertIsDisplayed().assertIsNotSelected()
    }
    @Test fun appearanceIsOneTapAwayForReflowableBooks() {
        var taps=0
        compose.setContent {ReaderOverlay(true,"Book",null,.5,false,{}, {},onAppearance={taps++})}
        compose.onNodeWithContentDescription("Reading appearance (Aa)").performClick()
        assertEquals(1,taps)
    }
    @Test fun pdfHasNoAppearanceButton() {
        compose.setContent {ReaderOverlay(true,"Book",null,.5,false,{}, {},
            pdfDisplay=dev.kent.windbook.core.model.EffectiveDisplay(dev.kent.windbook.core.model.PdfLayout.PAGED,false))}
        compose.onNodeWithContentDescription("Reading appearance (Aa)").assertDoesNotExist()
    }
    @Test fun twoAppearanceFieldsSurviveBeforeObservedValueCatchesUp() {
        var latest=dev.kent.windbook.core.model.ReaderTypography()
        compose.setContent {ReaderTypographySheet(dev.kent.windbook.core.model.ReaderTypography(),dev.kent.windbook.core.model.ReaderTypography(),{},
            onChange={edit,_->latest=edit(latest)})}
        compose.onNodeWithText("Literata").performScrollTo().performClick()
        compose.onNodeWithText("Black").performScrollTo().performClick()
        assertEquals(dev.kent.windbook.core.model.ReaderFont.LITERATA,latest.font)
        assertEquals(dev.kent.windbook.core.model.ReaderColors.DARK,latest.colors)
    }
    private fun sheet(book: dev.kent.windbook.core.model.ReaderTypography,onChange: ((dev.kent.windbook.core.model.ReaderTypography)->dev.kent.windbook.core.model.ReaderTypography,Boolean)->Unit={_,_->}) {
        compose.setContent {ReaderTypographySheet(book,dev.kent.windbook.core.model.ReaderTypography(),{},onChange)}
    }
    @Test fun scopeSelectorShowsTheSelectedSegmentAndItsHint() {
        sheet(dev.kent.windbook.core.model.ReaderTypography())
        compose.onNodeWithText("This book").assertIsSelected()
        compose.onNodeWithText("All books").assertIsNotSelected()
        compose.onNodeWithText("Only this book changes.").assertIsDisplayed()
        compose.onNodeWithText("All books").performClick()
        compose.onNodeWithText("All books").assertIsSelected()
        compose.onNodeWithText("Every book changes, except books you set separately.").assertIsDisplayed()
    }
    @Test fun textSizeShowsItsNumberOrThePublisherDefault() {
        sheet(dev.kent.windbook.core.model.ReaderTypography(size=120))
        compose.onNodeWithText("Text size · 120%").assertExists()
    }
    @Test fun unsetTextSizeSaysPublisherDefault() {
        sheet(dev.kent.windbook.core.model.ReaderTypography())
        compose.onNodeWithText("Text size · Publisher default").assertExists()
    }
    @Test fun lineHeightResetIsOnlyOfferedWhenAValueIsSet() {
        var latest=dev.kent.windbook.core.model.ReaderTypography(lineHeight=1.6)
        sheet(latest) {edit,_->latest=edit(latest)}
        compose.onNodeWithText("Reset line height").performScrollTo().performClick()
        assertEquals(0.0,latest.lineHeight!!,0.0)
    }
    @Test fun noLineHeightResetWhenUnset() {
        sheet(dev.kent.windbook.core.model.ReaderTypography())
        compose.onNodeWithText("Reset line height").assertDoesNotExist()
    }
    @Test fun keepOriginalFormattingSwitchTogglesTheField() {
        var latest=dev.kent.windbook.core.model.ReaderTypography()
        sheet(latest) {edit,_->latest=edit(latest)}
        compose.onNodeWithText("Keep original formatting").assertIsOff()
        compose.onNodeWithText("Keep original formatting").performScrollTo().performClick()
        assertEquals(true,latest.originalLayout)
    }
    @Test fun switchShowsOnWhenTheBookKeepsItsOriginalFormatting() {
        sheet(dev.kent.windbook.core.model.ReaderTypography(originalLayout=true))
        compose.onNodeWithText("Keep original formatting").assertIsOn()
    }
    @Test fun lineHeightShowsTheAppDefaultInCleanLayoutAndPublisherInOriginal() {
        sheet(dev.kent.windbook.core.model.ReaderTypography())
        compose.onNodeWithText("Line height · 1.5").assertExists()
        compose.onNodeWithTag(LINE_HEIGHT_SLIDER_TAG).assertIsEnabled()
    }
    @Test fun lineHeightIsPublisherDefaultAndDisabledWhenKeepingTheOriginal() {
        sheet(dev.kent.windbook.core.model.ReaderTypography(originalLayout=true))
        compose.onNodeWithText("Line height · Publisher default").assertExists()
        compose.onNodeWithTag(LINE_HEIGHT_SLIDER_TAG).assertIsNotEnabled()
    }
    @Test fun alignmentAndSoftDarkAreChosenByName() {
        var latest=dev.kent.windbook.core.model.ReaderTypography()
        sheet(latest) {edit,_->latest=edit(latest)}
        compose.onNodeWithText("Justified").assertIsSelected()
        compose.onNodeWithText("Left").performScrollTo().performClick()
        compose.onNodeWithText("Soft dark").performScrollTo().performClick()
        assertEquals(dev.kent.windbook.core.model.ReaderAlign.LEFT,latest.align)
        assertEquals(dev.kent.windbook.core.model.ReaderColors.SOFT_DARK,latest.colors)
    }
    @Test fun alignmentIsOffWhileTheBookKeepsItsOwnFormatting() {
        sheet(dev.kent.windbook.core.model.ReaderTypography(originalLayout=true))
        compose.onNodeWithText("Left").assertIsNotEnabled()
        compose.onNodeWithText("Justified").assertIsNotEnabled()
    }
    @Test fun noLayoutSwitchForFixedLayoutBooks() {
        compose.setContent {ReaderTypographySheet(dev.kent.windbook.core.model.ReaderTypography(),dev.kent.windbook.core.model.ReaderTypography(),{},{_,_->},reflowable=false)}
        compose.onNodeWithText("Keep original formatting").assertDoesNotExist()
    }
    @Test fun colourChipsCarrySwatches() {
        sheet(dev.kent.windbook.core.model.ReaderTypography())
        listOf("PAPER","SEPIA","SOFT_DARK","DARK").forEach {compose.onNodeWithTag("swatch:$it",useUnmergedTree=true).assertExists()}
    }
    @Test fun seekingCommitsOnceOnRelease() {
        val jumps=mutableListOf<Double>()
        compose.setContent {ReaderPositionSlider(.2, true) {jumps+=it}}
        compose.onNodeWithContentDescription("Reading position").performTouchInput {
            down(centerLeft + androidx.compose.ui.geometry.Offset(10f,0f))
            moveTo(centerRight - androidx.compose.ui.geometry.Offset(10f,0f))
        }
        assertTrue(jumps.isEmpty())
        compose.onNodeWithContentDescription("Reading position").performTouchInput {up()}
        assertEquals(1,jumps.size)
        assertTrue(jumps.single()>.8)
    }
    @Test fun cancelledDragDoesNotDisableNextTapOrAccessibilitySeek() {
        val jumps=mutableListOf<Double>()
        compose.setContent {ReaderPositionSlider(.2,true) {jumps+=it}}
        compose.onNodeWithContentDescription("Reading position").performTouchInput {down(center);moveTo(centerRight);cancel()}
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Reading position").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) {it(.7f)}
        assertEquals(1,jumps.size)
        compose.onNodeWithContentDescription("Reading position").performTouchInput {click(centerLeft + androidx.compose.ui.geometry.Offset(30f,0f))}
        assertEquals(2,jumps.size)
    }
    @Test fun idleSliderFollowsExternalPageChangesWithoutSeeking() {
        val fraction=androidx.compose.runtime.mutableDoubleStateOf(.1)
        val jumps=mutableListOf<Double>()
        compose.setContent {ReaderPositionSlider(fraction.doubleValue,true) {jumps+=it}}
        compose.runOnIdle {fraction.doubleValue=.9}
        compose.onNodeWithContentDescription("Reading position").assert(
            SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo,
                androidx.compose.ui.semantics.ProgressBarRangeInfo(.9f,0f..1f)))
        assertTrue(jumps.isEmpty())
    }
    @Test fun activeDragIgnoresExternalPositionAndCancelShowsNewestPage() {
        val fraction=androidx.compose.runtime.mutableDoubleStateOf(.1)
        val jumps=mutableListOf<Double>()
        compose.setContent {ReaderPositionSlider(fraction.doubleValue,true) {jumps+=it}}
        compose.onNodeWithContentDescription("Reading position").performTouchInput {down(center);moveTo(centerRight)}
        compose.runOnIdle {fraction.doubleValue=.6}
        compose.onNodeWithContentDescription("Reading position").performTouchInput {cancel()}
        compose.onNodeWithContentDescription("Reading position").assert(
            SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo,
                androidx.compose.ui.semantics.ProgressBarRangeInfo(.6f,0f..1f)))
        assertTrue(jumps.isEmpty())
    }
    @Test fun cancelledSeekDoesNotNavigate() {
        val jumps=mutableListOf<Double>()
        compose.setContent {ReaderPositionSlider(.2,true) {jumps+=it}}
        compose.onNodeWithContentDescription("Reading position").performTouchInput {
            down(center);moveTo(centerRight);cancel()
        }
        assertTrue(jumps.isEmpty())
    }

    @Test fun thePagesLeftSwitchBelongsToThePhoneAndIsAbsentFromSettings() {
        val changes=mutableListOf<Boolean>()
        val none=dev.kent.windbook.core.model.ReaderTypography()
        var inSettings by mutableStateOf(false)
        compose.setContent {androidx.compose.runtime.key(inSettings) {
            ReaderTypographySheet(none,none,{},{_,_->},globalOnly=inSettings,pagesLeft=true,onPagesLeft={changes+=it})
        }}
        compose.onNodeWithText("Show pages left").performScrollTo().assertIsOn().performClick()
        assertEquals(listOf(false),changes)
        compose.runOnIdle {inSettings=true}
        compose.onNodeWithText("Show pages left").assertDoesNotExist()
    }

    @Test fun doneClosesTheAppearanceSheet() {
        var closed=0
        val none=dev.kent.windbook.core.model.ReaderTypography()
        compose.setContent {ReaderTypographySheet(none,none,{closed++},{_,_->})}
        compose.onNodeWithText("Done").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(1,closed)
    }

    private val auto=dev.kent.windbook.core.model.ReaderBrightness()
    private fun sheet(value: dev.kent.windbook.core.model.ReaderBrightness?,globalOnly: Boolean=false,onChange: (dev.kent.windbook.core.model.ReaderBrightness,Boolean)->Unit={_,_->}) {
        val none=dev.kent.windbook.core.model.ReaderTypography()
        compose.setContent {ReaderTypographySheet(none,none,{},{_,_->},globalOnly=globalOnly,brightness=value,onBrightness=onChange)}
    }

    @Test fun movingTheBrightnessSliderTakesOverFromThePhone() {
        val changes=mutableListOf<Pair<dev.kent.windbook.core.model.ReaderBrightness,Boolean>>()
        sheet(auto) {value,done->changes+=value to done}
        compose.onNodeWithText("Use phone brightness").performScrollTo().assertIsOn()
        compose.onNodeWithContentDescription("Brightness").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) {it(10f)}
        val dark=auto.copy(followPhone=false,level=10)
        assertEquals("shown at once",dark to false,changes.first())
        assertTrue("and kept when the finger leaves",changes.last().second)
    }
    @Test fun thePhoneCanTakeTheBrightnessBack() {
        val changes=mutableListOf<Pair<dev.kent.windbook.core.model.ReaderBrightness,Boolean>>()
        sheet(auto.copy(followPhone=false,level=10)) {value,done->changes+=value to done}
        compose.onNodeWithText("Use phone brightness").performScrollTo().assertIsOff().performClick()
        assertEquals(listOf(auto.copy(followPhone=true,level=10) to true),changes)
    }
    @Test fun settingsHaveNoBrightness() {
        sheet(auto,globalOnly=true)
        compose.onNodeWithText("Use phone brightness").assertDoesNotExist()
    }
    @Test fun pdfViewOffersBrightnessToo() {
        compose.setContent {ReaderOverlay(true,"Book",null,.5,false,{}, {},
            pdfDisplay=dev.kent.windbook.core.model.EffectiveDisplay(dev.kent.windbook.core.model.PdfLayout.PAGED,false),brightness=auto)}
        compose.onNodeWithContentDescription("More reading options").performClick()
        compose.onNodeWithContentDescription("View").performClick()
        compose.onNodeWithText("Use phone brightness").assertIsDisplayed()
        compose.onNodeWithContentDescription("Brightness").assertIsDisplayed()
    }

    private fun phoneLight(value: Int)=android.provider.Settings.System.putInt(
        org.robolectric.RuntimeEnvironment.getApplication().contentResolver,android.provider.Settings.System.SCREEN_BRIGHTNESS,value)
    private fun sliderAt()=compose.onNodeWithContentDescription("Brightness").fetchSemanticsNode()
        .config[androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo].current

    @Test fun whileThePhoneDecidesTheSliderShowsThePhonesLight() {
        phoneLight(255)
        val changes=mutableListOf<dev.kent.windbook.core.model.ReaderBrightness>()
        sheet(auto.copy(level=0)) {value,_->changes+=value}
        assertEquals("not the darkest level kept from last night",100f,sliderAt(),0f)
        compose.onNodeWithText("Use phone brightness").performScrollTo().performClick()
        assertEquals("taking over changes nothing until the slider moves",listOf(auto.copy(followPhone=false,level=100)),changes)
    }
    @Test fun theReadersOwnLevelIsShownAsItIs() {
        phoneLight(255)
        sheet(auto.copy(followPhone=false,level=10))
        assertEquals(10f,sliderAt(),0f)
    }
}
