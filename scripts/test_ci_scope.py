import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch
from ci_scope import documentation_only, main


class ScopeTests(unittest.TestCase):
    def test_documentation_only(self):
        self.assertTrue(documentation_only("feat/advanced-independent", ["AGENTS.md", "docs/auditoria/AUDITORIA_FASE_01.md"]))

    def test_intermediate_phase_documentation_only(self):
        self.assertTrue(documentation_only("feat/mmbr-phase03-transport", ["README.md"]))
        self.assertTrue(documentation_only("feat/mmbr-phase04-gesture", ["README.md"]))
        self.assertFalse(documentation_only("feat/mmbr-phase04-gesture", ["README.md", "app/src/main/A.kt"]))

    def test_required_main_never_skips(self):
        self.assertFalse(documentation_only("main", ["README.md"]))
        self.assertFalse(documentation_only("unknown", ["README.md"]))

    def test_mixed_and_unknown_fail_closed(self):
        for paths in ([], ["README.md", "app/src/main/A.kt"], ["docs/auditoria/functional_inventory.json"], ["docs/unreviewed.md"], [".github/workflows/android.yml"], ["README.md", "scripts/ci_scope.py"], ["matrizes/testes.csv"]):
            with self.subTest(paths=paths):
                self.assertFalse(documentation_only("feat/advanced-independent", paths))

    def test_non_documentary_events_always_emit_true_without_git(self):
        for base in ("main", "", "another-branch"):
            with self.subTest(base=base), TemporaryDirectory() as tmp:
                out, summary = Path(tmp) / "output", Path(tmp) / "summary"
                with patch("sys.argv", ["ci_scope.py", base, "", "", str(out), str(summary)]), patch("ci_scope.changed_paths") as changed:
                    self.assertEqual(main(), 0)
                    changed.assert_not_called()
                self.assertEqual(out.read_text(), "run_android=true\n")
                self.assertIn("full Android required", summary.read_text())

    def test_workflow_dependency_regression_guard(self):
        workflow = (Path(__file__).resolve().parents[1] / ".github/workflows/android.yml").read_text()
        scope = workflow.split("  ci-scope:\n", 1)[1].split("  build:\n", 1)[0]
        header = scope.split("    steps:\n", 1)[0]
        self.assertNotIn("\n    if:", header)
        self.assertIn("Verify signed receipt before any material producer", scope)
        self.assertIn("!cancelled() && needs.ci-scope.result == 'success'",workflow.split("  build:\n",1)[1].split("  android-instrumented:\n",1)[0])
        instrumented = workflow.split("  android-instrumented:\n", 1)[1].split("  case-audit:\n", 1)[0]
        self.assertIn("needs: build", instrumented)
        self.assertIn("!cancelled() && needs.build.result == 'success'", instrumented)
        phase_scope = ("github.event.pull_request.head.repo.full_name == github.repository && "
                   "github.event.pull_request.base.repo.full_name == github.repository && "
                   "(github.event.pull_request.head.ref == 'feat/mmbr-phase05-essential' || "
                   "github.event.pull_request.head.ref == 'feat/mmbr-phase06-home') && "
                   "github.event.pull_request.base.ref == 'feat/mmbr-phase03-transport'")
        ordered = "(github.event.pull_request.head.ref == 'feat/mmbr-gesture-first' || (" + phase_scope + "))"
        self.assertIn("api: ${{ fromJSON(" + ordered + " && '[35,31,33,34]' || '[31,33,34,35]') }}", instrumented)
        self.assertIn("max-parallel: ${{ " + ordered + " && 1 || 4 }}", instrumented)
        self.assertIn("(github.event.pull_request.number == 22 || (" + phase_scope + ")) && matrix.api != 35", instrumented)
        self.assertIn("steps.shared-deps.outputs.cache-hit == 'true'", instrumented)
        fallback = instrumented.split("      - name: Restore exact candidate build cache if phase UTP cache is absent\n",1)[1].split("      - uses: gradle/actions/setup-gradle@v4",1)[0]
        self.assertIn("github.event.pull_request.number == 25",fallback)
        self.assertIn("github.event.pull_request.head.ref == 'feat/mmbr-phase06-home'",fallback)
        self.assertIn("github.event.pull_request.base.repo.full_name == github.repository",fallback)
        self.assertIn("!contains(github.event.pull_request.labels.*.name, 'ci:full')",fallback)
        self.assertIn("matrix.api != 35 && steps.shared-deps.outputs.cache-hit != 'true'",fallback)
        self.assertIn("fail-on-cache-miss: true",fallback)
        self.assertNotIn("restore-keys:",fallback)
        self.assertNotIn("-utp-v1",fallback)
        self.assertIn("Resolve the known UTP dependency before starting phase instrumentation",instrumented)
        self.assertIn("fail-fast: ${{ github.event.pull_request.head.ref == "
                      "'feat/mmbr-gesture-first' }}", instrumented)
        audit = workflow.split("  case-audit:\n", 1)[1]
        self.assertIn("needs: [ci-scope, build, android-instrumented]", audit)
        self.assertIn("needs.ci-scope.outputs.run_android == 'false'", audit)
        self.assertIn("needs.android-instrumented.result == 'skipped'", audit)
        self.assertIn('test "$SCOPE_RESULT" = success && test "$BUILD_RESULT" = success && test "$ANDROID_RESULT" = success', audit)


    def test_ready_for_review_never_restarts_ci(self):
        workflows = Path(__file__).resolve().parents[1] / ".github/workflows"
        specialized = (
            "historical-upgrade", "home-assistant-native", "matter-android-sdk",
            "matter-native", "offline-narration", "voice-corpus",
        )
        for name in specialized:
            with self.subTest(workflow=name):
                header = (workflows / (name + ".yml")).read_text().split("\nconcurrency:", 1)[0]
                self.assertNotIn("ready_for_review", header)
                if name in ("historical-upgrade","matter-android-sdk","offline-narration"):
                    self.assertNotIn("pull_request:", header)
                    self.assertIn("workflow_call:", header)
                    router=(workflows/"ci-specialized.yml").read_text()
                    self.assertIn("workflow_dispatch:",router.split("\nconcurrency:",1)[0])
                    self.assertIn("uses: ./.github/workflows/"+name+".yml",router)
                else:
                    self.assertIn("types: [opened, synchronize, reopened, labeled]", header)
                self.assertIn("workflow_dispatch:", header)
                self.assertIn("'ci/full/**'", header)
        with self.subTest(workflow="security"):
            header = (workflows / "security.yml").read_text().split("\nconcurrency:", 1)[0]
            self.assertIn("\n  pull_request:\n", header)
            self.assertNotIn("ready_for_review", header)
            self.assertNotIn("types:", header)
            self.assertIn("workflow_dispatch:", header)
            self.assertIn("'ci/full/**'", header)

    def test_gate_covers_pull_requests_and_receipt_workflows_are_retired(self):
        workflows = Path(__file__).resolve().parents[1] / ".github/workflows"
        gate = (workflows / "gate.yml").read_text().split("\njobs:", 1)[0]
        self.assertIn("pull_request:\n    branches: [main]", gate)
        self.assertNotIn("types:", gate)
        for name in ("android", "ci-specialized"):
            header = (workflows / (name + ".yml")).read_text().split("\nconcurrency:", 1)[0]
            self.assertNotIn("pull_request", header)
            self.assertNotIn("push:", header)



class MavenRecoveryTests(unittest.TestCase):
    def test_retry_after_limits_and_http_date(self):
        from datetime import datetime, timezone
        from maven_retry import retry_delay
        self.assertEqual(retry_delay(None), 60)
        self.assertEqual(retry_delay("invalid"), 60)
        self.assertEqual(retry_delay("0"), 30)
        self.assertEqual(retry_delay("90"), 90)
        self.assertIsNone(retry_delay("181"))
        now = datetime(2026, 12, 3, 0, 0, tzinfo=timezone.utc)
        self.assertEqual(retry_delay("Thu, 03 Dec 2026 00:01:30 GMT", now), 90)

    def test_verified_cache_and_corrupt_cache(self):
        from hashlib import sha256
        from io import BytesIO
        from prepare_matter_android_java_deps import verified_download
        payload = b"pinned artifact"
        digest = sha256(payload).hexdigest()
        with TemporaryDirectory() as tmp:
            target = Path(tmp) / "a.jar"
            target.write_bytes(payload)
            with patch("prepare_matter_android_java_deps.urlopen") as fetch:
                self.assertEqual(verified_download("a/a.jar", digest, target), payload)
                fetch.assert_not_called()
            target.write_bytes(b"corrupt cache")
            with patch("prepare_matter_android_java_deps.urlopen", return_value=BytesIO(payload)) as fetch:
                self.assertEqual(verified_download("a/a.jar", digest, target), payload)
                fetch.assert_called_once()

    def test_matter_rate_limit_retries_once_and_verifies_hash(self):
        from hashlib import sha256
        from io import BytesIO
        from urllib.error import HTTPError
        from prepare_matter_android_java_deps import verified_download
        payload = b"pinned artifact"
        digest = sha256(payload).hexdigest()
        def limited():
            return HTTPError("https://repo.maven.apache.org", 429, "limited", {"Retry-After": "42"}, BytesIO())
        with TemporaryDirectory() as tmp:
            target = Path(tmp) / "a.jar"
            with patch("prepare_matter_android_java_deps.urlopen", side_effect=[limited(), BytesIO(payload)]) as fetch, patch("prepare_matter_android_java_deps.sleep") as wait:
                self.assertEqual(verified_download("a/a.jar", digest, target), payload)
                self.assertEqual(fetch.call_count, 2)
                wait.assert_called_once_with(42)
            with patch("prepare_matter_android_java_deps.urlopen", side_effect=[limited(), limited()]) as fetch, patch("prepare_matter_android_java_deps.sleep") as wait:
                with self.assertRaises(HTTPError):
                    verified_download("a/a.jar", digest, target)
                self.assertEqual(fetch.call_count, 2)
                wait.assert_called_once_with(42)
            with patch("prepare_matter_android_java_deps.urlopen", return_value=BytesIO(b"wrong")) as fetch, patch("prepare_matter_android_java_deps.sleep") as wait:
                with self.assertRaises(ValueError):
                    verified_download("a/a.jar", digest, target)
                fetch.assert_called_once()
                wait.assert_not_called()

    def test_matter_aborts_long_retry_after_and_non_429(self):
        from io import BytesIO
        from urllib.error import HTTPError
        from prepare_matter_android_java_deps import verified_download
        with TemporaryDirectory() as tmp:
            for code, delay in ((429, "181"), (403, "42")):
                with self.subTest(code=code), patch("prepare_matter_android_java_deps.urlopen", side_effect=HTTPError("https://repo.maven.apache.org", code, "error", {"Retry-After": delay}, BytesIO())) as fetch, patch("prepare_matter_android_java_deps.sleep") as wait:
                    with self.assertRaises(HTTPError):
                        verified_download("a/a.jar", "0" * 64, Path(tmp) / "a.jar")
                    fetch.assert_called_once()
                    wait.assert_not_called()



class PR23CacheScopeTests(unittest.TestCase):
    def event(self):
        repo = "contaos9999/mundo-magia-br-android"
        return {"repository": {"full_name": repo}, "pull_request": {
            "number": 23, "labels": [],
            "head": {"ref": "feat/mmbr-phase03-transport", "sha": "a"*40, "repo": {"full_name": repo}},
            "base": {"ref": "feat/mmbr-gesture-first", "sha": "468bc84edfe58e5afc7982a8a919fe921599886a", "repo": {"full_name": repo}}}}

    def test_exact_pr23_and_negative_scope(self):
        from wait_android_dependency_cache import candidate
        from copy import deepcopy
        event = self.event()
        pr = event["pull_request"]
        self.assertEqual(candidate(event), (23, pr["head"]["sha"], pr["base"]["sha"]))
        for side, field, value in (
            ("head", "ref", "feat/foreign"),
            ("base", "ref", "main"),
            ("head", "repo", {"full_name": "fork/repo"}),
            ("base", "repo", {"full_name": "fork/repo"}),
            ("head", "sha", "invalid"),
            ("base", "sha", "b"*40),
        ):
            with self.subTest(side=side, field=field):
                bad = deepcopy(event)
                bad["pull_request"][side][field] = value
                with self.assertRaises(ValueError):
                    candidate(bad)
        for field, value in (("number", 99), ("labels", [{"name": "ci:full"}])):
            bad = deepcopy(event)
            bad["pull_request"][field] = value
            with self.assertRaises(ValueError):
                candidate(bad)
        bad = deepcopy(event)
        bad["repository"]["full_name"] = "fork/repo"
        with self.assertRaises(ValueError):
            candidate(bad)

    def test_exact_producer_identity_and_missing_publication(self):
        import json
        from wait_android_dependency_cache import candidate, matching, main
        event = self.event()
        num, head, base = candidate(event)
        repo = event["repository"]
        run = {"id": 1, "head_sha": head, "event": "pull_request",
               "path": ".github/workflows/android.yml", "head_repository": repo,
               "repository": repo, "pull_requests": [event["pull_request"]],
               "status": "completed"}
        self.assertTrue(matching(run, num, head, base))
        self.assertFalse(matching(run, num, "b"*40, base))
        self.assertFalse(matching(run, num, head, "c"*40))
        job = {"name": "android-instrumented (35)", "status": "completed",
               "conclusion": "success", "steps": []}
        with TemporaryDirectory() as tmp:
            path = Path(tmp)/"event.json"
            path.write_text(json.dumps(event))
            with patch.dict("os.environ", {"GITHUB_REPOSITORY": repo["full_name"], "GITHUB_EVENT_PATH": str(path)}):
                with patch("wait_android_dependency_cache.api", side_effect=[{"workflow_runs":[run]}, {"jobs":[job]}]):
                    with self.assertRaisesRegex(ValueError, "producer step absent"):
                        main()
                job["steps"] = [{"name":"Publish instrumented Gradle dependency cache after successful API 35 tests","conclusion":"success"}]
                with patch("wait_android_dependency_cache.api", side_effect=[{"workflow_runs":[run]}, {"jobs":[job]}]):
                    main()

    def test_workflow_exact_pr23_cache_only(self):
        workflows = Path(__file__).resolve().parents[1]/".github/workflows"
        for name in ("android", "home-assistant-native", "offline-narration"):
            source = (workflows/(name+".yml")).read_text()
            relevant = [line for line in source.splitlines()
                        if "github.event.pull_request.number == 23" in line]
            self.assertTrue(relevant, name)
            for line in relevant:
                for value in ("contaos9999/mundo-magia-br-android", "feat/mmbr-phase03-transport",
                              "feat/mmbr-gesture-first", "468bc84edfe58e5afc7982a8a919fe921599886a",
                              "head.repo.full_name == github.repository", "base.repo.full_name == github.repository",
                              "head.sha != ''", "!contains(github.event.pull_request.labels.*.name, 'ci:full')"):
                    self.assertIn(value, line, name)
            if name != "android":
                self.assertNotIn("restore-keys:", source)
                self.assertIn("fail-on-cache-miss: true", source)
                self.assertIn("scripts/wait_android_dependency_cache.py", source)
                self.assertIn("MMB_GRADLE_OFFLINE=true", source)
                for line in relevant:
                    self.assertTrue("if:" in line or "cache-disabled:" in line)
            else:
                self.assertIn("Publish instrumented Gradle dependency cache after successful API 35 tests", source)
                exact = source.split("      - name: Restore exact PR23 build dependency cache", 1)[1].split("      - name: Reject non-exact PR23 build cache", 1)[0]
                self.assertNotIn("restore-keys:", exact)
                self.assertIn("Reject missing or non-exact PR23 instrumentation cache", source)
                self.assertIn("fail-on-cache-miss: ${{ (github.repository", source)


if __name__ == "__main__":
    unittest.main()
