import json
import os
import unittest
from unittest.mock import patch
from private_execution_boundary import validate_manifest, private_execution_allowed, LAB, LAB_ID

class BoundaryTests(unittest.TestCase):
    def setUp(self):
        self.m = dict(schema=1, lab=LAB, lab_id=LAB_ID, head="a"*40, tree="b"*40,
                      base="c"*40, lab_commit="d"*40, review_lock_sha256="e"*64,
                      review_comment_id=123)

    def test_manifest(self):
        self.assertEqual(validate_manifest(json.dumps(self.m).encode()), self.m)

    def test_wrong_lab(self):
        self.m["lab"] = "public/repo"
        with self.assertRaises(ValueError): validate_manifest(json.dumps(self.m).encode())

    def test_wrong_review(self):
        for val in (True, 0, "123"):
            self.m["review_comment_id"] = val
            with self.assertRaises(ValueError): validate_manifest(json.dumps(self.m).encode())

    def test_invalid_sha(self):
        self.m["head"] = "main"
        with self.assertRaises(ValueError): validate_manifest(json.dumps(self.m).encode())

    def test_extra_field(self):
        self.m["allow"] = True
        with self.assertRaises(ValueError): validate_manifest(json.dumps(self.m).encode())

    def test_duplicate(self):
        with self.assertRaises(ValueError): validate_manifest(b'{"schema":1,"schema":1}')

    def test_normal_actions_denied(self):
        with patch.dict(os.environ, {"GITHUB_ACTIONS":"true"}, clear=True):
            self.assertFalse(private_execution_allowed())

    def test_local_route_preserved(self):
        with patch.dict(os.environ, {}, clear=True):
            self.assertTrue(private_execution_allowed())

if __name__ == "__main__": unittest.main()
