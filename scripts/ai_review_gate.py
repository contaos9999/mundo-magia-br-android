#!/usr/bin/env python3
"""The only admission path into main: records verdicts, revalidates everything, then merges.

Runs from the default branch only and never executes pull request content. A published
check is a signal; the decision is taken again here at the moment of integration.
Without the application key, or while the policy says inactive, nothing is written.
"""
import argparse
import base64
import hashlib
import json
import os
import subprocess
import tempfile
import time
from pathlib import Path

import sys
sys.path.insert(0, str(Path(__file__).resolve().parent))
import governance_evidence as evidence
import verdict_ledger as ledger
import verify_ai_review as ai

CHECK = "mmbr/ai-review"
POLICY = ".github/mmbr-governance-policy.json"


def open_pull(get, number):
    pull = get(f"repos/{ai.REPO}/pulls/{number}")
    ai.require(pull["state"] == "open" and not pull["draft"], "Pull request is not open and ready")
    ai.require(pull["base"]["ref"] == "main", "Base is not main")
    ai.require((pull["head"].get("repo") or {}).get("full_name") == ai.REPO, "Head from another repository")
    return pull


def expected_bindings(get, number, policy_bytes, verifier=None):
    """Recomputes the exact object under review from GitHub and the trusted checkout."""
    policy = json.loads(policy_bytes)
    pull = open_pull(get, number)
    commit = pull["head"]["sha"]
    base = get(f"repos/{ai.REPO}/git/ref/heads/main")["object"]["sha"]
    compare = get(f"repos/{ai.REPO}/compare/{base}...{commit}")
    ai.require(compare["behind_by"] == 0 and compare["ahead_by"] > 0, "Head is not up to date with main")
    head_tree = get(f"repos/{ai.REPO}/git/commits/{commit}")["tree"]["sha"]
    delta = evidence.changed(evidence.tree(get, base), evidence.tree(get, commit))
    critical = evidence.critical_paths(policy, delta)
    manifest = evidence.ci_manifest(get, policy, commit)
    common = {"scope": "code", "repo": ai.REPO, "pr": str(number), "commit": commit, "tree": head_tree,
              "base": base, "candidate": "none", "candidate_tree": "none", "lock_sha256": "none",
              "evidence_sha256": evidence.digest(manifest),
              "policy_sha256": hashlib.sha256(policy_bytes).hexdigest(),
              "verifier_sha256": verifier or ai.verifier_digest()}
    roles = ai.ROLES if critical else ("primary",)
    return [dict(common, role=role) for role in roles], critical, manifest


def evaluate(get, number, policy_bytes, entries, comments, owner_pem, anchor, now=None, verifier=None):
    """Raises unless this pull request may be integrated right now."""
    policy = json.loads(policy_bytes)
    ledger.verify_chain(entries)
    bindings, critical, _ = expected_bindings(get, number, policy_bytes, verifier)
    lifetime = min(policy["lifetime_seconds"], ai.LIFETIME)
    for binding in bindings:
        found = [c["id"] for c in comments if ai.from_reviewer(c)
                 and (ai.parse(c.get("body")) or (None,))[0] == binding]
        ai.require(found, f"No {binding['role']} verdict")
        ai.require(any(e["id"] == max(found) and e["action"] == "created" for e in entries),
                   "Verdict was never recorded in the ledger")
        ai.verify(comments, max(found), binding, now, history=entries, lifetime=lifetime)
    first = bindings[0]
    if critical:
        ai.verify_signoff(comments, ai.REPO, first["commit"], first["tree"], first["base"],
                          "governance", owner_pem, anchor)
    return first


def integrate(get, write, number, policy_bytes, owner_pem, anchor, now=None, verifier=None):
    """Evaluate, evaluate again with fresh state, then merge guarded by the head sha.

    Base is guarded by GitHub itself: the main ruleset requires an up to date branch.
    """
    ai.require(json.loads(policy_bytes)["active"] is True, "Governance is not active")

    def once():
        live = ai.fetch_comments(ai.REPO, get)
        entries = ledger.store(get, write, [ledger.record(c, "created") for c in live
                                            if ledger.relevant(c) and c["created_at"] == c["updated_at"]])
        return evaluate(get, number, policy_bytes, entries, live, owner_pem, anchor, now, verifier)

    first = once()
    write(f"repos/{ai.REPO}/check-runs", method="POST", payload={
        "name": CHECK, "head_sha": first["commit"], "status": "completed", "conclusion": "success",
        "output": {"title": CHECK, "summary": "AI technical review; not a human approval"}})
    try:
        ai.require(once() == first, "State changed during integration")
        return write(f"repos/{ai.REPO}/pulls/{number}/merge", method="PUT",
                     payload={"sha": first["commit"], "merge_method": "merge"})
    except Exception:
        write(f"repos/{ai.REPO}/check-runs", method="POST", payload={
            "name": CHECK, "head_sha": first["commit"], "status": "completed", "conclusion": "failure",
            "output": {"title": CHECK, "summary": "Integration refused"}})
        raise


def app_token(app_id, key_pem, api=ai.api):
    encode = lambda raw: base64.urlsafe_b64encode(raw).rstrip(b"=").decode()
    now = int(time.time())
    unsigned = ".".join(encode(json.dumps(part).encode()) for part in
                        ({"alg": "RS256", "typ": "JWT"}, {"iat": now - 30, "exp": now + 300, "iss": app_id}))
    with tempfile.TemporaryDirectory() as folder:
        key = Path(folder) / "key"
        key.touch(mode=0o600)
        key.write_text(key_pem)
        signature = subprocess.run(["openssl", "dgst", "-sha256", "-sign", str(key)], input=unsigned.encode(),
                                   capture_output=True, check=True).stdout
    jwt = unsigned + "." + encode(signature)
    installation = api(f"repos/{ai.REPO}/installation", jwt)["id"]
    return api(f"app/installations/{installation}/access_tokens", jwt, "POST", {
        "repositories": [ai.REPO.split("/")[1]],
        "permissions": {"checks": "write", "contents": "write", "pull_requests": "write",
                        "workflows": "write", "actions": "read", "issues": "read"}})["token"]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("record", "show", "integrate"))
    parser.add_argument("--pr", type=int)
    args = parser.parse_args()
    policy_bytes = (Path(__file__).resolve().parents[1] / POLICY).read_bytes()
    if args.mode == "show":
        bindings, critical, manifest = expected_bindings(ai.api, args.pr, policy_bytes)
        print(json.dumps({"critical": critical, "evidence": manifest}, indent=2, sort_keys=True))
        for binding in bindings:
            print("\n" + ai.header(binding))
        return
    app_id, key = os.environ.get("MMB_GATE_APP_ID"), os.environ.get("MMB_GATE_APP_KEY")
    if not (app_id and key):
        print("MMBR_AI_GATE_SHADOW_MODE: nothing written")
        return
    token = app_token(app_id, key)
    print("::add-mask::" + token)
    get = lambda path: ai.api(path)
    write = lambda path, method, payload: ai.api(path, token, method, payload)
    try:
        if args.mode == "record":
            event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
            records = ledger.event_records(event) if "comment" in event else []
            records += [ledger.record(c, "created") for c in ai.fetch_comments()
                        if ledger.relevant(c) and c["created_at"] == c["updated_at"]]
            print("MMBR_LEDGER_ENTRIES", len(ledger.store(get, write, records)))
        else:
            result = integrate(get, write, args.pr, policy_bytes,
                               os.environ.get("MMB_PRIVATE_MEDIA_PRODUCER_PEM", "").encode(),
                               os.environ["MMB_OWNER_KEY_SHA256"])
            print("MMBR_INTEGRATED", result.get("sha"))
    finally:
        ai.api("installation/token", token, "DELETE")


if __name__ == "__main__":
    main()
