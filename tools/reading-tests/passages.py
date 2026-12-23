"""Lists passages long enough for IELTS Reading in the English EPUBs of a library. The library is only read."""
import hashlib
import html
import json
import os
import re
import sys
import zipfile

LOW, HIGH = 700, 950
SKIPPED = ('13_Literature', '09_Comics', '06_Languages', '10_Work', '16_Religion')
DEPENDENT = re.compile(
    r"^[\W_]*(and|but|so|or|yet|because|then|thus|hence|therefore|however|moreover|also|instead|still|again|similarly|likewise|"
    r"finally|second|third|next|he|she|it|they|we|i|you|his|her|their|its|my|our|your|this|that|these|those|such|here|there|"
    r"as (we|i|you|noted|mentioned|discussed)|for example|for instance|in (this|that|addition|contrast|other)|"
    r"on the other|another|both|neither|all of|not only|what|well|now|of course|to (this|do this))\b", re.I)


def clean(markup):
    text = re.sub(r'<sup\b.*?</sup>', '', markup, flags=re.S)
    text = html.unescape(re.sub(r'<[^>]+>', '', text))
    text = re.sub(r'(?<=[a-z][.!?”"’])\d{1,3}(?=\s|$)', '', text)
    return re.sub(r'\s+', ' ', text).strip()


def stands_alone(paragraph):
    return not DEPENDENT.match(paragraph)


def usable(paragraph):
    return (25 <= len(paragraph.split()) <= 260 and paragraph[-1] in '.?!”"’)'
            and not re.search(r'[=<>{}|\\]|https?:|www\.|\b(Figure|Table|Chapter|Fig\.) \d', paragraph))


def runs(paragraphs):
    """Consecutive usable paragraphs of LOW to HIGH words that start with a sentence that stands alone."""
    found, i = [], 0
    while i < len(paragraphs):
        words, j = 0, i
        if stands_alone(paragraphs[i]):
            while j < len(paragraphs) and usable(paragraphs[j]) and words + len(paragraphs[j].split()) <= HIGH:
                words += len(paragraphs[j].split())
                j += 1
        if words >= LOW and 5 <= j - i <= 10:
            found.append(paragraphs[i:j])
            i = j
        else:
            i += 1
    return found


def sections(markup):
    """Paragraph texts, split where a heading starts a new topic."""
    parts = [[]]
    for heading, paragraph in re.findall(r'<(h[1-6])\b|<p\b[^>]*>(.*?)</p>', markup, re.S):
        if heading:
            parts.append([])
        elif clean(paragraph):
            parts[-1].append(clean(paragraph))
    return [part for part in parts if part]


def scan(library):
    out = []
    for folder, _, files in os.walk(library):
        if any(s in folder for s in SKIPPED):
            continue
        for name in sorted(files):
            if not name.lower().endswith('.epub'):
                continue
            path = os.path.join(folder, name)
            try:
                book = zipfile.ZipFile(path)
                chapters = [n for n in book.namelist() if re.search(r'\.x?html?$', n)]
                for chapter in chapters:
                    markup = book.read(chapter).decode('utf-8', 'ignore')
                    if '<pre' in markup or '<code' in markup:
                        continue
                    for run in [r for section in sections(markup) for r in runs(section)]:
                        text = ' '.join(run)
                        personal = len(re.findall(r'\b(I|my|me|you|your)\b', text)) / len(text.split())
                        out.append({'id': hashlib.sha256(text.encode()).hexdigest()[:10], 'file': os.path.relpath(path, library),
                                    'title': os.path.splitext(name)[0], 'chapter': chapter, 'words': len(text.split()),
                                    'personal': round(personal, 4), 'paragraphs': run})
            except (zipfile.BadZipFile, KeyError, OSError):
                continue
    return out


if __name__ == '__main__':
    result = scan(sys.argv[1])
    with open(sys.argv[2], 'w', encoding='utf-8') as target:
        json.dump(result, target, ensure_ascii=False, indent=1)
    print(len(result), 'passages from', len({p['file'] for p in result}), 'books')
