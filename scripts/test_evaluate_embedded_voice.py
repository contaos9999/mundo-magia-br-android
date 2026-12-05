import json
from pathlib import Path
import tempfile
import unittest
import wave
from evaluate_embedded_voice import digest, load_cases, model_digest, screen


class ScreenTest(unittest.TestCase):
    def cases(self):
        return [(f'{s}{i}', s, 'positive') for s in ('lumos', 'nox') for i in range(10)] + [
            (f'{c}{i}', None, c) for c in ('conversation', 'tv', 'narration', 'silence', 'confusable') for i in range(20)]

    def decode(self, path):
        return 'Lumos' if path.startswith('lumos') else 'Nox' if path.startswith('nox') else 'not a spell'

    def test_complete_fixture_screen_is_not_certification(self):
        report = screen({'lumos', 'nox'}, self.cases(), self.decode)
        self.assertEqual('SCREEN_PASS', report['status'])
        self.assertFalse(report['material_certification'])
        self.assertFalse(report['confidence_calibrated'])

    def test_false_accept_and_wrong_spell_fail(self):
        for target in ('tv0', 'nox0'):
            report = screen({'lumos', 'nox'}, self.cases(), lambda p: 'lumos' if p == target else self.decode(p))
            self.assertEqual('SCREEN_FAIL', report['status'])

    def test_low_recall_and_insufficient_corpus_fail(self):
        self.assertEqual('SCREEN_FAIL', screen({'lumos', 'nox'}, self.cases(), lambda p: '')['status'])
        self.assertEqual('INSUFFICIENT_CORPUS', screen({'lumos', 'nox'}, self.cases()[:1], self.decode)['status'])

    def test_macro_recall_uses_all_spell_classes_and_original_goal(self):
        def miss_one_sample_of_each_spell(path):
            return '' if path in {'lumos0', 'nox0'} else self.decode(path)
        report = screen({'lumos', 'nox'}, self.cases(), miss_one_sample_of_each_spell)
        self.assertEqual(.9, report['macro_recall_observed_classes'])
        self.assertEqual('SCREEN_FAIL', report['status'])
        self.assertEqual({'fixture': 'lumos0', 'category': 'positive', 'expected': 'lumos',
                          'matched_spell': None, 'decode_ms': report['cases'][0]['decode_ms']}, report['cases'][0])

    def test_hashed_fixture_and_duplicate_rejection(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            audio = root / 'clip.wav'
            with wave.open(str(audio), 'wb') as w:
                w.setparams((1, 2, 16000, 0, 'NONE', 'not compressed'))
                w.writeframes(b'\0\0' * 160)
            row = {'wav': 'clip.wav', 'sha256': digest(audio), 'category': 'silence', 'expected': None}
            manifest = root / 'manifest.json'
            def write(rows):
                manifest.write_text(json.dumps({'vocabulary': ['Lumos'], 'cases': rows}))
            write([row]); self.assertEqual(1, len(load_cases(manifest)[1]))
            write([row, row]); self.assertRaises(ValueError, load_cases, manifest)
            write([dict(row, sha256='0' * 64)]); self.assertRaises(ValueError, load_cases, manifest)
            write([dict(row, category='positive', expected='not a spell')]); self.assertRaises(ValueError, load_cases, manifest)

    def test_model_tree_hash_changes_and_links_rejected(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            file = root / 'model.bin'
            file.write_bytes(b'one'); before = model_digest(root)
            file.write_bytes(b'two'); self.assertNotEqual(before, model_digest(root))
            (root / 'link').symlink_to(file); self.assertRaises(ValueError, model_digest, root)


if __name__ == '__main__':
    unittest.main()
