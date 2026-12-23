# Built-in reading tests checklist (0.1.22)

Release build on the emulator `Medium_Phone_API_37.0` (API 37, started with `-read-only`), 2026-12-23.

| # | Check | Result | Notes |
|---|---|---|---|
| 1 | Fresh install in flight mode, open Learn | PASS | Three tests at once, no file to add, no Delete on them |
| 2 | Full test of 40 questions, all four question types, answered on the screen | PASS | 39/40: one heading was left empty; "road", an accepted variant, counted |
| 3 | Result and "Show in passage" | PASS | Evidence highlighted in the passage |
| 4 | Upgrade from 0.1.20 with three imported tests, one result, one unfinished full test | PASS | Six tests, the result and the unfinished test are there; Resume continues with the right time |
| 5 | Back up, uninstall, install, restore | PASS | 3 tests and 2 attempts came back, nothing doubled; the same file a second time adds nothing |
| 6 | Learn home in Vietnamese: light 100 % and 130 %, dark 130 % | PASS | Nothing cut off |
| 7 | Learn home in English: light 100 %, dark 130 % with "Practise parts" open | PASS | Nothing cut off |
| 8 | Attempt, result, lesson and notes at 130 % | NOT CHECKED | Those screens did not change in this version |
| 9 | Full storage | JVM only | Failed loading and a database that cannot be opened show the message and recover on the next visit |
| 10 | CI | PASS | 891 JVM tests, 0 failures; lint 0 errors, 26 warnings (unchanged) |
| 11 | `:reader` device suite | PASS | 84 run, 0 failed; one of them is the opt-in real-books test, skipped by design |
| 12 | Shared wording with the owner's books | PASS | 9 passages against 1,346 EPUBs: no run of 8 equal words. 6 EPUBs unreadable, PDFs not compared |
| 13 | Independent whole-branch review | PASS after fixes | 0 Critical, 6 Important; the reviewer answered all 120 questions before seeing the keys |
| 14 | TalkBack | NOT CHECKED | |
| 15 | The owner's phone | NOT CHECKED | |
