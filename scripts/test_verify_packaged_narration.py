import hashlib
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch

from verify_packaged_narration import PRIVATE_SPELL_ASSET, verify


class PackagedNarrationVerifierTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / "voice"
        self.audio = self.root / "assets" / "narration"
        self.audio.mkdir(parents=True)
        self.write_narrations(200)

    def write_narrations(self, count):
        keys = [f"{index:064x}" for index in range(count)]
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

    def test_personal_release_requires_full_narration_and_exact_spell_library(self):
        with self.assertRaisesRegex(ValueError, "275 narration"):
            verify(self.package(), self.root, personal_release=True)

        self.write_narrations(275)
        apk = self.package()
        with self.assertRaisesRegex(ValueError, "spell library only"):
            verify(apk, self.root, personal_release=True)

        sample = b"spell archive fixture"
        with zipfile.ZipFile(apk, "a") as archive:
            archive.writestr(PRIVATE_SPELL_ASSET, sample)
        with self.assertRaisesRegex(ValueError, "checksum mismatch"):
            verify(apk, self.root, personal_release=True)

        approved = hashlib.sha256(sample).hexdigest()
        with patch("verify_packaged_narration.PRIVATE_SPELL_DIGEST", approved):
            self.assertEqual(verify(apk, self.root, personal_release=True), 275)

        with zipfile.ZipFile(apk, "a") as archive:
            archive.writestr("assets/private-spell-audio/extra.zip", sample)
        with self.assertRaisesRegex(ValueError, "spell library only"):
            verify(apk, self.root, personal_release=True)


if __name__ == "__main__":
    unittest.main()
