# Learning content that ships inside the app

Date: 2026-12-23
Status: approved by the owner on 2026-12-23. Nothing in this document is implemented yet.
Baseline: 0.1.21, `windbook.db` v11, `reading_tests.db` v1.
Replaces: the "Add tests" flow of `2026-12-23-ielts-reading-design.md`, and the C1 grammar pilot of
`2026-11-26-book-grammar-design.md` (its practice on book sentences is not part of this design).

## 1. Intent

The owner wants an app that anyone can download from the Play Store and learn with at once. Today the Learn
tab is empty until a file made on the owner's computer is copied to the phone; the owner installed 0.1.20 and
saw no tests at all. Three things must be there from the first start: reading tests, a dictionary that opens
from the word being read, and grammar for every level.

## 2. Goals, non-goals, anti-goals

Goals
- 10 full IELTS-style reading tests: 30 passages, 400 questions.
- An offline English-Vietnamese dictionary: about 10,000 headwords and 2,000 phrases, opened from a selection
  in a book or by search.
- About 60 grammar lessons from A1 to C2 with exercises marked offline.

Non-goals
- Listening, Speaking and Writing tests; Vietnamese-English; other languages; accounts; downloads after install.
- Publishing on the Play Store. Section 9 lists what it needs; it gets its own plan.

Anti-goals
- Text copied from the owner's books, or their titles, inside the app.
- A wrong answer key or a wrong meaning presented as right without it having been checked as described here.
- A predicted band score, or any suggestion that the app is an official IELTS product.

## 3. What was measured (2026-12-23)

- 296 English EPUBs hold 27.1 million words. English PDFs were not counted.
- Of those words, 94.7 % are in a common spelling dictionary; the rest are mostly names, code and foreign words.
  Of the dictionary words, 5,000 headwords cover 98.8 % and 10,000 cover 99.8 %. Word forms were reduced to
  headwords with simple rules, so these are estimates.
- Earlier key reviews: of 414 drafted questions 213 passed the automatic filter and 120 were used, and only 10
  of the 120 needed no change. The local model drafts; it cannot be trusted with keys.

## 4. Approaches

**Passages**
1. **New texts on topics found in the owner's books (chosen by the owner).** Can be given to anyone.
2. Text copied from the books, as in the first three tests. Fast, but cannot be distributed.

**Dictionary**
1. **Open English WordNet for definitions, Vietnamese meanings written for this app (chosen by the owner).**
   WordNet is CC BY 4.0: credit is required. The Vietnamese needs checking.
2. An existing open English-Vietnamese dictionary. Quicker, but the one found states the GPL, which may
   require opening the app's source.
3. Wiktionary. Credit and share-alike; its Vietnamese coverage was not measured.

**Learn screen**
1. **Three switches: Reading, Grammar, Words (chosen by the owner, draft A).** Tests are visible at once.
2. Everything on one page. All levels visible, but a long scroll.

## 5. The Learn tab

```
 Học tiếng Anh
 [Luyện đọc]  Ngữ pháp   Từ vựng
 ┌ Đề 3 · còn 42:10          [Làm tiếp] ┐
 Đề thi
 ┌ Đề 1   Giáo dục · Kiến trúc · Biển   ┐
 │ 3 bài · 40 câu · 60 phút             │
 │ [Làm cả đề]   Luyện từng phần        │
 └──────────────────────────────────────┘
 Cách làm bài
```

Draft A on the Superdesign canvas shows the layout. The app's existing colours, type and components are used.

## 6. Reading tests

**Passages.** 700 to 950 words each, on general subjects that occur in the owner's non-fiction books: science,
history, work, cities, psychology, technology. Every factual statement comes from public sources noted in the
work log, at least two for figures and dates. No invented studies, people or numbers. A script compares each
passage with the text of the owner's English EPUBs and rejects any run of 8 or more identical words, apart from
names and fixed terms.

**Questions.** As before: the local model drafts, the filter rejects, and the agent reads every question against
its passage and accepts, corrects or replaces it. Then a blind run answers all of them, and each disagreement is
read again. Notes per passage: about 12 words, 6 phrases, 3 grammar points.

**In the app.** The tests are assets and are added at the first start of a version that brings new ones, through
the existing file check and "higher revision wins" rule. "Add tests", its picker and its messages are removed.
A built-in test cannot be deleted. The three earlier tests are not shipped: a phone that has them keeps them and
their results, and can still delete them. Where a test named its book, it now names the topic.

## 7. Dictionary

**Opening it.** Long-press a word (the normal Android gesture, extendable to a phrase). The actions appear with
"Dịch" first. It opens a sheet over the page:

```
 gradually   /ˈɡrædʒuəli/   🔊
 trạng từ
 dần dần, từ từ
 happening by small steps over time
 Example sentence. · Vietnamese translation.
 Cụm từ hay đi cùng: gradually increase: tăng dần …
 [ Lưu từ ]    Hỏi AI (cần mạng)
```

A single tap keeps turning pages or showing the controls. The present "AI translate" moves behind "Hỏi AI" and
still asks before it uses the network. This works in reflowable EPUBs, and in PDFs with text on Android 15 and
later, where selection works today. Elsewhere the learner searches under Words.

**Finding the entry.** The exact phrase first, then its base form ("went" finds "go"). If a phrase has no entry,
the sheet lists its words that do. If nothing is found it says so and offers "Hỏi AI".

**An entry.** Part of speech, up to 4 meanings with the most common first, a Vietnamese meaning and a short
English definition for each, one example with its translation, common phrases, and IPA when a source with a
suitable licence has it. The word level shown in the draft is left out: no freely licensed list was verified.

**Which words.** Frequency in the owner's English books decides; only counts leave the books. Phrases are
phrasal verbs, idioms and set combinations found in at least 5 books. Example sentences are newly written.

**Making and checking it.**
1. Trial: 200 headwords from common to rare. The agent checks every meaning and records the error rate and time.
2. The full set is made only if at most 2 % of the trial meanings are wrong. Otherwise the owner gets the numbers
   and chooses again.
3. In the full set a second pass flags doubtful meanings, and all flagged ones are read. Then 500 random entries
   are checked, and the measured error rate is reported to the owner before release.

**Saved words** keep the word, its meaning, the sentence and its place in the book. They appear under Words with
the words saved from AI answers. The same tab has the dictionary search.

## 8. Grammar

| Level | IELTS, approximate | Lessons, about |
|---|---|---|
| A1, A2 | below 4.0 | 22 |
| B1 | 4.0–5.0 | 12 |
| B2 | 5.5–6.5 | 12 |
| C1 | 7.0–8.0 | 10 |
| C2 | 8.5–9.0 | 4 |

IELTS publishes no grammar list per band, so the app orders lessons by CEFR level and shows the band as
approximate. Together the levels cover the whole 1 to 9 scale.

A lesson has the pattern, a rule in Vietnamese and English, 4 examples with translations, mistakes Vietnamese
learners often make, and 8 exercises: choose, fill the gap, correct the sentence. Marking is offline and explains
each answer. A lesson counts as learned at 7 of 8 and can be repeated. All levels are open from the start.

All text is written for the app. The owner's grammar books may show which subjects a level usually has; their
wording, examples, exercises and order of units are not used. The agent checks every key.

## 9. Constraints

- Everything works offline. No new permission and no new Gradle dependency.
- Interface strings in Vietnamese and English. Explanations in both, dictionary meanings in Vietnamese.
- `windbook.db` stays at v11. Saved dictionary words and grammar results go into a new `study.db`, version 1.
  Backup and restore include it, additively, and older archives still restore.
- The dictionary is a read-only file, replaced as a whole by an app update. It never enters a backup.
- Credits for WordNet and any pronunciation data are in the app's licence screen, with the statement that the app
  is not connected with the owners of IELTS. Licences are checked at their official source before use.
- Content files contain no book text or titles, so they are kept in git. The repository is public.
- Tests, checks and marking stay pure Kotlin in `:core:model` where they are today.

The Play Store will need, in its own plan: a real release key (0.1.21 is still signed with this computer's debug
key, and changing it means one reinstall after a backup), an app bundle, a privacy policy and data-safety form that
cover the Gemini action, and, for a personal account created after 13 November 2023, 12 testers for 14 days.

## 10. Order of work

Each part has its own plan, branch, review and version.

1. **Reading:** the new Learn layout and built-in tests. It may be released with fewer than 10 tests as soon as at
   least 3 are checked; the rest follow in updates.
2. **Dictionary:** the 200-word trial first, then the app side and the full set.
3. **Grammar:** B1 to C1 first, then A1, A2 and C2.

The Grammar switch appears when its first lessons ship; an empty section is never shown.

## 11. Done when

- A fresh install in flight mode shows the tests, and one can be finished with its result.
- In an EPUB and a text PDF, selecting a word and tapping "Dịch" shows its meaning in flight mode.
- Every key was reviewed, and the logs say how many drafts were rejected. The dictionary error rate is measured.
- An upgrade from 0.1.21 keeps books, notes, saved words, tests and results. Backup and restore work with the new data.
- Both languages and large text were checked on the emulator, and the owner tried the app on the phone.

## 12. Left to the builder, with the calls already made

Calls made while writing, for the owner to check: 10,000 headwords instead of 20,000; long-press instead of a
single tap; no word level; the 2 % limit; 60 lessons and the mark of 7 of 8; content kept in the public repository;
the order reading, dictionary, grammar.

Open to the builder: whether the selection actions are the system bar or the bar in the draft (which must not run off
the screen), file formats, how many headwords fit in one request to the model, and how the dictionary file is stored.
