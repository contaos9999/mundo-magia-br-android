#!/usr/bin/env python3
"""Bind OpenCaster evidence to the existing receipt, without signing or publishing.

The policy is supplied by the trusted verifier/operator, never by the candidate.
Schema 1 remains historical only when no expanded-scope policy is requested.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re

MANIFEST_PIN = "8aee1a66f0f6a2db85c84e29cb84a2ec5590189f6618a4b06d6017a49bacf0f3"
METHOD = "br.com.mundomagia.app.OpenCasterMediaMaterialTest#importAuthenticatedPackOfflineAndInspectEveryRoutedMedia"
IDENTITY = ("head", "base", "tree")
HASHES = ("archive_sha256", "manifest_sha256", "prior_report_sha256", "decode_log_sha256")
COUNTS = ("entries", "manifest_files", "routed_media", "decoded_media", "min_video_samples", "min_audio_samples")
PROOF = {"archive_sha256", "entries", "routed_media", "metadata_inspected", "video_frame_samples",
         "audio_progress_samples", "import_elapsed_ms", "instrumentation_sha256", "metrics_sha256",
         "method", "api", "scope", "head", "base", "tree", "checkout", "debug", "test"}


def require(ok, message):
    if not ok:
        raise ValueError(message)


def canonical(value):
    return json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=True).encode("ascii")


def sha(raw):
    return hashlib.sha256(raw).hexdigest()


def hex_value(value, length):
    return isinstance(value, str) and re.fullmatch(f"[0-9a-f]{{{length}}}", value) is not None


def integer(value, minimum, maximum):
    return type(value) is int and minimum <= value <= maximum


def strict_json(raw):
    def unique(pairs):
        out = {}
        for key, value in pairs:
            require(key not in out, "Duplicate JSON field")
            out[key] = value
        return out
    return json.loads(raw, object_pairs_hook=unique)


def validate_policy(policy):
    require(isinstance(policy, dict) and set(policy) == {"schema", *IDENTITY, *HASHES, *COUNTS},
            "Invalid trusted OpenCaster policy fields")
    require(type(policy["schema"]) is int and policy["schema"] == 1 and
            all(hex_value(policy[k], 40) for k in IDENTITY) and all(hex_value(policy[k], 64) for k in HASHES) and
            policy["manifest_sha256"] == MANIFEST_PIN and all(integer(policy[k], 1, 4096) for k in COUNTS),
            "Invalid trusted OpenCaster policy")
    require(policy["routed_media"] <= policy["decoded_media"] <= policy["manifest_files"] < policy["entries"] and
            policy["min_video_samples"] + policy["min_audio_samples"] <= policy["routed_media"],
            "Inconsistent trusted OpenCaster coverage")
    return policy


def parse_policy(raw):
    require(isinstance(raw, (bytes, str)) and 0 < len(raw) <= 16384, "Missing trusted OpenCaster policy")
    return validate_policy(strict_json(raw))


def policy_from_env(required=False):
    raw = os.environ.get("MMB_OPENCASTER_RECEIPT_POLICY", "")
    if not raw and not required:
        return None
    return parse_policy(raw)


def validate_scope(receipt, policy):
    """Return the original schema-1 projection only after the requested scope is validated."""
    require(isinstance(receipt, dict) and type(receipt.get("schema")) is int, "Invalid receipt schema")
    if policy is None:
        require(receipt["schema"] == 1 and "opencaster" not in receipt, "Expanded receipt requires trusted policy")
        return receipt
    policy = validate_policy(policy)
    require(receipt["schema"] == 2, "Expanded OpenCaster scope cannot downgrade to schema 1")
    require(all(receipt.get(k) == policy[k] for k in IDENTITY) and receipt.get("checkout") == policy["head"],
            "OpenCaster policy belongs to another candidate")
    scope = receipt.get("opencaster")
    require(isinstance(scope, dict) and set(scope) == PROOF | {"policy_sha256", "manifest_sha256", "prior_report_sha256", "decode_log_sha256"},
            "Missing or unexpected OpenCaster evidence fields")
    require(scope["policy_sha256"] == sha(canonical(policy)) and
            all(scope[k] == policy[k] for k in HASHES) and
            all(scope[k] == receipt[k] for k in (*IDENTITY, "checkout")) and
            all(scope[k] == receipt["apks"][k] for k in ("debug", "test")), "OpenCaster evidence identity mismatch")
    require(type(scope["api"]) is int and scope["api"] == 35 and scope["method"] == METHOD and
            scope["scope"] == "supplemental_unsigned" and
            all(hex_value(scope[k], 64) for k in ("instrumentation_sha256", "metrics_sha256")),
            "Invalid OpenCaster Android method or evidence")
    require(all(type(scope[k]) is int for k in ("entries", "routed_media", "metadata_inspected", "video_frame_samples", "audio_progress_samples", "import_elapsed_ms")) and
            scope["entries"] == policy["entries"] and scope["routed_media"] == scope["metadata_inspected"] == policy["routed_media"] and
            scope["video_frame_samples"] >= policy["min_video_samples"] and scope["audio_progress_samples"] >= policy["min_audio_samples"] and
            scope["video_frame_samples"] + scope["audio_progress_samples"] <= policy["routed_media"] and
            0 <= scope["import_elapsed_ms"] <= 86400000, "OpenCaster material coverage is incomplete")
    return {**{k: v for k, v in receipt.items() if k != "opencaster"}, "schema": 1}


def bind_scope(payload, policy, proof, instrumentation, metrics, manifest, prior, decode_log_sha):
    """Reconcile independently retained original evidence; never infer a PASS from a summary alone."""
    from reconcile_opencaster_inventory import parse_manifest, reconcile_prior, route
    from run_opencaster_material import parse_proof
    policy = validate_policy(policy)
    require(isinstance(payload, dict) and payload.get("schema") == 1 and "producer" not in payload and
            "opencaster" not in payload, "Expected original unsigned producer result")
    require(isinstance(proof, dict) and set(proof) == PROOF, "Unexpected supplemental result")
    require(decode_log_sha == policy["decode_log_sha256"], "Original decode log hash differs")
    rows = parse_manifest(manifest, policy["manifest_sha256"])
    reconciled = reconcile_prior(prior, policy["prior_report_sha256"], policy["archive_sha256"], policy["manifest_sha256"], rows)
    routed = {member for member in rows if route(member)[0] not in {"non_media", "unrouted_media"}}
    require(len(rows) == policy["manifest_files"] and len(routed) == policy["routed_media"] and
            reconciled["decode_log_sha256"] == decode_log_sha and
            reconciled["reported_decode"].get("PASS", 0) == policy["decoded_media"], "Prior inventory coverage differs")
    report = strict_json(prior)
    require(all(row["decode"] == "PASS" for row in report["files"] if row["member"] in routed),
            "Routed file lacks prior decode proof")
    actual = parse_proof(instrumentation, metrics, policy["archive_sha256"], policy["routed_media"])
    actual.update({k: payload[k] for k in (*IDENTITY, "checkout")},
                  debug=payload["apks"]["debug"], test=payload["apks"]["test"])
    require(proof == actual, "Supplemental summary differs from original logs or candidate")
    scope = {**actual, "policy_sha256": sha(canonical(policy)),
             **{k: policy[k] for k in HASHES}}
    expanded = {**payload, "schema": 2, "opencaster": scope}
    validate_scope(expanded, policy)
    return expanded


def bounded(path, limit):
    with Path(path).open("rb") as source:
        raw = source.read(limit + 1)
    require(len(raw) <= limit, "Evidence input exceeds limit")
    return raw


def digest_file(path):
    with Path(path).open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def main():
    p = argparse.ArgumentParser(description=__doc__)
    for name in ("unsigned", "policy", "proof", "instrumentation", "metrics", "manifest", "prior-report", "decode-log", "out"):
        p.add_argument("--" + name, type=Path, required=True)
    a = p.parse_args()
    require(os.environ.get("GITHUB_ACTIONS") != "true", "Bind evidence only on the independently trusted host")
    payload = strict_json(bounded(a.unsigned, 1024 * 1024))
    proof = strict_json(bounded(a.proof, 1024 * 1024))
    result = bind_scope(payload, parse_policy(bounded(a.policy, 16384)), proof,
                        bounded(a.instrumentation, 8 * 1024 * 1024), bounded(a.metrics, 1024 * 1024).decode("utf-8"),
                        bounded(a.manifest, 1024 * 1024), bounded(a.prior_report, 8 * 1024 * 1024), digest_file(a.decode_log))
    with a.out.open("xb") as output:
        output.write(canonical(result) + b"\n")
    print("Expanded unsigned receipt prepared; independent review and signature still required.")


if __name__ == "__main__":
    main()
