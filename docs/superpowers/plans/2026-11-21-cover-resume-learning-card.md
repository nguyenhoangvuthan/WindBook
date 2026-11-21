# Cover Resume, Annotated AI Card and Pronunciation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Missing folder covers finish on their own each time the app opens, the AI card explains the selected phrase as an annotated sentence (translation on tap), and any word or short phrase can be pronounced with an offline British or American English voice.

**Architecture:** A: a `cover_misses` table (DB v11) stops cover-less books from being retried, and a `CoverResumer` reruns the normal folder scan for folders that still need covers, started from `MainActivity.onStart`. B: prompt version 2 returns new JSON fields, which `LearningAnswer` parses alongside the old v1 shape; the card renders v2 in the approved order. C: a `Pronouncer` singleton wraps the system `TextToSpeech`, with pure, testable policy functions; the accent lives in `LibraryPreferences`.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, Room 3 (`androidx.room3`), DataStore, Robolectric, framework `android.speech.tts.TextToSpeech`.

**Spec:** `docs/superpowers/specs/2026-11-21-cover-resume-learning-card-design.md`

## Global Constraints

- No new Gradle dependency (`gradle/libs.versions.toml` unchanged).
- Every user-visible string in both `app/src/main/res/values/strings.xml` and `values-vi/strings.xml`.
- No AI attribution in commits; this machine has no git identity, so commit with `GIT_AUTHOR_NAME/EMAIL` and `GIT_COMMITTER_NAME/EMAIL` set to the repo author (`git log -1 --format='%an <%ae>'`).
- CI before every code commit: `./gradlew :core:model:test :core:data:testDebugUnitTest :reader:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug`. Lint baseline 0 errors / 14 warnings; no new warnings. Known flake: `ReaderViewModelPdfTest.legacyReflow…` (rerun once).
- No INTERNET use besides the existing owner-initiated Gemini call; pronunciation is offline voices only.
- Branch: `cover-resume-learning-card` (already created; the spec is committed there).
- Owner's library `/home/kent/Library` (reachable from Waydroid) and `/run/media/kent/Document Stock/Library/` are read-only; book titles never go into git.

## Review Focus

1. The owner starts a manual scan while the automatic resume is running → the manual scan wins and the resumer does not start another folder afterwards in that session (Task 3 test `manualScanStopsTheResumeQueue`).
2. A folder whose tree grant was revoked → its scan fails fast and the resumer moves on to the next folder instead of stopping or looping (Task 3 test `failingFolderDoesNotBlockTheNext`).
3. A PDF selection (no `before`/`after` text) → the card header shows the quote alone, no crash, no empty quotes (Task 5 test `emptySurroundingsReturnQuoteOnly`).
4. The phone has only a Vietnamese voice, or only a network English voice → nothing is spoken with a wrong voice; the app explains and offers the installer (Task 7 test `rejectsVietnameseAndNetworkOnlyVoices`).
5. Answers saved by 0.1.9–0.1.15 (prompt v1) → still render in Notes, the card and Vocabulary, and saving a word from them still works (Task 4 test `parsesVersionOneAnswer`, Task 6 test `versionOneAnswerShowsOldSections`).

---

### Task 1: `cover_misses` table and DB v11

**Files:**
- Create: `core/data/src/main/kotlin/dev/kent/windbook/core/data/db/CoverMissMigration.kt`
- Modify: `core/data/src/main/kotlin/dev/kent/windbook/core/data/db/Entities.kt`, `SourceDao.kt`, `WindBookDatabase.kt` (version 11, entity, migration in both builders)
- Generated: `core/data/schemas/dev.kent.windbook.core.data.db.WindBookDatabase/11.json` (commit it)
- Test: `core/data/src/test/kotlin/dev/kent/windbook/core/data/db/CoverMissMigrationTest.kt`

**Interfaces:**
- Produces: `@Entity(tableName = "cover_misses") data class CoverMissEntity(@PrimaryKey @ColumnInfo(name="source_id") val sourceId: String, val size: Long?, val mtime: Long?, @ColumnInfo(name="recorded_at") val recordedAt: Long)` with a foreign key to `book_sources(id)` ON DELETE CASCADE.
- Produces on `SourceDao`: `@Upsert suspend fun upsertCoverMiss(miss: CoverMissEntity)`, `@Query("DELETE FROM cover_misses WHERE source_id = :sourceId") suspend fun deleteCoverMiss(sourceId: String)`, `@Query("SELECT * FROM cover_misses WHERE source_id = :sourceId") suspend fun coverMiss(sourceId: String): CoverMissEntity?`.
- Produces: `object CoverMissMigration : Migration(10, 11)` creating exactly the table Room expects (copy `createSql` from the exported 11.json).

- [ ] **Step 1: Write the failing test** `tenToElevenPreservesRowsAndAddsCoverMisses`, following `EpubAnnotationMigrationTest`: build v10 from `10.json`, insert one book, one `book_sources` row, one `learning_answers` row (with its annotation), set `user_version=10`, open with `WindBookDatabase.open`; assert the book, source and answer are unchanged, then `upsertCoverMiss(CoverMissEntity("s", 10, 20, 1))` and `coverMiss("s") == that entity`; deleting the source row removes the miss (cascade).
- [ ] **Step 2: Run it, expect FAIL** (no migration 10→11): `./gradlew :core:data:testDebugUnitTest --tests '*CoverMissMigrationTest*'`
- [ ] **Step 3: Add the entity, DAO methods, migration, bump `version = 11`,** register `CoverMissMigration` in `open` and `inMemory`; build once to export `11.json`.
- [ ] **Step 4: Run the test and `:core:data:testDebugUnitTest`, expect PASS.**
- [ ] **Step 5: Commit** `feat(data): remember folder books that have no cover`.

### Task 2: The cover loader records and skips misses

**Files:**
- Modify: `core/data/src/main/kotlin/dev/kent/windbook/core/data/BookSourcesRepository.kt`, `app/src/main/kotlin/dev/kent/windbook/folders/FolderCoverLoader.kt`
- Test: `app/src/test/kotlin/dev/kent/windbook/folders/FolderCoverLoaderTest.kt` (extend; it already has `noCovers`, `brokenSource`, `brokenMetadata`, `extracted`, `acquired`)

**Interfaces:**
- Consumes: Task 1 DAO methods.
- Produces on `BookSourcesRepository`:
  - `suspend fun recordCoverMiss(candidate: FolderCoverCandidate)`: upserts `CoverMissEntity(candidate.source.id, candidate.source.size, candidate.source.mtime, clock())` only if the candidate is still current (same check as `commitFolderMetadata`'s first two lines), in one write transaction.
  - `suspend fun hasMatchingCoverMiss(source: BookSourceEntity): Boolean`: true when a miss exists with equal `size` and `mtime`.
  - `commitFolderMetadata(...)` deletes the source's miss when `coverPath != null` and the commit is accepted.

Rules (spec, part A): record a miss only after `access.acquire` succeeded, when extraction returned no cover bytes **or** `metadata.read` returned a failure. An exception from `access.metadata`/`acquire` (permission, missing file, I/O) records nothing.

- [ ] **Step 1: Write the failing tests:**
  - `coverlessBookIsExtractedOnceAcrossRuns`: `noCovers = true`, one EPUB; run two separate scans (two `runId`s); assert `extracted == 1`.
  - `unparseableBookIsRememberedAsMiss`: `brokenMetadata = id`; two runs; `extracted == 1`.
  - `changedFileIsTriedAgain`: after a miss, rewrite the input file with different length (size changes on the next scan's `TreeDocument`); next run `extracted == 2`.
  - `accessFailureIsNotRemembered`: `brokenSource = id`; two runs; `acquired`/attempts happen in both runs and `coverMiss(id) == null`.
  - `laterCoverClearsTheMiss`: miss recorded, then `noCovers = false` and the file changes; after the run the book has a cover and `coverMiss(sourceId) == null`.
- [ ] **Step 2: Run, expect FAIL** (`extracted == 2` in the first two): `./gradlew :app:testDebugUnitTest --tests '*FolderCoverLoaderTest*'`
- [ ] **Step 3: Implement.** In `FolderCoverLoader.prepare`, return early when `books.hasMatchingCoverMiss(row)` is true and the book has no cover file; call `books.recordCoverMiss(candidate)` on the two miss paths (inside `NonCancellable`, like the commit).
- [ ] **Step 4: Run the loader tests and `FolderCoverRepositoryTest`, expect PASS.**
- [ ] **Step 5: Commit** `feat(app): skip cover extraction for books known to have no cover`.

### Task 3: Resume folders that still need covers when the app opens

**Files:**
- Create: `core/data/src/main/kotlin/dev/kent/windbook/core/data/folders/CoverResumer.kt`
- Modify: `FolderDao.kt` (query), `FolderRepository.kt` (`foldersNeedingCovers`), `FolderScanCoordinator.kt` (`activeRunId`), `app/.../di/AppModule.kt` (provide `CoverResumer`), `app/.../MainActivity.kt` (`onStart`)
- Test: `core/data/src/test/kotlin/dev/kent/windbook/core/data/folders/CoverResumerTest.kt`, extend `FolderRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 1 table.
- Produces:
  - `FolderRepository.foldersNeedingCovers(): List<String>` (ids, ordered by `display_location, id`). A connected folder (`disconnected_at IS NULL`) qualifies when its latest run's state is `INTERRUPTED`, or when it has a membership with `present = 1` whose book (`deleted_at IS NULL`, format EPUB or PDF, `kind = 'EXTERNAL'` source) has `cover_path IS NULL` and no `cover_misses` row with the source's current `size` and `mtime`. A folder with no run at all also qualifies only through the missing-cover rule. Calls `initialize()` first (which turns stale `RUNNING` into `INTERRUPTED`).
  - `FolderScanCoordinator.activeRunId(): String?`: the run id of the job in `active`, or null.
  - `class CoverResumer(private val folders: FolderRepository, private val scans: FolderScanCoordinator)` with `suspend fun resume()`. One resume at a time (a `Mutex.tryLock`; a second call while one is running returns immediately). If `scans.activeRunId() != null`, return. For each id from `foldersNeedingCovers()`: start a scan, wait until `scans.observe(id)` reports that run in a non-`RUNNING` state; if it ended `INTERRUPTED` and `activeRunId()` is now another run (the owner started one), stop the whole resume; an `INCOMPLETE`/`COMPLETE`/exception outcome moves on to the next folder.
  - Hilt: `@Provides @Singleton fun coverResumer(folders: FolderRepository, scans: FolderScanCoordinator) = CoverResumer(folders, scans)`.
  - `MainActivity`: `@Inject lateinit var coverResumer: CoverResumer` and `@Inject lateinit var appScope: CoroutineScope`; in `onStart()` launch `coverResumer.resume()` in `appScope` (not `lifecycleScope`, so leaving the screen does not cancel it).

- [ ] **Step 1: Write the failing tests** (Robolectric, same setup as `FolderScanCoordinatorTest`: in-memory DB, fake `TreeAccess`):
  - `FolderRepositoryTest.foldersNeedingCoversListsInterruptedAndMissingOnly`: four folders: interrupted run; complete run with a cover-less EPUB; complete run whose only cover-less EPUB has a matching miss; disconnected folder with an interrupted run. Expect exactly the first two ids.
  - `CoverResumerTest.resumesEachNeedyFolderInTurn`: two needy folders, enricher records `runId`s; after `resume()` both folders have one new `COMPLETE` run, started one after the other (second `startedAt` ≥ first run's finish).
  - `CoverResumerTest.doesNothingWhileAScanIsRunning`: start a scan with an enricher that suspends; `resume()` returns without starting any run.
  - `CoverResumerTest.manualScanStopsTheResumeQueue`: two needy folders; while the first auto run is blocked in the enricher, call `coordinator.start(second)` manually; release; assert no further run is started for the first folder and the resumer returns.
  - `CoverResumerTest.failingFolderDoesNotBlockTheNext`: the first folder's `children` flow throws `SecurityException`; the second folder still gets a `COMPLETE` run.
  - `CoverResumerTest.secondCallWhileResumingReturnsImmediately`.
- [ ] **Step 2: Run, expect FAIL** (classes and methods missing): `./gradlew :core:data:testDebugUnitTest --tests '*CoverResumerTest*' --tests '*FolderRepositoryTest*'`
- [ ] **Step 3: Implement** the DAO query (one SQL `SELECT DISTINCT f.id …` with `EXISTS` sub-queries for the two conditions), `foldersNeedingCovers`, `activeRunId`, `CoverResumer`, Hilt provider and `MainActivity.onStart`.
- [ ] **Step 4: Run the new tests, then the full CI command, expect PASS** (record counts).
- [ ] **Step 5: Commit** `feat(app): finish missing folder covers each time the app opens`.

### Task 4: Answer format version 2

**Files:**
- Modify: `core/data/src/main/kotlin/dev/kent/windbook/core/data/learning/LearningAnswer.kt`, `GeminiClient.kt` (`GeminiProtocol`), `app/src/main/kotlin/dev/kent/windbook/learning/LearningViewModel.kt` (`ANSWER_SYSTEM`)
- Test: `core/data/src/test/kotlin/dev/kent/windbook/core/data/learning/LearningAnswerTest.kt` (create), `GeminiClientTest.kt` (extend), `app/src/test/kotlin/dev/kent/windbook/learning/LearningViewModelTest.kt` (extend)

**Interfaces:**
- Produces: `data class LearningAnswer(val translation: String, val context: String, val words: List<LearningWord>, val grammar: String = "", val idioms: String = "", val meaning: String = "", val phrase: String = "", val ipa: String = "", val structure: String = "", val traps: String = "", val reply: String = "", val version: Int = 1)`. Existing call sites (`translation`, `grammar`, `idioms`, `context`, `words`) keep compiling.
- `LearningAnswer.parse(raw)`: if the object has a `meaning` key → version 2: required non-blank `meaning`, `phrase`, `structure`, `context`, `translation`; optional (may be blank or absent) `ipa`, `traps`, `reply`; each ≤ 12 000 chars; `words` as today. Otherwise version 1 exactly as today.
- `GeminiProtocol.PROMPT_VERSION = 2`; `GeminiProtocol.request(...)` adds `"responseMimeType": "application/json"` inside `generationConfig`.
- `LearningViewModel.ANSWER_SYSTEM` (v2): asks for a JSON object with fields in this order: `meaning` (one or two Vietnamese lines: the meaning of the selection in this sentence, not a dictionary list), `phrase` (canonical form, kind such as phrasal verb/idiom/collocation, one or two common collocates, register), `ipa` (IPA of the selection as pronounced in this sentence; empty if not English), `structure` (core subject–verb–object, clauses and what they attach to, the head noun of long noun phrases, what this/it/such refers to), `traps` (only real issues for Vietnamese learners: tense/aspect meaning, article reference, plural, word form; empty string if none), `context` (as today), `translation` (whole sentence in Vietnamese), `reply` (answer to the follow-up question if one was supplied, else empty), `words` (up to 12 term/meaning). Keep the existing safety sentences (untrusted source data, no invented quotes, cite only supplied locations, say when context is insufficient, each field under 3000 characters).

- [ ] **Step 1: Write the failing tests:** `parsesVersionTwoAnswer` (all fields, `version == 2`), `versionTwoAllowsEmptyTrapsIpaAndReply`, `versionTwoRejectsBlankMeaning` (throws), `parsesVersionOneAnswer` (today's JSON → `version == 1`, `grammar`/`idioms` kept), `requestAsksForJson` (`JSONObject(request).getJSONObject("generationConfig").getString("responseMimeType") == "application/json"`), and in `LearningViewModelTest` `acceptedAnswerIsStoredAsPromptVersionTwo`.
- [ ] **Step 2: Run, expect FAIL:** `./gradlew :core:data:testDebugUnitTest --tests '*LearningAnswerTest*' --tests '*GeminiClientTest*'` and `:app:testDebugUnitTest --tests '*LearningViewModelTest*'`
- [ ] **Step 3: Implement** the class, parser, protocol change and new system prompt.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(data): annotated-sentence answer format for the AI card`.

### Task 5: Sentence around the selection

**Files:**
- Create: `core/model/src/main/kotlin/dev/kent/windbook/core/model/SentenceContext.kt`
- Test: `core/model/src/test/kotlin/dev/kent/windbook/core/model/SentenceContextTest.kt`

**Interfaces:**
- Produces: `data class SentenceSpan(val prefix: String, val quote: String, val suffix: String)` and `fun sentenceAround(before: String, quote: String, after: String): SentenceSpan`. `prefix` is the part of `before` after its last sentence end (`.`, `!`, `?`, `…` followed by whitespace, or a line break); `suffix` is `after` up to and including its first sentence end. Both are trimmed of surrounding whitespace and collapsed internal whitespace; when no boundary exists, the whole side is used, capped at 200 characters next to the quote.

- [ ] **Step 1: Write the failing tests:** `trimsToSentenceBoundaries` (`before = "First one. We must "`, `quote = "take these costs into account"`, `after = " before we start. Next."` → `SentenceSpan("We must", "take these costs into account", "before we start.")`), `noBoundaryKeepsNearest200Chars`, `lineBreakEndsSentence`, `emptySurroundingsReturnQuoteOnly` (`SentenceSpan("", quote, "")`).
- [ ] **Step 2: Run, expect FAIL:** `./gradlew :core:model:test --tests '*SentenceContextTest*'`
- [ ] **Step 3: Implement `sentenceAround`.**
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(model): find the sentence around a selection`.

### Task 6: Annotated card layout

**Files:**
- Modify: `app/src/main/kotlin/dev/kent/windbook/learning/LearningCard.kt`, `values/strings.xml`, `values-vi/strings.xml`
- Test: `app/src/test/kotlin/dev/kent/windbook/learning/LearningCardTest.kt` (create, `createComposeRule`)

**Interfaces:**
- Consumes: `LearningAnswer` (Task 4), `sentenceAround` (Task 5).
- Produces: `@Composable fun LearningAnswerSections(answer: LearningAnswer, onWord: (LearningWord) -> Unit, enabled: Boolean = true, addedWords: Set<String> = emptySet(), pronounce: (@Composable () -> Unit)? = null)`. Version 1 renders exactly as today. Version 2 renders, in order: `reply` (only when non-blank), `meaning`, `phrase` with `ipa` on the same block, `structure`, `traps` (only when non-blank), `context` (collapsed toggle, as today), a `TextButton` "Translate whole sentence" that reveals `translation`, then vocabulary as today. `pronounce` is rendered next to the phrase block when non-null; Task 8 fills it from `LearningCard` with `{ PronounceButton(target.quote) }`, and `SavedLearningAnswers` passes null.
- `LearningCard`: the header shows `sentenceAround(target.epub?.before.orEmpty(), target.quote, target.epub?.after.orEmpty())` with the quote in bold (`AnnotatedString` + `SpanStyle(fontWeight = FontWeight.SemiBold)`), replacing the plain quote text.
- New strings (EN / VI): `ai_meaning` "Meaning here" / "Nghĩa ở câu này"; `ai_phrase` "Phrase" / "Cụm từ"; `ai_structure` "Sentence structure" / "Cấu trúc câu"; `ai_traps` "Watch out" / "Bẫy cho người Việt"; `ai_reply` "Answer" / "Trả lời"; `ai_translate_sentence` "Translate whole sentence" / "Dịch cả câu".

- [ ] **Step 1: Write the failing tests:** `translationHiddenUntilTapped` (v2 answer; translation text does not exist; click "Translate whole sentence"; it is displayed), `sectionsAppearInApprovedOrder` (top positions of meaning < phrase < structure < traps labels), `emptyTrapsIsHidden`, `replyShownFirstWhenPresent`, `versionOneAnswerShowsOldSections` (Translation/Grammar/Idioms labels exist).
- [ ] **Step 2: Run, expect FAIL:** `./gradlew :app:testDebugUnitTest --tests '*LearningCardTest*'`
- [ ] **Step 3: Implement the layout and strings.**
- [ ] **Step 4: Run the card tests, `LearningViewModelTest`, and lint, expect PASS.**
- [ ] **Step 5: Commit** `feat(app): annotated-sentence AI card with translation on tap`.

### Task 7: Pronunciation policy, accent preference and `Pronouncer`

**Files:**
- Create: `core/model/src/main/kotlin/dev/kent/windbook/core/model/Pronunciation.kt`, `app/src/main/kotlin/dev/kent/windbook/learning/Pronouncer.kt`
- Modify: `core/data/src/main/kotlin/dev/kent/windbook/core/data/LibraryPreferences.kt`
- Test: `core/model/src/test/kotlin/dev/kent/windbook/core/model/PronunciationTest.kt`, `core/data/src/test/kotlin/dev/kent/windbook/core/data/LibraryPreferencesTest.kt` (extend), `app/src/test/kotlin/dev/kent/windbook/learning/PronouncerTest.kt`

**Interfaces:**
- Produces in `:core:model`: `enum class Accent(val languageTag: String) { BRITISH("en-GB"), AMERICAN("en-US") }`; `fun isPronounceable(text: String): Boolean` (trimmed, contains a letter, ≤ 80 characters, ≤ 8 whitespace-separated words); `fun nextSpeechRate(previousText: String?, previousRate: Float?, previousAtMillis: Long?, text: String, nowMillis: Long): Float` = `0.6f` when the same text was spoken at `1.0f` within the last 4 000 ms, else `1.0f`.
- Produces in `LibraryPreferences`: `val accent: Flow<Accent>` (default `BRITISH`, key `stringPreferencesKey("pronunciation_accent")`, unknown value → `BRITISH`) and `suspend fun setAccent(accent: Accent)`.
- Produces in `:app`: `fun chooseVoice(voices: Collection<android.speech.tts.Voice>, accent: Accent): Voice?`: keep voices whose `locale.language == "en"` and `locale.country` matches the accent (`GB`/`US`), `!isNetworkConnectionRequired`, and whose `features` do not contain `TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED`; pick the highest `quality`, then the lowest `latency`. Returns null otherwise; never falls back to the other accent.
- Produces: `sealed interface PronounceResult { data object Spoken; data object TooLong; data object NotReady; data class NoVoice(val accent: Accent) }`, `interface PronunciationEngine { suspend fun speak(text: String): PronounceResult }`, and `@Singleton class Pronouncer @Inject constructor(@ApplicationContext context: Context, preferences: LibraryPreferences) : PronunciationEngine` (Hilt: `@Binds` or `@Provides` `PronunciationEngine` → `Pronouncer`). It creates one `TextToSpeech` lazily (waits up to 3 s for `onInit`; failure → `NotReady`), sets the chosen voice, applies `nextSpeechRate`, calls `speak(text, QUEUE_FLUSH, null, id)`. Hilt `LibraryPreferences` is already provided.

- [ ] **Step 1: Write the failing tests:** `PronunciationTest.acceptsWordsAndShortPhrases` ("take into account" true; 9 words false; 81 chars false; "  " false; "123" false), `PronunciationTest.secondTapWithinFourSecondsIsSlow` (0.6f at +3 999 ms; 1.0f at +4 001 ms; 1.0f after a slow play; 1.0f for different text); `LibraryPreferencesTest.accentDefaultsToBritishAndPersists`; `PronouncerTest.choosesBestOfflineVoiceForAccent` (build `Voice` objects: en-GB quality 400 offline, en-GB quality 500 offline, en-US 500 offline → the en-GB 500 one); `PronouncerTest.rejectsVietnameseAndNetworkOnlyVoices` (vi-VN offline + en-GB network-only + en-GB not-installed → null).
- [ ] **Step 2: Run, expect FAIL:** `./gradlew :core:model:test --tests '*PronunciationTest*' :core:data:testDebugUnitTest --tests '*LibraryPreferencesTest*' :app:testDebugUnitTest --tests '*PronouncerTest*'`
- [ ] **Step 3: Implement** the model functions, preference, `chooseVoice` and `Pronouncer`.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(app): offline English pronunciation with a chosen accent`.

### Task 8: Pronounce buttons and the accent setting

**Files:**
- Create: `app/src/main/kotlin/dev/kent/windbook/learning/PronounceButton.kt` (`PronunciationViewModel` + composable)
- Modify: `reader/epub/EpubNotesReader.kt` (selection dialog), `reader/pdf/PdfAnnotationUi.kt` (`PdfSelectionActions`), `learning/LearningCard.kt` (pass `pronounce` slot), `learning/VocabularyScreen.kt` (each row), `settings/SettingsScreen.kt` + `SettingsViewModel.kt`, both `strings.xml`
- Test: `app/src/test/kotlin/dev/kent/windbook/settings/SettingsScreenTest.kt`, `SettingsViewModelTest.kt`, `app/src/test/kotlin/dev/kent/windbook/learning/PronounceButtonTest.kt`

**Interfaces:**
- Consumes: `Pronouncer`, `PronounceResult`, `isPronounceable`, `Accent`, `LibraryPreferences.accent/setAccent` (Task 7).
- Produces: `@HiltViewModel class PronunciationViewModel @Inject constructor(engine: PronunciationEngine) : ViewModel()` with `val missingVoice: StateFlow<Accent?>` and `fun speak(text: String)`; `@Composable fun PronounceButton(text: String, modifier: Modifier = Modifier)`: a `TextButton` "Pronounce" disabled when `!isPronounceable(text)` (with the too-long hint as its content description and a short `bodySmall` hint below when disabled), plus an `AlertDialog` when `missingVoice != null` with "Install voice" launching `Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)` (catch `ActivityNotFoundException` and show the text only).
- Settings: `SettingsUiState.accent: Accent`, `SettingsViewModel.setAccent(accent)`, and a `SettingsGroup(stringResource(R.string.settings_pronunciation))` with two radio rows built exactly like the language rows (`selectable`, `Role.RadioButton`, 56 dp min height, trailing `RadioButton`). `SettingsScreen` gets `onAccentChange: (Accent) -> Unit = {}`.
- New strings (EN / VI): `pronounce` "Pronounce" / "Phát âm"; `pronounce_too_long` "Select a word or a short phrase (up to 8 words) to pronounce." / "Chọn một từ hoặc cụm ngắn (tối đa 8 từ) để phát âm."; `pronounce_no_voice` "No offline %1$s voice is installed. Install one to hear pronunciations." / "Máy chưa có giọng %1$s offline. Hãy cài một giọng để nghe phát âm."; `pronounce_install` "Install voice" / "Cài giọng"; `settings_pronunciation` "Pronunciation" / "Phát âm"; `accent_british` "British English" / "Anh-Anh"; `accent_american` "American English" / "Anh-Mỹ".

- [ ] **Step 1: Write the failing tests:** `SettingsScreenTest.accentChoiceShowsBothAccentsAndCallsBack` (British selected by default; clicking American calls back with `Accent.AMERICAN`), `SettingsViewModelTest.setAccentPersists`, `PronounceButtonTest.disabledForLongSelection`, `PronounceButtonTest.missingVoiceShowsInstallDialog` (fake `Pronouncer` result `NoVoice(BRITISH)`; dialog text and "Install voice" shown). The fake implements `PronunciationEngine` from Task 7.
- [ ] **Step 2: Run, expect FAIL:** `./gradlew :app:testDebugUnitTest --tests '*SettingsScreenTest*' --tests '*SettingsViewModelTest*' --tests '*PronounceButtonTest*'`
- [ ] **Step 3: Implement** the view model, composable, Settings group and the four placements (EPUB selection dialog next to "AI translate"; PDF action bar after the AI button; card phrase block through the `pronounce` slot with the selected quote; Vocabulary row next to Open/Delete using `row.word.term`).
- [ ] **Step 4: Run the full CI command, expect PASS** with lint at 0 errors / 14 warnings.
- [ ] **Step 5: Commit** `feat(app): pronounce buttons and British/American accent setting`.

### Task 9: Emulator verification, docs and build

**Files:**
- Create: `docs/testing/cover-resume-learning-card-checklist.md`
- Modify: `AGENTS.md` (§3 counts, §4 DB v11, §8 current state, §9 queue), `app/build.gradle.kts` (versionCode 17, versionName 0.1.16)

- [ ] **Step 1: Covers.** On the emulator (`Medium_Phone_API_37.0` or Waydroid), connect a folder of at least 100 synthetic EPUB/PDF files plus 3 EPUBs without a cover image; start a scan; force-stop the app while covers are still being prepared (`adb shell am force-stop dev.kent.windbook`); reopen; confirm the covers complete without touching Scan, and that a second reopen does not re-extract the 3 cover-less books (temporary `Log.d("WBDBG", …)`, removed before commit, or the run's progress counters).
- [ ] **Step 2: AI card.** With the owner's Gemini key (if present on the test device) select a phrase in an EPUB: sections appear in the approved order, translation only after the tap; open an answer saved by an older build: old layout. Without a key, verify the layout with a v2 payload through the existing saved-answer path in the test.
- [ ] **Step 3: Pronunciation.** With Google TTS and both English voices installed: British and American settings sound different; a second tap within 4 s is slower; with the English voice data removed, the install dialog appears and nothing is spoken.
- [ ] **Step 4: Record results** (pass/fail, device, what was not checked) in the checklist; screenshots stay in `.superpowers/checks/cover-resume-learning-card/` (ignored).
- [ ] **Step 5: Bump the version, run the full CI command, build `:app:assembleDebug`,** copy the APK to the main checkout `publish/Updraft-0.1.16-cover-resume-learning-card-debug.apk` with an adjacent `.sha256` (untracked).
- [ ] **Step 6: Update AGENTS.md** §3/§4/§8/§9 and commit `docs: record cover resume, annotated AI card and pronunciation` together with the version bump.
- [ ] **Step 7: Whole-branch review** by an independent reviewer, one fix pass with a failing test first for every Critical/Important finding, then report to the owner. Merging and pushing stay owner decisions.
