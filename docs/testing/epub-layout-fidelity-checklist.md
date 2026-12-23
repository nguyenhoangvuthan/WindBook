# EPUB layout fidelity verification

Branch `epub-layout-fidelity`, Android 0.1.19 (code 20). Spec `docs/superpowers/specs/2026-12-23-epub-layout-fidelity-design.md`, plan `docs/superpowers/plans/2026-12-23-epub-layout-fidelity.md`. Emulator `Medium_Phone_API_37.0`, 2026-12-23. Real books are named by sample code only; copies, reports and screenshots stay in the git-ignored `.superpowers/`.

| # | Gate | Result | Evidence / notes |
|---|---|---|---|
| 1 | Styled titles, centred and right-aligned short text, centred images, tight letters | PASS | `LayoutFidelityDeviceTest`, failing first on 0.1.18 behaviour |
| 2 | Body text stays justified, also when a wrapper centres the whole chapter | PASS | The wrapper case was found on a real chapter; 0.1.18 showed it centred |
| 3 | "Keep original formatting" unchanged; switching needs no reload | PASS | Title 4 em stays 4 em; table wrapping as before |
| 4 | Table words stay whole; a too-wide table breaks instead of spilling; measured again after a size change | PASS | Before: one word was split into 9 pieces |
| 5 | Images whose name differs only in case; two candidates are never guessed | PASS | `CaseInsensitiveImagesTest`, `ReadiumEngineTest` |
| 6 | A saved position never contains a layout mark | PASS | Failed first with `[data-wb-align]` |
| 7 | 12 real chapters from the survey | PASS | Nothing wider than the column, compared side by side with 0.1.18 |
| 8 | 22 more real books with tables | 21 PASS, 1 known limit | Detection 2 to 133 ms over all 34 chapters, median 8 ms. One 23-column table spills by 851 px; 0.1.18 spilled by 871 px |
| 9 | Position saved by 0.1.18 opens at the same passage after updating to 0.1.19 | PASS | One Vietnamese book, checked in the app and in the database |
| 10 | Independent whole-branch review | PASS after fixes | Six Important findings and one re-graded Minor, each with a failing device test first. The rerun on real books then caught one more (negative margins on overflowing tables), fixed the same way |
| 11 | Whole `:reader` device suite, CI | PASS | 84 device runs, one of them the opt-in test skipped by design; 787 JVM tests, 0 failures; lint 0 errors, 26 warnings (unchanged) |
| 12 | Owner's phone | NOT CHECKED | |

To repeat gates 7 and 8, push a folder with `list`, `<n>.epub` and `<n>.href` to the device and pass `-e wbBooks <folder>` to `RealBooksLayoutDeviceTest` (`-e wbWaitMs 8000` for screenshots of very long chapters).

Known limits: the 23-column table above; chapters over 6,000 paragraphs keep the 0.1.18 look; missing images, figures cut into pieces and spaces missing in the file cannot be repaired. A font that loads late can leave a table spilling until the next settings or window change.

`EpubSelectionDeviceTest` used to fail now and then on `main` as well: the reader clears and redraws highlights when the position changes, and the test could look in between. It now waits for the settled state (14 of 14 runs).
