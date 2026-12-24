# Reading past the line breaks of books converted from PDF

Status: released to `main` as 0.1.24 on 2026-12-25 at the owner's request. Checks: `docs/testing/converted-pdf-books-checklist.md`.

## Why

The owner reported lines that break for no reason in one book (book C) and asked three things: is it the file or
the app, can such files be collected in a folder, and can the reading page be repaired.

It is the file. The EPUB was made by calibre from a PDF through `pdftohtml`, which writes the PDF's lines as
paragraphs. Four faults follow:

1. sentences cut into two paragraphs;
2. the header and number of each printed page inside the text;
3. contents lists with number, title and page on three lines;
4. cells of tables and formulas on a line each, in an order that no longer matches the table.

240 of the 671 different readable EPUBs in the library were made this way. All name `pdftohtml` as generator.

## Decisions

- Repair at reading time, never in the file (owner decision of 2026-11-21).
- Only in chapters that name `pdftohtml`. In the other books the same signs were mostly verse, dialogue, code
  and index entries: about half of the joins there were wrong.
- The chapter's own tree gets attributes only, like the rest of clean layout. Text, saved positions and highlights
  do not change, and "Keep original formatting" shows the file as it is.
- Each group is drawn in a block of its own, in a shadow tree that holds no text. The first version joined the pieces
  with inline paragraphs alone. Reading was fine, but dragging a selection handle was not: on a contents page the
  selection jumped back to the start of the chapter in 3 of 8 drags and its menu was missing after all 8. The same
  page without the repair had neither fault. Every way of drawing the space between two groups inside bare lines had
  it (blocks, tall lines, empty lines, floats); real blocks had none in 18 drags.
- When in doubt, leave the lines alone. A printed header is hidden only next to a page number, or with one inside
  it, and only when it repeats or is a numbered title in capitals. Captions, labels, code and lines whose numbers
  count one by one are never headers.

## Approaches considered

| Approach | Verdict |
|---|---|
| Mark paragraphs in the page, join them in blocks of a shadow tree | Chosen. Reversible, no migration, highlights stay valid. |
| Inline paragraphs, with line breaks and spaces from CSS | Built first, replaced: it broke dragging a selection. |
| Rewrite the chapter while serving it | Rejected: moves text offsets and breaks saved positions and highlights. |
| Convert the PDFs again into better EPUBs | Rejected for the app; the owner's files stay untouched. |

## What it cannot do

- Rebuild tables and formulas. The cells share lines, so they take less room, but their order is lost. The PDF is
  the place to read them.
- Repair the book's own navigation when it lists page headers instead of chapter titles.
- Judge every join. In a sample of 38 joins read by eye, about 6 were wrong or doubtful.

## Finding the books

`tools/converted-pdf/survey.py LIBRARY OUT` runs the app's own rules over a library and fills OUT with symbolic
links in four groups, plus `books.csv`. The library is only read. OUT names books, so it stays out of git.

Groups by faults per 1,000 paragraphs: heavy (150 or more), medium (50 to 149), light (below 50), and books from
other sources that also show cut sentences and need a look.
