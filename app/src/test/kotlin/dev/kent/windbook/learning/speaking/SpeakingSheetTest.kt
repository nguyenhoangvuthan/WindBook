package dev.kent.windbook.learning.speaking

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.data.LibraryPreferences
import dev.kent.windbook.core.data.libraryDataStore
import dev.kent.windbook.core.model.EpubTextAnchor
import dev.kent.windbook.learning.LearningTarget
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SpeakingSheetTest {
    @get:Rule val compose = createComposeRule()
    @Test fun longPreparationPassageCanBeReadToTheEnd() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val vm = SpeakingViewModel(ctx, LibraryPreferences(ctx.libraryDataStore), androidx.lifecycle.SavedStateHandle())
        val quote = (1..30).joinToString("\n") { "Synthetic sentence $it." }
        vm.open(LearningTarget("b","sha",epub=EpubTextAnchor(href="c",locatorJson="{}",quote=quote)))
        compose.setContent { SpeakingSheet(vm, onReturn = {}) }
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText(quote).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) {
            it(layouts)
        }
        org.junit.Assert.assertEquals(30, layouts.single().lineCount)
        compose.runOnIdle { vm.close() }
    }

    @Test fun shortSilentTurnUnlocksBothActionsWithoutOpeningEitherExample() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val vm = SpeakingViewModel(ctx, LibraryPreferences(ctx.libraryDataStore), androidx.lifecycle.SavedStateHandle())
        val target = LearningTarget("b","sha",epub=EpubTextAnchor(href="c",locatorJson="{}",quote="One synthetic passage"))
        vm.open(target)
        vm.choose(13)
        compose.setContent { SpeakingSheet(vm, onReturn = {}) }
        compose.onNodeWithText("Example on another topic").assertDoesNotExist()
        compose.onNodeWithText("Speak without recording").performScrollTo().performClick()
        compose.onNodeWithText(target.quote).assertDoesNotExist()
        compose.onNodeWithText("Finish turn").performClick()
        compose.onNodeWithText("Passage answer · Gemini online").assertExists()
        compose.onNodeWithText("Example on another topic").performScrollTo().performClick()
        compose.onNodeWithText("Switch topic").assertExists()
        compose.runOnIdle { vm.open(target.copy(fingerprint="new revision")) }
        compose.onNodeWithText("Example on another topic").assertDoesNotExist()
        compose.runOnIdle { vm.close() }
    }
}
