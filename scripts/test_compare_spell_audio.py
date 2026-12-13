import hashlib
import math
from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import patch
import wave

import compare_spell_audio as audio


class AudioScreeningTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory(); self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        self.old = self.fixture("old.wav", .25, 0)
        self.new = self.fixture("new.wav", .25, 2400)
        self.row = {"id": "lumos", "baseline": self.old, "candidate": self.new}

    def fixture(self, name, gain, silence):
        path = self.root / name
        samples = [0]*silence + [round(32767*gain*math.sin(2*math.pi*440*i/24000)) for i in range(12000)]
        with wave.open(str(path), "wb") as output:
            output.setparams((1,2,24000,0,"NONE","not compressed"))
            output.writeframes(struct.pack("<"+"h"*len(samples), *samples))
        return {"path": name, "sha256": hashlib.sha256(path.read_bytes()).hexdigest()}

    def test_real_decode_measures_silence_without_replacement(self):
        report = audio.compare(self.root, [self.row]); pair = report["pairs"][0]
        self.assertEqual(500, pair["baseline"]["duration_ms"])
        self.assertEqual(100, pair["candidate"]["leading_silence_ms"])
        self.assertIn("longer_initial_silence", pair["review_flags"])
        self.assertFalse(report["automatic_replacement"])
        self.assertEqual(self.old["sha256"], hashlib.sha256((self.root/"old.wav").read_bytes()).hexdigest())

    def test_rejects_digest_mismatch_and_traversal(self):
        for value in ({**self.new,"sha256":"0"*64}, {**self.new,"path":"../new.wav"}):
            with self.assertRaises(ValueError): audio.compare(self.root,[{**self.row,"candidate":value}])

    def test_rejects_symlink(self):
        (self.root/"link.wav").symlink_to(self.root/"new.wav")
        with self.assertRaises(ValueError): audio.local_file(self.root,"link.wav",self.new["sha256"])

    def test_identical_digest_measured_once(self):
        with patch.object(audio,"measure",wraps=audio.measure) as measured:
            report = audio.compare(self.root,[{**self.row,"candidate":self.old}])
            self.assertEqual(1, measured.call_count)
        self.assertEqual([], report["pairs"][0]["review_flags"])

    def test_silent_audio_and_duplicate_pairs_rejected(self):
        silent = self.fixture("silent.wav",0,0)
        with self.assertRaises(ValueError): audio.compare(self.root,[{**self.row,"candidate":silent}])
        with self.assertRaises(ValueError): audio.compare(self.root,[self.row,self.row])

    def test_louder_not_automatically_better(self):
        candidate = self.fixture("loud.wav",.99,0)
        result = audio.compare(self.root,[{**self.row,"candidate":candidate}])["pairs"][0]
        self.assertIn("large_level_change",result["review_flags"])
        self.assertFalse(result["automatic_replacement"])


if __name__ == "__main__": unittest.main()
