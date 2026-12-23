"""Packs reviewed IELTS Reading tests into the one file the app imports. Refuses anything a key review has not accepted.

usage: pack.py <out.json> <reviewed test.json>...
"""
import json
import sys

from checks import norm, reject

SIZES = [13, 13, 14]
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
        need([len(p['questions']) for p in passages] == SIZES, f'{name}: needs {SIZES} questions')
        need(len({q['id'] for q in questions}) == len(questions), f'{name}: repeated question id')
        need(len({p['source'] for p in passages}) == len(passages), f'{name}: two passages from one book')
        words = sum(len(paragraph.split()) for p in passages for paragraph in p['paragraphs'])
        need(2150 <= words <= 2750, f'{name}: {words} words')
        for answer in ('TRUE', 'FALSE', 'NOT GIVEN'):
            need(sum(q['answers'] == [answer] for q in questions) >= 2, f'{name}: too few {answer}')
        for p in passages:
            for q in p['questions']:
                need(q.get('review') in ('accepted', 'corrected'), f"{q['id']}: not reviewed")
                need(q['explain']['en'].strip() and q['explain']['vi'].strip(), f"{q['id']}: no explanation")
                reason = reject(q, p, q['answers'][0])
                need(reason is None, f"{q['id']}: {reason}")
            for note in p['notes']:
                need(set(note) == NOTE_FIELDS and note['kind'] in NOTE_KINDS, f"{p['id']}: note with wrong fields {sorted(note)}")
                need(note['text'].strip() and note['meaning_vi'].strip(), f"{p['id']}: blank note")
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
