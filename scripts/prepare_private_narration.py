#!/usr/bin/env python3
"""Restore the pinned personal narration set for an offline private build."""

import argparse
from private_execution_boundary import private_execution_allowed
import json
import os
import tempfile
from pathlib import Path
from zipfile import ZipFile

from adjudicate_narration62_resume import ARCHIVE_SHA, digest
from import_authorized_narration_delta import inventory, names, need, sha


def restore(archive, tsv, output):
    need(private_execution_allowed(), "Private media requires authorized isolated build")
    need(not output.exists() and not output.is_symlink(), "Output already exists")
    need(archive.stat().st_size <= 64 * 1024 * 1024, "Archive too large")
    need(digest(archive) == ARCHIVE_SHA, "Private archive SHA-256 mismatch")
    expected = inventory(tsv)
    with ZipFile(archive) as bundle:
        root = "assets/narration/"
        inventory_path = root + "inventory.txt"
        paths = {root + key + ".ogg" for key in expected} | {inventory_path}
        need(names(bundle) == paths | {"SHA256SUMS", "narration-provenance.json"}, "ZIP member mismatch")
        manifest = bundle.read("SHA256SUMS").decode("ascii").splitlines()
        keys = bundle.read(inventory_path).decode("ascii").splitlines()
        need(len(keys) == len(expected) and set(keys) == expected.keys(), "Narration inventory mismatch")
        provenance = json.loads(bundle.read("narration-provenance.json"))
        clips = provenance["clips"]
        need(set(clips) == set(expected), "Narration provenance mismatch")
        need(provenance["distributionScope"] == "private-personal-noncommercial", "Invalid distribution scope")
        with tempfile.TemporaryDirectory(dir=output.parent) as work:
            destination = Path(work) / "narration"
            destination.mkdir(mode=0o700)
            (destination / root).mkdir(parents=True)
            actual = []
            reused = 0
            for path in sorted(paths):
                raw = bundle.read(path)
                checksum = sha(raw)
                actual.append(checksum + "  " + path)
                if path != inventory_path:
                    key = Path(path).stem
                    clip = clips[key]
                    need(raw.startswith(b"OggS") and clip["sha256"] == checksum and
                         clip["text"] == expected[key]["text"] and clip["ids"] == expected[key]["ids"],
                         "Clip bytes or text identity mismatch")
                    reused += clip["origin"] == "verified-F04-original"
                (destination / path).write_bytes(raw)
            need(len(manifest) == len(actual) and set(manifest) == set(actual) and reused == 189,
                 "Checksum inventory or historical count mismatch")
            for filename in ("SHA256SUMS", "narration-provenance.json"):
                (destination / filename).write_bytes(bundle.read(filename))
            destination.rename(output)
    return {"archiveSha256": ARCHIVE_SHA, "preserved": reused, "editorial": len(expected) - reused}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("inventory", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    print(json.dumps(restore(args.archive, args.inventory, args.output), sort_keys=True))


if __name__ == "__main__":
    main()
