import sys
import unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'reading-tests'))
from overlap import shared_runs

BOOK = 'Later on, the old ships came home at night with ice in their sails.'


class OverlapTest(unittest.TestCase):
    def test_finds_a_run_of_eight_words_across_case_and_punctuation(self):
        found = shared_runs(['He saw that THE OLD ships came home, at night: with nothing.'], [BOOK])
        self.assertEqual(found, {'the old ships came home at night with'})

    def test_seven_shared_words_are_accepted(self):
        self.assertEqual(shared_runs(['He saw the old ships came home at night.'], [BOOK]), set())

    def test_a_run_does_not_cross_two_paragraphs(self):
        self.assertEqual(shared_runs(['It was the old ships came home', 'at night with ice, he said.'], [BOOK]), set())

    def test_every_book_is_compared(self):
        self.assertEqual(len(shared_runs([BOOK], iter(['Nothing here.', BOOK]))), 7)


if __name__ == '__main__':
    unittest.main()
