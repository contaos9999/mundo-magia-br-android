import tempfile
import unittest
from pathlib import Path
from ci_public_input_policy import (
    CATALOGUE62_MARKER, REPO, historical_cv_reuse_allowed,
    require_public_legacy_narration,
)


def pr(number=27, head="staging/mmbr-f11-f19a", base="main", labels=(),
       head_repo=REPO, base_repo=REPO):
    return {"number": number, "head": {"ref": head, "repo": {"full_name": head_repo}},
            "base": {"ref": base, "repo": {"full_name": base_repo}},
            "labels": [{"name": name} for name in labels]}


class PublicInputPolicyTests(unittest.TestCase):
    def test_pr27_only(self):
        self.assertTrue(historical_cv_reuse_allowed(pr()))
        for candidate in (pr(number=28), pr(head="other"), pr(base="other"),
                          pr(labels=("ci:full",)), pr(head_repo="fork/repo"),
                          pr(base_repo="fork/repo")):
            self.assertFalse(historical_cv_reuse_allowed(candidate))

    def test_legacy_scope(self):
        for number, head in ((25, "feat/mmbr-phase05-essential"),
                             (26, "feat/mmbr-phase06-home")):
            self.assertTrue(historical_cv_reuse_allowed(pr(number, head, "feat/mmbr-phase03-transport")))
            self.assertFalse(historical_cv_reuse_allowed(pr(number, head, "main")))

    def test_legacy_and_private_marker(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            require_public_legacy_narration(root, 255)
            marker = root / CATALOGUE62_MARKER
            marker.parent.mkdir(parents=True)
            marker.touch()
            with self.assertRaisesRegex(ValueError, "authorized private producer"):
                require_public_legacy_narration(root)

    def test_current_count_without_marker(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(ValueError, "authorized private producer"):
                require_public_legacy_narration(directory, 275)

    def test_dangling_marker_link_is_not_a_bypass(self):
        with tempfile.TemporaryDirectory() as directory:
            marker = Path(directory) / CATALOGUE62_MARKER
            marker.parent.mkdir(parents=True)
            marker.symlink_to("missing")
            with self.assertRaises(ValueError):
                require_public_legacy_narration(directory)


if __name__ == "__main__":
    unittest.main()
