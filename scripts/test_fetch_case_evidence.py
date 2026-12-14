"""Offline regression fixtures; never certify product cases."""
import hashlib
import io
import tempfile
import unittest
import zipfile
from copy import deepcopy
from unittest.mock import patch
from pathlib import Path
from fetch_case_evidence import PRODUCERS, artifact_ids, extract, fetch, receipt_attempt, select_producers, verify_archive

from reuse_verified_matter_artifact import api as matter_api, token_envelope, verify_narration, verify_virtual
from wait_android_dependency_cache import matching

HEAD = "a" * 40
RUN = "100"
IDENTITY = {"head": HEAD, "base": "b" * 40, "testedCheckout": "c" * 40, "eventSha": "c" * 40, "run": RUN, "attempt": "2"}


def job(name, attempt=1, identifier=1, result="success", minute=0):
    start = f"2026-12-03T10:{minute:02d}:00Z"
    end = f"2026-12-03T10:{minute:02d}:30Z"
    return {"name": name, "id": identifier, "run_id": int(RUN), "head_sha": HEAD, "run_attempt": attempt, "status": "completed", "conclusion": result, "started_at": start, "completed_at": end,
            "steps": [{"name": "Run actions/upload-artifact@v4", "status": "completed", "conclusion": "success", "started_at": start, "completed_at": end}]}


def zipped(content=b"fixture", name="fixture.xml"):
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w") as z:
        z.writestr(name, content)
    return out.getvalue()


class ProvenanceTests(unittest.TestCase):
    def history(self):
        first = [job(n, identifier=i + 1, result="failure" if n.endswith("(35)") else "success") for i, n in enumerate(PRODUCERS)]
        second = [dict(j, id=j["id"] + 100, run_attempt=2) for j in first[:-1]] + [job(first[-1]["name"], 2, 199, minute=2)]
        return [first, second]

    def test_single_attempt(self):
        first = self.history()[0]
        first[-1]["conclusion"] = "success"
        self.assertEqual({1}, {j["run_attempt"] for j in select_producers([first], RUN, HEAD).values()})

    def test_mixed_attempts_and_carried_ids(self):
        chosen = select_producers(self.history(), RUN, HEAD)
        self.assertEqual((1, 1), (chosen["build"]["id"], chosen["build"]["run_attempt"]))
        self.assertEqual((199, 2), (chosen["android-instrumented (35)"]["id"], chosen["android-instrumented (35)"]["run_attempt"]))

    def test_latest_failed_rejects_older_pass(self):
        history = self.history()
        history[0][-1]["conclusion"] = "success"
        history[1][-1]["conclusion"] = "failure"
        with self.assertRaises(ValueError): select_producers(history, RUN, HEAD)

    def test_missing_duplicate_wrong_identity_and_inconsistent_carry(self):
        for mode in ("missing", "duplicate", "head", "run", "attempt", "carry"):
            with self.subTest(mode=mode):
                h = self.history()
                if mode == "missing":
                    h = [row[1:] for row in h]
                elif mode == "duplicate": h[1].append(h[1][0])
                elif mode == "head": h[1][0]["head_sha"] = "z" * 40
                elif mode == "run": h[1][0]["run_id"] = 999
                elif mode == "attempt": h[1][0]["run_attempt"] = 1
                else: h[1][0]["conclusion"] = "failure"
                with self.assertRaises(ValueError): select_producers(h, RUN, HEAD)

    def test_upload_log_exact_id_and_successful_step(self):
        j = job("build")
        line = "2026-12-03T10:00:10.1Z Artifact case-evidence-jvm has been successfully uploaded! Final size is 10 bytes. Artifact ID is 99"
        self.assertEqual({"case-evidence-jvm": (99, 10)}, artifact_ids(j, line))
        for invalid in ("", line + "\n" + line, line.replace("10:00:10", "10:01:10"), line.replace("case-evidence-jvm", "other")):
            with self.assertRaises(ValueError): artifact_ids(j, invalid)
        j["steps"][0]["conclusion"] = "failure"
        with self.assertRaises(ValueError): artifact_ids(j, line)

    def test_archive_identity_and_integrity(self):
        data = zipped()
        j = job("build")
        meta = {"id": 99, "name": "case-evidence-jvm", "expired": False, "created_at": "2026-12-03T10:00:10Z", "size_in_bytes": len(data), "digest": "sha256:" + hashlib.sha256(data).hexdigest(), "workflow_run": {"id": int(RUN), "repository_id": 7, "head_sha": HEAD}}
        self.assertEqual(meta["digest"], verify_archive(meta, data, meta["name"], 99, len(data), j, RUN, HEAD, 7))
        for key, value in (("id", 100), ("expired", True), ("digest", "sha256:" + "0" * 64), ("created_at", "2026-12-03T11:00:00Z"), ("name", "wrong")):
            bad = dict(meta, **{key: value})
            with self.assertRaises(ValueError): verify_archive(bad, data, meta["name"], 99, len(data), j, RUN, HEAD, 7)
        with self.assertRaises(ValueError): verify_archive(meta, data, meta["name"], 99, len(data), j, RUN, HEAD, 8)

    def test_safe_zip(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            extract(zipped(), root / "ok")
            self.assertEqual(b"fixture", (root / "ok/fixture.xml").read_bytes())
            for i, name in enumerate(("../escape", "/absolute", "a\\escape")):
                with self.assertRaises(ValueError): extract(zipped(name=name), root / str(i))

    def test_end_to_end_offline_mixed_provenance(self):
        history = self.history()
        producers = select_producers(history, RUN, HEAD)
        responses = {f"actions/runs/{RUN}/attempts/{n}/jobs?per_page=100": {"total_count": len(jobs), "jobs": jobs} for n, jobs in enumerate(history, 1)}
        identifier = 1000
        inventory = []
        for name, j in producers.items():
            lines = []
            for artifact in PRODUCERS[name]:
                identifier += 1
                data = zipped(content=artifact.encode())
                lines.append(f"{j['started_at']} Artifact {artifact} has been successfully uploaded! Final size is {len(data)} bytes. Artifact ID is {identifier}")
                inventory.append({"id": identifier, "name": artifact, "expired": False, "created_at": j["started_at"], "size_in_bytes": len(data), "digest": "sha256:" + hashlib.sha256(data).hexdigest(), "workflow_run": {"id": int(RUN), "repository_id": 7, "head_sha": HEAD}})
                responses[f"actions/artifacts/{identifier}/zip"] = data
            responses[f"actions/jobs/{j['id']}/logs"] = "\n".join(lines).encode()
        responses[f"actions/runs/{RUN}/artifacts?per_page=100"] = {"total_count": len(inventory), "artifacts": inventory}
        with tempfile.TemporaryDirectory() as tmp:
            manifest = fetch(lambda path, binary=False: responses[path], Path(tmp) / "evidence", IDENTITY, 7)
            self.assertEqual("1", receipt_attempt(manifest, IDENTITY, "case-evidence-jvm", "jvm", ""))
            self.assertEqual("2", receipt_attempt(manifest, IDENTITY, "case-evidence-android-35", "android", "35"))
            for mode in ("future", "wrong_checkout", "wrong_producer", "different_xml", "duplicate_id", "missing"):
                with self.subTest(mode=mode):
                    bad = deepcopy(manifest)
                    rec = bad["artifacts"]["case-evidence-android-35"]
                    if mode == "future": rec["attempt"] = "3"
                    elif mode == "wrong_checkout": bad["testedCheckout"] = "d" * 40
                    elif mode == "wrong_producer": rec["job"] = "android-instrumented (31)"
                    elif mode == "different_xml": bad["artifacts"]["android-test-results-35"]["attempt"] = "1"
                    elif mode == "duplicate_id": rec["artifactId"] = bad["artifacts"]["android-test-results-35"]["artifactId"]
                    else: del bad["artifacts"]["android-test-results-35"]
                    with self.assertRaises(ValueError): receipt_attempt(bad, IDENTITY, "case-evidence-android-35", "android", "35")


class MatterTokenEnvelopeTests(unittest.TestCase):
    def test_legacy_and_stateless_synthetic_tokens(self):
        for token in ("ghs_fixture123", "ghs_12345_eyJhbGciOiJSUzI1NiJ9.eyJmb28iOiJiYXIifQ.sig-_fixture"):
            with self.subTest(token=token):
                self.assertTrue(token_envelope(token))
                with patch("reuse_verified_matter_artifact.os.environ", {"GH_TOKEN": token}), patch("reuse_verified_matter_artifact.subprocess.run") as run:
                    run.return_value.stdout = b"{}"
                    self.assertEqual({}, matter_api("/actions/runs/123"))
                    argv = run.call_args.args[0]
                    self.assertNotIn(token, " ".join(argv))
                    self.assertIn(("Authorization: Bearer " + token).encode(), run.call_args.kwargs["input"])
                    self.assertNotIn("--location-trusted", argv)

    def test_reject_config_or_header_injection_before_curl(self):
        for token in ("", "a\nb", "a\rb", "a b", "a\tb", 'a"b', "a\\b", "aé", "a:b", "a\x00b"):
            with self.subTest(token=repr(token)):
                self.assertFalse(token_envelope(token))
                with patch("reuse_verified_matter_artifact.os.environ", {"GH_TOKEN": token}), patch("reuse_verified_matter_artifact.subprocess.run") as run:
                    with self.assertRaisesRegex(ValueError, "invalid token envelope"):
                        matter_api("/actions/runs/123")
                    run.assert_not_called()


class SharedMatterInputsTests(unittest.TestCase):
    def test_unverified_or_incomplete_archives_rejected(self):
        for validator in (verify_narration,verify_virtual):
            with zipfile.ZipFile(io.BytesIO(zipped())) as z:
                with self.assertRaises((ValueError,KeyError)):
                    validator(z,set(z.namelist()))

    def test_exact_cache_producer_identity(self):
        repo="contaos9999/mundo-magia-br-android"
        head="a"*40
        base="b"*40
        run={"head_sha":head,"event":"pull_request","path":".github/workflows/android.yml",
             "head_repository":{"full_name":repo},"repository":{"full_name":repo},
             "pull_requests":[{"number":20,"head":{"sha":head},"base":{"sha":base}}]}
        self.assertTrue(matching(run,20,head,base))
        self.assertFalse(matching(run,10,head,base))
        self.assertFalse(matching(run,20,head,"c"*40))
        self.assertFalse(matching(dict(run,event="push"),20,head,base))
        self.assertFalse(matching(dict(run,head_repository={"full_name":"other/repo"}),20,head,base))

if __name__ == "__main__":
    unittest.main()
