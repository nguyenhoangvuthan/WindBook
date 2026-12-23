import copy
import sys
import unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'reading-tests'))
from pack import PackError, build


def question(number, kind, answer, **change):
    options = ['Red', 'Blue', 'Green', 'Black'] if kind == 'CHOICE' else []
    return {'id': f'q{number}', 'type': kind, 'prompt': f'Statement {number}.', 'options': options, 'answers': [answer],
            'evidence': '' if answer == 'NOT GIVEN' else 'ships came home at night', 'blind': answer, 'rejected': None,
            'review': 'accepted', 'explain': {'en': 'Because.', 'vi': 'Vì vậy.'}, **change}


def sound(count=(13, 13, 14)):
    passages, number = [], 0
    for index, size in enumerate(count):
        questions = []
        for i in range(size):
            number += 1
            kind, answer = [('TFNG', 'TRUE'), ('TFNG', 'FALSE'), ('TFNG', 'NOT GIVEN'), ('CHOICE', 'B')][i % 4]
            questions.append(question(number, kind, answer))
        passages.append({'id': f'p{index}', 'title': f'Passage {index}', 'source': f'Invented book {index}',
                         'paragraphs': ['The ships came home at night. ' + 'word ' * 794], 'questions': questions, 'notes': []})
    return {'id': 'test-1', 'revision': 1, 'title': 'Test 1', 'passages': passages}


class PackTest(unittest.TestCase):
    def refused(self, change):
        test = sound()
        change(test)
        with self.assertRaises(PackError):
            build([test])

    def test_sound_test_is_packed_without_draft_fields(self):
        pack = build([sound()])
        self.assertEqual(pack['format'], 1)
        packed = pack['tests'][0]['passages'][0]['questions'][0]
        self.assertEqual(set(packed), {'id', 'type', 'prompt', 'options', 'answers', 'evidence', 'explain'})

    def test_unreviewed_or_rejected_questions_are_refused(self):
        self.refused(lambda t: t['passages'][0]['questions'][0].pop('review'))
        self.refused(lambda t: t['passages'][0]['questions'][0].update(review='rejected'))

    def test_wrong_counts_are_refused(self):
        self.refused(lambda t: t['passages'][0]['questions'].pop())
        self.refused(lambda t: t['passages'].pop())

    def test_too_few_of_one_answer_are_refused(self):
        def no_false(test):
            for p in test['passages']:
                for q in p['questions']:
                    if q['answers'] == ['FALSE']:
                        q['answers'] = ['TRUE']
        self.refused(no_false)

    def test_repeated_ids_books_and_missing_explanations_are_refused(self):
        self.refused(lambda t: t['passages'][1]['questions'][0].update(id='q1'))
        self.refused(lambda t: t['passages'][1].update(source='Invented book 0'))
        self.refused(lambda t: t['passages'][0]['questions'][0].update(explain={'en': 'Because.', 'vi': ''}))

    def test_a_correction_that_breaks_a_check_is_refused(self):
        self.refused(lambda t: t['passages'][0]['questions'][0].update(evidence='ships never came'))
        self.refused(lambda t: t['passages'][0].update(paragraphs=['The ships came home at night.']))

    def test_notes_must_have_what_the_app_reads(self):
        good = {'kind': 'WORD', 'text': 'ship', 'meaning_vi': 'con tàu', 'sentence': 'The ships came home at night.'}
        test = sound()
        test['passages'][0]['notes'] = [good]
        self.assertEqual(build([test])['tests'][0]['passages'][0]['notes'], [good])
        bad = [{**good, 'kind': 'VERB'}, {**good, 'meaning_vi': ' '}, {**good, 'sentence': 'Not in the passage at all.'},
               {'kind': 'WORD', 'text': 'ship', 'meaningVi': 'con tàu', 'sentence': good['sentence']}]
        for note in bad:
            with self.subTest(note=note):
                test['passages'][0]['notes'] = [note]
                with self.assertRaises(PackError):
                    build([test])

    def test_two_tests_need_different_ids(self):
        with self.assertRaises(PackError):
            build([sound(), copy.deepcopy(sound())])


if __name__ == '__main__':
    unittest.main()
