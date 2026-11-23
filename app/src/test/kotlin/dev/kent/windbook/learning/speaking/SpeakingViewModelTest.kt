package dev.kent.windbook.learning.speaking

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.kent.windbook.core.data.LibraryPreferences
import dev.kent.windbook.core.data.libraryDataStore
import dev.kent.windbook.core.data.learning.*
import dev.kent.windbook.core.model.*
import dev.kent.windbook.learning.LearningTarget
import dev.kent.windbook.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SpeakingViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val vm = SpeakingViewModel(context, LibraryPreferences(context.libraryDataStore), androidx.lifecycle.SavedStateHandle())
    private val target = LearningTarget("book","sha",epub=EpubTextAnchor(href="c.xhtml", locatorJson="{}", quote="One idea"))
    @After fun cleanup() = vm.close()
    @Test fun failedRecordingStartReleasesCancelledNetworkRequest() = runTest {
        vm.open(target)
        vm.choose(13)
        vm.start(false)
        vm.finish()
        vm.fetch = { _, _, _ -> CompletableDeferred<String>().await() }
        vm.passage()
        vm.beginRecording = { false }
        vm.start(true)
        assertFalse(vm.state.busy)
        assertTrue(vm.state.turn.canOpenExamples)
        vm.fetch = { _, _, _ -> "retry" }
        vm.passage()
        runCurrent()
        assertEquals("retry", vm.state.answer)
    }

    @Test fun savedTaskReopensAtPreparationAfterSpeakingOrReview() = runTest {
        for (completed in listOf(false, true)) {
            val handle = androidx.lifecycle.SavedStateHandle()
            val prefs = LibraryPreferences(context.libraryDataStore)
            val first = SpeakingViewModel(context, prefs, handle)
            first.open(target)
            first.choose(13)
            first.start(false)
            if (completed) first.finish()
            val restored = SpeakingViewModel(context, prefs, handle)
            assertEquals(target, restored.state.target)
            assertEquals(PracticePhase.PREPARE, restored.state.turn.phase)
            assertFalse(restored.state.turn.canOpenExamples)
            assertEquals(0, restored.state.recordings)
            restored.close()
            assertNull(SpeakingViewModel(context, prefs, handle).state.target)
            first.close()
        }
    }

    @Test fun gatesNetworkAndDiscardsOldReply() = runTest {
        var calls = 0
        val response = CompletableDeferred<String>()
        vm.fetch = { _, _, _ -> calls++; response.await() }
        vm.open(target)
        vm.choose(13)
        vm.passage()
        vm.start(false)
        vm.passage()
        vm.interrupt()
        vm.passage()
        assertEquals(0, calls)
        vm.start(false)
        vm.finish()
        vm.otherTopic()
        assertTrue(vm.state.otherVisible)
        assertEquals(0, calls)
        vm.passage()
        vm.passage()
        runCurrent()
        assertEquals(1, calls)
        vm.open(target.copy(fingerprint="replacement"))
        response.complete("Old answer")
        runCurrent()
        assertNull(vm.state.answer)
        assertFalse(vm.state.turn.canOpenExamples)
    }

    @Test fun failedOnlineAnswerKeepsOfflinePracticeAndCanRetry() = runTest {
        vm.open(target)
        vm.choose(8)
        vm.start(false)
        vm.finish()
        vm.fetch = { _, _, _ -> throw GeminiException(AiFailure.KEY) }
        vm.passage()
        runCurrent()
        assertEquals(AiFailure.KEY, vm.state.failure)
        vm.otherTopic()
        assertTrue(vm.state.otherVisible)
        vm.fetch = { _, _, _ -> "An example." }
        vm.passage()
        runCurrent()
        assertEquals("An example.", vm.state.answer)
        vm.start(false)
        assertFalse(vm.state.otherVisible)
        assertFalse(vm.state.answerVisible)
    }
}
