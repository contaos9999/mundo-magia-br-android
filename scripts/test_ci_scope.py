import unittest
from ci_scope import documentation_only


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


if __name__ == "__main__":
    unittest.main()
