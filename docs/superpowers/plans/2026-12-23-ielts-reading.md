# IELTS Reading Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The Learn tab teaches and tests IELTS Reading offline, with tests written on the computer by the local model from the owner's books, checked, and imported as one file.

**Architecture:** Python scripts pick passages, draft questions through the local llama-swap server, filter them and pack only reviewed questions into one JSON file. On the phone, pure rules (validation, marking, timing) live in `:core:model`; `:core:data` stores tests and attempts in a separate Room database and adds them to backups; `:app` adds the Learning and Exam screens.

**Tech Stack:** Python 3 standard library, llama-swap (`http://127.0.0.1:8080/v1`, model `code-think`), Kotlin, Compose, Hilt, Navigation3, Room 3, `org.json`, JUnit 4, Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-23-ielts-reading-design.md`

## Global Constraints

- Branch `ielts-reading`. Version 0.1.20, code 21. `windbook.db` stays at v11; new file `reading_tests.db`, version 1.
- No new Gradle dependency. `:core:model` stays pure Kotlin; JSON parsing uses `org.json` in `:core:data`.
- Every visible string in `values/strings.xml` and `values-vi/strings.xml`.
- Never commit book text, book titles, generated tests or page screenshots. Drafts, packs and review logs live in `.superpowers/reading-tests/`. Repository tests use invented text.
- `/home/kent/Library` is read-only. The model server is shared: wait until idle, never evict another model, never stop it.
- No band score anywhere. Results are correct answers out of the total.
- A full test: 3 passages, 40 questions (13, 13, 14), 60 minutes by the clock. Passages of 700 to 950 words, 2,150 to 2,750 per test.
- TDD. CI before every code commit: `./gradlew :core:model:test :core:data:testDebugUnitTest :reader:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug`. Lint baseline: 0 errors, 26 warnings.
- Commits: conventional prefix, no AI attribution. No push without the owner's request.

## Review Focus

1. The phone's clock moves back or the app is killed during a full test: the time left never exceeds 60 minutes and the test still ends. Pinned in Task 4.
2. A corrected test (higher revision) arrives while an attempt on the old one is unfinished: the attempt is marked against the version it started with. Pinned in Task 5.
3. A completion answer typed with a curly apostrophe, a hyphen variant, double spaces or a final full stop is accepted. Pinned in Task 4.
4. A damaged, huge or newer file is imported: nothing is saved and the message says why. Pinned in Task 5.
5. Marking keys as wrong until no question is left: the result shows "no questions counted", never a division by zero. Pinned in Task 4.

---

### Task 1: Draft and filter questions on the computer

**Files:** Create `tools/reading-tests/passages.py`, `draft.py`, `checks.py`; test `tools/tests/test_reading_checks.py`.

**Interfaces — produces:**
- `passages.py <library> <out.json>`: list of `{id, file, title, words, paragraphs[]}`; skips fiction folders, code, and passages whose first sentence starts with a conjunction, a pronoun or "this/these/such"; removes footnote marks.
- `checks.reject(question: dict, passage: dict, blind: str) -> str | None`: reason or `None`.
- `draft.py <passages.json> <id>... <out dir>`: one draft file per passage with every question, its reason if rejected, and the blind answer.
- Question JSON: `{id, type, prompt, options[], answers[], evidence, explain: {en, vi}}`, type one of `TFNG`, `CHOICE`, `COMPLETION`, `HEADING`.

- [ ] Write failing tests with an invented passage: evidence not verbatim → `"evidence"`; completion without exactly one gap → `"gap"`; answer over 3 words or not in the passage → `"answer"`; eight or more consecutive words copied from the passage → `"copied"`; repeated options → `"options"`; blind answer differs → `"blind"`; a good question → `None`.
- [ ] Run `python3 -m unittest discover -s tools/tests -p 'test_reading_*.py'`. Expected: fails, module missing.
- [ ] Implement the three scripts. One request per question type, thinking off, temperature 0.3, JSON schema, about twice the questions needed.
- [ ] Run the tests again. Expected: OK. Commit `feat(tools): draft IELTS reading questions with the local model`.

### Task 2: First test and its key review (stop point)

**Files:** Create `tools/reading-tests/pack.py`; test `tools/tests/test_reading_pack.py`. Output only in `.superpowers/reading-tests/`.

**Interfaces — produces:** `pack.py <reviewed dir> <out.json>`; refuses a question without `"review": "accepted"` or `"corrected"`, a test without 13, 13 and 14 questions, or with fewer than 2 TRUE, 2 FALSE or 2 NOT GIVEN. File: `{"format": 1, "tests": [{id, revision, title, passages: [{id, title, source, paragraphs[], questions[], notes[]}]}]}`; note: `{kind: WORD|PHRASE|GRAMMAR, text, meaning_vi, sentence}`.

- [ ] Failing tests for each refusal and one valid pack, then implement.
- [ ] Choose 3 passages from 3 different books. Trial `HEADING` on them; drop the type if fewer than half its keys are right.
- [ ] Read every surviving question against its passage: accept, correct or reject, with a reason in `review.md`.
- [ ] Pack test 1. Commit the script only: `feat(tools): pack reviewed IELTS reading tests`.
- [ ] **Stop and report to the owner:** counts drafted, filtered, rejected, corrected, and sample questions. The app work goes on only if a full test of 40 sound questions was reached.

### Task 3: Two fixes found while measuring speed

**Files:** Modify `library/LibraryViewModel.kt`, `library/LibraryScreen.kt`, `reader/metadata/EpubMetadataFastPath.kt`; tests `LibraryScreenTest.kt`, `LibraryViewModelTest.kt`, `EpubMetadataFastPathTest.kt`.

**Interfaces — produces:** `LibraryUiState.isLoading: Boolean = true`; the loaded state sets it to `false`.

- [ ] Failing test: `LibraryScreen(LibraryUiState())` does not show "Your library is empty"; with `isLoading = false, isLibraryEmpty = true` it does. Update the existing empty-library tests to pass `isLoading = false`.
- [ ] Failing test: an EPUB with `<meta name="cover" content="Images/cover.jpeg"/>` and an item with that `href` gets its cover (8 of 1,346 library EPUBs are written this way).
- [ ] Implement; in the fast path, a declared cover matches an item by id, or else by exactly one image `href`.
- [ ] CI, commit `fix(app): stop showing an empty library while it loads` and `fix(reader): find covers declared by path`.

### Task 4: Reading test rules

**Files:** Create `core/model/.../reading/ReadingTest.kt`, `Marking.kt`, `Attempt.kt`; tests beside them.

**Interfaces — produces:**
```kotlin
enum class QuestionType { TFNG, CHOICE, COMPLETION, HEADING }
enum class NoteKind { WORD, PHRASE, GRAMMAR }
data class Question(val id: String, val type: QuestionType, val prompt: String, val options: List<String>,
    val answers: List<String>, val evidence: String, val explainEn: String, val explainVi: String)
data class StudyNote(val kind: NoteKind, val text: String, val meaningVi: String, val sentence: String)
data class Passage(val id: String, val title: String, val source: String, val paragraphs: List<String>,
    val questions: List<Question>, val notes: List<StudyNote>)
data class ReadingTest(val id: String, val revision: Int, val title: String, val passages: List<Passage>)
fun validate(test: ReadingTest): String?                       // null when sound
fun isCorrect(question: Question, answer: String?): Boolean
sealed interface Scope { data object Full; data class OnePassage(val id: String); data class OneType(val type: QuestionType) }
fun questionsFor(test: ReadingTest, scope: Scope): List<Question>
data class Score(val correct: Int, val total: Int)
fun score(questions: List<Question>, answers: Map<String, String>, excluded: Set<String>): Score
const val FULL_TEST_MILLIS = 3_600_000L
fun remainingMillis(startedAt: Long, now: Long): Long          // clamped to 0..FULL_TEST_MILLIS
```
- [ ] Failing tests: Review Focus 3 and 5; each question type; empty answer is wrong; `remainingMillis` with `now < startedAt` is 3,600,000 and after 61 minutes is 0; `validate` rejects duplicate ids, an answer outside the options, evidence not in the passage, no questions.
- [ ] Implement, run `./gradlew :core:model:test`, commit `feat(model): add IELTS reading rules`.

### Task 5: Store and import

**Files:** Create `core/data/.../reading/ReadingTestsDatabase.kt`, `ReadingTestJson.kt`, `ReadingTestsRepository.kt`; tests beside them; modify `di/AppModule.kt`.

**Interfaces — consumes** Task 4. **Produces:**
```kotlin
// tables: tests(id, revision, title, payload, imported_at), attempts(id, test_id, title, scope, test_payload,
//   started_at, submitted_at, answers), excluded_questions(test_id, question_id)
sealed interface ImportOutcome { data class Added(val tests: Int, val updated: Int, val unchanged: Int); data class Rejected(val reason: Reason) }
enum class Reason { NOT_A_TEST_FILE, NEWER_FORMAT, DAMAGED, TOO_LARGE }     // limit 20 MB
class ReadingTestsRepository {
    val tests: Flow<List<ReadingTest>>; val attempts: Flow<List<Attempt>>
    suspend fun import(input: InputStream): ImportOutcome
    suspend fun start(testId: String, scope: Scope): String
    suspend fun answer(attemptId: String, questionId: String, value: String)
    suspend fun submit(attemptId: String); suspend fun discard(attemptId: String)
    suspend fun setExcluded(testId: String, questionId: String, excluded: Boolean)
    suspend fun deleteTest(id: String)
}
```
Attempts copy the test they started with, so results survive a new revision or a deleted test.
- [ ] Failing tests: Review Focus 2 and 4; higher revision replaces, same or lower does not; one bad test rejects the whole file; answers survive reopening the database; submitting twice keeps the first time.
- [ ] Implement, CI, commit `feat(data): store and import reading tests`.

### Task 6: Learn overview and import

**Files:** Create `app/.../learning/reading/ReadingHome.kt`, `ReadingViewModel.kt`; modify `LearnScreen.kt`, `navigation/Routes.kt`, `WindBookNavHost.kt`, both `strings.xml`; tests `ReadingHomeTest.kt`, `LearnScreenTest.kt`.

**Interfaces — produces:** keys `ReadingLessonKey(type)`, `ReadingNotesKey(testId, passageId)`, `ReadingAttemptKey(attemptId)`, `ReadingResultKey(attemptId)`. Learn has two segments, "IELTS Reading" and "My words"; the Notes shortcut opens "My words".
- [ ] Failing tests: both segments; saved words unchanged; no tests → explanation and "Add tests"; each import outcome shows its message; Learning listed before Exam; an unfinished attempt offers Resume and Discard.
- [ ] Implement with `OpenDocument`, CI, commit `feat(app): add IELTS Reading to the Learn tab`.

### Task 7: Taking a test

**Files:** Create `ReadingAttemptScreen.kt`, `ReadingAttemptViewModel.kt`; tests beside them.

- [ ] Failing tests: Passage and Questions switch and keep their scroll places; answers saved at once; time left shown for a full test, time used for an exercise; at zero the attempt is submitted and the result opens; opening an attempt whose hour has passed goes straight to the result; submitting with empty answers asks once; Back keeps the attempt.
- [ ] Implement, CI, commit `feat(app): take IELTS reading tests`.

### Task 8: Results

**Files:** Create `ReadingResultScreen.kt`; test `ReadingResultScreenTest.kt`.

- [ ] Failing tests: total, per passage and per type; the reader's answer, key and explanation in the app language; "Show in passage" marks the evidence; "This key is wrong" changes the score and can be undone; earlier attempts listed; no band shown.
- [ ] Implement, CI, commit `feat(app): show reading test results`.

### Task 9: Learning

**Files:** Create `ReadingLessons.kt`, `ReadingNotesScreen.kt`, `assets/learn/reading-lessons.json`; tests `ReadingLessonsTest.kt`, `ReadingNotesScreenTest.kt`.

- [ ] Failing tests: the asset has one lesson per question type with every field in English and Vietnamese; notes grouped as words, phrases and grammar with sentence, meaning and pronunciation button; a passage without notes says so.
- [ ] Write the lessons (what is asked, method, traps, worked example on an original text) and implement. CI, commit `feat(app): add IELTS reading lessons`.

### Task 10: Backup

**Files:** Modify `BackupSnapshot.kt` (`readingTests: String?`, `SNAPSHOT_FORMAT_VERSION = 2`), `SnapshotJson.kt`, `BackupRepository.kt`, `RestoreCoordinator.kt`; tests in the existing backup test classes.

**Interfaces — produces:** `ReadingTestsRepository.export(): String` and `merge(json: String)`. `merge` adds missing rows, keeps local ones and is idempotent. It runs before the main restore commit, so an interrupted restore can be repeated.
- [ ] Failing tests: round trip; a version 1 archive restores; the same archive twice changes nothing; a local attempt wins; a damaged section rejects the archive before any write.
- [ ] Implement, CI, commit `feat(data): back up reading tests`.

### Task 11: Remaining tests, verification and delivery

- [ ] Two more tests and the learning notes for all 9 passages, reviewed as in Task 2.
- [ ] Emulator gates of spec section 9, in both languages and at 130 % text, recorded in `docs/testing/ielts-reading-checklist.md`.
- [ ] Independent whole-branch review, one fix pass with failing tests first.
- [ ] Version 0.1.20 / 21; update `AGENTS.md`, roadmap; export the **release** APK, its checksum and the test file to `publish/`.
