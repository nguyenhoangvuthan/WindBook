# Reader comfort and learning content checklist (0.1.23)

Release build on the emulator `Medium_Phone_API_37.0` (API 37, started with `-read-only`, flight mode), 2026-12-24. The book is a made-up EPUB of 12 chapters with a note, a link and numbered paragraphs.

| # | Check | Result | Notes |
|---|---|---|---|
| 1 | Upgrade from 0.1.22 with a book, a reading position and a practice result | PASS | All kept; tests 4 to 6 and Grammar appear |
| 2 | Contents opens on the current chapter and jumps | PASS | The 12 entries fit on one screen, so scrolling to the entry is proven by a JVM test only |
| 3 | Note marker opens the note over the page | PASS after a fix | With "Remove animations" on, the sheet stayed hidden in 2 of 3 openings and an unseen layer took the touches. The search sheet had the same fault (code unchanged since 0.1.22). After the fix: note 10 of 10 and 7 of 7 (exported file), search 3 of 3 with animations off, note 3 of 3 with them on |
| 4 | Link to another chapter and "Back to where I was" | PASS | The pill survives two new text sizes and leads back to the first page |
| 5 | Pages left in the section, percent | PASS | No re-flow when the bars come and go |
| 6 | Text size, left and justified alignment | PASS | |
| 7 | Soft dark, black, sepia | PASS | The status bar strip matches the page |
| 8 | Brightness below the phone's lowest, reset on leaving the book | PASS | Library is back at the phone's brightness |
| 9 | A grammar lesson finished in flight mode | PASS | 7 of 8 with one wrong answer on purpose; "Learned 1/6", next lesson offered |
| 10 | Back up, clear the app, restore | PASS | Book, position, reading appearance, test result and grammar lesson came back. The preview does not count grammar lessons |
| 11 | 0.1.23 backup restored in 0.1.22, saved there, restored in a new 0.1.23 | PASS | Six tests, nothing doubled; the grammar result survives |
| 12 | Vietnamese at 130 %: reading appearance, note, pill, grammar list, lesson, exercise, tests | PASS | Nothing cut off |
| 13 | English at 130 %, Vietnamese at 100 % | PARTLY | Reader screens only, in the branch screenshots |
| 14 | CI on the final code | PASS | 977 JVM tests, 0 failures; lint 0 errors, 26 warnings (unchanged); 47 Python tool tests |
| 15 | `:reader` device suite | PASS | 96 run, 0 failed, on `70d09f6`; `:reader` did not change afterwards |
| 16 | Shared wording with the owner's books | PASS | No run of 8 equal words against 1,346 EPUBs. 6 EPUBs unreadable, PDFs not compared |
| 17 | Blind answers to the new questions | PASS after a fix | 263 of 264 keys agreed; the other question was corrected |
| 18 | Cross-review of both branches | PASS after fixes | 0 Critical, 3 Important, all fixed |
| 19 | TalkBack, the owner's phone, real books, TXT in the running app, right-to-left books | NOT CHECKED | |
| 20 | Vietnamese read by a native speaker | NOT CHECKED | |

Known flaws: in landscape at 130 % the pill clips the tails of its letters; the extra dark layer does not cover sheets and dialogs; the bars stay cream on a dark page; closing the full-height reading appearance with Back takes two presses (Material behaviour).
