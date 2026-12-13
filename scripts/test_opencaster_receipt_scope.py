import copy
import unittest
from unittest.mock import patch

import opencaster_receipt_scope as scope
from run_opencaster_material import CLASS, METHOD, parse_proof


class OpenCasterReceiptScopeTest(unittest.TestCase):
    def setUp(self):
        prefix = "zz_spell_assets/957/957/assets/"
        self.files = {prefix + "lumos_video_payoff.mp4": "1" * 64, prefix + "sfx_lumos_cast_01.mp3": "2" * 64}
        self.manifest = "".join(d + "  " + n + "\n" for n, d in self.files.items()).encode()
        self.pin = scope.sha(self.manifest)
        self.patch = patch.object(scope, "MANIFEST_PIN", self.pin)
        self.patch.start()
        self.addCleanup(self.patch.stop)
        self.log_hash = scope.sha(b"fixture decode log")
        self.payload = {"schema": 1, "head": "a" * 40, "base": "b" * 40, "tree": "c" * 40,
                        "checkout": "a" * 40, "apks": {"debug": "3" * 64, "test": "4" * 64}}
        self.prior = scope.canonical({"schema": 1, "archive_sha256": "5" * 64, "manifest_sha256": self.pin,
            "decoder": "fixture", "decode_log_sha256": self.log_hash,
            "files": [{"member": n, "sha256": d, "decode": "PASS"} for n, d in self.files.items()]})
        self.policy = {"schema": 1, **{k: self.payload[k] for k in scope.IDENTITY}, "archive_sha256": "5" * 64,
            "manifest_sha256": self.pin, "prior_report_sha256": scope.sha(self.prior), "decode_log_sha256": self.log_hash,
            "entries": 3, "manifest_files": 2, "routed_media": 2, "decoded_media": 2, "min_video_samples": 1, "min_audio_samples": 1}
        self.raw = ("INSTRUMENTATION_STATUS: class=" + CLASS + "\nINSTRUMENTATION_STATUS: test=" + METHOD +
                    "\nINSTRUMENTATION_STATUS_CODE: 1\nINSTRUMENTATION_STATUS_CODE: 0\nINSTRUMENTATION_CODE: -1\n").encode()
        self.metrics = "archive_sha256=" + self.policy["archive_sha256"] + " entries=3 media=2 metadata=2 video_samples=1 audio_samples=1 elapsed_ms=15"
        self.proof = parse_proof(self.raw, self.metrics, self.policy["archive_sha256"], 2)
        self.proof.update({k: self.payload[k] for k in (*scope.IDENTITY, "checkout")}, **self.payload["apks"])

    def bind(self, **overrides):
        return scope.bind_scope(**({"payload": self.payload, "policy": self.policy, "proof": self.proof,
            "instrumentation": self.raw, "metrics": self.metrics, "manifest": self.manifest,
            "prior": self.prior, "decode_log_sha": self.log_hash} | overrides))

    def test_full_binding_and_historical_projection(self):
        result = self.bind()
        self.assertEqual(result["schema"], 2)
        self.assertEqual(scope.validate_scope(result, self.policy), self.payload)
        self.assertEqual(scope.validate_scope(self.payload, None), self.payload)
        self.assertNotIn("producer", result)

    def test_expanded_scope_rejects_downgrade_and_missing_policy(self):
        with self.assertRaises(ValueError):
            scope.validate_scope(self.payload, self.policy)
        with self.assertRaises(ValueError):
            scope.validate_scope(self.bind(), None)
        with self.assertRaises(ValueError):
            scope.policy_from_env(required=True)

    def test_wrong_candidate_archive_apk_and_coverage_rejected(self):
        valid = self.bind()
        for key, value in (("head", "f" * 40), ("debug", "f" * 64), ("archive_sha256", "f" * 64),
                           ("metadata_inspected", 1), ("entries", True), ("video_frame_samples", 0),
                           ("audio_progress_samples", 2), ("method", "other"), ("api", 31)):
            changed = copy.deepcopy(valid)
            changed["opencaster"][key] = value
            with self.subTest(key=key), self.assertRaises(ValueError):
                scope.validate_scope(changed, self.policy)
        with self.assertRaises(ValueError):
            scope.validate_scope(valid, {**self.policy, "head": "f" * 40})

    def test_prior_inventory_and_logs_cannot_be_replaced(self):
        for kwargs in ({"decode_log_sha": "f" * 64}, {"manifest": self.manifest + b"x"}, {"prior": self.prior + b" "},
                       {"instrumentation": self.raw + b"FAILURES!!!"}, {"metrics": self.metrics.replace("metadata=2", "metadata=1")},
                       {"proof": {**self.proof, "instrumentation_sha256": "f" * 64}},
                       {"proof": {**self.proof, "test": "f" * 64}}):
            with self.subTest(keys=list(kwargs)), self.assertRaises(ValueError):
                self.bind(**kwargs)

    def test_policy_requires_exact_fields_and_independent_hashes(self):
        for change in ({"entries": 2}, {"routed_media": 3}, {"manifest_sha256": "f" * 64},
                       {"decoded_media": False}, {"extra": True}, {"schema": True}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                scope.validate_policy({**self.policy, **change})
        with self.assertRaises(ValueError):
            scope.parse_policy(b'{"schema":1,"schema":2}')
        with patch.dict("os.environ", {"MMB_OPENCASTER_RECEIPT_POLICY": scope.canonical(self.policy).decode()}):
            self.assertEqual(scope.policy_from_env(required=True), self.policy)

    def test_no_failed_routed_media_or_relabelled_proof(self):
        prior = scope.strict_json(self.prior)
        prior["files"][0]["decode"] = "FAIL"
        raw = scope.canonical(prior)
        with self.assertRaises(ValueError):
            self.bind(prior=raw, policy={**self.policy, "prior_report_sha256": scope.sha(raw)})
        with self.assertRaises(ValueError):
            self.bind(proof={**self.proof, "scope": "certified"})


if __name__ == "__main__":
    unittest.main()
