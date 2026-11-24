# Speaking from books verification

Branch `speaking-from-books`, Android 0.1.16 development baseline. All device trials used synthetic text. Evidence is kept locally in `.superpowers/sdd/speaking-from-books/`.

| Check | Result |
|---|---|
| Start from a reflowable EPUB | Selected English text, tapped Note, then Speaking practice in the highlight dialog. Preparation showed that selection and the previously chosen 6.5 target. |
| Start from a selectable PDF | Long-pressed English text in a PDF on API 37. The selection bar opened speaking practice with the selected word. |
| Gate both examples | A short unrecorded turn enabled the two choices only after Finish turn. Preparation and speaking concealed both examples. Cancelling, interrupting or reopening another passage resets the appropriate gate in tests. |
| Microphone denied | Denied the Android prompt. The unrecorded route still reached review. |
| Private recording and playback | Allowed microphone access on the next request. Played the first and latest recordings. Both files decoded as AAC, with durations of 3.712 and 4.096 seconds. Both playback controls survived rotation. Closing the session removed its files. Audible speech quality on the owner's phone remains to be checked. |
| Online and offline examples | With no key, the online button reported the key error. In airplane mode on API 37, a 6.5 practice turn exposed both authored examples through the offline action and Switch topic. The network setting was restored after the check. Mock exchange tests cover retry and stale replies. |
| Interruption and task restore | Backgrounding a first turn returned it to preparation. After explicitly killing the background app process, opening a retained EPUB task from Recents displayed its passage at preparation, with both examples hidden. After force-stop, a fresh launch opened the library with an empty speaking cache. |
| Language and font scale | English at default scale and Vietnamese at 130% verified on the emulator. Vietnamese review exposed both separate example choices and the network disclosure. Restored the emulator's original locale and font settings. |
| PDF return and long quote | Regression tests cover preserving a mounted PDF viewport for the exact occurrence, rebuilding selection handles from saved geometry and displaying the entire preparation passage. |
| Research-quality trial | Pending. No configured Gemini key was available on the test emulator. Use two synthetic passages with different subjects at each of the six bands. For each answer record whether it preserves the selected idea, answers the task and uses language appropriate to the target. |
| Learning outcome | Pending owner trial on a fresh passage. Record how far the learner can develop the idea and which hints they need. |

Final CI passed 633 JVM tests (78 model, 165 data, 95 reader, 295 app). Offline lint reported 0 errors and the same 9 warnings as the local baseline. The first API 37 reader suite run passed 58 of 59. The previously observed EPUB selection test expected the selected word and received null. A fresh full run passed all 59 on November 24.

Delivery on November 24: APK version 0.1.17 (code 18) passed 633 JVM tests; offline lint reported 0 errors and 3 existing warnings. The exported four-ABI APK passed signature and SHA-256 verification and installed over the previous emulator installation.
