# Import and cover speed, 0.1.19

Date: 2026-12-23. Emulator `Medium_Phone_API_37.0` (4 cores, software graphics) on the development laptop. No claim for the owner's phone.

Sample: 60 real books, 40 EPUB (0.1 to 37.5 MB) and 20 PDF (0.6 to 49.8 MB), 447 MB, evenly spread by size. One import run per cell, three cold starts per build. Times come from the app's database and the cover files' own timestamps, and from screen recordings for the start.

| | Debug APK | Release APK |
|---|---|---|
| APK size | 82.7 MB | 31.5 MB |
| Folder scan: all 60 books listed | 0.5 s | 0.5 s |
| Folder scan: last cover ready | 13.2 s | 11.1 s |
| Choose files: all 60 imported, with covers | 14.4 s | 14.9 s |
| Cold start: splash to covers on screen, median | 2.8 s | 2.2 s |

The median book takes 0.12 to 0.30 s. The slowest took 0.4 to 1.0 s, except the first file, which includes about 2 s of start-up.

Findings
1. At a cold start the Library shows "Your library is empty" for about 0.5 to 1.1 s before the books appear, because the first screen state says the library is empty.
2. 59 of 60 books got a cover. The other EPUB names its cover by path instead of by id; 8 of the library's 1,346 EPUBs do.
3. The release build opened a PDF and an EPUB correctly and logged no crash.
