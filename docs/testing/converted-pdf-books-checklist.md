# Books converted from PDF checklist (0.1.24)

Emulator `Medium_Phone_API_37.0` (API 37, started with `-read-only`), 2026-12-25. Real books are named by letters or left out; the list of affected books stays outside git.

| # | Check | Result | Notes |
|---|---|---|---|
| 1 | Contents page of book C: number, title and page on one line | PASS | |
| 2 | Prose cut at the lines of the PDF reads on; the printed header inside a sentence leaves no hole | PASS | |
| 3 | Dragging a selection handle, real touches, positions read from the WebView | PASS after a fix | Contents page: 3 of 8 drags jumped to the start and the menu was missing after 8 of 8; the untouched page 0 of 5. With real blocks 0 of 18 on two books, menu always there |
| 4 | 16 real chapters, each of another converted book | PASS | Nothing wider than the column. Marking 4 to 131 ms with a build running beside it; one 2,494-paragraph chapter took 274 ms as the first page after a cold start, 65 to 82 ms otherwise, and 63 to 90 ms without the repair |
| 5 | A comment or processing instruction in the file | PASS after a fix | Found in review: it blanked the chapter |
| 6 | A WebView without `slot.assign` for single nodes (before 92) | NOT CHECKED on a device | The script asks first and leaves the chapter as the file has it |
| 7 | Upgrade from 0.1.23 with the book open and one highlight | PASS | Same place, same highlight; the contents chapter went from 23 pages left to 10 |
| 8 | "Go to passage" in Notes | PASS | |
| 9 | Highlight dragged over three contents rows, saved | PASS | Drawn on every piece |
| 10 | "Keep original formatting" | PASS | A device test compares every paragraph with the same file without the repair |
| 11 | CI | PASS | 977 JVM tests, 0 failures; lint 0 errors, 26 warnings (unchanged); 50 Python tool tests |
| 12 | `:reader` device suite on the final code | PASS | 116 run, 0 failed, one opt-in skip |
| 13 | Independent review | PASS after fixes | 1 Critical (row 5), 1 Important (row 6), 2 Minor in the tests |
| 14 | TalkBack, the owner's phone, Android 12 | NOT CHECKED | |
