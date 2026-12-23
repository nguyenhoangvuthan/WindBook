# IELTS Reading from your own books

Date: 2026-12-23
Status: written for the owner's approval. Nothing is implemented.
Baseline: `main` 0.1.19, database v11.
Puts on hold: the C1 grammar pilot of `2026-11-26-book-grammar-design.md`. Its in-book examples can come back later.

## 1. Intent

The Learn tab prepares the owner for IELTS Reading (target 8.0) with texts from books he already
owns. He first learns what a text needs (how each question type works, words, prepositional phrases
and collocations, grammar), then takes an exam: one full test in one sitting, or an exercise on one
text or one question type. Updraft is a reading app, so the owner cut Listening and Speaking on
2026-12-23 and wants reading comprehension only.

## 2. Goals, non-goals, anti-goals

Goals
- Learning and Exam sections for IELTS Reading, fully offline on the phone.
- A first batch of 3 full tests: 9 passages, 120 questions, written by the quantised model on the
  owner's computer from his English books.
- Every answer key is checked before it reaches the phone, and every result shows the sentence in
  the passage that proves the answer.

Non-goals
- Listening, Speaking and Writing tests; calling a model from the phone; creating tests on the phone.
- VSTEP, TOEIC and Destination courses; Vietnamese books; scanned books.
- Removing existing features: the two-minute speaking button and pronunciation stay as they are.

Anti-goals
- A wrong key presented as right.
- Any claimed or predicted band score. Results show correct answers out of the total.
- Book text, book titles or generated tests in git. The repository is public.
- Copied Cambridge or other published exam material.

## 3. What the trial showed (2026-12-23)

Qwen3.5 9B (IQ3_M) wrote 39 questions on 3 passages, about 30 seconds each. All were read by hand.

| Type | Result |
|---|---|
| True / False / Not Given (15) | 4 wrong keys, 2 arguable |
| Multiple choice (12) | 1 with two right answers, 1 loosely worded, 10 usable |
| Completion (12) | 5 without a gap, 7 usable but close to the original wording |

A blind second pass by the same model caught 3 of the 4 wrong True/False keys and neither weak
multiple-choice question. So the model drafts, code filters, and a review of every key decides.
The scan of part of the library found 286 passages of 700 to 950 words in 11 books.

## 4. Approaches

1. **Prepare tests on the computer, import one file on the phone (chosen by the owner).** Offline,
   and keys are checked first. New tests need the computer.
2. The app asks the computer's model over Wi-Fi. Tests from the text being read, but the computer
   must be on, the model must be exposed to the network, and wrong keys reach the reader.
3. The model runs on the phone. Dropped: the phone has 4 GB of memory.

## 5. Making the tests (computer)

Python scripts in `tools/reading-tests/`, standard library only. They read `/home/kent/Library`
without writing to it. Drafts and finished files go to `.superpowers/reading-tests/` (ignored).

1. **Passages.** Continuous non-fiction prose of 700 to 950 words from English EPUBs, no code and no
   fiction. A text must make sense on its own from its first sentence. Footnote marks are removed.
   One test uses 3 different books and totals 2,150 to 2,750 words, ordered from easiest to hardest.
2. **Drafting.** One request per question type, asking for about twice the questions needed.
   Types: True/False/Not Given, multiple choice, sentence completion, matching headings. Matching
   headings was not in the trial. It gets its own trial and is dropped if it fails.
3. **Automatic filter.** Rejects a question when its evidence is not in the passage word for word,
   a completion has no single gap or an answer that is not 1 to 3 words of the passage, the sentence
   repeats too much of the original wording, options repeat, or the blind pass disagrees with the key.
4. **Key review.** The agent running the work reads each remaining question against its passage and
   accepts, corrects or rejects it, with a reason. Only accepted questions are packed. The review also
   covers the learning notes and their Vietnamese.
5. **Assembly.** 40 questions per test (13, 13, 14), all types present, and True, False and Not Given
   each used at least twice per test.

The computer's model server is shared. The scripts wait until it is idle, never replace a model
another program is using, and never stop it.

**File.** One JSON file, `Updraft-reading-<date>.json`: format version, then tests with a stable id,
a revision, passages (paragraphs, source book title), questions (type, prompt, options, accepted
answers, evidence, a short explanation in English and Vietnamese) and learning notes per passage.

## 6. On the phone

```
Learn
 ├ IELTS Reading
 │   ├ Learning
 │   │   ├ How each question type works      (bundled, English + Vietnamese)
 │   │   └ By passage: words · prepositional phrases and collocations · grammar
 │   └ Exam
 │       ├ Full test      3 passages · 40 questions · 60:00
 │       └ Exercises      by passage · by question type
 └ My words               (today's saved vocabulary, unchanged)
```

**Learning.** Question-type lessons are written for the app and bundled: what is asked, a method, the
usual traps, one worked example on an original text. Notes per passage come from the file: about 12
words, 6 phrases and 3 grammar points, each with a Vietnamese explanation, its sentence and the
existing offline pronunciation button. Notes never reveal an answer. The Exam section can be opened
at any time; Learning is suggested first, not forced.

**Taking a test.**
```
 Passage 1 of 3        42:10        Submit
 [ Passage ]  [ Questions 5/13 ]
 A  Text of the paragraph …
 B  Text of the paragraph …
```
One tap switches between passage and questions; each keeps its place. Answers are saved as they are
given. A full test ends 60 minutes after it starts, also when the app is closed in between, and is
submitted by itself. Exercises have no limit and show the time used. An unfinished attempt can be
resumed or discarded. Submitting with empty answers asks once.

**Marking.** By code, offline. Completion answers ignore case, extra spaces and end punctuation, and
accept each listed variant. An empty answer is wrong.

**Result.** Correct out of total, per passage and per question type, time used, then each question
with the reader's answer, the key, the explanation and the evidence marked in the passage. "This key
is wrong" removes a question from this and later scores on this phone, and can be undone. Earlier
attempts stay listed.

**Import.** "Add tests" in the Exam section opens the system file picker. The whole file is checked before
anything is saved; a damaged or newer file changes nothing and says why. A test with the same id is
replaced only by a higher revision, and its past results stay. A test can be deleted after a
confirmation. With no tests, the section explains where the file comes from.

## 7. Data

Tests, attempts and rejected questions live in their own database file, `reading_tests.db`, version
1. `windbook.db` stays at v11. Reason: an unmerged branch on the owner's other computer already uses v12
and v13 of the main database, and a second v12 could not be told apart from it.

Backup and restore include all three, additively and idempotently like the rest. The archive format
version goes to 2, so older builds report a newer archive instead of a damaged one. Version 1
archives still restore.

## 8. Constraints

- No new Gradle dependency. Every visible string in English and Vietnamese. No network use added.
- Marking, file validation and timing rules are pure Kotlin in `:core:model`, tested on the JVM.
- Tests in the repository use invented texts only.
- Next free version: 0.1.20, code 21. The unmerged branch must take a later number.

## 9. Done when

- The first batch has 3 tests with 120 questions, each key reviewed, and the review log says how many
  drafts were rejected and why.
- On the emulator: import, one full test through to the result, one exercise per question type, resume
  after the process is killed, time running out, and backup and restore, in both languages and with
  large text.
- The APK and the test file are ready to copy to the phone.

## 10. Order of work

1. Generator, first test and its key review. This comes first because the quality of the keys decides
   whether the rest is worth building.
2. The app: data, import, Exam, results.
3. Learning notes and question-type lessons, backup, remaining two tests.

Left to the builder: wording of prompts, overlap threshold for "too close to the original", layout
details, and how attempts are stored.
