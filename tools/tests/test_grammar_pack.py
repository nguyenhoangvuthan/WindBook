import copy
import importlib.util
import json
import unittest
from pathlib import Path

# The reading tools have a pack.py as well, so this one is loaded by its path.
spec = importlib.util.spec_from_file_location('grammar_pack', Path(__file__).resolve().parents[1] / 'grammar' / 'pack.py')
grammar = importlib.util.module_from_spec(spec)
spec.loader.exec_module(grammar)

BOTH = {'en': 'Because.', 'vi': 'Vì vậy.'}
KINDS = [
    {'kind': 'CHOICE', 'prompt': 'Which one?', 'options': ['Red', 'Blue', 'Green'], 'answers': ['Blue'], 'explain': BOTH},
    {'kind': 'GAP', 'prompt': 'She ____ here.', 'hint': 'live', 'answers': ['lives'], 'explain': BOTH},
    {'kind': 'CORRECT', 'prompt': 'She live here.', 'wrong': 'live', 'answers': ['lives'], 'explain': BOTH},
]


def sound(name='b1-01-present'):
    return copy.deepcopy({
        'id': name, 'level': name[:2].upper(), 'title': BOTH, 'pattern': 'S + V', 'rule': [BOTH],
        'examples': [{'text': f'Example {i}.', 'vi': f'Ví dụ {i}.'} for i in range(4)],
        'mistakes': [{'wrong': f'bad {i}', 'right': f'good {i}', 'why': BOTH} for i in range(2)],
        'exercises': [dict(KINDS[i % 3], prompt=f'{i}: ' + KINDS[i % 3]['prompt']) for i in range(8)],
    })


class GrammarPackTest(unittest.TestCase):
    def refused(self, change):
        lesson = sound()
        change(lesson)
        with self.assertRaises(grammar.PackError):
            grammar.build([lesson])

    def test_lessons_are_ordered_and_exercises_numbered(self):
        packed = grammar.build([sound('c1-01-inversion'), sound('b1-02-passive'), sound('b1-01-present')])
        self.assertEqual(packed['format'], 1)
        self.assertEqual([x['id'] for x in packed['lessons']], ['b1-01-present', 'b1-02-passive', 'c1-01-inversion'])
        self.assertEqual(packed['lessons'][0]['exercises'][7]['id'], 'b1-01-present-8')

    def test_missing_unknown_or_blank_fields_are_refused(self):
        for field in ('title', 'pattern', 'rule', 'examples', 'mistakes', 'exercises', 'level'):
            self.refused(lambda t: t.pop(field))
        self.refused(lambda t: t.update(note='x'))
        self.refused(lambda t: t['title'].update(vi=' '))
        self.refused(lambda t: t['exercises'][1].update(hint=''))
        self.refused(lambda t: t['exercises'][0].pop('options'))
        self.refused(lambda t: t['exercises'][0].update(explain={'en': 'Because.'}))

    def test_wrong_counts_and_levels_are_refused(self):
        self.refused(lambda t: t['examples'].pop())
        self.refused(lambda t: t['mistakes'].pop())
        self.refused(lambda t: t['exercises'].pop())
        self.refused(lambda t: t.update(level='B2'))
        with self.assertRaises(grammar.PackError):
            grammar.build([sound(), sound()])
        with self.assertRaises(grammar.PackError):
            grammar.build([sound('b1-01-present'), sound('b1-01-past')])

    def test_unusable_exercises_are_refused(self):
        self.refused(lambda t: t['exercises'][0].update(answers=['Black']))
        self.refused(lambda t: t['exercises'][0].update(answers=['Red', 'Blue']))
        self.refused(lambda t: t['exercises'][0].update(options=['Red', 'Blue', 'Blue']))
        self.refused(lambda t: t['exercises'][1].update(prompt='She ____ and ____.'))
        self.refused(lambda t: t['exercises'][2].update(wrong='lived'))
        self.refused(lambda t: t['exercises'][2].update(answers=[]))
        self.refused(lambda t: t['exercises'][1].update(prompt=t['exercises'][4]['prompt']))

    def test_the_packed_lessons_are_the_ones_in_content(self):
        root = Path(__file__).resolve().parents[2]
        lessons = [json.loads(path.read_text('utf-8')) for path in sorted((root / 'content/grammar').glob('*.json'))]
        packed = json.loads((root / 'app/src/main/assets/learn/grammar.json').read_text('utf-8'))
        self.assertTrue(packed == grammar.build(lessons), 'run tools/grammar/pack.py again')


if __name__ == '__main__':
    unittest.main()
