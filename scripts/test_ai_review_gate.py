#!/usr/bin/env python3
"""Gate decisions with a fake GitHub, including attempts by the implementer."""
import hashlib
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).parent))
import ai_review_gate as gate
import verify_ai_review as ai

HEAD, TREE, BASE = "a" * 40, "b" * 40, "c" * 40
NOW = ai.stamp("2026-01-02T00:00:00Z")


def verdict(number, role="primary", decision="APPROVE", app=ai.REVIEWER_APP_ID, commit=HEAD):
    binding = {"scope": "code", "repo": ai.REPO, "commit": commit, "tree": TREE, "base": BASE,
               "candidate": "none", "candidate_tree": "none", "lock_sha256": "none", "role": role}
    return {"id": number, "user": {"id": ai.OWNER_ID}, "performed_via_github_app": {"id": app},
            "issue_url": f"https://api.github.com/repos/{ai.REPO}/issues/2",
            "created_at": "2026-01-01T00:00:00Z", "updated_at": "2026-01-01T00:00:00Z",
            "body": ai.header(binding, decision) + "\n\nchecks:\n- tests\nfindings:\n- minor: none\n"}


class Gate(unittest.TestCase):
    files = [{"filename": "docs/x.md"}]
    head = HEAD
    base_ref = "main"

    def get(self, path):
        if path.endswith("/pulls"):
            return [{"number": 7, "state": "open", "head": {"sha": self.head},
                     "base": {"ref": self.base_ref, "sha": BASE}}]
        if "/git/commits/" in path:
            return {"tree": {"sha": TREE}}
        return self.files

    def run_gate(self, *comments):
        result = gate.evaluate(comments[0], list(comments), self.get, b"", hashlib.sha256(b"").hexdigest(), NOW)
        return result and result[1]

    def test_ordinary_change_needs_one_verdict(self):
        self.assertEqual(self.run_gate(verdict(1)), "success")

    def test_implementer_comment_is_ignored(self):
        self.assertIsNone(self.run_gate(verdict(1, app=ai.IMPLEMENTER_APP_ID)))
        self.assertIsNone(self.run_gate(verdict(1, app=None)))

    def test_rejection_publishes_failure(self):
        self.assertEqual(self.run_gate(verdict(2, decision="REJECT"), verdict(1)), "failure")

    def test_stale_head_or_other_base_publishes_nothing(self):
        self.head = "9" * 40
        self.assertIsNone(self.run_gate(verdict(1)))
        self.head, self.base_ref = HEAD, "staging"
        self.assertIsNone(self.run_gate(verdict(1)))

    def test_critical_change_needs_second_verdict_and_owner_signature(self):
        for files in ([{"filename": ".github/workflows/x.yml"}], [{"filename": "AGENTS.md"}],
                      [{"filename": "notes.md", "previous_filename": "scripts/verify_ai_review.py"}]):
            self.files = files
            self.assertEqual(self.run_gate(verdict(1)), "failure")
            self.assertEqual(self.run_gate(verdict(1), verdict(2, "security")), "failure")
            with patch.object(ai, "verify_signoff", return_value=True):
                self.assertEqual(self.run_gate(verdict(1), verdict(2, "security")), "success")
                self.assertEqual(self.run_gate(verdict(1)), "failure")

    def test_a_later_page_of_files_cannot_hide_a_critical_file(self):
        rows = [[{"filename": f"docs/{i}"} for i in range(100)], [{"filename": "scripts/ci_scope.py"}]]
        self.assertTrue(gate.critical(gate.pages(lambda path: rows[int(path.rsplit("=", 1)[1]) - 1], "f")))
        with self.assertRaises(ValueError):
            gate.pages(lambda path: [{}] * 100, "f")


if __name__ == "__main__":
    unittest.main()
