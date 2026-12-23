# Built-in Reading Tests Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** After installing the app, the Learn tab offers full reading tests at once, with no file to add.

**Architecture:** Newly written tests are packed into one asset. The Learn view model passes it through the existing `ReadingTestsRepository.import`, which validates it and replaces a test only by a higher revision. The Learn screen follows draft A; the file picker goes away.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, Room 3, JUnit 4 with Robolectric; Python 3 standard library for the content tools.

**Spec:** `docs/superpowers/specs/2026-12-23-ready-to-use-learning-design.md`, sections 5, 6, 9 and 10 (part 1). Read it with this plan.

## How the owner's three principles shaped this plan

- **80/20.** The complaint is an empty Learn tab. Three checked tests and one asset solve it, so they are released first (Tasks 1 to 5). Seven more tests follow as content only (Task 6), with no code change.
- **Butterfly effect.** Small choices here reach saved data. New ids start with `updraft-`, so they never collide with the owner's imported `reading-1` to `reading-3` or their results. A wrong key can be corrected later by raising the revision, and past attempts keep their own copy of the test. No database, backup or permission changes.
- **5W1H.** Who: a Vietnamese learner who just installed the app. What: tests with answers explained. Why: nothing works today without a file from a computer. When: from the first opening of Learn, offline. Where: Learn, Reading. How: an asset loaded through the check that already exists.

## Global Constraints

- Branch `built-in-reading-tests` from `cover-retry`. Version code 23, name 0.1.22.
- No new Gradle dependency, no new permission, everything offline. `windbook.db` stays v11, `reading_tests.db` v1.
- Every interface string in `values/strings.xml` (English) and `values-vi/strings.xml` (Vietnamese).
- No text or title from the owner's books in git or in the app. `/home/kent/Library` is only read.
- No predicted band score. The app says it is not connected with the owners of IELTS.
- A Grammar switch is not shown until grammar lessons ship.
- Passages: 700 to 950 words, no run of 8 or more words shared with the owner's books except names and fixed terms, every fact from public sources, at least two for figures and dates.
- Commits: conventional prefix, no AI attribution. No push without the owner's request.
- CI before each code commit: `./gradlew :core:model:test :core:data:testDebugUnitTest :reader:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug`. Baseline 877 tests, lint 0 errors and 26 warnings. No new warnings.

## Review Focus

1. **A phone that already has the three imported tests.** They stay with their results, can still be deleted, and are not mistaken for the new ones. Tasks 1 and 2.
2. **The asset cannot be stored, for example with full storage.** Tests already there still work; with none, a message says what to do instead of an empty page. Task 1.
3. **Opening Learn for the first time.** No flash of the message before the tests appear, and no duplicates on the second opening. Task 1.
4. **An update corrects a test while an attempt on it is unfinished.** The attempt continues on its own copy. Task 1.
5. **Large text with long Vietnamese labels.** The result and the buttons of a card wrap and stay readable. Tasks 2 and 5.

## Files

| File | Change |
|---|---|
| `core/model/.../reading/ReadingTest.kt` (where `ReadingTest` is declared) | `builtInNumber` |
| `app/.../learning/reading/ReadingViewModel.kt` | loads the asset; import from a picked file removed |
| `app/.../learning/reading/ReadingHome.kt`, `ReadingLabels.kt` | draft A layout, names, topics |
| `app/.../learning/LearnScreen.kt` | switch labels |
| `app/.../settings/SettingsScreen.kt` | the "not connected" statement beside the licences |
| `app/.../di/AppModule.kt` | `TestFileOpener` replaced by `BuiltInTests` |
| `app/src/main/assets/learn/reading-tests.json` | new, packed |
| `content/reading/updraft-N.json` | new, reviewed source of each test |
| `tools/reading-tests/overlap.py`, `pack.py`; `tools/tests/` | copy check, stricter packing |

---

### Task 1: Load the built-in tests

**Files:**
- Modify: the file declaring `ReadingTest` in `core/model/src/main/kotlin/dev/kent/windbook/core/model/reading/`; `ReadingViewModel.kt`; `ReadingHome.kt` (only removal of the picker, `onAdd` and `ImportOutcomeDialog`); `AppModule.kt`; both `strings.xml`
- Create: `app/src/main/assets/learn/reading-tests.json` with `{"format": 1, "tests": []}` until Task 4
- Test: `ReadingRulesTest.kt`, `ReadingViewModelTest.kt`, `ReadingHomeTest.kt`

**Interfaces:**
- Produces: `val ReadingTest.builtInNumber: Int?` (`updraft-7` gives 7, anything else null); `fun interface BuiltInTests { fun open(): InputStream }`; `ReadingViewModel(repository, builtIn: BuiltInTests)`; `ReadingHomeState.unavailable: Boolean = false`.
- `tests` in the state is null until the asset has been handled, unless stored tests already exist.

- [ ] **Step 1: Write the failing tests**

```kotlin
// ReadingRulesTest
@Test fun onlyBuiltInTestsHaveANumber() {
    assertEquals(7, test.copy(id = "updraft-7").builtInNumber)
    for (id in listOf("reading-1", "updraft-", "updraft-x", "my-updraft-2")) assertNull(id, test.copy(id = id).builtInNumber)
}
```

In `ReadingViewModelTest`, `viewModel(vararg tests)` serves `ReadingTestJson.encodeFile(tests.toList())`:
  - `theBuiltInTestsAppearByThemselves`: the first non-null `state.tests` is already the full list, never an empty one.
  - `openingAgainAddsNothing`: two view models on one repository leave one test.
  - `earlierImportedTestsStay`: import `reading-a` first, serve `updraft-1`; both are listed and the finished attempt on `reading-a` is still in `finished`.
  - `aCorrectedTestDoesNotChangeAnUnfinishedAttempt`: start an attempt on revision 1, serve revision 2 with another prompt; `unfinished.single().test.revision` is 1 and `tests.single().revision` is 2.
  - `aFailureKeepsStoredTests`: opener throws `IOException`; with a stored test it is listed and `unavailable` is false; with none, `tests` is empty and `unavailable` is true.
  - Existing tests for starting and expired attempts use the served tests instead of `import(uri)`. The picker and outcome tests are deleted.

- [ ] **Step 2: Run** `./gradlew :core:model:test --tests '*ReadingRulesTest' :app:testDebugUnitTest --tests '*learning.reading*' --continue`. Expected: FAIL, unresolved `builtInNumber` and `BuiltInTests`.
- [ ] **Step 3: Implement.** The view model loads once in `init` on `Dispatchers.IO`; `CancellationException` is rethrown, any other failure or `ImportOutcome.Rejected` counts as unavailable. Remove `reading_add`, `reading_added`, `reading_not_a_file`, `reading_newer_file`, `reading_damaged_file`, `reading_too_large_file` and `reading_empty`. Add `reading_unavailable`: "The tests could not be loaded. Free up storage on this phone, then open the app again." / "Chưa tải được đề. Hãy giải phóng bộ nhớ máy rồi mở lại ứng dụng."
- [ ] **Step 4: Run** the command of Step 2. Expected: PASS.
- [ ] **Step 5: Run CI, then commit** `feat(app): load reading tests from the app itself`.

### Task 2: The new Learn layout

**Files:**
- Modify: `ReadingHome.kt`, `ReadingLabels.kt`, `LearnScreen.kt`, `SettingsScreen.kt`, both `strings.xml`
- Test: `ReadingHomeTest.kt`, `LearnScreenTest.kt`, the existing Settings licence test

**Interfaces:**
- Consumes: `builtInNumber`, `unavailable`.
- Produces: `@Composable fun ReadingTest.name(): String`; `fun topicRes(source: String): Int?` for exactly these `source` values: `cities`, `work`, `mind`, `nature`, `history`, `technology`, `health`, `science`, `education`, `space`, `money`, `language`. Task 3 may use no other value.

Order on the page: unfinished attempts; "Tests" / "Đề thi" with one card per test, built-in tests by number first, then imported ones; "How to answer" / "Cách làm bài" with the four question types; "Results" / "Kết quả".

A card shows the name, its topics joined by " · ", "3 passages · 40 questions · 60 minutes", "Full test" ("Do it again" once a full attempt is finished) and "Practise parts". That opens the existing passage and question-type choices plus "Words and grammar", one entry per passage with notes; the separate notes card goes away. The newest finished **full** attempt shows as "Correct: 28/40"; nothing is shown when no question counts. "Delete test" exists only when `builtInNumber` is null.

- [ ] **Step 1: Write the failing tests**
  - `testsComeBeforeTheLessons`: the top of "Tests" is above "How to answer".
  - `aBuiltInTestIsNamedByNumberAndCannotBeDeleted`: id `updraft-2`, title "ignored" shows "Test 2", no "Delete test".
  - `anImportedTestKeepsItsTitleAndCanBeDeleted`.
  - `topicsAreTranslatedAndUnknownOnesShownAsWritten`: sources `cities` and "Invented harbour book" show "Cities · Invented harbour book"; with `@Config(qualifiers = "vi-w411dp-h891dp")` "Thành phố · Invented harbour book".
  - `theCardShowsTheNewestFullResultOnly`: finished newest first are an exercise 5/5, full 28/40, full 20/40; the card shows "Correct: 28/40" and "Do it again".
  - `partsOfferPassagesTypesAndNotes`: replaces `aTestOffersTheExamExercisesAndNotes`, same callbacks.
  - `withLargeTextTheResultAndButtonsStayOnTheScreen`: `@Config(qualifiers = "vi-w360dp-h800dp", fontScale = 1.5f)`; the result, "Làm lại" and "Luyện từng phần" are displayed with right edges at most 360 dp.
  - `theMessageAppearsOnlyWhenNothingCouldBeLoaded`: shown for `tests = emptyList(), unavailable = true`; absent for `ReadingHomeState()`.
  - `LearnScreenTest`: switches are "Reading" and "Vocabulary"; no "Grammar" node.
  - Settings: the licence dialog contains "Updraft is not connected with the owners of IELTS."
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*learning*' --tests '*settings*'`. Expected: the new tests FAIL.
- [ ] **Step 3: Implement** with the existing `ReadingCard`, `Pill`, `SectionHeading` and `Link`. The name and the result share a `FlowRow`. Vietnamese: "Luyện đọc", "Từ vựng", "Đề %1$d", "Làm lại", "Luyện từng phần", "Từ và ngữ pháp", "Updraft không liên kết với đơn vị sở hữu IELTS."
- [ ] **Step 4: Run** the command of Step 2. Expected: PASS.
- [ ] **Step 5: Run CI, then commit** `feat(app): show tests first in Learn`.

### Task 3: Content tools

**Files:**
- Create: `tools/reading-tests/overlap.py`, `tools/tests/test_reading_overlap.py`
- Modify: `tools/reading-tests/pack.py`, `tools/tests/test_reading_pack.py`

**Interfaces:**
- Produces: `shared_runs(paragraphs: list[str], book_texts: Iterable[str], length: int = 8) -> set[str]`, comparing words normalised by `checks.norm`; command `overlap.py <library> <test.json>...`, which prints the passage id and the shared words, never a book title, and exits 1 when anything is shared.
- `pack.py` input: each passage has `facts`, a list of at least 2 `https://` addresses. It is not written to the packed file. `allowed` is an optional list of shared runs accepted as names or fixed terms.

- [ ] **Step 1: Write the failing tests**
  - `test_finds_a_run_of_eight_words_across_case_and_punctuation`; `test_seven_shared_words_are_accepted`; `test_a_run_does_not_cross_two_paragraphs`.
  - Packing: `test_needs_two_fact_sources`, `test_facts_and_allowed_are_not_shipped`, `test_id_must_be_updraft_and_a_number`, `test_unknown_topic_is_refused` (the 12 values of Task 2), `test_note_must_not_give_an_answer` (a note whose text contains a completion answer).
- [ ] **Step 2: Run** `python3 -m unittest discover -s tools/tests`. Expected: the new tests FAIL.
- [ ] **Step 3: Implement.** Collect the 8-word runs of the passages first, then stream the books, so memory stays small. Read EPUB text as `passages.py` does. PDFs are not compared; say so in the output.
- [ ] **Step 4: Run** the command of Step 2. Expected: PASS.
- [ ] **Step 5: Commit** `feat(tools): refuse copied passages and unsourced facts`.

### Task 4: Tests 1 to 3

**Files:**
- Create: `content/reading/updraft-1.json` to `updraft-3.json`; `app/src/test/kotlin/dev/kent/windbook/learning/reading/BuiltInTestsTest.kt`
- Modify: `app/src/main/assets/learn/reading-tests.json`
- Log: `.superpowers/reading-tests/review-built-in.md` (ignored)

| Test | Passage 1, easier | Passage 2, eight paragraphs | Passage 3, harder |
|---|---|---|---|
| 1 | `cities`: how cities stay cool | `history`: how railways gave the world standard time | `mind`: why people forget |
| 2 | `nature`: how mangroves protect a coast | `work`: how the shipping container changed ports | `technology`: how machines learned to read handwriting |
| 3 | `health`: sleep and night work | `education`: how children learn to read | `science`: how the metre was defined |

Questions: passage 1 has 5 True/False/Not Given, 3 multiple choice, 5 completion; passage 2 has 8 headings, 5 multiple choice; passage 3 has 6, 4 and 4.

- [ ] **Step 1: Write the failing test** `BuiltInTestsTest`: importing the real asset into an empty repository returns `ImportOutcome.Added(n, 0, 0)` with n at least 3; ids are `updraft-1` to `updraft-n` without gaps; every test has 3 passages and 40 questions; every `topicRes(source)` is not null; every passage has 21 notes; every question has both explanations.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*BuiltInTestsTest'`. Expected: FAIL, 0 tests in the asset.
- [ ] **Step 3: For each of the 9 passages:** collect facts from public sources and record their addresses in `facts`; write 700 to 950 words in own words; check each figure, date and name against two sources; run `overlap.py /home/kent/Library`.
- [ ] **Step 4: Draft questions** with `draft.py`. Read every question against its passage; accept, correct or replace it, and log why. For each multiple-choice question confirm that the three other options are wrong, and for each Not Given that the passage neither says nor denies it.
- [ ] **Step 5: Write the notes** (12 words, 6 phrases, 3 grammar points) and both explanations. No note gives an answer.
- [ ] **Step 6: Run a blind pass** of the local model over all 120 questions and read every disagreement again. Log the counts.
- [ ] **Step 7: Pack and check** with `python3 tools/reading-tests/pack.py app/src/main/assets/learn/reading-tests.json content/reading/updraft-*.json`, then the command of Step 2. Expected: "packed 3 tests", PASS.
- [ ] **Step 8: Run CI, then commit** `feat(content): add three reading tests`.

### Task 5: Verify and deliver 0.1.22

**Files:**
- Create: `docs/testing/built-in-reading-tests-checklist.md`
- Modify: `app/build.gradle.kts` (code 23, name 0.1.22), `AGENTS.md`

- [ ] **Step 1: Emulator, throwaway mode (`-read-only`).** Fresh release build in flight mode: open Learn, see three tests, finish one full test, open its result and evidence.
- [ ] **Step 2: Upgrade** from 0.1.20 with the three imported tests and one result: all six tests and the result are there. Then back up, reinstall and restore: tests, attempts and results return without duplicates.
- [ ] **Step 3: Screens** in Vietnamese and English, light and dark, at 100 % and 130 % text. Nothing cut off.
- [ ] **Step 4: Run CI and** `./gradlew :reader:connectedDebugAndroidTest`, which was not run for 0.1.21. Record every failure by name.
- [ ] **Step 5: Independent review** of the whole branch, including `cover-retry`; fix each Critical and Important finding with a failing test first.
- [ ] **Step 6: Export** the release APK and its SHA-256 to `publish/`, update `AGENTS.md` sections 8 and 9, commit `docs: record 0.1.22`. The owner decides on merge and push.

### Task 6: Tests 4 to 10

Starts after the owner has tried 0.1.22, so what they find wrong is not repeated seven times. Repeat Task 4, Steps 3 to 8, in batches of at most 3 tests, with these topics; each batch is one commit and can be one release.

| Test | Passage 1 | Passage 2 | Passage 3 |
|---|---|---|---|
| 4 | `money`: why people began to use coins | `space`: how satellites watch the weather | `language`: how languages disappear |
| 5 | `work`: open offices and attention | `nature`: how birds find their way | `science`: how vaccines were kept cold |
| 6 | `cities`: the return of the tram | `technology`: the history of the bicycle | `mind`: how habits form |
| 7 | `education`: learning by testing oneself | `health`: how clean water changed cities | `history`: how maps gained their north |
| 8 | `nature`: the life of a coral reef | `money`: how insurance began at sea | `technology`: why batteries wear out |
| 9 | `language`: how dictionaries were made | `cities`: living with floods | `space`: the search for other planets |
| 10 | `health`: walking and the brain | `work`: the origin of the weekend | `science`: how old trees record the climate |

- [ ] Before each batch, `BuiltInTestsTest` expects the new number of tests and fails; after packing it passes.

## Not in this plan

The dictionary and grammar (parts 2 and 3 of the spec, own plans) and publishing on the Play Store.
