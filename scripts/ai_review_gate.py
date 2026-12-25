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


def unexplained(entries, comments, deletions, acknowledged):
    """A verdict erased or edited while the recorder was not running must not go unnoticed."""
    recorded = {e["id"] for e in entries if e["action"] == "deleted"}
    ai.require(deletions <= len(recorded) + acknowledged, "A deleted comment is missing from the ledger")
    for comment in comments:
        if ai.from_reviewer(comment) and comment["created_at"] != comment["updated_at"]:
            ai.require(any(e["id"] == comment["id"] and e["action"] in ("previous", "edited") for e in entries),
                       "An edited reviewer comment is missing from the ledger")


def deleted_count(graphql):
    """Comment deletions by the owner account on the governance issue."""
    owner, name = ai.REPO.split("/")
    cursor, count = None, 0
    for _ in range(20):
        data = graphql("""query($o:String!,$n:String!,$c:String){repository(owner:$o,name:$n){issue(number:2){
          timelineItems(first:100,after:$c,itemTypes:[COMMENT_DELETED_EVENT]){pageInfo{hasNextPage endCursor}
          nodes{... on CommentDeletedEvent{deletedCommentAuthor{... on User{databaseId}}}}}}}}""",
                       {"o": owner, "n": name, "c": cursor})
        ai.require(not data.get("errors"), "Deletion history unavailable")
        items = data["data"]["repository"]["issue"]["timelineItems"]
        count += sum((n.get("deletedCommentAuthor") or {}).get("databaseId") in (ai.OWNER_ID, None)
                     for n in items["nodes"])
        if not items["pageInfo"]["hasNextPage"]:
            return count
        cursor = items["pageInfo"]["endCursor"]
    raise ValueError("Deletion history unavailable")


def protections(get, app_id):
    """Refuses to merge unless GitHub itself still enforces what the decision relies on."""
    def rules(branch):
        return get(f"repos/{ai.REPO}/rules/branches/{branch}")
    main_rules = {r["type"]: r.get("parameters") or {} for r in rules("main")}
    ai.require("update" in main_rules, "main is not restricted to the gate")
    checks = main_rules.get("required_status_checks") or {}
    ai.require(checks.get("strict_required_status_checks_policy") is True, "main does not require an up to date head")
    ai.require({"context": CHECK, "integration_id": app_id} in checks.get("required_status_checks", []),
               "The gate check is not pinned to the gate application")
    ai.require({"update", "deletion", "non_fast_forward"} <= {r["type"] for r in rules(ledger.BRANCH)},
               "The ledger branch is not protected")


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
    tier = evidence.classify(policy, delta)[0]
    manifest = evidence.ci_manifest(get, policy, pull)
    common = {"scope": "code", "repo": ai.REPO, "pr": str(number), "commit": commit, "tree": head_tree,
              "base": base, "candidate": "none", "candidate_tree": "none", "lock_sha256": "none",
              "evidence_sha256": evidence.digest(manifest),
              "policy_sha256": hashlib.sha256(policy_bytes).hexdigest(),
              "verifier_sha256": verifier or ai.verifier_digest()}
    roles = ("primary",) if tier == "ordinary" else ai.ROLES
    return [dict(common, role=role) for role in roles], tier, manifest


def evaluate(get, number, policy_bytes, entries, comments, owner_pem, anchor, now=None, verifier=None):
    """Raises unless this pull request may be integrated right now."""
    policy = json.loads(policy_bytes)
    ledger.verify_chain(entries, policy["ledger_anchor"])
    bindings, tier, _ = expected_bindings(get, number, policy_bytes, verifier)
    lifetime = min(policy["lifetime_seconds"], ai.LIFETIME)
    for binding in bindings:
        found = [c["id"] for c in comments if ai.from_reviewer(c)
                 and (ai.parse(c.get("body")) or (None,))[0] == binding]
        ai.require(found, f"No {binding['role']} verdict")
        ai.require(any(e["id"] == max(found) and e["action"] == "created" for e in entries),
                   "Verdict was never recorded in the ledger")
        ai.verify(comments, max(found), binding, now, history=entries, lifetime=lifetime)
    first = bindings[0]
    if tier == "governance":
        ai.verify_signoff(comments, ai.REPO, first["commit"], first["tree"], first["base"],
                          "governance", owner_pem, anchor)
    return first


def integrate(get, write, graphql, number, policy_bytes, owner_pem, anchor, app_id, now=None, verifier=None):
    """Evaluate twice, publish, evaluate a last time, then merge guarded by the head sha.

    Base is guarded by GitHub itself: a ruleset without bypass requires an up to date branch.
    """
    policy = json.loads(policy_bytes)
    ai.require(policy["active"] is True, "Governance is not active")
    protections(get, app_id)

    def history():
        live = ai.fetch_comments(ai.REPO, get)
        entries = ledger.store(get, write, [ledger.record(c, "created") for c in live
                                            if ledger.relevant(c) and c["created_at"] == c["updated_at"]])
        unexplained(entries, live, deleted_count(graphql), policy["acknowledged_deletions"])
        return entries, live

    def once():
        entries, live = history()
        return evaluate(get, number, policy_bytes, entries, live, owner_pem, anchor, now, verifier)

    first = once()
    ai.require(once() == first, "State changed during integration")

    def publish(conclusion, summary):
        write(f"repos/{ai.REPO}/check-runs", method="POST", payload={
            "name": CHECK, "head_sha": first["commit"], "status": "completed", "conclusion": conclusion,
            "output": {"title": CHECK, "summary": summary}})

    try:
        publish("success", "AI technical review; not a human approval")
        ai.require(once() == first, "State changed during integration")
        return write(f"repos/{ai.REPO}/pulls/{number}/merge", method="PUT",
                     payload={"sha": first["commit"], "merge_method": "merge"})
    except Exception:
        publish("failure", "Integration refused")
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
        bindings, tier, manifest = expected_bindings(ai.api, args.pr, policy_bytes)
        print(json.dumps({"tier": tier, "evidence": manifest}, indent=2, sort_keys=True))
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
            graphql = lambda query, variables: ai.api("graphql", method="POST",
                                                      payload={"query": query, "variables": variables})
            result = integrate(get, write, graphql, args.pr, policy_bytes,
                               os.environ.get("MMB_PRIVATE_MEDIA_PRODUCER_PEM", "").encode(),
                               os.environ["MMB_OWNER_KEY_SHA256"], int(app_id))
            print("MMBR_INTEGRATED", result.get("sha"))
    finally:
        ai.api("installation/token", token, "DELETE")


if __name__ == "__main__":
    main()
