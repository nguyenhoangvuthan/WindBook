# WindBook Roadmap (plan index)

EPUB layout fidelity (2026-12-23, 0.1.19): implemented and merged into local `main`. See the [design](../specs/2026-12-23-epub-layout-fidelity-design.md) and [checklist](../../testing/epub-layout-fidelity-checklist.md).

Current priority amendment (2026-11-16): owner selected B — EPUB selection/highlights/notes → single-book AI trial for EPUB/text PDF → backup/export. The [AI specification](../specs/2026-11-16-single-book-ai-design.md) is a draft for review; the prior blanket AI exclusion is lifted only for this scoped design. Library-wide AI and related books remain deferred. Existing EPUB scope approval stands; the optional desktop upload experiment remains unanswered. Historical ordering below records earlier decisions.


Spec: `docs/superpowers/specs/2026-10-13-windbook-design.md`

The spec covers eight milestones. Each milestone is shippable on its own (signed APK the owner daily-drives) and gets its **own detailed implementation plan**. That plan is written when the milestone starts, because it builds on the real interfaces the previous milestone produced. Planning all eight in detail now would mean inventing signatures that M1 will change.

| Milestone | Plan file | Depends on | Delivers | Status |
|---|---|---|---|---|
| M1 Core reading loop | `2026-10-13-windbook-m1-core-reading-loop.md` | — | Import → library → read EPUB/PDF → never lose place; CI; signed APK | Done (v0.1.0; phone checklist remains) |
| Look & feel | `2026-10-14-windbook-look-and-feel.md` | M1 | Cream & bronze palette (light + warm dark), Literata, restyled Library/Reader, 4-tab shell, Settings (language, storage, about). Later milestones build their screens to `2026-10-14-windbook-look-and-feel-design.md` §5.6 | Done (branch `look-and-feel`) |
| PDF display | `2026-10-15-windbook-pdf-display.md` | Look & feel | Own PDF renderer (framework PdfRenderer, PDFs no longer opened through Readium), auto-cropped margins, vertical scroll / page by page per book, `book_preferences` (schema 2), EPUB edge spacing, no crash on missing EPUB resources, landscape covers | Done (branch `pdf-display`) |
| PDF comfort | `2026-10-16-windbook-pdf-comfort.md` | PDF display | Light PDF import (no full-size Readium cover), per-book zoom memory with reading-order volume keys. Reflow removed by owner decision on 2026-10-20; legacy choices reopen vertically | Done; Reflow removal integrated into `main` (2026-10-27) |
| M2 Reading comfort | `…-m2-reading-comfort.md` | M1 reader host, DataStore | Themes, auto theme, fonts, typography, weight boost, brightness, low-flicker dim, warm tint, settings sheet, per-book prefs, orientation, spreads, e-ink mode, break nudge | Plan at M1 done |
| M3 Navigation & flow | `…-m3-navigation.md` | M1, M2 settings sheet | TOC, bookmarks, footnote pop-ups, back-after-link, sessions, status footer + time left, EPUB search, image viewer, auto-scroll, custom tap zones + key bindings | Plan at M2 done |
| M4 Highlights & notes | `…-m4-highlights-notes.md` | M3 sessions/locators | Highlights/underline + notes, per-book list, Quotes hub, tags, Markdown export, quote image | Plan at M3 done |
| M5 Language & learning | `…-m5-language.md` | M4 selection menu | Lookup card, StarDict dictionaries, ML Kit translation, pronounce word, Wikipedia, vocabulary, SM-2 review (words + highlights), parallel bilingual view | Plan at M4 done |
| M6 Library power | `…-m6-library.md` | M1 importer | Collections, watched folders, book details/metadata edit, CBZ, Glance widget, OPDS/Calibre, stats + goals, user fonts | Plan at M5 done (can swap order with M5) |
| M7 Data & sync | `…-m7-data-sync.md` | All data tables | Backup/restore, scheduled backup, WebDAV sync, KOReader progress sync, Readwise push, Anki CSV | Plan at M6 done |
| M8 PDF annotations & Play readiness | `…-m8-pdf-play.md` | androidx.pdf stable (gate) | PDF search/highlights/ink, a11y audit, baseline profiles + benchmarks, AAB + Play listing | Plan at M7 done |

Excluded by decision: read aloud / TTS playback, AI assistant, and the benchmark's ✗ items.

Next-priority direction (2026-10-29): owner requested fixing slow scan/update cover
appearance first, followed by typography/core navigation, offline backup/export,
and EPUB notes. Written scope is proposed in
`../specs/2026-10-29-reading-priorities-design.md`, with phased plan
`2026-10-29-reading-priorities.md`; both approved on October29 ("Tôi đã duyệt xong"). These are focused
subsets of M2/M3/local-M7/M4, not completed milestones. Cover-speed and core reading controls are implemented and delivered cumulatively in0.1.7;
benchmark and validation limits are recorded in their testing checklists. Cloud sync, scan notes and paused formats remain
deferred.

Reading-controls amendment (2026-11-10): owner approved Back/title/Contents/overflow,
a left contents drawer, bottom position slider and PDF current/total page entry,
with PDF double-tap retaining zoom. The owner explicitly added embedded PDF
contents via the existing metadata adapter. EPUB/TXT search remains in scope;
PDF full-text search remains deferred. Updated reading-priorities design3.2–3.3
and planB3–B4a record the cache/backfill and verification contracts. Implemented in0.1.7: toolbar/left drawer/slider, PDF page entry, revision-bound bookmarks,
EPUB/TXT bounded search and appearance, embedded PDF outline import/backfill.
CI473 JVM and independent review pass; API31/36 checks are recorded in
`docs/testing/reading-controls-checklist.md`. This is a focused M2/M3 subset.
The retained cover-speed change reduces first-cover median1218→454ms and fresh scan
7752→6804ms on240 synthetic EPUBs in five paired emulator trials; no phone or
owner-library speed claim. Offline backup/export and EPUB notes remain next.

Owner feedback (2026-11-11,0.1.8): Add books offers files or a folder with direct
Android tree selection; Library/Reading show artwork without title/author captions;
the minimal position slider follows observed page locations. Canonical EPUB raster
cover decoding now bounds pixels before allocation. CI484 JVM, native54 API36/51
compatible API31, baseline-only lint and independent fix review pass. Isolated
large-cover observations and limits are in `docs/testing/minimal-library-checklist.md`.
DB8 remains unchanged; backup/export and EPUB notes remain next. APK/checksum are
exported to main-root publish/; main integration/push remain owner decisions.

Folder source increment: Tasks 1–7 implemented and independently reviewed; Task 8 integration/device evidence is recorded in the folder checklist; independent whole-branch review and the consolidated fix-wave rereview are complete (Approved at `b4b702c`). EPUB/PDF/TXT source reading is available; TXT is independently reviewed at `98425b3`. On 2026-10-24 the owner paused FB2/CBZ/CBR/MOBI/AZW3 and prioritized keeping the status bar visible during fullscreen reading. Remaining format tasks in `2026-10-21-ebook-format-readers.md` are deferred, not complete.

Daily feedback increment (2026-10-27): recursive EPUB/PDF/TXT folder-task scan, visible scan defaults, title/time-added sorting and paged PDF defaults implemented. PDF text highlights/notes on Android15+ include CRUD/search and exact passage revisit; this is a scoped M4 subset, not completion of broader annotations/export. Mandatory385JVM tests, baseline-only lint, actual API31/36 gates and independent review pass. The increment is included in version 0.1.4 on `main`; owner phone testing remains open; EPUB/scan notes and paused readers remain deferred. See `docs/testing/daily-reading-feedback-checklist.md`.

Settings alignment correction (2026-10-27,0.1.2): consistent label column, typography and row spacing; actual Vietnamese/English/large-font verification and varied real EPUB/PDF import/read checks. No broader milestone or paused-reader scope change. See `docs/testing/settings-library-checklist.md`.

Minimal launcher icon (2026-10-27,0.1.3): owner-approved Lucide Book Open outline, bronze/cream and themed monochrome, with ISC notice packaged.385JVM tests/lint0errors9baseline warnings, independent review and actual API31/36 launcher checks pass. Deliverable in main-checkout `publish/`; see `docs/testing/launcher-icon-checklist.md`.

Folder covers correction (2026-10-27,0.1.4): scan prepares persistent EPUB/PDF shelf covers before any reader opens; safe cancellation/revisions/cache cleanup and existing-folder backfill verified.408JVM tests, baseline-only lint and independent fix-wave review pass;24 fresh real books save24 covers without opening. Existing libraries rescan to fill missing covers. See `docs/testing/folder-covers-checklist.md`.

Main integration (2026-10-27): owner authorized fast-forward integration through `folder-covers` (`b6fe0de`, version 0.1.4) and push to `origin/main`. Feature branches/worktrees are retained; tags are outside this push. Physical-phone validation remains open.

Cover and PDF fit correction (2026-10-27,0.1.5): whole shelf covers, repeatable PDF
Fit page with measured proportional frames, preserved notes/page/vertical zoom and
error-page tap recovery. External snapshots hash during bounded copy;25-book trials
remove80.84MB redundant reads but do not demonstrate lower wall time (3515ms versus
3634ms medians).417JVM/lint0errors9baseline,14source device tests, actual API36
geometry/note/rescan gates and independent review pass. APK exported to main-root
publish/; integrated into main at `90b6742` under the owner's 2026-10-27 request to push all completed work to `origin/main`. Feature worktrees and local tags are retained. See `docs/testing/cover-import-pdf-fit-checklist.md`.

Single-book trial implementation (2026-11-16,0.1.9 candidate): EPUB notes and scoped
Gemini learning implemented on `single-book-ai` with additive DB10, no new Gradle
dependency; CI502/lint baseline13, API36 native55/API31 compatible52 and independent
fix review pass. Actual EPUB online generation, durable answer/vocabulary,
rotation and offline restart verified. See `docs/testing/single-book-ai-checklist.md`
for remaining UI/manual checks and retrieval limits. Backup/export is next.

Main integration (2026-11-16): owner requested "push to main". Fast-forward from
`b17c541` through `620fc6a` includes all cumulative work through0.1.9. Application
content is identical to the verified trial commit; existing CI/device/review
evidence and open manual checks remain applicable. The push scope is main only.

Speaking from books (2026-11-23). Implemented on `speaking-from-books` for the approved six-family Speaking design. The owner requested main integration and the 0.1.17 test APK on November 24. Reader selections open offline practice with optional private recordings. After the first turn the learner can request a passage-specific Gemini response or a bundled example on another topic. See [verification and remaining trials](../../testing/speaking-from-books-checklist.md).

IELTS reading (2026-12-23, 0.1.20). Implemented on local branch `ielts-reading` for the approved reading-only design: lessons, notes, full tests, exercises, results with evidence, import of prepared test files and backup format 2. Main integration remains an owner decision. See [verification](../../testing/ielts-reading-checklist.md).
