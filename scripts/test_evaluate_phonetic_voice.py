import unittest

try:
    import numpy as np
except ModuleNotFoundError as error:
    if error.name != "numpy":
        raise
    raise unittest.SkipTest("The optional voice laboratory requires NumPy") from error

from evaluate_phonetic_voice import adjudicate, ctc_distances, ctc_templates, edit, outcome, select, select_by_command
from evaluate_spectral_voice import FRAMES, coefficients, compare, filter_bank


class PhoneticScreeningTest(unittest.TestCase):
    def test_equal_cost_and_unknown_scores_are_rejected(self):
        self.assertIsNone(adjudicate([], .25, .02))
        self.assertIsNone(adjudicate([(.31, "nox"), (.4, "lumos")], .25, .02))
        self.assertIsNone(adjudicate([(.20, "nox"), (.20, "lumos")], .25, 0))
        self.assertEqual("nox", adjudicate([(.17, "nox"), (.2, "lumos")], .25, .02))

    def test_edit_distance_accounts_for_incomplete_and_repeated_phones(self):
        self.assertEqual(0, edit((1, 2, 3), (1, 2, 3)))
        self.assertEqual(.5, edit((1, 2), (1, 2, 1, 2)))
        self.assertAlmostEqual(1/3, edit((1, 2), (1, 2, 3)))

    def test_ctc_repeated_phone_requires_intermediate_blank(self):
        templates = ctc_templates({"single": {(1,)}, "repeat": {(1, 1)}}, 0)
        with_blank = np.array([[-9., 0.], [0., -9.], [-9., 0.]], dtype=np.float32)
        self.assertEqual((0., "repeat"), ctc_distances(with_blank, *templates, 0)[0])
        no_blank = np.array([[-9., 0.], [-9., 0.]], dtype=np.float32)
        self.assertEqual((0., "single"), ctc_distances(no_blank, *templates, 0)[0])

    def test_calibration_must_reject_a_negative_even_when_it_resembles_a_command(self):
        rows = [
            {"rankings": {"edit": [(0.10, "lumos"), (.5, "nox")]}, "expected": "lumos", "category": "positive"},
            {"rankings": {"edit": [(0.11, "lumos"), (.6, "nox")]}, "expected": None, "category": "confundivel"},
        ]
        absolute, margin = select(rows, "edit")
        self.assertEqual("lumos", adjudicate(rows[0]["rankings"]["edit"], absolute, margin))
        self.assertIsNone(adjudicate(rows[1]["rankings"]["edit"], absolute, margin))

    def test_exact_negative_disables_its_command_only(self):
        rows = [
            {"rankings": {"edit": [(0., "nox"), (.6, "lumos")]}, "expected": "nox", "category": "positive"},
            {"rankings": {"edit": [(0., "nox"), (.6, "lumos")]}, "expected": None, "category": "confundivel"},
            {"rankings": {"edit": [(.1, "lumos"), (.6, "nox")]}, "expected": "lumos", "category": "positive"},
        ]
        gates = select_by_command(rows, "edit")
        self.assertLess(gates["nox"][0], 0)
        self.assertGreaterEqual(gates["lumos"][0], .1)
        report = outcome(rows, "edit", -1., 0., gates)
        self.assertEqual((1, 0), (report["correct_count"], report["false_accepts"]))

    def test_spectral_templates_reject_silence_and_preserve_a_closer_template(self):
        self.assertIsNone(coefficients(np.zeros(16000), *filter_bank()))
        query = np.ones((FRAMES, 3))
        self.assertEqual((0., "close"), compare(query, np.array([query, 3 * query]), ["close", "far"])[0])


if __name__ == "__main__":
    unittest.main()
