import copy
from pathlib import Path
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET

import private_media_receipt as media
import opencaster_receipt_scope as scope
import publish_private_media_check as publisher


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


    def expanded_fixture(self):
        head, base, tree, _ = self.identity
        policy = {"schema": 1, "head": head, "base": base, "tree": tree,
                  "archive_sha256": "1" * 64, "manifest_sha256": scope.MANIFEST_PIN,
                  "prior_report_sha256": "2" * 64, "decode_log_sha256": "3" * 64,
                  "entries": 3, "manifest_files": 2, "routed_media": 2, "decoded_media": 2,
                  "min_video_samples": 1, "min_audio_samples": 1}
        evidence = {**{k: policy[k] for k in scope.HASHES},
                    "policy_sha256": scope.sha(scope.canonical(policy)),
                    "head": head, "base": base, "tree": tree, "checkout": head,
                    "debug": self.payload["apks"]["debug"], "test": self.payload["apks"]["test"],
                    "entries": 3, "routed_media": 2, "metadata_inspected": 2,
                    "video_frame_samples": 1, "audio_progress_samples": 1, "import_elapsed_ms": 10,
                    "instrumentation_sha256": "4" * 64, "metrics_sha256": "5" * 64,
                    "method": scope.METHOD, "api": 35, "scope": "supplemental_unsigned"}
        result = {**copy.deepcopy(self.payload), "schema": 2, "checkout": head, "opencaster": evidence}
        result["stages"]["matter"]["reports"][0]["methods"] = sorted(media.methods(media.NARRATION | media.MATTER_FUNCTIONAL))
        return result, policy

    def test_signed_expanded_scope_cannot_downgrade_or_skip_original_stages(self):
        payload, policy = self.expanded_fixture()
        head, base, tree, _ = self.identity
        signed = media.sign(payload, self.key)
        self.assertEqual(payload, media.verify(signed, self.pub, head, base, tree, head, policy))
        with self.assertRaises(ValueError):
            media.verify(signed, self.pub, head, base, tree, head)
        old = media.sign({**self.payload, "checkout": head}, self.key)
        with self.assertRaises(ValueError):
            media.verify(old, self.pub, head, base, tree, head, policy)
        changed = copy.deepcopy(payload)
        del changed["stages"]["matter"]
        with self.assertRaises(ValueError):
            media.verify(media.sign(changed, self.key), self.pub, head, base, tree, head, policy)
        with self.assertRaises(ValueError):
            media.verify(signed, self.pub, head, base, tree, head, {**policy, "archive_sha256": "e" * 64})

    def test_expanded_matter_requires_functional_methods_and_rejects_historical_only(self):
        payload, policy = self.expanded_fixture()
        head, base, tree, _ = self.identity
        self.assertEqual(14, len(media.methods(media.MATTER_FUNCTIONAL)))
        self.assertEqual(16, len(media.methods(media.stage_methods("matter", True)[1])))
        self.assertEqual(2, len(media.methods(media.stage_methods("matter")[1])))
        for methods in (sorted(media.methods(media.NARRATION)),
                        sorted(media.methods(media.NARRATION | media.MATTER_FUNCTIONAL))[1:]):
            changed = copy.deepcopy(payload)
            changed["stages"]["matter"]["reports"][0]["methods"] = methods
            with self.assertRaises(ValueError):
                media.verify(media.sign(changed, self.key), self.pub, head, base, tree, head, policy)
        intermediate = {k: v for k, v in payload.items() if k != "opencaster"}
        intermediate.update(schema=1, producer="0" * 64)
        media.validate(intermediate, head, base, tree, head, unsigned_expansion=True)
        with self.assertRaises(ValueError):
            media.validate(intermediate, head, base, tree, head)
        with self.assertRaises(ValueError):
            media.validate({**intermediate, "producer": media.fingerprint(self.pub)}, head, base, tree, head,
                           unsigned_expansion=True)
        suite = ET.Element("testsuite")
        for cls, names in media.stage_methods("matter", True)[1].items():
            for name in sorted(names):
                ET.SubElement(suite, "testcase", classname=cls, name=name)
        ET.ElementTree(suite).write(self.root / "matter.xml")
        self.assertEqual(16, len(media.junit("matter", self.root, True)[0]["methods"]))
        with self.assertRaises(ValueError):
            media.junit("matter", self.root)
        ET.SubElement(suite[-1], "skipped")
        ET.ElementTree(suite).write(self.root / "matter.xml")
        with self.assertRaises(ValueError):
            media.junit("matter", self.root, True)

    def test_independent_check_requires_exact_signed_tree_and_is_idempotent(self):
        head, base, tree, _ = self.identity
        merge = "f" * 40
        repo = {"full_name": media.REPO}
        pr = {"number": 27, "state": "open", "merged": False, "merge_commit_sha": merge,
              "head": {"repo": repo, "sha": head}, "base": {"repo": repo, "ref": "main", "sha": base}}
        merges = {"sha": merge, "tree": {"sha": tree}, "parents": [{"sha": base}, {"sha": head}]}
        checks = {"total_count": 0, "check_runs": []}
        path = f"/repos/{media.REPO}"
        reads = {path + "/pulls/27": pr, path + f"/git/commits/{merge}": merges,
                 path + f"/git/commits/{head}": {"sha": head, "tree": {"sha": tree}},
                 path + "/git/ref/heads/main": {"object": {"sha": base}},
                 path + f"/commits/{merge}/check-runs?app_id=123&per_page=100": checks}
        writes = []
        def request(url, payload, method):
            writes.append((url, method))
            self.assertEqual(merge, payload["head_sha"])
            self.assertEqual("success", payload["conclusion"])
            result = {**payload, "id": 1, "app": {"id": 123}, "html_url": "https://github.com/check"}
            checks.update(total_count=1, check_runs=[result])
            return result

        payload, policy = self.expanded_fixture()
        signed = media.sign(payload, self.key)
        old = media.sign({**self.payload, "checkout": head}, self.key)
        invalid = signed.replace(b'"lintDebug":true', b'"lintDebug":null')
        for raw in (invalid, old):
            with self.assertRaises(ValueError):
                publisher.publish(27, raw, self.pub, 123, reads.__getitem__, request, policy)
        with self.assertRaises(ValueError):
            publisher.publish(27, signed, self.pub, 123, reads.__getitem__, request)
        self.assertFalse(writes)
        result = publisher.publish(27, signed, self.pub, 123, reads.__getitem__, request, policy)
        self.assertEqual("https://github.com/check", result)
        self.assertEqual(result, publisher.publish(27, signed, self.pub, 123, reads.__getitem__, request, policy))
        self.assertEqual([(path + "/check-runs", "POST")], writes)
        merges["tree"]["sha"] = "e" * 40
        with self.assertRaisesRegex(ValueError, "tree and parents"):
            publisher.publish(27, signed, self.pub, 123, reads.__getitem__, request, policy)
        self.assertEqual(1, len(writes))


if __name__ == "__main__":
    unittest.main()
