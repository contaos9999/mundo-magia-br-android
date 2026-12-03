import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch
from ci_scope import documentation_only, main


class ScopeTests(unittest.TestCase):
    def test_documentation_only(self):
        self.assertTrue(documentation_only("feat/advanced-independent", ["AGENTS.md", "docs/auditoria/AUDITORIA_FASE_01.md"]))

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
        self.assertIn("api: [31, 33, 34, 35]", instrumented)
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


if __name__ == "__main__":
    unittest.main()
