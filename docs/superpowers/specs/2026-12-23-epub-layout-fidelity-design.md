# EPUB clean layout that keeps headings, alignment and tables

Date: 2026-12-23
Status: approach 1 chosen and this document approved by the owner on 2026-12-23. Plan: `docs/superpowers/plans/2026-12-23-epub-layout-fidelity.md`. Implemented in 0.1.19; section 5 describes the rules as built.
Baseline: `main` `454b84e` (0.1.18).

## 1. Intent

The owner reports that some books show wrong alignment, headings in odd places, broken
illustrations and words stuck together. Much of this is caused by the app's own clean layout, not
by the books. The clean layout should tidy body text only and leave the parts a book sets apart on
purpose. Book files are never changed.

## 2. What was found

With clean layout on (`publisherStyles=false`), Readium CSS forces `text-align: inherit !important`
on every `p` and `li`, and `font-size: 1rem !important` on every `p`, `div`, `li`. Books that write
titles, captions, `* * *` breaks and signatures as styled `<p>` lose centring and size.

- Reproduced in the app on the API 37 emulator with one of the owner's books: a centred, larger
  chapter title is shown left-aligned at body size.
- Survey of the 671 readable unique EPUBs in the owner's library (static CSS approximation):

| Finding | Books |
|---|---|
| At least 5 centred or right-aligned `<p>`, or 5 heading-size `<p>` | 418 (62 %) |
| No `h1`–`h6` at all, so titles exist only as styled paragraphs | 59 (9 %) |
| Contains tables | 115 (17 %) |
| Negative letter spacing on more than 1 % of the text | 5 (1 %) |
| Vietnamese books with joined words in the file itself | 13 of 376 |
| Image file missing from the book | 24 (4 %) |
| Image present, name differs only in upper/lower case | 5 (1 %) |
| Runs of 30+ images with no text between (figures cut into pieces by a PDF conversion) | 41 (6 %), 40 of them English |

- `overflow-wrap: anywhere` in table cells lets narrow columns split ordinary words.
- A throwaway prototype on 12 real chapters restored titles and centring and left body text clean.
  Detection took 4–81 ms per chapter in desktop Firefox; the phone is not measured.

## 3. Goals, non-goals, anti-goals

Goals
- In clean layout, titles, centred and right-aligned short paragraphs and centred images look as the
  book intended; body text keeps the app's justification, line height and spacing.
- Normal letter spacing where the publisher set it too tight.
- Table words stay whole whenever the table fits the column.
- Images whose name differs only in case are shown.

Non-goals
- PDF. Pages are drawn exactly as in the file.
- Inserting missing spaces, rebuilding figures cut into pieces, or finding missing image files. The
  data is not in the EPUB. When a PDF of the same title exists, it is the better copy.
- Generating a table of contents; new settings; editing or rewriting book files.

Anti-goals
- Any change to "Keep original formatting", to saved positions, highlights, notes or search results.
- A visible jump after a chapter appears.

## 4. Approaches

1. **Detect per paragraph when a chapter opens (chosen).** Measures the book's real styles in the
   page, so any CSS works. Costs a little time per chapter and must finish before the position is restored.
2. CSS only: stop forcing alignment and size. Simpler, but badly styled books stay bad and books
   look less uniform.
3. Parse CSS in Kotlin before serving the chapter. No page script, but it must re-implement CSS
   matching and will be wrong on real books.

## 5. Design

A small script is injected into each EPUB chapter through the existing `wrapHtmlWithLayoutCss`
path, next to the `wb-layout` style. It runs once, before the chapter is first shown:

1. Temporarily turn off the clean-layout flag on the root element, read computed styles, restore it.
2. Find the chapter's body alignment and body size from its long paragraphs (over 160 characters), at the
   reader's 100 % text size.
3. Mark elements with `data-wb-*` attributes. It never adds, removes or moves nodes or text, so
   locators, CSS selectors and text offsets stay valid.

| Mark | Rule | Effect in clean layout |
|---|---|---|
| Alignment | `p` or leaf `div`, centred or right, no line over 300 characters. When the chapter's running text has that alignment too, only headings, images and lines without letters count | Keeps centre or right |
| Body text | Other centred or right-aligned text outside tables, also when a wrapper centres it | Justified |
| Heading | `p` or leaf `div`, not in a table, at most 160 characters, at least 1.15× body size | Keeps relative size (capped at 1.75×, follows the reader's size setting), space above and below, no hyphenation, not separated from the next paragraph |
| Image paragraph | Only an image, centred by the book | Keeps centring |
| Tight text | Negative letter spacing | Normal letter spacing |
| Wide table | Table still wider than the column with whole words | Breaking allowed; text above 0.85 rem reduced to that |

Every effect sits behind Readium's `readium-advanced-on` selector, so "Keep original formatting"
switches it off with no reload. The existing overflow guarantee stays: long links, dot leaders and
code listings never spill onto the next page.

If the script fails or a chapter exceeds a paragraph limit, nothing is marked and the chapter looks
as it does today. An image lookup that fails exactly is retried ignoring case, only when exactly one
file matches.

## 6. Verification

- JVM tests: injection once, XHTML-valid script, unchanged body bytes, case-insensitive image lookup.
- Device tests on synthetic EPUBs: each row of the table above; a chapter that is centred
  throughout is still justified; original formatting unchanged; text offsets unchanged; the existing
  layout, restore, selection and highlight suites stay green.
- Real books on the emulator: the 12 prototype chapters before and after, and detection time.
  Target: at most 150 ms for a typical chapter there. Screens stay out of git.
- The owner's phone remains the final check.

## 7. Left to the builder

Exact thresholds after testing (the values above are the prototype's), the paragraph limit, spacing
constants, where the script sits in the page, and how the case-insensitive lookup is wired.
