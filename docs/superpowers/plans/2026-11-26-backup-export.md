# Backup, restore and note export Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Save all durable Updraft data to one ZIP through the system file picker, restore it additively on this or another device, and export notes as Markdown.

**Architecture:** A pure snapshot model and restore planner in `:core:model`; generic row capture, JSON codec, bounded ZIP and an atomic restore coordinator in `:core:data`; Settings and Notes UI in `:app`. Capture reads every durable table as raw rows, so no column or unknown JSON key is lost. Restore inserts rows, never overwrites local ones, and remaps primary keys deterministically when they conflict.

**Tech Stack:** Kotlin, Room 3.0.3 (`androidx.room3`), DataStore Preferences 1.2.1, `org.json`, `java.util.zip`, SAF (`ActivityResultContracts.CreateDocument` / `OpenDocument`), Compose, Robolectric.

**Spec:** `docs/superpowers/specs/2026-10-29-reading-priorities-design.md` section 4 (approved 2026-10-29). Learning tables follow `docs/superpowers/specs/2026-11-26-book-grammar-design.md` sections 2 and 8 (approved 2026-11-26). This plan replaces section C of `docs/superpowers/plans/2026-10-29-reading-priorities.md`, which was written for database v8.

## Global Constraints

- Branch `backup-export` from `learn-tab` (`f82afc3`); it ships with the Learn tab as versionCode 19 / versionName `0.1.18`.
- Database stays at **v11**. No migration in this plan.
- No new Gradle dependency, and no new module dependency on `kotlinx-serialization` (it is `:app`-only today). JSON in `:core:data` uses `org.json`, as `BookPreferencesCodec` does.
- Backup never sends anything over the network and never reads `noBackupFilesDir` (the Gemini key lives in `noBackupFilesDir/gemini-key.enc`).
- "No passwords, grants or private diagnostic files are collected." Persisted SAF grants are never synthesized on restore.
- "First release uses an additive restore that retains current library data; there is no silent Replace library operation."
- "Repeating the identical archive is idempotent and preserves subsequent local edits. Matching SHA alone cannot collapse distinct revisions/encoding history."
- "Reject unsupported future snapshot versions without mutation."
- "Do not imply that Markdown alone is a restorable backup." "Correctly escape Markdown and retain Vietnamese Unicode."
- "No scheduled backup, sync, cloud integration or automatic outbound sharing."
- Every user-visible string in `values/strings.xml` and `values-vi/strings.xml`. No new lint warning.
- Commits: conventional prefix, repo author via env vars, **no AI trailer** (AGENTS rule 2). Never push.
- CI before each code commit: `./gradlew :core:model:test :core:data:testDebugUnitTest :reader:testDebugUnitTest :app:testDebugUnitTest :app:lintDebug`
- Test archives that contain personal data never enter git; tests use synthetic rows only.

**Rulings that refine the October 29 design (record in the ledger):**
- Archive is a plain ZIP named `Updraft-backup-YYYY-MM-DD.zip` (MIME `application/zip`) instead of `.windbook`, because of the Updraft rename and because pickers filter by MIME.
- Covers referenced by books are always included (they are small); book files only with "Include imported books".
- Global preferences restore only keys absent locally; the app language restores only when the current choice is "System". Local values always win, matching the additive rule.
- AI learning summaries (`learning_preparations`, `learning_summaries`) are backed up because they cost requests to regenerate. `pdf_contents`, `cover_misses` and `scan_runs` are omitted as derived or operational.
- Idempotency uses a ledger of applied archive ids in DataStore (`restored_archives`) plus row-equality reuse, so no schema change is needed.

## Review Focus

1. A restore that contains a book the device already holds under a different id (same SHA, imported separately). Expected: no merge, both remain, the preview names it as a possible duplicate. Test in Task 2.
2. Restored books from an external folder or without an included file. Expected: opening shows the existing Reconnect state, and `CoverResumer` never starts a scan for a restored, disconnected folder. Tests in Tasks 2 and 4.
3. The output stream fails halfway through writing (SAF destination full or revoked). Expected: an error, no "saved" message, and the partial document is deleted. Test in Task 3 (stream) and Task 5 (document cleanup).
4. A folder scan is running when the learner confirms a restore. Expected: the scan is stopped and joined before any row is written, so it cannot write rows against remapped ids. Test in Task 4.
5. Vietnamese text, emoji, a 65,536-character note and raw preference/anchor JSON with unknown keys. Expected: byte-exact round trip. Test in Task 1.

---

## File Structure

| File | Responsibility |
|---|---|
| `core/model/.../backup/BackupSnapshot.kt` | `CellValue`, `Row`, `PreferenceEntry`, `BackupSnapshot`, `TableSpec`, `BackupTables` |
| `core/model/.../backup/RestorePlanner.kt` | Pure planning: reuse, remap, conflicts, preview |
| `core/model/.../notes/MarkdownNotes.kt` | Pure Markdown rendering of notes |
| `core/data/.../backup/SnapshotCapture.kt` | Consistent raw-row capture from Room and DataStore |
| `core/data/.../backup/SnapshotJson.kt` | `org.json` codec for `BackupSnapshot` |
| `core/data/.../backup/BackupArchive.kt` | ZIP writer and bounded validating reader |
| `core/data/.../backup/RestoreCoordinator.kt` | Staging, quiescing, atomic publish, cleanup, ledger |
| `core/data/.../backup/BackupRepository.kt` | Facade used by the app |
| `app/.../backup/BackupViewModel.kt`, `BackupSection.kt` | Settings flows and dialogs |
| `app/.../notes/NotesExport.kt` | Notes "Export Markdown" dialog |

`...` is `src/main/kotlin/dev/kent/windbook/core/model`, `.../core/data` or `.../app` (package `dev.kent.windbook`) as the module implies. Tests mirror the paths under `src/test`.

---

### Task 1: Snapshot model, table inventory, capture and JSON codec

**Files:**
- Create: `core/model/.../backup/BackupSnapshot.kt`, `core/data/.../backup/SnapshotCapture.kt`, `core/data/.../backup/SnapshotJson.kt`
- Test: `core/model/src/test/.../backup/BackupTablesTest.kt`, `core/data/src/test/.../backup/SnapshotCaptureTest.kt`, `core/data/src/test/.../backup/SnapshotJsonTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  sealed interface CellValue { data object Null; data class Integer(val v: Long); data class Real(val v: Double); data class Text(val v: String); class Blob(val v: ByteArray) /* equals by content */ }
  typealias Row = Map<String, CellValue>
  enum class PreferenceType { STRING, INT, LONG, BOOLEAN, FLOAT, DOUBLE, STRING_SET }
  data class PreferenceEntry(val key: String, val type: PreferenceType, val value: String) // STRING_SET as JSON array text
  data class ForeignRef(val column: String, val table: String, val parentColumn: String = "id")
  data class TableSpec(val name: String, val primaryKey: List<String>, val foreignKeys: List<ForeignRef>, val remappableId: String? /* single TEXT pk column */)
  object BackupTables { val DURABLE: List<TableSpec>; val OMITTED: Set<String> } // DURABLE in parent-first order
  data class BackupSnapshot(val formatVersion: Int, val archiveId: String, val createdAt: Long, val appVersion: String,
      val databaseVersion: Int, val tables: Map<String, List<Row>>, val preferences: List<PreferenceEntry>, val appLanguageTag: String?)
  const val SNAPSHOT_FORMAT_VERSION = 1
  class SnapshotCapture(db: WindBookDatabase, store: DataStore<Preferences>) { suspend fun capture(archiveId: String, appVersion: String, languageTag: String?, now: Long): BackupSnapshot }
  object SnapshotJson { fun encode(s: BackupSnapshot): String; fun decode(text: String): BackupSnapshot /* throws UnsupportedSnapshotException, InvalidSnapshotException */ }
  ```
- `DURABLE`, in this order: `books`(pk id), `reading_progress`(book_id→books), `book_preferences`(book_id→books), `text_reading_states`(pk book_id+encoding), `folders`(pk id), `book_sources`(book_id→books), `folder_memberships`(folder_id→folders, source_id→book_sources), `annotations`(book_id→books), `bookmarks`(book_id→books), `learning_answers`(annotation_id→annotations), `vocabulary`(answer_id→learning_answers), `learning_preparations`(book_id→books), `learning_summaries`(pk book_id+section_index, book_id→learning_preparations.book_id). `OMITTED = {cover_misses, pdf_contents, scan_runs}`.

- [ ] **Step 1: Write the failing tests**

```kotlin
// SnapshotCaptureTest (Robolectric, in-memory DB as in AnnotationRepositoryTest)
@Test fun everyDatabaseTableIsDurableOrDeliberatelyOmitted() {
    val tables = /* SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table','android_metadata') */
    assertEquals(tables.toSet(), BackupTables.DURABLE.map { it.name }.toSet() + BackupTables.OMITTED)
}
@Test fun captureKeepsEveryColumnAndRawJsonByteExact()  // book_preferences.json = """{"pdfZoom":1.5,"futureKey":{"x":[1]}}""", annotation anchor_json with an extra field, body = "Tiếng Việt 🌿 " + "x".repeat(65_536 - 13)
@Test fun captureSkipsOmittedTablesAndNeverReadsTheGeminiKey() // write noBackupFilesDir/gemini-key.enc with sentinel bytes; encoded snapshot contains neither the sentinel nor "gemini"
@Test fun captureIsConsistentWhileWritesHappen() // concurrent inserts of annotations during capture: every captured annotation's book_id is in captured books, every learning_answers row's annotation is captured
@Test fun preferencesKeepTypeForEveryKeyInTheLibraryStore() // speaking_target_half_bands INT 13, scan_extensions STRING_SET, pronunciation_accent STRING, tap_hint_seen BOOLEAN, reader_typography STRING
// SnapshotJsonTest
@Test fun roundTripIsLossless() // encode→decode equals, incl. Blob, Real 0.1, Long.MAX_VALUE, Null
@Test fun futureFormatVersionIsRejected() // formatVersion=2 → UnsupportedSnapshotException
@Test fun futureDatabaseVersionIsRejected() // databaseVersion=12 → UnsupportedSnapshotException
@Test fun unknownTableIsRejected() // tables contains "mystery" → InvalidSnapshotException
@Test fun orphanRowIsRejected() // annotation whose book_id is not in books → InvalidSnapshotException (FK closure over BackupTables.DURABLE)
```

- [ ] **Step 2: Run and confirm they fail** — `./gradlew :core:model:test :core:data:testDebugUnitTest --tests '*backup*'` → compilation failure on missing types.
- [ ] **Step 3: Implement.** Capture runs all `SELECT * FROM <table>` inside one deferred read transaction on a single reader connection (`useReaderConnection { it.withTransaction(SQLiteTransactionType.DEFERRED) { usePrepared(...) } }`; verify the exact Room 3.0.3 API before writing). Map column types with `getColumnType`. Preferences come from `store.data.first().asMap()`.
- [ ] **Step 4: Run tests, expect PASS.**
- [ ] **Step 5: Commit** `feat(data): capture a lossless backup snapshot of durable data`

### Task 2: Restore planner

**Files:**
- Create: `core/model/.../backup/RestorePlanner.kt`
- Test: `core/model/src/test/.../backup/RestorePlannerTest.kt`

**Interfaces:**
- Consumes: Task 1 types.
- Produces:
  ```kotlin
  interface LocalState {
      fun row(table: String, key: List<CellValue>): Row?
      fun bookIdsWithSha(sha: String): List<String>
      fun folderIdForTree(treeUri: String): String?
      fun sourceExists(authority: String, documentId: String): Boolean
  }
  data class IncludedFiles(val bookFileFor: Set<String> /* incoming book ids */, val coverFor: Set<String> /* incoming book ids */)
  enum class FileKind { BOOK, COVER }
  data class PlannedFile(val kind: FileKind, val incomingBookId: String, val targetBookId: String)
  data class RestorePreview(val newBooks: Int, val reusedBooks: Int, val notes: Int, val bookmarks: Int, val words: Int,
      val renamed: Int, val keptLocal: Int, val needReconnect: Int, val possibleDuplicates: List<String> /* titles */)
  data class RestorePlan(val inserts: List<Pair<String, Row>> /* parent-first */, val files: List<PlannedFile>, val preview: RestorePreview)
  fun planRestore(snapshot: BackupSnapshot, local: LocalState, files: IncludedFiles, now: Long): RestorePlan
  fun derivedId(archiveId: String, table: String, oldId: String): String // "r" + first 24 hex of SHA-256("$archiveId|$table|$oldId")
  ```
- Rules the implementation must follow, in table order:
  1. Row whose primary key is free locally → insert as-is (after FK remap).
  2. Key taken by an equal row → reuse, no insert.
  3. `books` key taken by a row with the same `sha256` → reuse the local book; its children attach to the local id.
  4. Key taken by a different row and the table has `remappableId` → insert under `derivedId`, unless that id is also taken, in which case keep local and drop the row and its descendants.
  5. Key taken by a different row and no `remappableId` (`reading_progress`, `book_preferences`, `text_reading_states`, `learning_preparations`, `learning_summaries`, `folder_memberships`) → keep local, drop the incoming row.
  6. `folders`: an existing `tree_uri` maps to the local folder id; a new folder is inserted with `disconnected_at = now`.
  7. `book_sources`: a taken `(authority, document_id)` drops the incoming source and its memberships; kept external sources get `availability = "DISCONNECTED"`; owned sources get `local_path = null` and `availability = "MISSING"` unless their book file is included.
  8. `books.file_path` and `cover_path` become null unless the file is included, in which case a `PlannedFile` is emitted and the coordinator fills the path.
  9. An incoming book whose SHA matches a different local book id counts as a possible duplicate, never a merge.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun emptyDeviceInsertsEverythingAsIs()
@Test fun sameIdSameShaReusesLocalBookAndAttachesNewNotes()
@Test fun sameIdDifferentShaImportsUnderDerivedIdAndRemapsAllChildren() // annotations, bookmarks, learning_answers→vocabulary chain follow the new id
@Test fun sameShaDifferentIdIsReportedAsPossibleDuplicateNotMerged() // Review Focus 1
@Test fun conflictingProgressAndPreferencesKeepLocal()
@Test fun derivedIdIsDeterministicAcrossRuns()
@Test fun restoredFolderIsDisconnectedAndSourcesNeedReconnect() // Review Focus 2: folders.disconnected_at == now, book_sources.availability == "DISCONNECTED", preview.needReconnect == 1
@Test fun missingOwnedFileLeavesPathNullAndSourceMissing()
@Test fun includedFilesProducePlannedMoves()
@Test fun takenDerivedIdKeepsLocalAndDropsDescendants()
```

- [ ] **Step 2: Run, expect FAIL** — `./gradlew :core:model:test --tests '*RestorePlannerTest*'`.
- [ ] **Step 3: Implement** `planRestore` with a per-table id map `Map<String, Map<String, String>>` applied to every `ForeignRef` before rules 1–5.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(model): plan additive restore with deterministic remapping`

### Task 3: Bounded archive writer and reader

**Files:**
- Create: `core/data/.../backup/BackupArchive.kt`
- Test: `core/data/src/test/.../backup/BackupArchiveTest.kt`

**Interfaces:**
- Consumes: `SnapshotJson`, `BackupSnapshot`, `BookFileStore`.
- Produces:
  ```kotlin
  data class ArchiveLimits(val maxEntries: Int = 20_000, val maxSnapshotBytes: Long = 64L shl 20, val maxBookBytes: Long = 2L shl 30, val maxCoverBytes: Long = 4L shl 20)
  class BackupArchive(private val limits: ArchiveLimits = ArchiveLimits()) {
      fun write(out: OutputStream, snapshot: BackupSnapshot, books: Map<String, File>, covers: Map<String, File>) // throws IOException; entries: manifest.json, snapshot.json, books/<bookId>.<ext>, covers/<bookId>.webp
      fun inspect(zip: File, scratch: File, usableBytes: Long): InspectedArchive // throws InvalidArchiveException(reason: ArchiveProblem)
  }
  data class InspectedArchive(val snapshot: BackupSnapshot, val bookFiles: Map<String, File>, val coverFiles: Map<String, File>, val scratch: File)
  enum class ArchiveProblem { NOT_A_BACKUP, FUTURE_VERSION, CORRUPT, UNSAFE_ENTRY, TOO_LARGE, NOT_ENOUGH_SPACE, HASH_MISMATCH }
  ```
- `manifest.json`: `{"format":"updraft-backup","formatVersion":1,"archiveId":…,"createdAt":…,"appVersion":…,"databaseVersion":11,"includesBooks":bool,"entries":[{"name":…,"size":…,"sha256":…}]}`. `write` computes sizes and hashes while streaming; manifest is written last. `inspect` extracts into `scratch` with counted reads and accepts only names listed in the manifest that match `manifest.json`, `snapshot.json`, `books/<id>.(epub|pdf|txt)` or `covers/<id>.webp`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun writtenArchiveInspectsBackToTheSameSnapshotAndFiles()
@Test fun pathTraversalEntryIsUnsafe()       // "../x", "/abs", "books/../../x" → UNSAFE_ENTRY
@Test fun duplicateEntryIsCorrupt()
@Test fun truncatedZipIsCorrupt()
@Test fun entryLargerThanDeclaredIsTooLarge() // decompression bomb: declared 10 bytes, inflates to 10 MB
@Test fun unknownEntryIsUnsafe()
@Test fun bookHashMismatchIsRejected()       // HASH_MISMATCH
@Test fun bookShaMustMatchItsBookRow()       // file sha ≠ books.sha256 → HASH_MISMATCH
@Test fun futureFormatIsRejectedBeforeExtractingBooks() // FUTURE_VERSION, scratch empty afterwards
@Test fun insufficientSpaceIsReportedBeforeExtracting() // usableBytes < sum(sizes) + 64 MiB → NOT_ENOUGH_SPACE
@Test fun failingOutputStreamThrowsAndLeavesNoSuccess() // Review Focus 3: stream throws after 1 MiB → IOException propagates
@Test fun anyFailureDeletesScratch()
```

- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement** with `ZipOutputStream`/`ZipInputStream`, a counting stream that aborts past the manifest size, and SHA-256 while copying.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(data): write and validate bounded backup archives`

### Task 4: Restore coordinator and repository facade

**Files:**
- Create: `core/data/.../backup/RestoreCoordinator.kt`, `core/data/.../backup/BackupRepository.kt`
- Modify: `core/data/.../LibraryPreferences.kt` (add `restoredArchives: Flow<Set<String>>`, `markRestored(id: String)` on key `restored_archives`)
- Test: `core/data/src/test/.../backup/RestoreCoordinatorTest.kt`, `core/data/src/test/.../backup/BackupRepositoryTest.kt`

**Interfaces:**
- Consumes: Tasks 1–3, `FolderScanCoordinator.activeRunId()/stop()/join()`, `BookFileStore`.
- Produces:
  ```kotlin
  sealed interface BackupResult { data class Saved(val bytes: Long, val books: Int, val includedBookFiles: Int); data class Failed(val error: Throwable) }
  sealed interface InspectResult { data class Ready(val archive: InspectedArchive, val preview: RestorePreview, val alreadyRestored: Boolean); data class Invalid(val problem: ArchiveProblem) }
  sealed interface RestoreResult { data class Restored(val preview: RestorePreview, val appLanguageTag: String?); data object AlreadyRestored; data class Failed(val error: Throwable) }
  class BackupRepository(db: WindBookDatabase, store: DataStore<Preferences>, files: BookFileStore, scans: FolderScanCoordinator, prefs: LibraryPreferences, clock: () -> Long = System::currentTimeMillis) {
      suspend fun estimate(includeBooks: Boolean): Long
      suspend fun write(out: OutputStream, includeBooks: Boolean, appVersion: String, languageTag: String?): BackupResult
      suspend fun inspect(input: InputStream): InspectResult   // copies to filesDir/restore-tmp/<uuid>/ with the size bound, then BackupArchive.inspect
      suspend fun restore(ready: InspectResult.Ready): RestoreResult
      fun discard(ready: InspectResult.Ready)
  }
  ```
- Restore order, all inside `restore`: if archive id is in `restoredArchives` → `AlreadyRestored`. Stop and join any active scan. Re-plan against current DB (the preview may be stale). Move included files into `booksDir`/`coversDir` under `<targetBookId>.<ext>`; a taken name uses `derivedId` again. Insert all rows in one write transaction. On any exception, roll back and delete only the files this restore moved. After commit: merge absent preference keys, `markRestored`, delete scratch.
- Write: only owned book files (`books.file_path` inside `booksDir`) are eligible for inclusion; folder books are never copied.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun backupThenRestoreIntoEmptyDatabaseReproducesAllDurableRows() // all DURABLE tables equal, paths re-pointed
@Test fun identicalArchiveTwiceIsAlreadyRestoredAndKeepsLocalEdits()  // edit a restored note, restore again → AlreadyRestored, note unchanged
@Test fun failureDuringInsertRollsBackAndDeletesOnlyMovedFiles()        // inject failure on the 3rd table; pre-existing book/cover files intact; row counts unchanged
@Test fun cancellationBeforeCommitLeavesLibraryUnchanged()
@Test fun runningScanIsStoppedAndJoinedBeforeRowsAreWritten()          // Review Focus 4: fake scanner blocks; restore returns only after join; no scan writes after commit
@Test fun restoredDisconnectedFolderIsNotResumedByCoverResumer()        // Review Focus 2
@Test fun localPreferenceWinsAndAbsentKeysAreFilled()
@Test fun invalidAnnotationAnchorRejectsArchiveBeforeMutation() // anchor_json fails PdfTextAnchor/EpubTextAnchor.isValid() through the existing parsers → Failed, row counts unchanged
@Test fun dataOnlyBackupNeverContainsBookFiles()
@Test fun folderBooksAreNeverCopiedEvenWithIncludeBooks()
@Test fun preexistingFileNameCollisionGetsDerivedName()
```

- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.** If `restoredDisconnectedFolderIsNotResumedByCoverResumer` fails on current `CoverResumer`, guard it to skip folders with `disconnectedAt != null`.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(data): restore backups atomically and additively`

### Task 5: Markdown note export

**Files:**
- Create: `core/model/.../notes/MarkdownNotes.kt`, `app/.../notes/NotesExport.kt`
- Modify: `app/.../notes/NotesScreen.kt`, `app/.../notes/NotesViewModel.kt`, both `strings.xml`
- Test: `core/model/src/test/.../notes/MarkdownNotesTest.kt`, `app/src/test/.../notes/NotesExportTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  sealed interface NoteLocation { data class PdfPage(val page: Int /* 1-based */) : NoteLocation; data class EpubPlace(val href: String, val percent: Int?) : NoteLocation }
  data class ExportNote(val quote: String, val body: String?, val color: String, val location: NoteLocation, val createdAt: Long)
  data class ExportBook(val title: String, val author: String?, val notes: List<ExportNote>)
  fun renderMarkdown(books: List<ExportBook>, exportedAt: Long, zone: java.time.ZoneId): String
  ```
- Output: `# <title>` per book, author line, then per note `> quote` lines, location line (`Page 12` / `chapter3.xhtml · 40%`), colour, body. Books by title, notes by location then `createdAt`. Escape `\ ` * _ [ ] # < >` and leading `-`/`+`/digits-dot in body and title. Header states the export time and "This file is not a backup."
- UI: Notes top bar action "Export Markdown" opens a dialog: "All books" or one book among books that have notes, then `CreateDocument("text/markdown")` with `Updraft-notes-YYYY-MM-DD.md`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun vietnameseAndEmojiSurviveUnchanged()
@Test fun multiParagraphQuoteBecomesBlockquoteOnEveryLine()
@Test fun markdownSpecialCharactersAreEscaped()  // "*bold* [x](y) # 1. item" round-trips as literal text
@Test fun emptyBodyOmitsBodyLine()
@Test fun orderIsDeterministicByTitleThenLocation()
@Test fun pdfPagesAreOneBasedAndEpubShowsHrefAndPercent()
@Test fun headerSaysThisIsNotABackup()
// NotesExportTest (Compose, Robolectric)
@Test fun dialogOffersAllBooksAndEachBookWithNotes()
```

- [ ] **Step 2: Run, expect FAIL.** **Step 3: Implement.** **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(app): export notes as Markdown`

### Task 6: Settings backup and restore flows

**Files:**
- Create: `app/.../backup/BackupViewModel.kt`, `app/.../backup/BackupSection.kt`
- Modify: `app/.../settings/SettingsScreen.kt` (new `SettingsGroup` "Backup" before "Storage"), `app/.../di/AppModule.kt`, both `strings.xml`
- Test: `app/src/test/.../backup/BackupViewModelTest.kt`, `app/src/test/.../backup/BackupSectionTest.kt`

**Interfaces:**
- Consumes: `BackupRepository` (Task 4), `AppLocaleController` (`current()`/`set()` in `settings/AppLanguage.kt`).
- Produces: `BackupUiState` = `Idle | Estimating | Writing | Saved(bytes, books, files) | Inspecting | Preview(preview, alreadyRestored) | Restoring | Restored(preview) | Error(messageRes)`.
- Flow: "Save backup" → dialog with "Include imported books (≈ size)" unchecked by default and the text "Book files are not included. Keep your original files to restore them." → `CreateDocument("application/zip")`. On `Failed`, call `DocumentsContract.deleteDocument` on the created URI and show the error. "Restore backup" → `OpenDocument(["application/zip"])` → preview dialog (counts, renamed, kept local, needing reconnect, possible duplicates) → "Restore" / "Cancel". Cancel calls `discard`. After `Restored`, apply `appLanguageTag` only if `AppLocaleController.current()` is `AppLanguage.SYSTEM`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun failedWriteDeletesTheCreatedDocumentAndShowsError() // Review Focus 3
@Test fun cancelInPreviewDiscardsScratchAndWritesNothing()
@Test fun alreadyRestoredArchiveShowsThatAndOffersNoRestoreButton()
@Test fun languageAppliesOnlyWhenCurrentIsSystem()
@Test fun previewShowsReconnectAndDuplicateCounts()  // BackupSectionTest, EN and VI
@Test fun dataOnlyWarningIsShownWhenBooksAreNotIncluded()
```

- [ ] **Step 2: Run, expect FAIL.** **Step 3: Implement.** **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** `feat(app): save and restore backups from Settings`

### Task 7: Device verification, review and delivery

**Files:**
- Create: `docs/testing/backup-export-checklist.md`
- Modify: `app/build.gradle.kts` (versionCode 19, versionName `0.1.18`), `AGENTS.md` §8/§9, `docs/superpowers/plans/2026-10-29-reading-priorities.md` (one line pointing section C here)

- [ ] **Step 1: Full CI** — the Global Constraints command; expect 0 failures, lint 0 errors and no new warnings.
- [ ] **Step 2: Emulator (API 37) gates, synthetic data only:** data-only backup opens in the system picker; restore into a fresh app state (uninstall and reinstall the debug build) shows the preview, then notes, bookmarks, words and AI answers; a restored owned book without file opens to Reconnect and accepts the original file by SHA; with "Include imported books" the book opens directly; same archive twice says already restored; cancel and a corrupt ZIP leave the library unchanged; a restored folder shows disconnected; exported Vietnamese Markdown is readable; EN, VI and 130 % font for both dialogs.
- [ ] **Step 3: Independent whole-branch review** (AGENTS §6.5), then one fix pass with a failing test first for every Critical/Important finding.
- [ ] **Step 4: Build and export** `Updraft-0.1.18-backup-export-debug.apk` and its `.sha256` to the main checkout `publish/`; verify the debug certificate matches 0.1.17.
- [ ] **Step 5: Commit** `chore(app): package backup and export build 0.1.18` with checklist and AGENTS updates. No push.
