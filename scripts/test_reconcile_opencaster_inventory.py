import copy
import json
import unittest
from reconcile_opencaster_inventory import parse_manifest, reconcile_prior, route, sha, summarize


class InventoryTest(unittest.TestCase):
    def setUp(self):
        self.prefix = "zz_spell_assets/957/957/assets/"
        self.members = [self.prefix + "sfx_lumos_cast_01.mp3", self.prefix + "lumos_maxima_video_payoff.mp4",
                        self.prefix + "avis_video_payoff.mp4", self.prefix + "sfx_patronus_stag.mp4",
                        "another/movie.mov", "spellbook.json"]
        self.manifest = "".join(sha(name.encode()) + "  " + name + "\n" for name in self.members).encode()
        self.pin = sha(self.manifest)
        self.rows = parse_manifest(self.manifest, self.pin)
        self.archive = "a" * 64
        self.report = {"schema": 1, "archive_sha256": self.archive, "manifest_sha256": self.pin,
                       "decoder": "fixture only", "decode_log_sha256": "b" * 64,
                       "files": [{"member": n, "sha256": self.rows[n], "decode": "NOT_MEDIA" if n == "spellbook.json" else "PASS"} for n in self.members]}

    def run_report(self, report):
        raw = json.dumps(report).encode()
        return reconcile_prior(raw, sha(raw), self.archive, self.pin, self.rows)

    def test_manifest_requires_pinned_hash_and_safe_unique_paths(self):
        with self.assertRaises(ValueError):
            parse_manifest(self.manifest, "0" * 64)
        for member in ("../outside", "/absolute", self.members[0].upper(), "SHA256SUMS.txt"):
            raw = self.manifest + ("0" * 64 + "  " + member + "\n").encode()
            with self.assertRaises(ValueError):
                parse_manifest(raw, sha(raw))

    def test_summary_separates_unrouted_and_noncanonical_media(self):
        result = summarize(self.rows, {"lumos": {"lumos"}, "lumos_maxima": {"lumosmaxima"}})
        self.assertEqual(result["manifest_files"], 6)
        self.assertEqual(result["routable_media"], 4)
        self.assertEqual(result["unrouted_media"], 1)
        self.assertEqual(result["canonical_sound_ids"], 1)
        self.assertEqual(result["canonical_video_ids"], 1)
        self.assertEqual(result["unmapped_spell_media"], 1)
        self.assertEqual(route("spellbook.json")[0], "non_media")

    def test_exact_prior_record_reconciles_without_claiming_material_pass(self):
        result = self.run_report(self.report)
        self.assertEqual(result["reported_decode"], {"NOT_MEDIA": 1, "PASS": 5})
        self.assertEqual(result["status"], "PRIOR_RECORD_RECONCILED")
        self.assertIs(result["material_android_pass"], False)

    def test_modified_report_or_missing_independent_hash_rejected(self):
        raw = json.dumps(self.report).encode()
        for expected in (None, "0" * 64):
            with self.assertRaises(ValueError):
                reconcile_prior(raw, expected, self.archive, self.pin, self.rows)
        with self.assertRaises(ValueError):
            reconcile_prior(raw, sha(raw), "0" * 64, self.pin, self.rows)

    def test_missing_duplicate_wrong_hash_or_wrong_status_rejected(self):
        variants = []
        for operation in (lambda r: r["files"].pop(), lambda r: r["files"].__setitem__(1, r["files"][0]),
                          lambda r: r["files"][0].__setitem__("sha256", "0" * 64),
                          lambda r: r["files"][0].__setitem__("decode", "NOT_MEDIA"),
                          lambda r: r.__setitem__("manifest_sha256", "0" * 64)):
            variant = copy.deepcopy(self.report)
            operation(variant)
            variants.append(variant)
        for variant in variants:
            with self.assertRaises(ValueError):
                self.run_report(variant)

    def test_failed_and_not_run_records_remain_visible(self):
        self.report["files"][0]["decode"] = "FAIL"
        self.report["files"][1]["decode"] = "NOT_RUN"
        result = self.run_report(self.report)
        self.assertEqual(result["reported_decode"], {"FAIL": 1, "NOT_MEDIA": 1, "NOT_RUN": 1, "PASS": 3})
        self.assertIs(result["material_android_pass"], False)


if __name__ == "__main__":
    unittest.main()
