# Two-minute speaking practice from a book passage

Draft for owner review, 2026-11-23. Baseline 0.1.16.

The owner chose two minutes of speaking about an idea just read, with practice across Speaking target bands. After the first attempt, the learner can request both a model answer about the passage and an example of the same speaking task on another topic. The delivery details below are proposed.

## One practice session

1. Select a passage in a reflowable EPUB or a PDF with selectable text. Start speaking practice from the selection. Keep a link back to the passage.
2. Choose a Speaking target or reuse the last choice. Read the prompt and optionally reveal individual keywords or sentence starters. Hide the passage when speaking starts.
3. Speak in English. Two minutes is the goal. A beginner can finish after a single sentence. Recording is optional: with microphone access the learner can record locally and play it back; otherwise the learner speaks aloud and marks the attempt finished.
4. Finishing the first attempt reveals two choices: **Answer about this passage** and **Example on another topic**. Open each text only on request. The learner can view both in either order, retry immediately or finish. Starting the timer, cancelling an attempt or opening hints keeps both choices hidden. Changing the passage starts a fresh session.
5. Invite the learner to take one expression or speaking technique from either example, close the text and speak again in their own words. When both takes are recorded, allow playback of either.

## Band-aware prompts

The chosen number describes a practice target. Each target uses a prompt family, and the learner can request more support at any target. The six families below are product design choices. IELTS assesses fluency and coherence, vocabulary, grammar and pronunciation across the Speaking test. See the [official Speaking descriptors](https://ielts.org/cdn/ielts-guides/ielts-speaking-band-descriptors.pdf).

| Target | Practice with the selected idea | Available support |
|---|---|---|
| Beginner through 3.5 | Name one thing and say one thing about it. | A prompt in the interface language and a short English sentence starter. |
| 4.0–4.5 | Relate the idea to a familiar event and describe what changed. | Three cue words, revealed individually. |
| 5.0–5.5 | Explain a personal example and add a specific detail. | An optional opening phrase and one self-review question. |
| 6.0–6.5 | Paraphrase the author's idea and illustrate it. | Preparation time and space for keywords. |
| 7.0–7.5 | Develop the idea for an unfamiliar listener. | An unseen follow-up after the first turn. |
| 8.0–9.0 | Express a distinction precisely and adapt the explanation to a different listener. | A follow-up and a cue to revisit wording or stress. |

## First version proposed for review

Both examples use the learner's target and speaking prompt. For a passage about asking open questions, the first answer could explain how a question invited someone to give a fuller account. The second could use a cooking example to demonstrate the same speaking technique of explaining an idea through a concrete event.

For the passage answer, the proposed delivery uses the existing Gemini integration. Label the online action before sending the selected text, prompt and target. Keep recordings on the device. Trial the output on synthetic passages across the six prompt families and check that each answer accurately conveys the selected idea, answers the prompt and uses language suited to the target. For the other-topic example, bundle authored English responses by task and target. With no connection or API key, this example and the next speaking attempt remain available.

Use synthetic passages to verify the full session in English and Vietnamese. Check the shortest beginner attempt, cancellation, microphone denial, both reveal orders, an unavailable online response, changing passage and a second attempt with the examples closed. Restoring an unfinished first turn must keep both examples hidden. Test whether the learner can later explain a fresh passage with fewer hints. The learning outcome is the ability to express the idea independently.

This proposal extends the November 17 Learn design. Scheduling and backup coverage for any persisted practice data belong in the implementation plan after design approval.
