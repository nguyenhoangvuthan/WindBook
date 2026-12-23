"""Packs grammar lessons into the one file that comes with the app. Refuses a lesson the app could not use.

The app marks answers itself, so its own test (BuiltInGrammarTest) checks that every key passes and every mistake fails.

usage: pack.py <out.json> <lesson.json>...
"""
import json
import re
import sys

BOTH = {'en', 'vi'}
LESSON = {'id', 'level', 'title', 'pattern', 'rule', 'examples', 'mistakes', 'exercises'}
KINDS = {'CHOICE': {'options'}, 'GAP': {'hint'}, 'CORRECT': {'wrong'}}
GAP = '____'


class PackError(Exception):
    pass


def need(condition, message):
    if not condition:
        raise PackError(message)


def fields(value, names, where):
    """[value] has exactly the fields [names], and none of its texts is blank."""
    need(isinstance(value, dict) and set(value) == names, f'{where}: needs the fields {sorted(names)}')
    for name, content in value.items():
        need(bool(content.strip()) if isinstance(content, str) else bool(content), f'{where}: {name} is blank')


def check(exercise, where):
    kind = exercise.get('kind')
    need(kind in KINDS, f'{where}: unknown kind {kind}')
    fields(exercise, {'kind', 'prompt', 'answers', 'explain'} | KINDS[kind], where)
    fields(exercise['explain'], BOTH, where)
    prompt, answers = exercise['prompt'], exercise['answers']
    need(all(a.strip() for a in answers) and len(set(answers)) == len(answers), f'{where}: blank or repeated answer')
    if kind == 'CHOICE':
        options = exercise['options']
        need(3 <= len(options) <= 4 and len(set(options)) == len(options), f'{where}: needs 3 or 4 different options')
        need(len(answers) == 1 and answers[0] in options, f'{where}: the key is not one of the options')
    if kind == 'GAP':
        need(prompt.count(GAP) == 1, f'{where}: needs one gap')
    if kind == 'CORRECT':
        need(len(re.findall(rf"(?<!\w){re.escape(exercise['wrong'])}(?!\w)", prompt)) == 1, f'{where}: the mistake must stand in the sentence once')


def build(lessons):
    need(len({x.get('id', '')[:5] for x in lessons}) == len(lessons), 'two lessons share a level and number')
    packed = []
    for lesson in sorted(lessons, key=lambda x: x['id']):
        name = lesson['id']
        fields(lesson, LESSON, name)
        need(re.fullmatch(r'(b1|b2|c1)-\d\d-[a-z0-9-]+', name) and name[:2].upper() == lesson['level'], f'{name}: id does not fit the level')
        fields(lesson['title'], BOTH, name)
        need(len(lesson['examples']) == 4 and len(lesson['mistakes']) in (2, 3) and len(lesson['exercises']) == 8, f'{name}: wrong counts')
        for rule in lesson['rule']:
            fields(rule, BOTH, name)
        for example in lesson['examples']:
            fields(example, {'text', 'vi'}, name)
        for mistake in lesson['mistakes']:
            fields(mistake, {'wrong', 'right', 'why'}, name)
            fields(mistake['why'], BOTH, name)
            need(mistake['wrong'] != mistake['right'], f'{name}: a mistake equals its correction')
        need(len({(x['prompt'], str(x.get('options'))) for x in lesson['exercises']}) == 8, f'{name}: repeated exercise')
        for number, exercise in enumerate(lesson['exercises'], 1):
            check(exercise, f'{name}-{number}')
        packed.append({**lesson, 'exercises': [{'id': f'{name}-{n}', **x} for n, x in enumerate(lesson['exercises'], 1)]})
    return {'format': 1, 'lessons': packed}


if __name__ == '__main__':
    loaded = []
    for path in sys.argv[2:]:
        with open(path, encoding='utf-8') as file:
            loaded.append(json.load(file))
    result = build(loaded)
    with open(sys.argv[1], 'w', encoding='utf-8') as file:
        json.dump(result, file, ensure_ascii=False, indent=1)
    print('packed', len(result['lessons']), 'lessons')
