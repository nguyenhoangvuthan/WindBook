# IELTS reading verification

Branch `ielts-reading`, Android 0.1.20 (code 21). Spec `docs/superpowers/specs/2026-12-23-ielts-reading-design.md`, plan `docs/superpowers/plans/2026-12-23-ielts-reading.md`. Emulator `Medium_Phone_API_37.0`, 2026-12-23. Test content comes from the owner's books and stays out of git.

| # | Gate | Result | Notes |
|---|---|---|---|
| 1 | Import one file with 1 test, then a file with 3 | PASS | The second import reports 3 new tests on a cleared app |
| 2 | Damaged file | PASS | Message shown, nothing imported |
| 3 | Lessons and notes per passage | PASS | Vietnamese at 130 % |
| 4 | Pronounce in the notes | PASS, sound not heard | The emulator has no British voice, so the install dialog appears as designed |
| 5 | Full test: all question types, answers and clock survive a force-stop | PASS | |
| 6 | Submit with empty questions asks first; time running out submits by itself | PASS | |
| 7 | Result: score, evidence in the passage, typed answer with capital and full stop accepted, rejected key leaves the score | PASS | 1/40 became 1/39 |
| 8 | One exercise per question type, start to result | PASS | Submitted empty: 0/10, 0/12, 0/9, 0/8; the 11th True / False / Not Given question had been rejected in gate 7 |
| 9 | Delete a test, keep its results | PASS | |
| 10 | Back up, clear the app, restore on the release build | PASS | Preview shows 1 test and 2 results; all came back with the rejected key |
| 11 | English and Vietnamese at 130 % text: home, passage, questions | PASS after fix | Long links lost their corners; checked by eye after the fix. Lesson and results at 130 % in Vietnamese only |
| 12 | EPUB cover declared by file path, one real book | PASS | The cover shows after import |
| 13 | Independent whole-branch review | PASS after fixes | 3 Important and one re-graded Minor |
| 14 | CI | PASS | 872 JVM tests, 0 failures; lint 0 errors, 26 warnings (unchanged) |
| 15 | `:reader` device suite | PASS | 84 runs, 0 failed; one is the opt-in real-books test, skipped by design|
| 16 | Same archive restored twice; nearly full storage | JVM only | |
| 17 | TalkBack | NOT CHECKED | |
| 18 | Owner's phone, import speed and cover speed | NOT CHECKED | |

To repeat on 0.1.20: copy the prepared test file to `Download`, open Learn and tap Add tests. From 0.1.22 the tests are part of the app and that button is gone.
