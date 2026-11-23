# Speaking from books implementation plan

Approved by the owner on 2026-11-23 for sequential execution. Implement on branch `speaking-from-books` from the approved design. This is a reader action and can ship independently of the Learn tab.

## Scope and working assumptions

- Reuse the EPUB and PDF selection anchors, existing Gemini transport and encrypted key. Use Android recording and playback APIs. Keep all interface strings in English and Vietnamese, and keep English learning examples in English in both locales.
- Approved retention: recordings, drafts and responses belong to the current practice session. Retain completed takes through rotation. On explicit session closure discard temporary audio, with its lifetime visible before recording. Reopening after process death starts at preparation. An interrupted recording never completes a turn. The last chosen target is a durable DataStore preference. Include it in the October 29 backup/export preference coverage when that work lands. This version needs no Room migration.
- Use synthetic passages and test audio for development. Run each task's focused tests RED, implement, run GREEN and run the repository CI command before each code commit. Keep the execution ledger under `.superpowers/sdd/speaking-from-books/`.

Paths below use the Kotlin package root `dev/kent/windbook` under the named module's `src/main/kotlin`. JVM tests mirror those paths under `src/test/kotlin`.

## 1. Practice turns and band targets

Add `core/model/SpeakingPractice.kt` within the `:core:model` package and `SpeakingPracticeTest.kt`. Define the six prompt families, exact half-band target selection, and preparation, speaking and review states. Store the exact target in `core/data/LibraryPreferences.kt`. An absent or invalid setting opens the target picker. Completion is an explicit action, including for a one-sentence unrecorded turn. Revealing hints, reaching the time limit, cancelling and permission changes cannot unlock examples by themselves.

Start with tests for every band boundary and for both sides of the first-turn rule. Representative assertions using the planned API:

```kotlin
val speaking = SpeakingPractice.initial().startTurn()
assertFalse(speaking.cancelTurn().canOpenExamples)
assertTrue(speaking.finishTurn().canOpenExamples)
assertFalse(SpeakingPractice.initial().canOpenExamples)
```

Run `./gradlew :core:model:test --tests '*SpeakingPracticeTest' :core:data:testDebugUnitTest --tests '*LibraryPreferencesTest'`. Add preference round-trip and legacy empty-store cases.

## 2. English prompts and the two independent examples

Add `learning/speaking/SpeakingPrompts.kt` in `:app` and `core/data/learning/SpeakingPrompt.kt` in `:core:data`. Add prompt, optional hint, follow-up and authored example resources in both app string files. Match the speaking task and target in all six families. Offer an alternative topic if the selection happens to share the bundled example's subject.

Use `GeminiClient.generate` with a dedicated plain-text system instruction. Serialize only the selected quote, English prompt and target as user data. Ask for an example grounded in the selected idea, with illustrative personal details attributed to the example speaker. Use the transport's existing length and response checks. Keep the learning card's JSON contract intact.

Add `SpeakingPromptsTest.kt` and `SpeakingPromptTest.kt`. Assert six complete resource families in EN/VI, English examples for both locales, and the exact outgoing user field set. Run `./gradlew :app:testDebugUnitTest --tests '*SpeakingPromptsTest' :core:data:testDebugUnitTest --tests '*SpeakingPromptTest'`. Trial two synthetic passages with different topics across the six families. Record grounding, prompt fit and language suitability separately. An unavailable key leaves live quality verification pending.

## 3. Session controller and local audio

Add `learning/speaking/SpeakingViewModel.kt` and `SpeakingAudio.kt` in `:app`, plus optional microphone permission and an explicitly optional microphone hardware feature in `app/src/main/AndroidManifest.xml`. Bind the session to the existing `LearningTarget` identity, including book revision and anchor. Drive the timer from a monotonic clock. Request microphone permission only on choosing to record. Write each take to its own app-private temporary file. Handle start/stop failures, release recorder/player handles on interruption, and preserve an earlier completed take if its replacement fails. Clean orphaned speaking files on a fresh process launch before recording.

Have the controller enforce the example gate even for a direct callback. Opening the offline example, requesting a hint, finishing a turn and rotating each produce zero network requests. An explicit passage request uses the stored key and existing client. Coalesce duplicate taps, invalidate stale responses after a passage or target change, and allow retry after a failure. Learners can open either example even after viewing the other.

Add `SpeakingViewModelTest.kt` and `SpeakingAudioTest.kt`. Use a fake clock, audio backend and Gemini exchange. Assert the outgoing call count, state and file ownership for denied permission, rapid taps, cancellation, backgrounding, stale responses and successive takes. Run `./gradlew :app:testDebugUnitTest --tests '*SpeakingViewModelTest' --tests '*SpeakingAudioTest'`.

## 4. Reader entry and session UI

Wire the action in `reader/epub/EpubNotesReader.kt`, `reader/pdf/PdfNotesReader.kt` and `reader/pdf/PdfAnnotationUi.kt` in `:app`. Add `learning/speaking/SpeakingSheet.kt`. Carry the selected anchor into the sheet and support returning to that occurrence in the reader. Respect the existing PDF text-selection capability check. Keep the reading position when closing practice. Preparation shows the passage, target and optional support. The speaking surface conceals the passage and both examples, including underlying reader content. Review exposes two separate actions. The passage button identifies Gemini and the online request before activation. Closing the examples and retrying returns to the speaking surface.

Add `SpeakingSheetTest.kt` and extend `reader/pdf/PdfSelectionActionsTest.kt`. Assert both examples are absent before the first completed turn, each opens in either order, a failed online request leaves offline practice usable, and a new passage resets the gate. Run `./gradlew :app:testDebugUnitTest --tests '*SpeakingSheetTest' --tests '*PdfSelectionActionsTest'`.

## 5. Integration, review and hand-off

Run the repository CI check and device suite:

```sh
./gradlew :core:model:test :core:data:testDebugUnitTest :reader:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug
./gradlew :reader:connectedDebugAndroidTest
```

On the emulator, exercise a synthetic EPUB and a selectable PDF through their normal selection menus. Verify return to the exact passage, denied microphone, two playable takes, rotation, interruption, force-stop/reopen, no key, offline mode and a live synthetic Gemini answer if available. Check both locales and large text. Compare lint to the branch baseline. Record emulator audio limitations and distinguish UI verification from audible playback. For learning evaluation, use a fresh passage and track the hints needed in a later owner trial.

Request independent branch review, with attention to accidental requests, recording lifetime, revision changes and example visibility. Give each critical or important fix a failing regression test. Update the testing checklist, roadmap and AGENTS.md with actual outcomes. The owner chooses merge and delivery after review.
