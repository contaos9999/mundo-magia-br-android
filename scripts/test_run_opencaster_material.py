import hashlib
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from run_opencaster_material import CLASS, METHOD, parse_proof, stream_archive, validate_archive


class OpenCasterMaterialRunnerTest(unittest.TestCase):
    def setUp(self):
        # The guard refuses public runners; start outside one so the result does not depend on where tests run.
        env = patch.dict("os.environ")
        env.start()
        self.addCleanup(env.stop)
        os.environ.pop("GITHUB_ACTIONS", None)
        self.sha = "a" * 64
        self.raw = ("INSTRUMENTATION_STATUS: class=" + CLASS + "\nINSTRUMENTATION_STATUS: test=" + METHOD +
                    "\nINSTRUMENTATION_STATUS_CODE: 1\nINSTRUMENTATION_STATUS_CODE: 0\nINSTRUMENTATION_CODE: -1\n").encode()
        self.metrics = "archive_sha256=" + self.sha + " entries=9 media=6 metadata=6 video_samples=2 audio_samples=2 elapsed_ms=15"

    def test_exact_results_remain_supplemental_unsigned(self):
        proof = parse_proof(self.raw, self.metrics, self.sha, 6)
        self.assertEqual(proof["scope"], "supplemental_unsigned")
        self.assertEqual(proof["metadata_inspected"], 6)
        self.assertEqual(proof["video_frame_samples"], 2)
        self.assertEqual(proof["instrumentation_sha256"], hashlib.sha256(self.raw).hexdigest())

    def test_incomplete_or_failed_instrumentation_is_rejected(self):
        for raw in (self.raw.replace(b"STATUS_CODE: 0", b"STATUS_CODE: -2"), self.raw + b"FAILURES!!!",
                    self.raw.replace(b"CODE: -1", b"CODE: 0"), self.raw.replace(METHOD.encode(), b"other")):
            with self.assertRaises(ValueError):
                parse_proof(raw, self.metrics, self.sha, 6)

    def test_duplicate_wrong_archive_count_and_samples_rejected(self):
        for metrics in (self.metrics + "\n" + self.metrics, self.metrics.replace(self.sha, "b" * 64),
                        self.metrics.replace("metadata=6", "metadata=5"), self.metrics.replace("audio_samples=2", "audio_samples=0")):
            with self.assertRaises(ValueError):
                parse_proof(self.raw, metrics, self.sha, 6)

    def test_realistic_bundles_and_tagged_metric_are_accepted(self):
        identity = "INSTRUMENTATION_STATUS: class=" + CLASS + "\nINSTRUMENTATION_STATUS: test=" + METHOD + "\n"
        bundle = identity + "INSTRUMENTATION_STATUS: current=1\nINSTRUMENTATION_STATUS: numtests=1\n"
        raw = (bundle + "INSTRUMENTATION_STATUS_CODE: 1\n" + bundle + "INSTRUMENTATION_STATUS_CODE: 0\n"
               + "INSTRUMENTATION_RESULT: stream=\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n").encode()
        proof = parse_proof(raw, "12-12 10:00:00.000 123 123 I MMBR_OPENCASTER_PRIVATE: " + self.metrics, self.sha, 6)
        self.assertEqual(6, proof["routed_media"])

    def test_wrong_bundle_order_duplicate_start_and_partial_identity_rejected(self):
        for raw in (self.raw.replace(b"STATUS_CODE: 1", b"STATUS_CODE: 1\nINSTRUMENTATION_STATUS_CODE: 1"),
                    self.raw.replace(b"STATUS_CODE: 0", b"STATUS: class=other\nINSTRUMENTATION_STATUS_CODE: 0"),
                    self.raw.replace(METHOD.encode(), METHOD.encode()+b"Other"),
                    self.raw.replace(b"STATUS_CODE: 1", b"STATUS_CODE: 2"),
                    self.raw.replace(b"STATUS_CODE: 0", b"STATUS_CODE: 0\nINSTRUMENTATION_STATUS_CODE: 1"),
                    self.raw.replace(b"STATUS_CODE: 1", b"STATUS: numtests=2\nINSTRUMENTATION_STATUS_CODE: 1"),
                    self.raw.replace(b"INSTRUMENTATION_CODE: -1", b"INSTRUMENTATION_RESULT: shortMsg=crash\nINSTRUMENTATION_CODE: -1")):
            with self.subTest(raw=raw), self.assertRaises(ValueError):
                parse_proof(raw, self.metrics, self.sha, 6)
        for metrics in (self.metrics+"bad", "Other: "+self.metrics):
            with self.assertRaises(ValueError):
                parse_proof(self.raw, metrics, self.sha, 6)

    def test_archive_hash_and_stream_use_file_handle_without_buffering(self):
        with tempfile.TemporaryDirectory() as temp:
            archive = Path(temp) / "media.zip"
            archive.write_bytes(b"fixture")
            digest = hashlib.sha256(b"fixture").hexdigest()
            validate_archive(archive, digest, 6)
            with self.assertRaises(ValueError):
                validate_archive(archive, "0" * 64, 6)
            with patch.dict("os.environ", {"GITHUB_ACTIONS": "true"}):
                with self.assertRaises(ValueError):
                    validate_archive(archive, digest, 6)
            def verify_stream(cmd, **kwargs):
                self.assertIn("exec-in", cmd)
                self.assertNotIn("input", kwargs)
                self.assertEqual(kwargs["stdin"].read(), b"fixture")
            with patch("run_opencaster_material.subprocess.run", side_effect=verify_stream):
                stream_archive("emulator-5554", archive)


if __name__ == "__main__":
    unittest.main()
