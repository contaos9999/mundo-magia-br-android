#!/usr/bin/env python3
"""Create and authenticate a public, media-free receipt for an exact MMBR checkout."""
import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import urllib.request
import xml.etree.ElementTree as ET
import sys
import zipfile

# Python -I omits the script directory. Load the adjacent module from the
# independently pinned verifier checkout, never from the current worktree.
sys.path.insert(0, str(Path(__file__).resolve().parent))
from opencaster_receipt_scope import validate_scope, parse_policy, policy_from_env

REPO = "contaos9999/mundo-magia-br-android"
ARCHIVES = {
    "narration": "216eb951bb6d94aaf300836eeda9f5a47de82992b9a714d4c3776dba0a28372b",
    "spells": "826d0e9a739fbd41f42b28ffa0698001e1d6b93c63b750737e1ed5b7dfd9829b",
}
APIS = (31, 33, 34, 35)
APP = "br.com.mundomagia.app."
NARRATION = {APP + "PackagedNarrationTest": {
    "everyCanonicalClipIsPackagedAndPlaybackIsRevocable",
    "versionedSpellAndGuidePromptsPlayActualPackagedAudioAndRejectIncompatibleDelivery",
}}
SPELLS = {APP + "PrivateSpellAudioMaterialTest": {
    "all62ApprovedRecordingsFollowValidatedLocalGestureExactlyOnceOffline",
}}
JOURNEY = {APP + "PackagedGestureJourneyTest": {"packagedAndIndependentPlaybackCannotAdvanceOrReviveQuizWithoutGesture"}}
STAGES = {f"android-{api}": (api, NARRATION | JOURNEY) for api in APIS} | {
    "spells": (35, SPELLS), "matter": (35, NARRATION),
}
# Expanded material stage: the exact production-SDK test methods, in addition
# to the two historical packaged narration methods. Keep schema 1 readable.
MATTER_FUNCTIONAL = {
    APP + "EmbeddedMatterSdkTest": {
        "nativeMatterConsumesOriginalContextAndRejectsUnavailableBeforeFabric",
        "nativeControllerLibraryLoadsInsideMundoMagia",
        "opensAndroidFabricOnlyWhenAuthorized",
        "bleProvisioningDeniesBeforeNativeSubmission",
        "nativeSceneRouteRequiresGrantAndNeverFallsBack",
        "trustStoreWithoutExplicitRevocationEvidenceDeniesByDefault",
        "discoveryRequiresAuthorizationEvenWhenFabricAlreadyExists",
        "fabricCredentialsAreEncryptedPersistentAndBoundToTheRecord",
        "pendingPairIsEncryptedDurableAndRequiresExactConfirmation",
    },
    APP + "NativeMatterLightTest": {
        "descriptorAllowsOnlyRecognizedLightingEndpoints",
        "levelPayloadUsesExactProtocolFields",
    },
    APP + "MatterProductionTrustTest": {
        "directPointRequiresExactIssuerAndCompleteHttpsScope",
        "publicNetworkPolicyRejectsLocalAndReservedIpv4",
        "authenticatedCrlHighWaterPersistsAndRejectsConflictingNumber",
    },
}
APK_NAMES = {"debug", "test", "release", "matter-debug", "matter-test"}
PIN_CHECKOUT = "b9cec26ba6c3db120a12f5cf81daa793faae616a"
PIN_SUMS = "b3eed10d97f43dff75d7bbed3970e0d4a828b9443f987478329c1e7e1785dbbe"
INPUT_NAMES = {"inventory", "pin", "matter-sdk"}
MAX_BYTES = 1024 * 1024
INVENTORY_SHA = "1fce582585f2a5a22005edc1fb0d63268d0bc650ac31c9d460a7b5d83d9322a1"
MATTER_SDK_SUMS = "7dacbd6b65705a56e1dbef977cc70e0c7179a7afceb8960db6c58e7346757c49"
ROUTINE_MEDIA_METHODS = {(cls, method) for cls, names in JOURNEY.items() for method in names}
# Media enrolled after independent review for one exact (head, base, tree). Every other
# identity, including historical receipts, keeps ARCHIVES and INVENTORY_SHA above.
ENROLLED = {
    ("c026d5352cde35d6463f345bf8329a585077edb3", "283551d99bb409675b5c24bc47a6bb3d7792074b",
     "fb721d8fa8edebf904136c6c23da6cf26a56a98f"): {
        "narration": "6713dcbf646fcfff83f032b60312135e446bae7eecbf0ce5122e3a5635f577f6",
        "inventory": "5d11ef7f5555ebdb84ad5106b4af0f3b815bc273f3a36e8f1f7c1d5bd8db8447",
        # The application must carry every resource of the preserved build.
        "preserved_apk": "6f0487735d0cedd51699f4bf85067dda4c3e7c11ccfa306a64dec71fc78647f5",
        "resources": "8d181626798a27c2dc6155bc9e2626287766e906d5d6a57e9879162cfb87d51f",
        "entries": 971,
    },
}
RESOURCE_APKS = ("debug", "release", "matter-debug")
EMBLEM = re.compile(r"res/drawable/mmbr_house_(gryffindor|hufflepuff|ravenclaw|slytherin)\.xml")


def media_pins(head, base, tree):
    """The media archives and inventory approved for this exact identity."""
    entry = ENROLLED.get((head, base, tree))
    if entry is None:
        return ARCHIVES, INVENTORY_SHA
    return {**ARCHIVES, "narration": entry["narration"]}, entry["inventory"]


def require(ok, message):
    if not ok:
        raise ValueError(message)


def hex_value(value, length):
    return isinstance(value, str) and re.fullmatch(f"[0-9a-f]{{{length}}}", value) is not None


def digest(path):
    with Path(path).open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def canonical(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=True).encode("ascii")


def methods(expected):
    return {f"{name}#{method}" for name, names in expected.items() for method in names}


def stage_methods(stage, expanded_matter=False):
    api, expected = STAGES[stage]
    if stage == "matter" and expanded_matter:
        expected = expected | MATTER_FUNCTIONAL
    return api, expected


def junit(stage, folder, expanded_matter=False):
    api, expected = stage_methods(stage, expanded_matter)
    files = sorted(Path(folder).rglob("*.xml"))
    require(0 < len(files) <= 64, "Unexpected XML count")
    reports = []
    for path in files:
        raw = path.read_bytes()
        require(0 < len(raw) <= MAX_BYTES and b"<!" not in raw, "Unexpected XML content")
        root = ET.fromstring(raw)
        suites = list(root.iter("testsuite"))
        require(suites and all(int(suite.get(key, "0")) == 0 for suite in suites
                for key in ("failures", "errors", "skipped")), "JUnit suite did not pass")
        tests = []
        for test in root.iter("testcase"):
            require(not any(child.tag in {"failure", "error", "skipped"} for child in test), "Test did not pass")
            tests.append(test.get("classname", "") + "#" + test.get("name", ""))
        require(tests and set(tests) <= methods(expected), "Unexpected XML methods")
        reports.append({"xml": hashlib.sha256(raw).hexdigest(), "methods": sorted(tests)})
    verify_stage(stage, {"api": api, "reports": reports}, expanded_matter)
    return reports


def verify_stage(stage, report, expanded_matter=False):
    api, expected = stage_methods(stage, expanded_matter)
    if stage == "spells":
        require(set(report) == {"api", "methods", "instrumentation", "metrics"} and report["api"] == api and
                report["methods"] == sorted(methods(expected)) and
                all(hex_value(report[k], 64) for k in ("instrumentation", "metrics")), "Missing 62-sound evidence")
        return
    require(set(report) == {"api", "reports"} and type(report["api"]) is int and report["api"] == api,
            "Wrong Android API")
    reports = report["reports"]
    require(isinstance(reports, list) and 0 < len(reports) <= 64, "Missing XML results")
    seen, xmls = set(), set()
    for row in reports:
        require(set(row) == {"xml", "methods"} and hex_value(row["xml"], 64) and row["xml"] not in xmls,
                "Invalid or duplicate XML digest")
        xmls.add(row["xml"])
        for method in row["methods"]:
            require(method in methods(expected) and method not in seen, "Unexpected or duplicate method")
            seen.add(method)
    require(seen == methods(expected), "Missing required methods")


def validate(receipt, head, base, tree, checkout, opencaster_policy=None, *, unsigned_expansion=False):
    # The producer may preflight its unsigned intermediate before independent
    # OpenCaster binding. Signed verification never passes unsigned_expansion.
    require(not unsigned_expansion or (opencaster_policy is None and receipt.get("schema") == 1 and
            receipt.get("producer") == "0" * 64), "Invalid unsigned expansion preflight")
    expanded_matter = opencaster_policy is not None or unsigned_expansion
    receipt = validate_scope(receipt, opencaster_policy)
    enrolled = ENROLLED.get((head, base, tree))
    require(set(receipt) == {"schema", "repo", "head", "base", "tree", "checkout", "producer",
        "archives", "inputs", "apks", "stages", "build", "pinCheckout"} | ({"resources"} if enrolled else set()),
        "Unexpected receipt fields")
    require(receipt["schema"] == 1 and receipt["repo"] == REPO, "Wrong receipt schema or repository")
    require(all(hex_value(x, 40) for x in (head, base, tree, checkout)), "Invalid Git identity")
    require((receipt["head"], receipt["base"], receipt["tree"], receipt["checkout"]) == (head, base, tree, checkout),
            "Receipt belongs to another checkout")
    archives, inventory = media_pins(head, base, tree)
    require(hex_value(receipt["producer"], 64) and receipt["archives"] == archives, "Unapproved producer or media")
    for key, names in (("inputs", INPUT_NAMES), ("apks", APK_NAMES)):
        require(set(receipt[key]) == names and all(hex_value(d, 64) for d in receipt[key].values()), "Missing or invalid hashes")
    require(receipt["inputs"] == {"inventory": inventory, "pin": PIN_SUMS, "matter-sdk": MATTER_SDK_SUMS},
            "Unapproved build inputs")
    if enrolled:
        require(receipt["apks"]["debug"] == enrolled["preserved_apk"], "Debug APK is not the preserved build")
        require(receipt["resources"] == {"manifest": enrolled["resources"], "apks": {
            name: {"apk": receipt["apks"][name], "entries": enrolled["entries"]} for name in RESOURCE_APKS}},
            "Incomplete or unbound application resources")
    require(receipt["pinCheckout"] in (PIN_CHECKOUT, checkout), "Wrong PIN producer checkout")
    require(set(receipt["stages"]) == set(STAGES), "Missing or extra execution stages")
    for stage, report in receipt["stages"].items():
        verify_stage(stage, report, expanded_matter)
    require(receipt["build"] == {"lintDebug": True, "narrationClips": 275, "spellSounds": 62,
        "matterAbis": ["arm64-v8a", "x86_64"], "releasePolicy": True}, "Packaging checks not passed")


def verify_resources(manifest_path, apk_directory, payload):
    """Reopen the retained APKs before signing; the producer's statement is not enough."""
    enrolled = ENROLLED[(payload["head"], payload["base"], payload["tree"])]
    raw = Path(manifest_path).read_bytes()
    require(hashlib.sha256(raw).hexdigest() == enrolled["resources"], "Unapproved resource manifest")
    manifest = json.loads(raw)
    rows = manifest["entries"]
    require(manifest["source_apk_sha256"] == enrolled["preserved_apk"] and len(rows) == enrolled["entries"],
            "Resource manifest belongs to another build")
    listed = {row["path"] for row in rows}
    require(len(listed) == len(rows), "Duplicate resource in manifest")
    for name in RESOURCE_APKS:
        path = Path(apk_directory) / (name + ".apk")
        with path.open("rb") as source:
            require(hashlib.file_digest(source, "sha256").hexdigest() == payload["apks"][name],
                    "APK differs from the receipt: " + name)
        with zipfile.ZipFile(path) as archive:
            names = [info.filename for info in archive.infolist()]
            require(len(names) == len(set(names)), "Duplicate APK entry: " + name)
            entries = {info.filename: info for info in archive.infolist()}
            drawables = {hashlib.sha256(archive.read(n)).hexdigest() for n in names if n.startswith("res/")}
            for row in rows:
                if EMBLEM.fullmatch(row["path"]):
                    require(row["sha256"] in drawables, "Missing resource in " + name + ": " + row["path"])
                    continue
                info = entries.get(row["path"])
                require(info is not None, "Missing resource in " + name + ": " + row["path"])
                require(hashlib.sha256(archive.read(info)).hexdigest() == row["sha256"] and
                        (not row["stored"] or info.compress_type == zipfile.ZIP_STORED),
                        "Replaced resource in " + name + ": " + row["path"])
            require(not [n for n in names if n.startswith("assets/") and not n.startswith("assets/dexopt/")
                         and not n.endswith("/") and n not in listed], "Unlisted asset in " + name)
            require(set(manifest["native_libraries"]) <= set(names), "Missing native library in " + name)


def pub_from_private(key):
    return subprocess.check_output(["openssl", "pkey", "-in", key, "-pubout"])


def fingerprint(pem):
    require(len(pem) <= 512 and pem.startswith(b"-----BEGIN PUBLIC KEY-----"), "Invalid producer key")
    der = subprocess.run(["openssl", "pkey", "-pubin", "-outform", "DER"], input=pem, check=True, capture_output=True).stdout
    require(der.startswith(bytes.fromhex("302a300506032b6570032100")) and len(der) == 44, "Expected an Ed25519 producer")
    return hashlib.sha256(der).hexdigest()


def sign(payload, key):
    with tempfile.TemporaryDirectory() as tmp:
        data = Path(tmp) / "payload"
        data.write_bytes(canonical(payload))
        sig = subprocess.check_output(["openssl", "pkeyutl", "-sign", "-rawin", "-inkey", key, "-in", data])
    return canonical({"receipt": payload, "signature": base64.b64encode(sig).decode("ascii")}) + b"\n"


def verify_envelope(raw, pem):
    require(len(raw) <= MAX_BYTES, "Oversized receipt")
    envelope = json.loads(raw)
    require(set(envelope) == {"receipt", "signature"} and raw == canonical(envelope) + b"\n", "Invalid canonical receipt")
    receipt = envelope["receipt"]
    require(receipt.get("producer") == fingerprint(pem), "Unauthorized producer")
    sig = base64.b64decode(envelope["signature"], validate=True)
    require(len(sig) == 64, "Invalid signature size")
    with tempfile.TemporaryDirectory() as tmp:
        files = {name: Path(tmp) / name for name in ("key", "data", "signature")}
        for name, value in (("key", pem), ("data", canonical(receipt)), ("signature", sig)):
            files[name].write_bytes(value)
        result = subprocess.run(["openssl", "pkeyutl", "-verify", "-pubin", "-rawin", "-inkey", files["key"],
            "-in", files["data"], "-sigfile", files["signature"]], capture_output=True)
        require(result.returncode == 0, "Invalid receipt signature")
    return receipt


def verify(raw, pem, head, base, tree, checkout, opencaster_policy=None):
    require(len(raw) <= MAX_BYTES, "Oversized receipt")
    if set(json.loads(raw)) == {"certified", "authorization"}:
        require((head, base, tree) not in ENROLLED, "Enrolled identity requires its own material receipt")
        from ci_v3u_equivalence import verify_equivalence
        return verify_equivalence(raw, pem, head, base, tree, checkout, opencaster_policy)
    if set(json.loads(raw)) == {"historical", "authorization"}:
        require((head, base, tree) not in ENROLLED, "Enrolled identity requires its own material receipt")
        from ci_private_media_equivalence import verify_historical
        return verify_historical(raw, pem, head, base, tree, checkout, opencaster_policy)
    receipt = verify_envelope(raw, pem)
    validate(receipt, head, base, tree, checkout, opencaster_policy)
    return receipt


def signed_routine_observations(raw, pem, head, base, tree, api):
    receipt = verify(raw, pem, head, base, tree, head, policy_from_env())
    require(api in APIS, "Unsupported routine Android API")
    from ci_private_media_equivalence import historical_marker
    marker = historical_marker(raw)
    return {tuple(method.split("#", 1)): {"result": "PASS", "xml": "private-media-receipt.json",
                                          "sha256": row["xml"], **({"historicalSource":marker} if marker else {})}
            for row in receipt["stages"][f"android-{api}"]["reports"]
            for method in row["methods"] if tuple(method.split("#", 1)) in ROUTINE_MEDIA_METHODS}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path)
    parser.add_argument("--receipt", type=Path)
    parser.add_argument("--public-key", type=Path)
    parser.add_argument("--head")
    parser.add_argument("--base")
    parser.add_argument("--tree")
    parser.add_argument("--checkout")
    parser.add_argument("--unsigned", type=Path)
    parser.add_argument("--signing-key", type=Path)
    parser.add_argument("--opencaster-policy", type=Path, help="Trusted candidate-specific expanded-scope policy")
    for name in ("evidence-dir", "manifest", "prior-report", "decode-log"):
        parser.add_argument("--" + name, type=Path, help="Original private evidence for independent signing")
    parser.add_argument("--resource-manifest", type=Path, help="Reviewed manifest of an enrolled identity")
    args = parser.parse_args()
    policy = None
    if args.opencaster_policy:
        with args.opencaster_policy.open("rb") as source:
            policy = parse_policy(source.read(16385))
    if args.unsigned or args.signing_key:
        require(all((args.unsigned, args.signing_key, args.out, args.head, args.base, args.tree, args.checkout)),
                "Signing requires explicit candidate identity and protected inputs")
        require(policy is not None, "Production signing requires trusted expanded-scope policy")
        require(all((args.evidence_dir, args.manifest, args.prior_report, args.decode_log)),
                "Production signing requires original private artifacts")
        require(args.signing_key.stat().st_mode & 0o077 == 0, "Signing key must be owner-only")
        with args.unsigned.open("rb") as source:
            raw = source.read(MAX_BYTES + 1)
        require(len(raw) <= MAX_BYTES, "Oversized result")
        result = json.loads(raw)
        require(raw == canonical(result) + b"\n" and "producer" not in result, "Invalid producer result")
        payload = {**result, "producer": fingerprint(pub_from_private(args.signing_key))}
        validate(payload, args.head, args.base, args.tree, args.checkout, policy)
        from private_media_artifacts import verify_artifacts
        verify_artifacts(result, policy, args.evidence_dir, args.manifest, args.prior_report, args.decode_log)
        if (args.head, args.base, args.tree) in ENROLLED:
            require(args.resource_manifest is not None, "Enrolled identity requires the resource manifest")
            verify_resources(args.resource_manifest, args.evidence_dir / "apks", result)
        signed = sign(payload, args.signing_key)
        verify(signed, pub_from_private(args.signing_key), args.head, args.base, args.tree, args.checkout, policy)
        with args.out.open("xb") as output:
            output.write(signed)
        return
    if args.receipt or args.public_key or args.head or args.base or args.tree or args.checkout:
        require(all((args.receipt, args.public_key, args.head, args.base, args.tree, args.checkout)), "All offline verification inputs required")
        with args.receipt.open("rb") as source:
            verify(source.read(MAX_BYTES + 1), args.public_key.read_bytes(), args.head, args.base, args.tree, args.checkout, policy)
        print("Signed receipt verified offline.")
        return
    require(args.out is not None, "Missing output path")
    head, base = os.environ["MMB_PR_HEAD"], os.environ["MMB_PR_BASE"]
    require(os.environ["GITHUB_REPOSITORY"] == REPO and git("rev-parse", "HEAD") == os.environ["GITHUB_SHA"], "Wrong Actions checkout")
    require(hex_value(head, 40) and hex_value(base, 40), "Invalid commit identity")
    pem = os.environ.get("MMB_PRIVATE_MEDIA_PRODUCER_PEM", "").encode("ascii")
    fingerprint(pem)
    url = f"https://raw.githubusercontent.com/{REPO}/refs/heads/staging/mmbr-media-receipts/{head}-{base}.json"
    with urllib.request.urlopen(url, timeout=15) as source:
        raw = source.read(MAX_BYTES + 1)
    # The local producer can build the exact PR head before the consolidated push.
    # GitHub's synthetic merge commit may have a different SHA, but the same tree is mandatory.
    official_tree = git("rev-parse", "HEAD^{tree}")
    actual_head_tree = git("rev-parse", head + "^{tree}")
    require(actual_head_tree == official_tree, "Official merge tree differs from the tested PR head")
    verify(raw, pem, head, base, official_tree, head, policy_from_env(required=True))
    args.out.write_bytes(raw)
    from ci_private_media_equivalence import historical_marker
    if historical_marker(raw):
        print("Verified independently signed historical applicability; NO NEW MATERIAL PASS.")
    else:
        print("Verified signed build, narration, spell, Matter and supplemental OpenCaster receipts for the exact checkout tree.")


if __name__ == "__main__":
    main()
