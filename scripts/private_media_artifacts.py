#!/usr/bin/env python3
"""Retain and recheck private campaign artifacts before the existing receipt signature.

Hashes establish consistency, not independent provenance. Run the signer on a
trusted host separate from candidate execution; never publish these artifacts.
"""
import hashlib
import os
from pathlib import Path
import stat

from opencaster_receipt_scope import bind_scope, bounded, digest_file, strict_json
from private_media_receipt import APK_NAMES, APIS, junit, require
from verify_spell_evidence import pair_for, trusted_ids, verify_spell_logs


def regular(path):
    path = Path(path)
    require(path.is_file() and not path.is_symlink(), "Missing or non-regular private artifact")
    return path


def private_dir(path):
    path = Path(path)
    require(path.is_dir() and not path.is_symlink() and path.stat().st_uid == os.getuid() and
            not stat.S_IMODE(path.stat().st_mode) & 0o077, "Private evidence directory must be owner-only")
    return path


def preserve_apk(source, directory, name, expected):
    """Copy once, before Gradle replaces the output; never replace evidence."""
    require(name in APK_NAMES, "Unexpected APK identity")
    source = regular(source)
    directory = private_dir(directory)
    destination = directory / (name + ".apk")
    created = False
    try:
        with source.open("rb") as original:
            fd = os.open(destination, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
            created = True
            with os.fdopen(fd, "wb") as target:
                digest = hashlib.sha256()
                while chunk := original.read(1024 * 1024):
                    digest.update(chunk)
                    target.write(chunk)
                require(digest.hexdigest() == expected, "APK changed before preservation")
    except BaseException:
        if created:
            destination.unlink()
        raise


def verify_artifacts(payload, policy, results, manifest, prior_report, decode_log):
    """Recompute evidence from the retained bytes, not a candidate summary alone."""
    require(payload.get("schema") == 2 and "producer" not in payload, "Expected expanded unsigned receipt")
    results = private_dir(results)
    apk_dir = private_dir(results / "apks")
    require({p.name for p in apk_dir.iterdir()} == {name + ".apk" for name in APK_NAMES},
            "Private APK inventory differs")
    for name in sorted(APK_NAMES):
        apk = regular(apk_dir / (name + ".apk"))
        require(not stat.S_IMODE(apk.stat().st_mode) & 0o077 and
                digest_file(apk) == payload["apks"][name], "Private APK bytes differ")
    for stage in [*(f"android-{api}" for api in APIS), "matter"]:
        folder = results / stage
        require(folder.is_dir() and not folder.is_symlink(), "Missing private XML results")
        for path in folder.rglob("*"):
            require(not path.is_symlink(), "Symlink in private XML results")
        require(junit(stage, folder, expanded_matter=True) == payload["stages"][stage]["reports"],
                "Original private XML results differ")
    spell_logs = {}
    for name, field in (("spells-instrumentation.txt", "instrumentation"), ("spells-metrics.txt", "metrics")):
        raw = bounded(regular(results / name), 8 * 1024 * 1024)
        require(hashlib.sha256(raw).hexdigest() == payload["stages"]["spells"][field], "Original spell logs differ")
        spell_logs[field] = raw
    verify_spell_logs(spell_logs["instrumentation"], spell_logs["metrics"], trusted_ids(),
                      pair_for(payload["head"], payload["base"], payload["tree"]))
    proof = strict_json(bounded(regular(results / "opencaster-evidence.json"), 1024 * 1024))
    projection = {**{k: v for k, v in payload.items() if k != "opencaster"}, "schema": 1}
    rebound = bind_scope(projection, policy, proof,
                         bounded(regular(results / "opencaster-instrumentation.txt"), 8 * 1024 * 1024),
                         bounded(regular(results / "opencaster-metrics.txt"), 1024 * 1024).decode("utf-8"),
                         bounded(regular(manifest), 1024 * 1024), bounded(regular(prior_report), 8 * 1024 * 1024),
                         digest_file(regular(decode_log)))
    require(rebound == payload, "Expanded receipt differs from retained material evidence")
    return True
