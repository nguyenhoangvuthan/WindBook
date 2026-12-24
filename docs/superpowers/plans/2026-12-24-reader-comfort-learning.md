# Reader comfort, tests 4 to 6 and grammar: design and plan

Date: 2026-12-24. Target: version code 24, name 0.1.23. Branch: `reader-comfort-learning` from `main` `f9cff2b`.
Status: requested by the owner on 2026-12-24, who asked for planning, critique by two agents and completion without another approval round. Built and checked on 2026-12-24 as 0.1.23; results in `docs/testing/reader-comfort-learning-checklist.md`. Merged into `main` and pushed on 2026-12-24.
Related: `docs/superpowers/specs/2026-12-23-ready-to-use-learning-design.md` (sections 6, 8, 9 stay in force).

## Why

The owner wants reading to feel better, more test sets, and knowledge to study in Learn.

| Evidence | Source | Answer here |
|---|---|---|
| Readers complain when "time left in chapter" disappears; at least one wants progress hidden | [Amazon forum](https://www.amazonforum.com/s/question/0D54P00007wl0p6SAA/new-kindle-for-android-update-removed-chapter-time-remaining), [MobileRead](https://www.mobileread.com/forums/showthread.php?t=220202) | A1, with a switch |
| Losing the place after a footnote or link; a popup is preferred | [MobileRead](https://www.mobileread.com/forums/showthread.php?p=2648778), [Mozilla ideas](https://connect.mozilla.org/t5/ideas/jump-to-footnote-and-back/idi-p/51406) | A2 |
| The phone's lowest brightness is too bright in the dark | [MobileRead](https://www.mobileread.com/forums/showthread.php?p=4033181) | A3 |
| Justified text makes "rivers of white"; readers ask for ragged right | [W3C F88](https://www.w3.org/WAI/WCAG22/Techniques/failures/F88.html), [TidBITS](https://tidbits.com/2017/04/17/kindle-readers-get-ragged-right-text-alignment/) | A4 |
| White on black can look smeared to some readers (consumer report, not a study); light text is not better for reading in general | [NN/g](https://www.nngroup.com/articles/dark-mode/) | A5 adds a softer dark, changes no default |
| Hidden or tiny controls were the main complaint about Apple Books in iOS 16 | [TidBITS](https://tidbits.com/2022/10/03/apples-books-ios-16/) | new controls carry words, 48 dp targets |

The forum evidence is a handful of threads, found by search and read as search extracts. It shows that the problems exist, not how common they are.

Found in the code: `ReaderHostFragment.bind` passes no navigator listener, so a tapped link is followed and its origin is never put in `ReaderJumpHistory`; `canReturn` shows only inside the overlay; `ReaderContentsList` always starts at the top; `typographyPreferences` always justifies in the clean layout.

## Global constraints

AGENTS.md sections 2 and 3 apply. In short: strings in EN and VI; no new Gradle dependency or permission; `windbook.db` v11 and `reading_tests.db` v1 unchanged; no AI attribution in commits; no push; no text or title from the owner's books in git or the app; `/home/kent/Library` is read-only; TDD; no new lint warnings (baseline 0 errors, 26 warnings; 891 JVM tests). Run Gradle only through `flock /tmp/windbook-gradle.lock ./gradlew ...` because two agents share one 15 GB machine.

## Changes after the critique (these win over the text below)

Two agents challenged the first version against the code and the content. Accepted:

- **A0, new and first.** Contents entries that point at an empty anchor (`<a id="x"></a>`) are never seen as reached: controls lock for 5 s, an error shows and no way back is recorded. By a count over the raw HTML, about 242 of 668 books with contents have such targets. Zero-width targets are accepted for fragment-only locators, after a device test shows the failure.
- **A1** reserves nothing: Readium already leaves 40 dp blank at the bottom of a page (20 dp in landscape) and the app adds 16 dp; the footer is drawn there. The count has its own flow, sampled until two layouts agree. Hidden for fixed layout.
- **A2** uses the page's own click handler for notes, because only 17 of 673 books have a target Readium accepts as a footnote while about 80 more use superscript markers. It falls back to following the link. Link origins are recorded in `shouldFollowInternalLink`, which also ends a pending restore. The pill shows only after the location changed. Note sheet and pill survive rotation; the jump history does not survive process death.
- **A3** brightness is left out of backups explicitly, in capture and in merge. The black layer covers the whole window and is capped near 60 %. Phone-wide controls stand outside the "This book / All books" selector and are absent from Settings.
- **A4** also needs `LayoutCss.kt`, which forces justified text on body paragraphs.
- **A5** as planned: 0.1.22 reads the unknown colour as "inherit"; a later typography edit there drops it.
- **A6** matches by file, then by the last anchor at or before the current screen, not by title. PDFs mark the last entry at or before the page.
- **B** passage 3 has 850 to 950 words with denser argument; `pack.py` refuses repeated answer patterns and too many longest right options; the blind pass starts without the passages. Tests 7 to 10 are not in this release.
- **C** stores no `study.db`. Two write-once DataStore keys per lesson (learned, reviewed) are already covered by backup format 2, so 0.1.22 can still restore a newer archive. This replaces the `study.db` of spec section 9 for grammar. After 3 days a learned lesson shows "Review due".
- **C** marking ignores punctuation; commas are tested only by choice. `CORRECT` highlights one wrong segment. After a miss all accepted answers are shown, with "My answer also fits". A test over the real file proves that every key passes and every original error fails.
- **C** topics: B1 articles and countable nouns replaces past continuous; B2 agreement and sentence boundaries replaces modals of deduction; C1 articles with abstract nouns replaces ellipsis.

## Part A: Reading (agent "reader")

**A1 Page footer (EPUB and TXT).** One small line at the bottom of the page: "N pages left in this section" on the left, whole-book percent on the right. Hidden while the overlay is shown, but its space is always reserved so the page never re-flows on a tap. N comes from the live page layout in the web view, not from Readium positions. It says "section" because one file may hold several chapters. A switch in the Aa sheet, on by default. Unknown N shows only the percent. PDFs are not changed.

**A2 Footnotes and links.** Pass an `EpubNavigatorFragment.Listener`. A `FootnoteContext` opens a sheet with the note as text (no images, no scripts, no network) and "Go to note". Any other internal link is followed and its origin recorded in the jump history. After a link jump a pill "Back to where I was" stays on the page until tapped or until the reader has turned 3 pages. External links do nothing, as today.

**A3 Brightness.** A slider in the Aa sheet and in the PDF View dialog, plus "Use phone brightness" (default). It sets the reader window only and is undone on leaving. The lowest part of the slider adds a black layer so the page gets darker than the phone's minimum. It must never make the controls unreadable or block touches. Stored per phone, not per book, and not in backups.

**A4 Alignment.** Justified (default, unchanged) or left, per book or global like the other typography fields. No effect when the original formatting is kept.

**A5 "Soft dark" colours.** Warm grey page with warm light text, contrast at least 7:1, next to the existing black. Defaults do not change. Stored values must survive being read by 0.1.22 without a crash.

**A6 Contents** opens scrolled to the current chapter, and marks one row only when titles repeat.

## Part B: Tests 4 to 6 (agent "learning")

Follow Tasks 4 and 6 of `docs/superpowers/plans/2026-12-23-built-in-reading-tests.md`, including its topic table, sizes (13, 13, 14), 21 notes per passage, two public sources per figure or date, `overlap.py`, and `pack.py`. Differences: the agent writes the questions itself (as for tests 1 to 3), and the blind pass is done by the other agent from a file without keys. Not more than about 1 in 3 right choices may be the longest option. Tests 7 to 10 follow only if quota remains.

## Part C: Grammar (agent "learning")

**Content.** `content/grammar/<level>-<nn>-<slug>.json`, packed by `tools/grammar/pack.py` into `assets/learn/grammar.json`. A lesson: `id`, `level`, `title`, `pattern`, `rule`, 4 `examples` with translation, 2 or 3 `mistakes` Vietnamese learners make (wrong, right, why), 8 `exercises` (`CHOICE`, `GAP`, `CORRECT`) with every accepted answer and an explanation. Text for the learner is EN and VI. The packer refuses missing fields, a key that is not an option, a gap count other than one, repeated ids and duplicate options.

At least 18 lessons, 6 per level:
- B1: present perfect or past simple; past continuous and past simple; first and second conditional; defining relative clauses; passive, simple tenses; comparison.
- B2: third and mixed conditionals; non-defining relative clauses; reporting verbs and reported speech; modals of deduction, present and past; gerund or infinitive; linking contrast and cause.
- C1: inversion after negative adverbials; cleft sentences; participle clauses; nominalisation; hedging; ellipsis and substitution.

**App.** A third switch "Grammar" / "Ngữ pháp" in Learn. List by level with the approximate IELTS range and "x of y learned"; a lesson page; exercises one at a time with the explanation after each answer; a result. Learned at 7 of 8, repeatable, all levels open. Marking is pure Kotlin in `:core:model`: case, spacing, curly quotes, final punctuation and contractions do not matter.

**Data.** New `study.db` v1 in `:core:data`, one table of finished lesson runs. Backup and restore include it additively, older archives still restore, and 0.1.22 behaviour on a newer archive is stated and tested.

No band prediction, and no claim of a connection with IELTS.

## Verification

1. Cross-review: each agent reviews the other's branch. Blind answers for all 120 test questions and all grammar exercises; every disagreement is read again and logged.
2. CI command of AGENTS section 3, then the `:reader` device suite.
3. Emulator: footnote popup, link and back, footer without re-flow, dimming and its reset, both alignments, soft dark, contents position; a grammar lesson finished in flight mode; upgrade from 0.1.22 keeps data; backup and restore with grammar results; EN and VI, 100 % and 130 % text.
4. Export the release APK and SHA-256 to `publish/`, update AGENTS sections 8 and 9. The owner decides on merge and push.

## Quota

`python3 .superpowers/usage/usage.py` before each large step: `GO` continue, `PAUSE` (5-hour window at 85 % or week at 92 %) commit and stop. Work resumes about 4 minutes before the reset.

## Not in this plan

The offline dictionary (its 200-word trial comes first), A1, A2 and C2 grammar, time estimates in minutes, rotation lock, Play Store release.
