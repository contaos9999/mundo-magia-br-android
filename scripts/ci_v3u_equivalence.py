#!/usr/bin/env python3
"""Apply the signed V3U material receipt to a later head that changes only tests and CI checks.

The application source is never exempt. The owner signs, offline, the exact blob
identities of every changed path. This is not a new material certification.
"""
import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

REPO = "contaos9999/mundo-magia-br-android"
SOURCE_HEAD = "c026d5352cde35d6463f345bf8329a585077edb3"
SOURCE_BASE = "283551d99bb409675b5c24bc47a6bb3d7792074b"
SOURCE_TREE = "fb721d8fa8edebf904136c6c23da6cf26a56a98f"
SOURCE_RECEIPT = "6c9c3ed1091f89fd13d2ba0807bafb46a0b118a0eb08c4ad357f1258da7d802c"
SOURCE_POLICY = "feef547a4777f76e4c4ce78c0863207a97ce850dd5effc1dfaedc3bb571307a4"
PRODUCER = "58ebd50b5c9c0e774efd22f45efeef73df236a8d4768191a33f892d522b014f0"
SCOPE = "V3U_TEST_ONLY_EQUIVALENCE_V1"
KEYS = {"certified", "authorization"}
LIMITATIONS = ["android-instrumented (34) not approved: emulator froze during the rehearsal"]
# Exact files. Nothing under app/src/main, core, Gradle, resources, matrices or policy.
ALLOWED_PATHS = frozenset({
    ".github/workflows/home-assistant-native.yml",
    ".github/workflows/matter-android-sdk.yml",
    ".gitleaksignore",
    "app/src/androidTest/java/br/com/mundomagia/app/MainNavigationTest.kt",
    "app/src/androidTest/java/br/com/mundomagia/app/ParentPinSetupTest.kt",
    "app/src/androidTest/java/br/com/mundomagia/app/V3SReadOnlyMediaTest.kt",
    "scripts/ci_private_media_equivalence.py",
    "scripts/ci_v3u_equivalence.py",
    "scripts/private_media_artifacts.py",
    "scripts/private_media_receipt.py",
    "scripts/test_ci_v3u_equivalence.py",
    "scripts/test_verify_spell_evidence.py",
    "scripts/verify_spell_evidence.py",
})


def require(ok, message):
    if not ok:
        raise ValueError(message)


def git(*args):
    return subprocess.check_output(["git", *args], stderr=subprocess.PIPE)


def tree_of(ref):
    return git("rev-parse", ref + "^{tree}").decode("ascii").strip()


def is_ancestor(first, second):
    return subprocess.run(["git", "merge-base", "--is-ancestor", first, second],
                          capture_output=True).returncode == 0


def ensure_history(head):
    """Some CI jobs clone one commit only; fetch enough public history to compare."""
    shallow = git("rev-parse", "--is-shallow-repository").strip() == b"true"
    if shallow and not is_ancestor(SOURCE_HEAD, head):
        require(re.fullmatch("[0-9a-f]{40}", head), "Invalid candidate identity")
        git("fetch", "--no-tags", "--depth=50", "origin", head)


def entries(ref):
    result = {}
    for row in git("ls-tree", "-r", "-z", "--full-tree", ref).split(b"\0"):
        if row:
            meta, name = row.split(b"\t", 1)
            result[name.decode("utf-8")] = meta.decode("ascii")
    return result


def changed_paths(head, base, tree):
    require(all(isinstance(x, str) and re.fullmatch("[0-9a-f]{40}", x) for x in (head, base, tree)),
            "Invalid candidate identity")
    require(base == SOURCE_BASE, "Equivalence is limited to the certified base")
    ensure_history(head)
    require(tree_of(SOURCE_HEAD) == SOURCE_TREE and tree_of(head) == tree, "Source or target tree identity differs")
    require(is_ancestor(SOURCE_HEAD, head), "Certified head is not an ancestor of the candidate")
    before, after, changes = entries(SOURCE_HEAD), entries(head), []
    for path in sorted(set(before) | set(after)):
        old, new = before.get(path), after.get(path)
        if old == new:
            continue
        require(path in ALLOWED_PATHS, "Change outside the authorized list: " + path)
        require(new is not None and new.startswith("100644 blob "), "Deletion, mode or type change: " + path)
        changes.append({"path": path, "before": old, "after": new})
    require(changes, "No change to authorize")
    return changes


def source_policy(target):
    from private_media_receipt import canonical
    original = {**target, "head": SOURCE_HEAD, "base": SOURCE_BASE, "tree": SOURCE_TREE}
    require(hashlib.sha256(canonical(original)).hexdigest() == SOURCE_POLICY,
            "Certified policy or its non-identity scope changed")
    return original


def source_receipt(raw, pem, target):
    import private_media_receipt as media
    require(hashlib.sha256(raw).hexdigest() == SOURCE_RECEIPT, "Certified receipt digest differs")
    require(media.fingerprint(pem) == PRODUCER, "Unenrolled producer")
    return media.verify(raw, pem, SOURCE_HEAD, SOURCE_BASE, SOURCE_TREE, SOURCE_HEAD, source_policy(target))


def authorization(head, base, tree, target):
    from private_media_receipt import canonical
    source_policy(target)
    require((target["head"], target["base"], target["tree"]) == (head, base, tree), "Wrong target policy identity")
    return {"schema": 1, "repo": REPO, "producer": PRODUCER, "scope": SCOPE,
            "head": head, "base": base, "tree": tree, "checkout": head,
            "sourceHead": SOURCE_HEAD, "sourceBase": SOURCE_BASE, "sourceTree": SOURCE_TREE,
            "sourceReceiptSha256": SOURCE_RECEIPT, "sourcePolicySha256": SOURCE_POLICY,
            "targetPolicySha256": hashlib.sha256(canonical(target)).hexdigest(),
            "changedPaths": changed_paths(head, base, tree),
            "knownLimitations": LIMITATIONS, "new_material_pass": False}


def verify_equivalence(raw, pem, head, base, tree, checkout, target):
    import private_media_receipt as media
    require(target is not None and checkout == head, "Equivalence requires the enrolled target policy")
    outer = json.loads(raw)
    require(set(outer) == KEYS and raw == media.canonical(outer) + b"\n", "Invalid canonical equivalence envelope")
    result = source_receipt(media.canonical(outer["certified"]) + b"\n", pem, target)
    approved = media.verify_envelope(media.canonical(outer["authorization"]) + b"\n", pem)
    require(approved == authorization(head, base, tree, target),
            "Signed authorization differs from the exact Git inputs or policy")
    if os.getenv("GITHUB_ACTIONS") == "true" and os.getenv("GITHUB_EVENT_NAME") == "pull_request":
        event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
        require("ci:full" not in {x["name"] for x in event["pull_request"].get("labels", [])},
                "Explicit full campaign requires a fresh material receipt")
    return result


def marker(raw):
    # Only call after signature and target verification.
    if set(json.loads(raw)) != KEYS:
        return None
    return {"disposition": SCOPE, "head": SOURCE_HEAD, "receiptSha256": SOURCE_RECEIPT, "new_material_pass": False}


def main():
    import private_media_receipt as media
    from opencaster_receipt_scope import parse_policy
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("original-receipt", "original-policy", "public-key", "signing-key", "out-dir"):
        parser.add_argument("--" + name, type=Path, required=True)
    parser.add_argument("--head", required=True)
    parser.add_argument("--approve-head", required=True)
    args = parser.parse_args()
    require(os.getenv("GITHUB_ACTIONS") != "true", "Offline signing host only")
    require(args.approve_head == args.head, "Explicit approval of the exact head is required")
    require(args.signing_key.is_file() and args.signing_key.stat().st_mode & 0o077 == 0, "Signing key must be owner-only")
    pem = args.public_key.read_bytes()
    require(media.fingerprint(media.pub_from_private(args.signing_key)) == PRODUCER, "Wrong signing identity")
    tree = tree_of(args.head)
    target = {**parse_policy(args.original_policy.read_bytes()), "head": args.head, "base": SOURCE_BASE, "tree": tree}
    raw = args.original_receipt.read_bytes()
    source_receipt(raw, pem, target)
    payload = authorization(args.head, SOURCE_BASE, tree, target)
    signed = media.sign(payload, args.signing_key)
    envelope = media.canonical({"certified": json.loads(raw), "authorization": json.loads(signed)}) + b"\n"
    verify_equivalence(envelope, pem, args.head, SOURCE_BASE, tree, args.head, target)
    args.out_dir.mkdir(mode=0o700, parents=False, exist_ok=False)
    (args.out_dir / "policy.json").write_bytes(media.canonical(target) + b"\n")
    (args.out_dir / (args.head + "-" + SOURCE_BASE + ".json")).write_bytes(envelope)
    print("EQUIVALENCE_SIGNED " + str(len(payload["changedPaths"])) + " paths; NO NEW MATERIAL PASS")


if __name__ == "__main__":
    main()
