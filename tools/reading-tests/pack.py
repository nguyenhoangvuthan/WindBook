"""Packs reviewed IELTS Reading tests into the one file that comes with the app. Refuses anything a key review has not accepted.

A passage names its topic in "source" and lists the public sources of its facts in "facts"; those are not shipped.

usage: pack.py <out.json> <reviewed test.json>...
"""
import json
import re
import sys

from checks import norm, reject

SIZES = [13, 13, 14]
TOPICS = ('cities', 'work', 'mind', 'nature', 'history', 'technology', 'health', 'science', 'education', 'space', 'money', 'language')
NOTE_KINDS = ('WORD', 'PHRASE', 'GRAMMAR')
NOTE_FIELDS = {'kind', 'text', 'meaning_vi', 'sentence'}
KEPT = ('id', 'type', 'prompt', 'options', 'answers', 'evidence', 'explain')


class PackError(Exception):
    pass


def need(condition, message):
    if not condition:
        raise PackError(message)


def build(tests):
    need(len({t['id'] for t in tests}) == len(tests), 'two tests share an id')
    packed = []
    for test in tests:
        name, passages = test['id'], test['passages']
        questions = [q for p in passages for q in p['questions']]
        need(re.fullmatch(r'updraft-\d+', name), f'{name}: a built-in id is updraft- and a number')
        need([len(p['questions']) for p in passages] == SIZES, f'{name}: needs {SIZES} questions')
        need(len({q['id'] for q in questions}) == len(questions), f'{name}: repeated question id')
        need(len({p['source'] for p in passages}) == len(passages), f'{name}: two passages on one topic')
        for answer in ('TRUE', 'FALSE', 'NOT GIVEN'):
            need(sum(q['answers'] == [answer] for q in questions) >= 2, f'{name}: too few {answer}')
        for p in passages:
            words = sum(len(paragraph.split()) for paragraph in p['paragraphs'])
            need(700 <= words <= 950, f"{p['id']}: {words} words")
            need(p['source'] in TOPICS, f"{p['id']}: unknown topic {p['source']}")
            facts = p.get('facts', [])
            need(len(set(facts)) >= 2 and all(f.startswith('https://') for f in facts), f"{p['id']}: needs two public sources")
            gaps = [norm(a) for q in p['questions'] if q['type'] == 'COMPLETION' for a in q['answers']]
            for q in p['questions']:
                need(q.get('review') in ('accepted', 'corrected'), f"{q['id']}: not reviewed")
                need(q['explain']['en'].strip() and q['explain']['vi'].strip(), f"{q['id']}: no explanation")
                reason = reject(q, p, q['answers'][0])
                need(reason is None, f"{q['id']}: {reason}")
            for note in p['notes']:
                need(set(note) == NOTE_FIELDS and note['kind'] in NOTE_KINDS, f"{p['id']}: note with wrong fields {sorted(note)}")
                need(note['text'].strip() and note['meaning_vi'].strip(), f"{p['id']}: blank note")
                need(not any(f' {gap} ' in f" {norm(note['text'])} " for gap in gaps), f"{p['id']}: the note '{note['text']}' gives an answer")
                need(any(norm(note['sentence']) in norm(paragraph) for paragraph in p['paragraphs']),
                     f"{p['id']}: the sentence of '{note['text']}' is not in the text")
        packed.append({**{k: test[k] for k in ('id', 'revision', 'title')}, 'passages': [
            {**{k: p[k] for k in ('id', 'title', 'source', 'paragraphs', 'notes')},
             'questions': [{k: q[k] for k in KEPT} for q in p['questions']]} for p in passages]})
    return {'format': 1, 'tests': packed}


if __name__ == '__main__':
    loaded = []
    for path in sys.argv[2:]:
        with open(path, encoding='utf-8') as file:
            loaded.append(json.load(file))
    result = build(loaded)
    with open(sys.argv[1], 'w', encoding='utf-8') as file:
        json.dump(result, file, ensure_ascii=False, indent=1)
    print('packed', len(result['tests']), 'tests')
