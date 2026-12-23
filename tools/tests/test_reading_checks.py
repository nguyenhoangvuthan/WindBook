import sys
import unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'reading-tests'))
from checks import reject, gap_sentence, unnumbered
from passages import clean, sections, stands_alone, runs

PASSAGE = {'paragraphs': [
    'The old lighthouse was built by local fishermen after a violent storm destroyed the harbour wall. It guided ships for ninety years.',
    'When electric lamps arrived, the keeper’s work became lighter, but the lonely nights remained. Few people wanted the job.',
]}


def question(**change):
    base = {'id': 'q1', 'type': 'TFNG', 'prompt': 'Fishermen from the area put up the lighthouse.', 'options': [],
            'answers': ['TRUE'], 'evidence': 'The old lighthouse was built by local fishermen'}
    return {**base, **change}


class RejectTest(unittest.TestCase):
    def test_sound_question_passes(self):
        self.assertIsNone(reject(question(), PASSAGE, 'TRUE'))

    def test_evidence_must_be_in_the_passage(self):
        self.assertEqual(reject(question(evidence='The lighthouse was built by sailors'), PASSAGE, 'TRUE'), 'evidence')
        self.assertEqual(reject(question(evidence=''), PASSAGE, 'TRUE'), 'evidence')

    def test_not_given_needs_no_evidence(self):
        q = question(prompt='The lighthouse was painted white.', answers=['NOT GIVEN'], evidence='')
        self.assertIsNone(reject(q, PASSAGE, 'NOT GIVEN'))

    def completion(self, **change):
        return question(**{'type': 'COMPLETION', 'prompt': 'Bad weather had ruined the ____ before the tower went up.',
                           'answers': ['harbour wall'], 'evidence': 'a violent storm destroyed the harbour wall', **change})

    def test_completion(self):
        self.assertIsNone(reject(self.completion(), PASSAGE, 'the harbour wall'))
        self.assertEqual(reject(self.completion(prompt='No gap here.'), PASSAGE, 'harbour wall'), 'gap')
        self.assertEqual(reject(self.completion(prompt='____ and ____.'), PASSAGE, 'harbour wall'), 'gap')
        self.assertEqual(reject(self.completion(answers=['sea wall']), PASSAGE, 'sea wall'), 'answer')
        self.assertEqual(reject(self.completion(answers=['violent storm destroyed the']), PASSAGE, 'x'), 'answer')
        self.assertEqual(reject(self.completion(prompt='The harbour wall was the ____ there.'), PASSAGE, 'harbour wall'), 'answer')

    def test_eight_copied_words_are_too_close(self):
        copied = 'The old lighthouse was built by local fishermen in spring.'
        self.assertEqual(reject(question(prompt=copied), PASSAGE, 'TRUE'), 'copied')

    def choice(self, **change):
        return question(**{'type': 'CHOICE', 'prompt': 'What did electric lamps change?', 'answers': ['B'],
                           'options': ['The pay', 'The effort needed', 'The nights', 'The number of ships'],
                           'evidence': 'the keeper’s work became lighter', **change})

    def test_choice(self):
        self.assertIsNone(reject(self.choice(), PASSAGE, 'B'))
        self.assertEqual(reject(self.choice(options=['The pay', 'the pay.', 'A', 'C']), PASSAGE, 'B'), 'options')
        self.assertEqual(reject(self.choice(answers=['E']), PASSAGE, 'E'), 'options')

    def test_blind_answer_must_agree(self):
        self.assertEqual(reject(question(), PASSAGE, 'NOT GIVEN'), 'blind')

    def test_the_gap_replaces_the_answer_once(self):
        self.assertEqual(gap_sentence('Storms broke the Harbour wall on the coast.', 'harbour wall'), 'Storms broke the ____ on the coast.')
        self.assertEqual(gap_sentence('Storms broke the keeper’s hut.', "keeper's hut"), 'Storms broke the ____.')
        self.assertIsNone(gap_sentence('Storms broke the wall.', 'harbour wall'))
        self.assertIsNone(gap_sentence('The wall met the wall.', 'wall'))
        self.assertIsNone(gap_sentence('The walls fell.', 'wall'))


class UnnumberedTest(unittest.TestCase):
    def test_only_a_list_number_is_removed(self):
        self.assertEqual(unnumbered('12. sea wall'), 'sea wall')
        self.assertEqual(unnumbered(' 3) Why did it fail?'), 'Why did it fail?')
        self.assertEqual(unnumbered('2.5 million years ago'), '2.5 million years ago')
        self.assertEqual(unnumbered('1905 was a cold year'), '1905 was a cold year')


class PassageTest(unittest.TestCase):
    def test_footnote_marks_are_removed(self):
        self.assertEqual(clean('It was true<sup>12</sup> &amp; <i>new</i>.'), 'It was true & new.')
        self.assertEqual(clean('mistaking it for the truth.20 That is how'), 'mistaking it for the truth. That is how')

    def test_a_heading_starts_a_new_section(self):
        markup = '<p>One.</p><h2>New topic</h2><p>Two.</p><p class="x">Three.</p>'
        self.assertEqual(sections(markup), [['One.'], ['Two.', 'Three.']])

    def test_first_sentence_must_stand_alone(self):
        self.assertTrue(stands_alone('Lighthouses were once common.'))
        for start in ('But it failed.', 'He left.', 'This is why.', 'As we saw, it failed.', 'So what I do is wait.'):
            self.assertFalse(stands_alone(start), start)

    def test_a_run_keeps_whole_paragraphs_within_the_word_range(self):
        paragraph = 'Lighthouses ' + 'guide ships safely home ' * 25 + 'today.'
        found = runs([paragraph] * 12)
        self.assertTrue(found)
        self.assertTrue(all(700 <= sum(len(p.split()) for p in r) <= 950 for r in found))


if __name__ == '__main__':
    unittest.main()
