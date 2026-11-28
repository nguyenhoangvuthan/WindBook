# Backup, restore and Markdown export verification

Branch `backup-export`, Android 0.1.18 (code 19). Spec: `docs/superpowers/specs/2026-10-29-reading-priorities-design.md` section 4 and plan `docs/superpowers/plans/2026-11-26-backup-export.md`. All device trials ran on the API 37 emulator (`Medium_Phone_API_37.0`, debug build exported as `Updraft-0.1.18-backup-export-debug.apk`) with synthetic EPUB, PDF and notes, plus five books copied from the owner's library for the size gates (referred to here as book A to E: 1 MB Vietnamese EPUB, 3.6 MB English EPUB, 4.4 MB Vietnamese PDF, 11.6 MB English PDF, 206 MB scanned PDF). The library was only read. Evidence (screenshots, archives, memory samples) stays in the git-ignored `.superpowers/checks/backup-export/`.

| # | Gate | Result | Evidence / notes |
|---|---|---|---|
| 1 | Data-only backup is offered in the system picker (CreateDocument) and the file is written; Restore opens through OpenDocument | PASS | `13`-`15`, `bk-data.zip`: manifest `includesBooks:false`, snapshot plus covers only, 5.6 kB. The picker proposed `Updraft-backup-<date>.zip`. |
| 2 | Restore into a fresh app state (uninstall and reinstall) shows the preview, then notes, bookmarks, words and AI answers appear | PASS | `20`, `21`, `gate2-db.txt`: 4 books, 5 notes, 3 bookmarks, 2 answers, 2 words, 1 folder. Notes and Vocabulary screens list them. Reading progress bar restored. |
| 3 | A restored imported book without its file opens to Reconnect and accepts the original file by SHA; Add books of the same file attaches it (no "Already in library") | PASS | Synthetic: `31`, `33`, `gate3-db.txt`. Real books: book A (Vietnamese EPUB) reconnected by SHA and opened, book C (Vietnamese PDF) attached through Add books with no new row and the same id (`gate3-real-db.txt`, `68`). Choosing a different book's file for a book that has data follows the existing "file changed" policy and does not attach to the wrong book. |
| 4 | With "Include imported books" the book opens directly after restore | PASS | Synthetic `51`; real: the 227 MB archive's five book entries matched the source files' SHA-256 before restore, then restoring it into an empty app put all five files in storage (sizes as the sources); the 206 MB PDF's SHA-256 matched the source on the device and it opened directly with no Reconnect (`64`, `65`). The other four restored books were not opened after this restore. |
| 5 | Data-only restore followed by a with-books restore of a different archive fills the missing file | PASS | Synthetic: preview "Books here that get their file back: 3", all three books got file and OWNED source (`45`, `gate5-db.txt`). Real: after book A (reconnected) and book C (attached), the with-books archive filled books B, D and E and left A's external source alone (`69`, `gate5-real-db.txt`). |
| 6 | Same archive twice says already restored; Cancel and a corrupt ZIP leave the library unchanged | PASS | `25`, `gate6.txt`, `18`, `19`. Cancel removed the scratch folder; library counts stayed 0. A truncated ZIP and a non-ZIP file both show "This backup file is damaged or incomplete." (a non-ZIP is reported as damaged rather than "not an Updraft backup"; not changed). |
| 7 | A restored folder shows disconnected; the preview and Restored message tell folder books to choose the folder again | PASS | `53`, `54`: Saved folders lists "<folder> · Disconnected"; preview and Restored message show "Folder books to reconnect: 1" with the Book folders hint in EN and VI (`20`, `21`, `44`). |
| 8 | Exported Vietnamese Markdown is readable | PASS | `notes-export.md` pulled with adb: valid UTF-8, Vietnamese diacritics intact, `*`, `1)`, `~~` and `&`/`<b>` lines escaped. |
| 9 | EN, VI and 130 % font for the backup dialogs and the Markdown export dialog | PASS with scope note | EN at 100 %: `09`, `13`, `16`, `20`, `21`. VI at 130 %: `40`-`44` (no clipped buttons; the preview dialog scrolls to show the folder hint). VI at 100 % and EN at 130 % were not captured separately. |
| 10 | Process death while the restore preview is open, then reopen and inspect again: the stale `restore-tmp` child is swept | PASS | `gate10.txt`: child `a91c...` survived `am kill`, was gone after reopening and inspecting again (only the new child existed). |
| 11 | Memory with a roughly 1,400-book / 5,000-note / 2,000-answer / 2,000-summary database, no OutOfMemoryError | PASS | See memory table below. |
| 12 | Zip64: a with-books archive over 4 GiB written and read on API 37 | NOT CHECKED | The emulator has about 4.9 GB free, and the check needs more than 8.5 GB (books, archive, inspect scratch). The 227 MB archive was written and read; entries use plain deflate. Open risk for the owner: Zip64 on Android's ZipOutputStream/ZipFile is unverified. |
| 13 | Saving to Google Drive (write mode `wt`) | NOT CHECKED | No Drive provider is signed in on the emulator (the picker lists only Recent, Documents, Downloads, internal storage and SD card). |

## Memory (gate 11)

Seeded database: 1,404 books, 5,005 annotations, 2,002 AI answers and words, 2,000 summaries of 1,530 bytes (3.06 MB). Process Java heap growth limit on this image is 192 MB. Values come from polling `dumpsys meminfo` about twice a second. The "Java Heap" figure is the dalvik pages the process holds, not live bytes.

| Phase | Peak Java heap | Peak TOTAL PSS |
|---|---|---|
| Idle app with the data | 20 MB | 120 MB |
| Open Save dialog (estimate) and write data-only archive (641 kB) | 118.7 MB | 232.8 MB |
| Inspect archive (preview) | 90 to 104 MB | 188 to 214 MB |
| Restore into the same library | 72.5 MB | 184 MB |
| Restore into an empty app (1,404 books, 5,005 notes, 2,002 words) | 59.7 MB | 158 MB |

With real books (227 MB with-books archive of the five copied books; the library also held one synthetic folder book, so it listed 6 books and 5 files): Save dialog estimate and write took 15.3 s with a flat heap of 16.7 MB and 141 MB PSS; inspect extracted 221 MB to scratch (about twice the archive size in free space) at 16.4 MB heap; restore took 3.1 s at 15.7 MB heap. No `OutOfMemoryError` or crash in any run. The data-only estimate and write at owner scale peaks near 62 % of the heap growth limit, so a library several times larger would need the snapshot written in a streaming way.

## Environment

CI on the bumped tree: 778 JVM tests (model 115, data 240, reader 95, app 328), 0 failures; lint 0 errors and 17 warnings (version notices, `PluralsCandidate`, `DataExtractionRules`). Debug certificate SHA-256 `60b0034de7ae9c140dbb650d43e7ac0a8b91d70b2133eba8684aa3e634b9dfd1`, identical to 0.1.17. The copied books and the app's test data were removed from the emulator after the checks. The physical phone and live Google Drive remain unchecked.
