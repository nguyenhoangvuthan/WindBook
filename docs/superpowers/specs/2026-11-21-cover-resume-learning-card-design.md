# Cover resume, annotated AI card and phrase pronunciation — design

Date: 2026-11-21. Status: parts A, B and C approved by the owner on 2026-11-21.
Source of the decisions: the November 20 IELTS/reading report (ignored, `.superpowers/research/reports/`) and the owner's replies on November 21.

## Intent

- **A. Covers finish without the owner's help.** Folder covers are only prepared during a folder scan. Leaving the app mid-scan interrupts the run and the remaining books keep placeholder covers until the owner rescans by hand. The owner chose to resume automatically each time the app opens, with no background service (option A, approach A1).
- **B. The AI card teaches the sentence instead of handing over a translation.** The research found that sentence-level translation shown first reinforces silent translation, while in-context Vietnamese glosses, phrase units and explained structure help comprehension. The owner approved an annotated-sentence card in a fixed order, with the whole-sentence translation revealed only on tap.
- **C. Hear a word or phrase pronounced correctly in English.** The owner dropped whole-book read-aloud (decided 2026-11-21) and wants only word/phrase pronunciation, which must be phonetically accurate English.

## Non-goals

- No whole-book or continuous read-aloud, no media session, no foreground service. The October 13 "no read-aloud" exclusion stays in force.
- No new Gradle dependency, no bundled dictionary or pronunciation data.
- No offline gloss, English paraphrase section, bottom-sheet redesign or Learn tab work.
- No change to how a scan discovers files or to cover extraction itself.

## A. Resume missing covers on app open (approach A1)

### Approaches considered

| | Approach | Trade-off |
|---|---|---|
| **A1 (chosen)** | On app open, automatically rerun the normal folder scan for each connected folder that still needs covers. | Reuses the tested scan pipeline and all its run/source/book guards. Side effect the owner accepted: new files in the folder appear and removed files are marked missing. |
| A2 | A cover-only pass over books already in the library, without walking the folder. | Library never changes on open, but the safety guards are tied to a scan run, so this needs a new guarded path: more code and risk. |
| B (rejected earlier) | Foreground service with a notification. | The owner chose not to add a background service. |

### Behaviour

1. When the app comes to the foreground and no scan is running, the app checks connected folders (not disconnected) in a stable order.
2. A folder **needs resume** when either:
   - its latest scan run did not finish (`INTERRUPTED`, or a stale `RUNNING` left by a killed process), or
   - it has a present EPUB/PDF member whose book has no usable cover file **and** no matching "no cover" record (below).
3. Folders that need resume are scanned one at a time with the folder's saved options, exactly as a manual Scan does. Covers already prepared are skipped by the existing checks, so the cost falls on the missing ones.
4. The resume is quiet: no dialog, no new screen. The Folder screen shows the usual progress if the owner opens it; library covers appear as they are committed (existing behaviour).
5. A manual scan started by the owner takes priority. It interrupts an automatic one (existing single-run rule); the next app open resumes whatever is still missing.
6. A run stopped with the Stop button is treated like any interrupted run and is resumed on the next app open. (Builder call: Stop means "not now", not "never"; the owner can disconnect a folder to stop it permanently.)

### Remembering books without a cover

Some EPUBs have no cover image and some files are broken. Today every scan re-extracts them, which would repeat on every app open. A new additive table records a durable miss:

- `cover_misses(source_id PRIMARY KEY, size, mtime, recorded_at)`, DB v10 → v11, additive migration, no change to existing rows.
- A miss is recorded only after the source snapshot was acquired and metadata extraction finished: either it succeeded without a cover, or the file could not be parsed. Access failures (permission, missing file, I/O) record nothing, so they are retried.
- A miss matches while the source's `size` and `mtime` are unchanged. A changed file is tried again. A successful cover commit deletes the miss.
- Matching misses are skipped by both the "needs resume" check and the cover loader.

### Tests (TDD, each RED first)

- Repository/DAO: needs-resume query covers interrupted run, stale running run, missing cover, matching miss (excluded), changed size/mtime (included again), disconnected folder (excluded).
- Cover loader: a cover-less EPUB records a miss once; the next run skips it; a changed mtime retries; an access failure records nothing; a later successful cover deletes the miss.
- Resumer: runs only when no scan is active, scans folders sequentially, does nothing when nothing is missing, yields to a manual scan.
- Migration 10 → 11 preserves existing rows (non-empty fixture).

## B. Annotated-sentence AI card (prompt version 2)

### Card layout (approved order)

```
"…we must take these costs into account before…"   ← sentence, selection highlighted
Meaning here      tính đến, cân nhắc (các chi phí này)
Phrase            take sth into account · phrasal verb · neutral-formal   /teɪk ... ɪntʊ əˈkaʊnt/
Structure         subject "we" + must + take…; "these costs" is the object; "this/it" references
Vietnamese traps  plural "these costs" → plural verb later          (hidden when empty)
Book context  ▸   existing context section, collapsed
[ Translate whole sentence ]                       ← reveals the stored translation; no new request
Vocabulary + Save (unchanged)
```

### Decisions

- `GeminiProtocol.PROMPT_VERSION` becomes 2. The answer JSON has these fields, in this order: `meaning`, `phrase`, `ipa`, `structure`, `traps` (may be empty), `context`, `translation`, `words` (unchanged shape), and an optional `reply` used only for follow-up questions.
- Reference ("this/it/such points to …") is part of `structure`, not its own section.
- The request sets `generationConfig.responseMimeType = "application/json"` so the model returns bare JSON; the client still validates every field as today (sizes, blank checks). No `responseSchema` (the report flagged its documentation status as unclear).
- The sentence header: for EPUB, built locally from the anchor's `before` + quote + `after`, trimmed to the nearest sentence boundaries; for PDF (no surrounding text in the anchor), the quote alone.
- `meaning`, `phrase` (+ `ipa`), `structure` and `traps` are always shown; `traps` is hidden when empty. `context` stays collapsed. `translation` is generated in the same call and shown only after tapping "Translate whole sentence".
- Follow-up: when `reply` is present it is shown first, above `meaning`.
- Backward compatibility: answers saved with prompt version 1 (stored `promptVersion` and the old field names) still parse and render in the old layout, in the card and in the Vocabulary screen.
- No DB change for B (payload is JSON text; the version column already exists).
- New labels in both `values/strings.xml` and `values-vi/strings.xml`.

### Tests

- `LearningAnswer` parses v2, parses v1, rejects v2 with a blank required field, accepts empty `traps`, enforces the existing size limits.
- Request JSON carries `responseMimeType` and the v2 system prompt; accepted answers are stored with version 2.
- Sentence trimming: boundaries inside `before`/`after`, no boundary, abbreviation-free simple cases, PDF quote-only.
- Compose/Robolectric: translation hidden until tapped; traps hidden when empty; v1 answer renders the old sections.

## C. Word and phrase pronunciation

- A **Pronounce** action on an EPUB/PDF text selection, next to each phrase in the AI card and next to each saved word in Vocabulary. Selections longer than 8 words or 80 characters disable the action with a short hint.
- Always speaks with an **English** voice through the system `TextToSpeech`, never the book or phone language. Offline voices only (`isNetworkConnectionRequired == false`), highest available quality first.
- Accent: a Settings choice **British English / American English** (owner request). Default British (en-GB), because IELTS Listening mostly uses British and Australian voices. Stored in `LibraryPreferences` (DataStore), no DB change. When the chosen accent has no offline voice, the app says so and offers the installer; it does not silently fall back to the other accent.
- Tapping again within a few seconds repeats at a slower rate (about 0.6×) for listening closely.
- If no offline English voice is installed, the app explains this and opens the system voice-data installer.
- Accuracy limit, stated honestly: a TTS engine cannot know which pronunciation of a heteronym (read, lead, live, record) is meant from a single word. Speaking the selected phrase rather than one word helps; the AI card's `ipa` field gives the in-context pronunciation.
- No INTERNET use, no dependency, no permission change.

## Constraints

- No new Gradle dependency; no change to INTERNET usage outside the existing owner-initiated Gemini action.
- Every user-visible string in EN and VI.
- CI command from AGENTS.md before every code commit; lint must not gain warnings (current baseline 0 errors / 14 warnings).
- Emulator check for the card layout and the cover resume (kill the app mid-scan, reopen, covers complete).

## Left to the builder

- Exact foreground hook (activity start versus a lifecycle observer already available without a new dependency).
- Sentence-boundary heuristic details and the slower-repeat timing.
- Placement of the accent choice inside the existing Settings layout (same row style as the other radio choices).
- Exact wording of the v2 system prompt, within the field order and rules above.
