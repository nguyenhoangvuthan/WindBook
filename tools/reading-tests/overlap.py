"""Refuses reading passages that share a run of words with the EPUBs of a library. The library is only read.

usage: overlap.py <library> <test.json>...
Prints the passage and the shared words, never a book title. A run listed in a passage's "allowed" (a name or fixed term) is accepted.
"""
import json
import os
import re
import sys
import zipfile
from multiprocessing import Pool

from checks import norm
from passages import clean

LENGTH = 8


def word_runs(text, length):
    words = norm(text).split()
    return zip(*(words[start:] for start in range(length)))


def shared_runs(paragraphs, book_texts, length=LENGTH):
    """The runs of [length] words that a paragraph has in common with any of the texts."""
    own = {run for paragraph in paragraphs for run in word_runs(paragraph, length)}
    found = set()
    for text in book_texts:
        found |= own.intersection(word_runs(text, length))
    return {' '.join(run) for run in found}


def chapters(path):
    with zipfile.ZipFile(path) as book:
        for name in book.namelist():
            if re.search(r'\.x?html?$', name, re.I):
                yield clean(book.read(name).decode('utf-8', 'ignore'))


def compare(job):
    """The shared runs of one book, or None when it cannot be read."""
    path, paragraphs = job
    try:
        return shared_runs(paragraphs, chapters(path))
    except Exception:  # A damaged book is counted, not fatal.
        return None


def main(library, files):
    passages = []
    for file in files:
        with open(file, encoding='utf-8') as source:
            passages += json.load(source)['passages']
    paragraphs = [paragraph for passage in passages for paragraph in passage['paragraphs']]
    books = [os.path.join(folder, name) for folder, _, names in os.walk(library) for name in names if name.lower().endswith('.epub')]
    with Pool(6) as pool:
        results = list(pool.imap_unordered(compare, [(book, paragraphs) for book in books], chunksize=8))
    copied = set().union(*(found for found in results if found))
    refused = 0
    for passage in passages:
        own = shared_runs(passage['paragraphs'], sorted(copied))
        allowed = {norm(run) for run in passage.get('allowed', [])}
        for run in sorted(own):
            if run not in allowed:
                refused += 1
                print(passage['id'], '|', run)
    print(f'{len(passages)} passages, {len(books)} EPUBs compared, {results.count(None)} unreadable, {refused} shared runs. PDFs are not compared.')
    return 1 if refused or not books else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1], sys.argv[2:]))
