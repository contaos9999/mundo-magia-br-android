#!/usr/bin/env python3
"""Verify the exact offline narration inventory in an APK without extracting it."""
import argparse
import hashlib
import re
import zipfile
from pathlib import Path

PRIVATE_SPELL_ASSET = "assets/private-spell-audio/catalogue62.zip"
PRIVATE_SPELL_DIGEST = "826d0e9a739fbd41f42b28ffa0698001e1d6b93c63b750737e1ed5b7dfd9829b"


def verify(apk, root, *, personal_release=False):
    inventory_path = "assets/narration/inventory.txt"
    prefix = "assets/narration/"
    keys = (root / inventory_path).read_text(encoding="utf-8").splitlines()
    if not 200 <= len(keys) <= 275 or len(set(keys)) != len(keys) or any(
        re.fullmatch(r"[0-9a-f]{64}", key) is None for key in keys
    ):
        raise ValueError("Invalid narration inventory")
    expected = {inventory_path} | {prefix + key + ".ogg" for key in keys}
    checks = {}
    for line in (root / "SHA256SUMS").read_text(encoding="utf-8").splitlines():
        match = re.fullmatch(r"([0-9a-f]{64})  (assets/narration/(?:[0-9a-f]{64}\.ogg|inventory\.txt))", line)
        if not match or match[2] in checks:
            raise ValueError("Invalid narration checksum manifest")
        checks[match[2]] = match[1]
    if set(checks) != expected:
        raise ValueError("Narration manifest does not match inventory")
    for name, digest in checks.items():
        source = root / name
        if not source.is_file() or source.stat().st_size == 0 or hashlib.sha256(source.read_bytes()).hexdigest() != digest:
            raise ValueError("Narration source checksum mismatch: " + name)
    with zipfile.ZipFile(apk) as archive:
        if personal_release:
            if len(keys) != 275:
                raise ValueError("Personal release requires 275 narration clips")
            spell_files = [entry for entry in archive.infolist()
                           if entry.filename.startswith("assets/private-spell-audio/") and not entry.is_dir()]
            if len(spell_files) != 1 or spell_files[0].filename != PRIVATE_SPELL_ASSET:
                raise ValueError("Personal release must contain the approved spell library only")
            spell_asset = spell_files[0]
            if not 1 <= spell_asset.file_size <= 6 * 1024 * 1024:
                raise ValueError("Invalid packaged spell library size")
            if hashlib.sha256(archive.read(spell_asset)).hexdigest() != PRIVATE_SPELL_DIGEST:
                raise ValueError("Packaged spell library checksum mismatch")
        files = [entry for entry in archive.infolist() if entry.filename.startswith(prefix) and not entry.is_dir()]
        if len(files) != len(expected) or {entry.filename for entry in files} != expected:
            raise ValueError("APK narration inventory mismatch")
        for entry in files:
            if entry.filename.endswith(".ogg") and entry.compress_type != zipfile.ZIP_STORED:
                raise ValueError("Narration clip must be uncompressed for AssetFileDescriptor")
            if hashlib.sha256(archive.read(entry)).hexdigest() != checks[entry.filename]:
                raise ValueError("APK narration checksum mismatch: " + entry.filename)
    return len(keys)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("root", type=Path)
    parser.add_argument("--personal-release", action="store_true")
    args = parser.parse_args()
    count = verify(args.apk, args.root, personal_release=args.personal_release)
    print(f"Verified {count} packaged offline narration clips")
    if args.personal_release:
        print("Verified the approved private library of 62 spell sounds")
