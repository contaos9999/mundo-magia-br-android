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
        instrumented = workflow.split("  android-instrumented:\n", 1)[1].split("  case-audit:\n", 1)[0]
        self.assertIn("needs: build", instrumented)
        self.assertIn("!cancelled() && needs.build.result == 'success'", instrumented)
        phase = ("github.event.pull_request.head.repo.full_name == github.repository && "
                 "github.event.pull_request.base.repo.full_name == github.repository && "
                 "(github.event.pull_request.head.ref == 'feat/mmbr-phase05-essential' || "
                 "github.event.pull_request.head.ref == 'feat/mmbr-phase06-home') && "
                 "github.event.pull_request.base.ref == 'feat/mmbr-phase03-transport'")
        ordered = "(github.event.pull_request.head.ref == 'feat/mmbr-gesture-first' || (" + phase + "))"
        self.assertIn("api: ${{ fromJSON(" + ordered + " && '[35,31,33,34]' || '[31,33,34,35]') }}", instrumented)
        self.assertIn("max-parallel: ${{ " + ordered + " && 1 || 4 }}", instrumented)
        self.assertIn("(github.event.pull_request.number == 22 || (" + phase + ")) && matrix.api != 35", instrumented)
        self.assertIn("steps.shared-deps.outputs.cache-hit == 'true'", instrumented)
        fallback = instrumented.split("      - name: Restore exact candidate build cache if phase UTP cache is absent\n",1)[1].split("      - uses: gradle/actions/setup-gradle@v4",1)[0]
        self.assertIn("((github.event.pull_request.number == 25 && github.event.pull_request.head.ref == 'feat/mmbr-phase05-essential') || github.event.pull_request.head.ref == 'feat/mmbr-phase06-home')",fallback)
        self.assertIn("github.event.pull_request.head.repo.full_name == github.repository",fallback)
        self.assertIn("github.event.pull_request.base.repo.full_name == github.repository",fallback)
        self.assertIn("github.event.pull_request.base.ref == 'feat/mmbr-phase03-transport'",fallback)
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
                    self.assertIn("types: [opened, synchronize, reopened, labeled]",router)
                    self.assertIn("uses: ./.github/workflows/"+name+".yml",router)
                else:
                    self.assertIn("types: [opened, synchronize, reopened, labeled]", header)
                self.assertIn("workflow_dispatch:", header)
                self.assertIn("'ci/full/**'", header)
        for name in ("android", "security"):
            with self.subTest(workflow=name):
                header = (workflows / (name + ".yml")).read_text().split("\nconcurrency:", 1)[0]
                self.assertIn("\n  pull_request:\n", header)
                self.assertNotIn("ready_for_review", header)
                self.assertNotIn("types:", header)
                self.assertIn("workflow_dispatch:", header)
                self.assertIn("'ci/full/**'", header)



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


if __name__ == "__main__":
    unittest.main()
