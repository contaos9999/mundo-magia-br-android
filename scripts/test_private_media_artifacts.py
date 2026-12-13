import copy
import hashlib
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET

import opencaster_receipt_scope as scope
import private_media_receipt as receipt
import private_media_artifacts as artifacts
from run_opencaster_material import CLASS, METHOD, parse_proof
from test_verify_spell_evidence import IDS, fixture


class PrivateMediaArtifactsTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.results = self.root / "results"
        self.results.mkdir(mode=0o700)
        self.apks = self.results / "apks"
        self.apks.mkdir(mode=0o700)
        self.apk_hashes = {}
        for name in sorted(receipt.APK_NAMES):
            path = self.root / (name + ".source")
            path.write_bytes(name.encode())
            self.apk_hashes[name] = artifacts.digest_file(path)
            artifacts.preserve_apk(path, self.apks, name, self.apk_hashes[name])
        prefix = "zz_spell_assets/957/957/assets/"
        files = {prefix + "lumos_video_payoff.mp4": "1" * 64, prefix + "sfx_lumos_cast_01.mp3": "2" * 64}
        raw = "".join(d + "  " + n + "\n" for n, d in files.items()).encode()
        self.manifest = self.root / "manifest.txt"; self.manifest.write_bytes(raw)
        pin = scope.sha(raw)
        patcher = patch.object(scope, "MANIFEST_PIN", pin); patcher.start(); self.addCleanup(patcher.stop)
        self.decode = self.root / "decode.log"; self.decode.write_bytes(b"fixture decode log")
        self.prior = self.root / "prior.json"
        archive = "5" * 64
        self.prior.write_bytes(scope.canonical({"schema": 1, "archive_sha256": archive, "manifest_sha256": pin,
            "decoder": "fixture", "decode_log_sha256": artifacts.digest_file(self.decode),
            "files": [{"member": n, "sha256": d, "decode": "PASS"} for n, d in files.items()]}))
        self.original = {"schema": 1, "head": "a" * 40, "base": "b" * 40, "tree": "c" * 40,
                         "checkout": "a" * 40, "apks": self.apk_hashes, "stages": {}}
        for stage in [*(f"android-{api}" for api in receipt.APIS), "matter"]:
            folder = self.results / stage; folder.mkdir()
            suite = ET.Element("testsuite")
            api, classes = receipt.stage_methods(stage, True)
            for cls, names in sorted(classes.items()):
                for name in sorted(names):
                    ET.SubElement(suite, "testcase", classname=cls, name=name)
            ET.ElementTree(suite).write(folder / "result.xml")
            self.original["stages"][stage] = {"api": api, "reports": receipt.junit(stage, folder, True)}
        self.original["stages"]["spells"] = {}
        raw_spells, spell_metrics = fixture()
        trusted = patch.object(artifacts, "trusted_ids", return_value=IDS)
        trusted.start(); self.addCleanup(trusted.stop)
        for name, field, content in (("spells-instrumentation.txt", "instrumentation", raw_spells),
                                     ("spells-metrics.txt", "metrics", spell_metrics)):
            path = self.results / name; path.write_bytes(content)
            self.original["stages"]["spells"][field] = artifacts.digest_file(path)
        self.policy = {"schema": 1, **{k: self.original[k] for k in scope.IDENTITY}, "archive_sha256": archive,
            "manifest_sha256": pin, "prior_report_sha256": artifacts.digest_file(self.prior),
            "decode_log_sha256": artifacts.digest_file(self.decode), "entries": 3, "manifest_files": 2,
            "routed_media": 2, "decoded_media": 2, "min_video_samples": 1, "min_audio_samples": 1}
        instrumentation = ("INSTRUMENTATION_STATUS: class=" + CLASS + "\nINSTRUMENTATION_STATUS: test=" + METHOD +
            "\nINSTRUMENTATION_STATUS_CODE: 1\nINSTRUMENTATION_STATUS_CODE: 0\nINSTRUMENTATION_CODE: -1\n").encode()
        metrics = "archive_sha256=" + archive + " entries=3 media=2 metadata=2 video_samples=1 audio_samples=1 elapsed_ms=15"
        proof = parse_proof(instrumentation, metrics, archive, 2)
        proof.update({k: self.original[k] for k in (*scope.IDENTITY, "checkout")},
                     debug=self.apk_hashes["debug"], test=self.apk_hashes["test"])
        (self.results / "opencaster-evidence.json").write_bytes(scope.canonical(proof))
        (self.results / "opencaster-instrumentation.txt").write_bytes(instrumentation)
        (self.results / "opencaster-metrics.txt").write_text(metrics)
        self.payload = scope.bind_scope(self.original, self.policy, proof, instrumentation, metrics, raw,
                                        self.prior.read_bytes(), artifacts.digest_file(self.decode))

    def verify(self, payload=None):
        return artifacts.verify_artifacts(payload or self.payload, self.policy, self.results,
                                          self.manifest, self.prior, self.decode)

    def test_exact_private_bytes_and_raw_reports_pass(self):
        self.assertTrue(self.verify())

    def test_missing_changed_apk_or_symlink_rejected(self):
        p = self.apks / "debug.apk"
        original = p.read_bytes(); p.write_bytes(b"tampered")
        with self.assertRaises(ValueError): self.verify()
        p.unlink()
        with self.assertRaises(ValueError): self.verify()
        p.symlink_to(self.root / "debug.source")
        with self.assertRaises(ValueError): self.verify()
        p.unlink(); p.write_bytes(original)
        p.chmod(0o600)
        self.assertTrue(self.verify())

    def test_xml_spell_logs_and_original_decode_log_are_rechecked(self):
        for p in (self.results / "matter/result.xml", self.results / "spells-metrics.txt", self.decode,
                  self.results / "opencaster-metrics.txt"):
            original = p.read_bytes(); p.write_bytes(original + b"tampered")
            with self.subTest(path=p.name), self.assertRaises((ValueError, ET.ParseError)):
                self.verify()
            p.write_bytes(original)
        self.assertTrue(self.verify())

    def test_preservation_refuses_overwrite_and_cleans_mismatch(self):
        src = self.root / "debug.source"
        with self.assertRaises(FileExistsError):
            artifacts.preserve_apk(src, self.apks, "debug", self.apk_hashes["debug"])
        p = self.apks / "debug.apk"; self.assertEqual(p.read_bytes(), src.read_bytes()); p.unlink()
        with self.assertRaises(ValueError): artifacts.preserve_apk(src, self.apks, "debug", "f" * 64)
        self.assertFalse(p.exists())
        artifacts.preserve_apk(src, self.apks, "debug", self.apk_hashes["debug"])
        self.assertTrue(self.verify())

    def test_rehashed_incomplete_spell_report_is_rejected(self):
        path = self.results / "spells-metrics.txt"
        raw = path.read_bytes()
        path.write_bytes(b"\n".join(raw.splitlines()[1:]))
        changed = copy.deepcopy(self.payload)
        changed["stages"]["spells"]["metrics"] = artifacts.digest_file(path)
        with self.assertRaisesRegex(ValueError, "Incomplete 62-sound"):
            self.verify(changed)
        path.write_bytes(raw)
        self.assertTrue(self.verify())

    def test_public_permissions_or_changed_summary_rejected(self):
        self.apks.chmod(0o755)
        with self.assertRaises(ValueError): self.verify()
        self.apks.chmod(0o700)
        bad = copy.deepcopy(self.payload); bad["opencaster"]["import_elapsed_ms"] += 1
        with self.assertRaises(ValueError): self.verify(bad)
        self.assertTrue(self.verify())


if __name__ == "__main__":
    unittest.main()
