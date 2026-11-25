# Learn from your books: sentence structures and words by level

Date: 2026-11-26
Status: approved by the owner on 2026-11-26. Nothing beyond the existing Learn tab (branch `learn-tab`) is implemented.
Baseline: 0.1.17, database v11.
Supersedes: the November 17 Learn tab design (`2026-11-17-learn-tab-design.md`). Its word review
is merged into this design (section 5, Words); its frequency-band levels and in-chapter word
suggestions are deferred (section 8).

## 1. Intent

Updraft becomes a reader that also teaches English for IELTS, VSTEP and TOEIC. The first user is
the owner; later users are expected, so nothing may assume one person or one library.

The Learn tab holds two kinds of study item: **sentence structures**, organised by level, and
**words and phrases** the learner saved while reading. Every example is a real sentence from the
learner's own books, linked to its place in the book. The owner's reason: working through a book
sentence makes that sentence understood, so the book reads more deeply when he returns to it.
Learning helps reading and reading reinforces learning.

Progress is not time-based. The learner picks a target level and practises until every structure
of that level is mastered. The owner's target is IELTS 8.0 (C1).

## 2. Goals, non-goals, anti-goals

Goals
- A Learn tab with a catalogue of sentence structures per level, shown in the scale of the learner's
  chosen exam, and the learner's saved words in the same study flow.
- Every example is a sentence from the learner's own books and opens at its location.
- Each item is practised in three steps on book sentences: recognise, understand, use.
  Mastery, review and level completion follow section 6.
- The core works offline and without an API key. Gemini, when configured, grades the understand
  and use steps.
- Sentences already studied are marked while reading; tapping one reopens its item.

Non-goals (this design)
- Reading question types, listening, essay marking, speaking scoring.
- Accounts, sync, a server, bundled books, cross-device progress.
- Scanned PDFs, Vietnamese books, TXT, paused formats.

Anti-goals
- Any claim that the app awards or predicts an exam score. The app says "C1 structures mastered",
  never "you have IELTS 8.0". Grammar and vocabulary are only part of every exam's score.
- Background network use. AI grading is an explicit, labelled action, as today.
- Progress that can be lost: backup/restore ships before this feature (section 8).
- Copying a published grammar profile, word list without a compatible licence, or exam material.

## 3. Levels and exam scales

One internal axis, CEFR. Each exam is a display mapping. Values are approximate and must be checked
against the official tables before release (IELTS CEFR mapping; ETS TOEIC Listening and Reading
CEFR mapping; Vietnam's six-level framework for VSTEP).

| CEFR | IELTS | VSTEP | TOEIC Listening + Reading |
|---|---|---|---|
| B1 | 4.0–5.0 | Level 3 | about 550 |
| B2 | 5.5–6.5 | Level 4 | about 785 |
| C1 | 7.0–8.0 | Level 5 | about 945 |

The catalogue covers B1–C1, the range all three exams share. A2 and C2 can be added later as data.
Settings holds the chosen exam (display only) and the target level. Words carry no level in this
design.

## 4. Approaches

1. Fully offline. Rules find examples; recognition is checked by the rule; understanding and use
   are self-checked. Free and keyless, but self-checking is lenient and some examples are wrong.
2. **Offline core, AI grading when available (chosen by the owner).** As 1, plus Gemini grades the
   understand and use steps when online with a key, falling back to self-check otherwise.
3. AI does everything (tags chapters, writes and grades exercises). Best quality, but every chapter
   costs requests, needs a connection, and every future user would need their own key since there
   is no server. Rejected.

## 5. Design

**Study items.** One model for both kinds: an item is a structure or a word/phrase. Both have book
examples, practice rounds, progress and review, so scheduling, storage and the in-book marker are
shared.

**Structure catalogue.** Bundled data in app assets, not code: per structure an id, CEFR level,
exam relevance notes, a short rule and explanation in English and Vietnamese, a detection rule id
and a rule version. Content is authored for this app, informed by CEFR descriptions, and reviewed
by the owner. Estimated 60–90 structures for B1–C1. A pilot of about 12 **C1** structures ships
first, matching the owner's target.

**Words.** Saved as today from the AI card, plus a direct "save word" from a selection with no AI
answer (so `vocabulary` no longer requires an answer). Each word keeps its source sentence and
location. Existing saved words migrate in with their sentence where the highlight provides one.
The Notes vocabulary dialog is replaced by a link to Learn → Words.

**Finding examples.**
- Structures: pure Kotlin rules in `:core:model`, one per structure, JVM-tested, no new dependency.
  A rule takes a sentence and returns zero or more spans. Rules favour precision over recall. A pilot
  rule ships only if, on a manual check of 20 candidates from the owner's English books, at least 16
  are correct. That check stays out of git (AGENTS rule 6).
- Words: whole-word, case-insensitive match of the saved form, with simple inflection matching for
  single words (builder's rules); phrases match as written.
- Scanning is on demand, when an item needs examples. Books with reading progress first, then other
  English EPUBs and text PDFs (API 35+). EPUB text comes from the bounded Readium content iterator
  already used by search; PDF text from the existing page text extraction. Results are cached per
  book revision (SHA), locator, item and rule version; a new rule version invalidates its rows.
  Vietnamese books are skipped by a language check; pages with no text are skipped silently.

**Practice round.** One book sentence, three steps.

| Step | Structure | Word |
|---|---|---|
| Recognise | Tap the words forming the structure; checked against the rule's span offline. | The word is blanked in the sentence; type or pick it; checked offline. |
| Understand | Say what the sentence means in context. Offline: compare with the shown analysis and self-check. Online: Gemini checks the paraphrase. | Give its meaning in this sentence. Offline: compare with the saved meaning and self-check. Online: Gemini checks. |
| Use | Write a new sentence with the structure. Offline: the rule confirms the structure is present; the learner self-checks the rest. Online: Gemini grades grammar and meaning. | Write a new sentence with the word. Offline: self-check. Online: Gemini grades. |

"This example is wrong" removes a sentence from the item for this learner and is recorded for rule
tuning.

**In-book marker.** Sentences used in a practice round get a light marker in EPUB and PDF (reusing
the annotation decoration path). Tapping it shows the item and opens it in Learn.

**AI grading.** Uses the existing Gemini integration and key storage. Sends only the book sentence,
the learner's answer, the item and the level. Labelled before sending. JSON answers, as for the
learning card. Requires a desktop quality trial on synthetic sentences across levels before it is
enabled, like earlier AI features.

## 6. Mastery and review

- A round passes when all three steps pass. Self-checked steps count (owner decision 2026-11-26);
  each step records whether it was graded by rule, by AI or by the learner, so a stricter view can
  filter later.
- A structure is **mastered** after 5 passing rounds on different sentences from at least 2 books.
  With only one English book available, the UI says so and asks for another book.
- A word is **mastered** after 3 passing rounds, on different sentences when the library has them
  (builder's call; many words occur in one book only).
- Mastered items come back for review at growing intervals (pure function in `:core:model`). A failed
  review returns the item to practising; 2 passing rounds restore it.
- A level is **completed** when every structure of that level is mastered.

## 7. Data

Additive migration v11→v12: `study_examples` (cache), `example_rejections`, `practice_rounds`
(steps, results, grader per step), `item_progress` (state, next review); `vocabulary` gains
`book_id`, `quote` and `locator` and its `answer_id` becomes optional. Exam and target level in
DataStore. All are durable learning data except the example cache, which backup may omit and rebuild.

## 8. Order of work

1. Backup/restore and note export (approved October 29 design, section 4), with its plan refreshed for
   database v11 and the learning tables that exist today. Ships first.
2. Learn tab, pilot C1 catalogue and rules, words, scanning, offline rounds, mastery and review,
   backup coverage of the new tables.
3. AI grading after its desktop trial.
4. Full B1–C1 catalogue and in-book markers.
5. Later, each needing its own decision: word levels (frequency bands from a licence-compatible list)
   and "words worth learning in this chapter".

Each step is its own plan, branch and review under AGENTS.md section 6.

## 9. Left to the builder

Exact rule heuristics and word inflection matching, card layouts, review interval constants, scan
batch sizes and limits, how many candidates to cache per item, the language check for books, and how
existing saved words without a usable sentence are presented.
