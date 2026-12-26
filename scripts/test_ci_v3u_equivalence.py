import hashlib
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import ci_v3u_equivalence as eq
import private_media_receipt as media


class ChangedPaths(unittest.TestCase):
    """The product must be untouched; only the enumerated files may differ."""

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.old = os.getcwd()
        os.chdir(self.tmp.name)
        self.run_git("init", "-q")
        self.write("app/src/main/App.kt", "app")
        self.write(".gitleaksignore", "a")
        self.source = self.commit()
        self.patch = mock.patch.multiple(eq, SOURCE_HEAD=self.source, SOURCE_TREE=eq.tree_of(self.source),
                                         SOURCE_BASE=self.source)
        self.patch.start()

    def tearDown(self):
        self.patch.stop()
        os.chdir(self.old)
        self.tmp.cleanup()

    def run_git(self, *args):
        return subprocess.check_output(["git", "-c", "user.name=t", "-c", "user.email=t@t", *args], text=True)

    def write(self, path, text):
        Path(path).parent.mkdir(parents=True, exist_ok=True)
        Path(path).write_text(text)

    def commit(self):
        self.run_git("add", "-A")
        self.run_git("commit", "-qm", "c")
        return self.run_git("rev-parse", "HEAD").strip()

    def check(self):
        head = self.commit()
        return eq.changed_paths(head, self.source, eq.tree_of(head))

    def test_listed_file_is_accepted(self):
        self.write(".gitleaksignore", "b")
        self.assertEqual([".gitleaksignore"], [c["path"] for c in self.check()])

    def test_application_source_is_rejected(self):
        self.write(".gitleaksignore", "b")
        self.write("app/src/main/App.kt", "changed")
        with self.assertRaisesRegex(ValueError, "outside the authorized list"):
            self.check()

    def test_addition_and_deletion_are_rejected(self):
        self.write("app/src/main/New.kt", "x")
        with self.assertRaisesRegex(ValueError, "outside the authorized list"):
            self.check()
        os.remove("app/src/main/New.kt")
        os.remove(".gitleaksignore")
        with self.assertRaisesRegex(ValueError, "Deletion"):
            self.check()

    def test_other_base_is_rejected(self):
        self.write(".gitleaksignore", "b")
        head = self.commit()
        with self.assertRaisesRegex(ValueError, "certified base"):
            eq.changed_paths(head, "0" * 40, eq.tree_of(head))

    def test_shallow_clone_fetches_the_certified_commit(self):
        self.write(".gitleaksignore", "b")
        head = self.commit()
        tree = eq.tree_of(head)
        clone = self.tmp.name + "-shallow"
        subprocess.check_call(["git", "clone", "-q", "--depth=1", "file://" + self.tmp.name, clone])
        os.chdir(clone)
        try:
            self.assertEqual([".gitleaksignore"], [c["path"] for c in eq.changed_paths(head, self.source, tree)])
        finally:
            os.chdir(self.tmp.name)
            subprocess.check_call(["rm", "-rf", clone])

    def test_marker(self):
        raw = json.dumps({"certified": {}, "authorization": {}}).encode()
        self.assertIs(False, eq.marker(raw)["new_material_pass"])
        self.assertIsNone(eq.marker(b'{"receipt":{},"signature":""}'))


if __name__ == "__main__":
    unittest.main()
