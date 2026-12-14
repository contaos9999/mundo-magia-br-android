#!/usr/bin/env python3
"""Test cache authenticity and offline SDK consumption without network calls."""
import hashlib
import io
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
from urllib.error import HTTPError
from email.message import Message

import prepare_matter_android_java_deps as deps


class DependencyBundleTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.cache = self.root / "cache"
        self.lock = self.root / "lock"
        self.content = b"test dependency bytes"
        self.digest = hashlib.sha256(self.content).hexdigest()
        self.coordinate = "org/example/test/1/test-1.jar"
        self.lock.write_text(f"{self.digest}  {self.coordinate}\n")
        self.chip = self.root / "chip"
        self.upstream = self.chip / deps.UPSTREAM_SCRIPT
        self.upstream.parent.mkdir(parents=True)
        self.source = ('download_jar "https://repo.maven.apache.org/maven2/" '
                       '"org/example/test/1" "test-1.jar"\n'
                       'download_jar "https://legacy.invalid/" "old" "google-collect-1.0-rc1.jar"\n')
        self.upstream.write_text(self.source)
        subprocess.run(["git", "init", "-q", str(self.chip)], check=True)
        subprocess.run(["git", "-C", str(self.chip), "add", "."], check=True)

    def test_prefetch_once_then_reuses_verified_cache(self):
        with patch.object(deps, "urlopen", return_value=io.BytesIO(self.content)) as network:
            deps.prefetch(self.lock, self.cache)
            deps.prefetch(self.lock, self.cache)
            network.assert_called_once_with(deps.CENTRAL + self.coordinate, timeout=45)
        self.assertEqual((self.cache / "test-1.jar").read_bytes(), self.content)

    def test_offline_consumer_revalidates_and_never_downloads(self):
        self.cache.mkdir()
        (self.cache / "test-1.jar").write_bytes(self.content)
        with patch.object(deps, "urlopen", side_effect=AssertionError("unexpected network")):
            deps.prepare(self.chip, self.lock, self.cache)
        self.assertEqual((self.upstream.parent / "artifacts/test-1.jar").read_bytes(), self.content)
        self.assertNotIn(deps.UNUSED_JAR, self.upstream.read_text())

    def test_offline_consumer_rejects_missing_corrupt_or_symlinked_files(self):
        self.cache.mkdir()
        path = self.cache / "test-1.jar"
        for variant in ("missing", "corrupt", "symlink"):
            with self.subTest(variant=variant):
                path.unlink(missing_ok=True)
                if variant == "corrupt":
                    path.write_bytes(b"wrong")
                elif variant == "symlink":
                    valid = self.root / "valid.jar"
                    valid.write_bytes(self.content)
                    path.symlink_to(valid)
                with patch.object(deps, "urlopen", side_effect=AssertionError("unexpected network")):
                    with self.assertRaisesRegex(ValueError, "Missing or invalid verified dependency"):
                        deps.prepare(self.chip, self.lock, self.cache)
                self.assertEqual(self.upstream.read_text(), self.source)

    def test_cache_corruption_is_repaired_only_with_pinned_bytes(self):
        self.cache.mkdir()
        path = self.cache / "test-1.jar"
        path.write_bytes(b"wrong")
        with patch.object(deps, "urlopen", return_value=io.BytesIO(b"tampered")):
            with self.assertRaisesRegex(ValueError, "SHA-256 mismatch"):
                deps.prefetch(self.lock, self.cache)
        self.assertEqual(path.read_bytes(), b"wrong")
        with patch.object(deps, "urlopen", return_value=io.BytesIO(self.content)):
            deps.prefetch(self.lock, self.cache)
        self.assertEqual(path.read_bytes(), self.content)

    def test_lock_refuses_collisions_and_path_traversal(self):
        for coordinates in ((self.coordinate, "different/path/test-1.jar"),
                            (self.coordinate, self.coordinate), ("org/../test-1.jar",)):
            self.lock.write_text("".join(f"{self.digest}  {c}\n" for c in coordinates))
            with self.assertRaises(ValueError):
                deps.read_lock(self.lock)

    def test_rate_limit_has_only_one_retry_and_respects_server_budget(self):
        headers = Message()
        headers["Retry-After"] = "90"
        errors = [HTTPError("https://example.invalid", 429, "rate limit", headers, io.BytesIO()) for _ in range(2)]
        with patch.object(deps, "urlopen", side_effect=errors) as network, patch.object(deps, "sleep") as wait:
            with self.assertRaises(HTTPError):
                deps.prefetch(self.lock, self.cache)
            self.assertEqual(network.call_count, 2)
            wait.assert_called_once_with(90)
        headers.replace_header("Retry-After", "3600")
        error = HTTPError("https://example.invalid", 429, "rate limit", headers, io.BytesIO())
        with patch.object(deps, "urlopen", side_effect=error) as network, patch.object(deps, "sleep") as wait:
            with self.assertRaises(HTTPError):
                deps.prefetch(self.lock, self.cache)
            self.assertEqual(network.call_count, 1)
            wait.assert_not_called()


if __name__ == "__main__":
    unittest.main()
