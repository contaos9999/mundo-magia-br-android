import copy
from pathlib import Path
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET

import private_media_receipt as media


class PrivateMediaReceiptTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.key = self.root / "key"
        subprocess.run(["openssl", "genpkey", "-algorithm", "ed25519", "-out", self.key], check=True)
        self.pub = media.pub_from_private(self.key)
        self.identity = tuple(char * 40 for char in "abcd")
        head, base, tree, checkout = self.identity
        self.payload = {"schema": 1, "repo": media.REPO, "head": head, "base": base, "tree": tree,
            "checkout": checkout, "producer": media.fingerprint(self.pub), "archives": dict(media.ARCHIVES),
            "inputs": {"inventory": media.INVENTORY_SHA, "pin": media.PIN_SUMS, "matter-sdk": media.MATTER_SDK_SUMS},
            "pinCheckout": media.PIN_CHECKOUT,
            "apks": dict.fromkeys(media.APK_NAMES, "3" * 64), "stages": {},
            "build": {"lintDebug": True, "narrationClips": 275, "spellSounds": 62,
                "matterAbis": ["arm64-v8a", "x86_64"], "releasePolicy": True}}
        for stage, (api, expected) in media.STAGES.items():
            if stage == "spells":
                report = {"api": api, "methods": sorted(media.methods(expected)),
                    "instrumentation": "4" * 64, "metrics": "5" * 64}
            else:
                report = {"api": api, "reports": [{"xml": "6" * 64, "methods": sorted(media.methods(expected))}]}
            self.payload["stages"][stage] = report

    def verify(self, payload=None, identity=None):
        return media.verify(media.sign(payload or self.payload, self.key), self.pub, *(identity or self.identity))

    def test_complete_envelope_passes(self):
        self.assertEqual(self.payload, self.verify())

    def test_rejects_tampered_payload_and_unregistered_key(self):
        signed = media.sign(self.payload, self.key)
        with self.assertRaises(ValueError):
            media.verify(signed.replace(b'"lintDebug":true', b'"lintDebug":null'), self.pub, *self.identity)
        key = self.root / "other"
        subprocess.run(["openssl", "genpkey", "-algorithm", "ed25519", "-out", key], check=True)
        with self.assertRaises(ValueError):
            media.verify(signed, media.pub_from_private(key), *self.identity)

    def test_rejects_each_cross_candidate_identity(self):
        for i in range(4):
            changed = list(self.identity)
            changed[i] = "f" * 40
            with self.subTest(identity=i), self.assertRaises(ValueError):
                self.verify(identity=changed)

    def test_rejects_incomplete_or_incorrect_stage_and_insums(self):
        invalid = copy.deepcopy(self.payload)
        del invalid["stages"]["matter"]
        with self.assertRaises(ValueError):
            self.verify(invalid)
        invalid = copy.deepcopy(self.payload)
        invalid["stages"]["android-35"]["reports"][0]["methods"].pop()
        with self.assertRaises(ValueError):
            self.verify(invalid)
        invalid = copy.deepcopy(self.payload)
        invalid["archives"]["spells"] = "f" * 64
        with self.assertRaises(ValueError):
            self.verify(invalid)
        invalid = copy.deepcopy(self.payload)
        invalid["build"]["lintDebug"] = False
        with self.assertRaises(ValueError):
            self.verify(invalid)

    def test_producer_rejects_failed_skipped_or_duplicate_methods(self):
        stage = "android-31"
        suite = ET.Element("testsuite")
        for cs, names in media.STAGES[stage][1].items():
            for name in sorted(names):
                ET.SubElement(suite, "testcase", classname=cs, name=name)
        path = self.root / "report.xml"
        ET.ElementTree(suite).write(path)
        self.assertEqual(len(media.junit(stage, self.root)), 1)
        last = suite[-1]
        for bad in ("failure", "error", "skipped"):
            with self.subTest(bad=bad):
                entry = ET.SubElement(last, bad)
                ET.ElementTree(suite).write(path)
                with self.assertRaises(ValueError):
                    media.junit(stage, self.root)
                last.remove(entry)
        suite.append(copy.deepcopy(last)); ET.ElementTree(suite).write(path)
        with self.assertRaises(ValueError):
            media.junit(stage, self.root)


if __name__ == "__main__":
    unittest.main()
