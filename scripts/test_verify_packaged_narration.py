import hashlib
import tempfile
import unittest
import zipfile
from pathlib import Path

from verify_packaged_narration import verify


class PackagedNarrationVerifierTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / "voice"
        self.audio = self.root / "assets" / "narration"
        self.audio.mkdir(parents=True)
        keys = [f"{index:064x}" for index in range(200)]
        (self.audio / "inventory.txt").write_text("\n".join(keys) + "\n", encoding="utf-8")
        for key in keys:
            (self.audio / (key + ".ogg")).write_bytes(key.encode())
        self.files = sorted(self.audio.iterdir())
        (self.root / "SHA256SUMS").write_text("".join(
            f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.relative_to(self.root).as_posix()}\n"
            for path in self.files
        ), encoding="utf-8")

    def package(self, *, corrupt=False, omit=False, extra=False, compressed=False):
        apk = Path(self.temp.name) / "fixture.apk"
        with zipfile.ZipFile(apk, "w", zipfile.ZIP_DEFLATED if compressed else zipfile.ZIP_STORED) as archive:
            for index, path in enumerate(self.files):
                if omit and index == 0:
                    continue
                payload = path.read_bytes() + (b"corrupt" if corrupt and index == 0 else b"")
                archive.writestr(path.relative_to(self.root).as_posix(), payload)
            if extra:
                archive.writestr("assets/narration/unexpected.ogg", b"unexpected")
        return apk

    def test_exact_inventory(self):
        self.assertEqual(verify(self.package(), self.root), 200)

    def test_invalid_packages_are_rejected(self):
        for change in ("corrupt", "omit", "extra", "compressed"):
            with self.subTest(change=change), self.assertRaises(ValueError):
                verify(self.package(**{change: True}), self.root)

    def test_tampered_source_is_rejected(self):
        apk = self.package()
        self.files[0].write_bytes(b"tampered")
        with self.assertRaises(ValueError):
            verify(apk, self.root)


if __name__ == "__main__":
    unittest.main()
