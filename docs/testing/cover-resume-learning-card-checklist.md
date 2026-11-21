# Cover resume, annotated AI card and pronunciation — checklist (0.1.16)

Spec: `docs/superpowers/specs/2026-11-21-cover-resume-learning-card-design.md`. Plan: `docs/superpowers/plans/2026-11-21-cover-resume-learning-card.md`.
Device: emulator `Medium_Phone_API_37.0` (Android 37), synthetic books only (243 generated EPUBs: 240 with a 1200×1800 cover, 3 without). No owner books were copied.

| # | Check | Result |
|---|---|---|
| A1 | Choose folder → grant → force-stop ~4 s into the scan | Stopped at 99/243 books found, 21 covers, 3 misses, run left `RUNNING` |
| A2 | Reopen without touching Scan | Stale run marked `INTERRUPTED`, new run `COMPLETE` within ~20 s: 243 books, 240 covers, 3 misses |
| A3 | Force-stop and reopen again | No new scan run (2 runs total); the 3 cover-less books are not re-extracted |
| B1 | AI card layout (order, translation on tap, traps hidden, v1 answers) | JVM/Robolectric only (`LearningCardTest`, `LearningViewModelTest`, `LearningAnswerTest`); the emulator has no Gemini key, so no live Gemini answer was checked |
| C1 | Settings shows Pronunciation with British English (default) and American English | Pass |
| C2 | EPUB selection → Note → Pronounce with British, emulator has only an en-US offline voice | Dialog "No offline British English voice is installed…" with Install voice; nothing spoken |
| C3 | Switch to American English → Pronounce | Google TTS synthesised with offline voice `en-us-x-tpf-local` and played to the speaker |
| C4 | Second tap within 4 s plays slower | JVM only (`PronunciationTest`); rate not observable in logcat |
| C5 | PDF action bar and Vocabulary Pronounce | JVM only (`PdfSelectionActionsTest`, compile); not checked on device |

Not checked: physical phone (Nubia Neo 3 GT), live Gemini v2 answer quality, British voice audio, PDF selection on device.
Note: in EPUB the native selection menu still shows Note and AI translate; Pronounce is one tap further, in the Highlight dialog opened by Note, and in the AI card.

After the review fix pass (resume once per process, atomic startIfIdle, TTS recovery): reinstalled over the same data; reopening started no scan (244 books, 241 covers, 3 misses); American Pronounce still synthesised with `en-us-x-tpf-local`. CI 619 JVM, 0 fail; lint 0 errors.
