#!/usr/bin/env python3
"""Hash chained record of every governance comment version, kept on a protected branch.

It is append only for the implementer, not immutable: a repository administrator can
rewrite the branch. An owner signed anchor of the head makes that detectable.
"""
import base64
import hashlib
import json
import urllib.error

from verify_ai_review import OWNER_ID, REPO, require

BRANCH = "governance/ledger"
PATH = "ledger.jsonl"
FIELDS = ("action", "id", "body", "user", "performed_via_github_app", "issue_url", "created_at", "updated_at")


def digest(record):
    return hashlib.sha256(json.dumps(record, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


def relevant(comment):
    """Every owner account comment, so any later edit or deletion can be explained. Outsiders cannot."""
    return (comment.get("user") or {}).get("id") == OWNER_ID


def record(comment, action):
    slim = {name: comment.get(name) for name in FIELDS}
    slim["action"] = action
    for name in ("user", "performed_via_github_app"):
        slim[name] = {"id": slim[name]["id"]} if slim[name] else None
    return slim


def genesis(baseline):
    """The one fixed first entry, so its hash is known before the ledger branch exists."""
    entry = {"action": "genesis", "id": 0, "body": None, "user": None, "performed_via_github_app": None,
             "issue_url": None, "created_at": baseline, "updated_at": baseline, "seq": 0, "prev": "0" * 64}
    entry["hash"] = digest(entry)
    return entry


def verify_chain(entries, anchor=None):
    previous = "0" * 64
    for number, entry in enumerate(entries):
        require(entry.get("seq") == number, "Ledger sequence broken")
        require(entry.get("prev") == previous, "Ledger chain broken")
        body = {k: v for k, v in entry.items() if k != "hash"}
        require(entry.get("hash") == digest(body), "Ledger entry altered")
        previous = entry["hash"]
    require(anchor is None or any(e["hash"] == anchor for e in entries), "Ledger lost an anchored entry")
    return previous


def key(item):
    return item["id"], item["action"] == "deleted", item.get("body"), item.get("updated_at")


def append(entries, records):
    """Idempotent: replayed or reordered events add nothing."""
    entries = list(entries)
    head = verify_chain(entries)
    seen = {key(e) for e in entries}
    for item in records:
        if key(item) in seen:
            continue
        entry = dict(item, seq=len(entries), prev=head)
        entry["hash"] = head = digest(entry)
        entries.append(entry)
        seen.add(key(item))
    return entries


def event_records(event):
    """Versions carried by an issue_comment event, including text that no longer exists."""
    comment, action = event["comment"], event["action"]
    records = []
    old = ((event.get("changes") or {}).get("body") or {}).get("from")
    if old is not None:
        records.append(record(dict(comment, body=old), "previous"))
    records.append(record(comment, action))
    return records if any(relevant(r) for r in records) else []


def load(get, anchor=None, ref=BRANCH):
    """(entries, blob sha). A missing ledger is an error, never an empty history."""
    try:
        data = get(f"repos/{REPO}/contents/{PATH}?ref={ref}")
    except urllib.error.HTTPError as error:
        raise ValueError(f"Ledger unavailable: HTTP {error.code}") from error
    if data.get("encoding") == "none":
        data = dict(get(f"repos/{REPO}/git/blobs/{data['sha']}"), sha=data["sha"])
    require(data.get("encoding") == "base64", "Ledger unreadable")
    text = base64.b64decode(data["content"]).decode("utf-8")
    entries = [json.loads(line) for line in text.splitlines() if line]
    verify_chain(entries, anchor)
    return entries, data["sha"]


def store(get, write, records, attempts=6):
    """Compare and swap on the blob sha, so concurrent events cannot drop each other."""
    for _ in range(attempts):
        entries, sha = load(get)
        updated = append(entries, records)
        if len(updated) == len(entries):
            return entries
        text = "".join(json.dumps(e, sort_keys=True) + "\n" for e in updated)
        try:
            write(f"repos/{REPO}/contents/{PATH}", method="PUT", payload={
                "branch": BRANCH, "sha": sha, "message": f"ledger: {len(updated)} entries",
                "content": base64.b64encode(text.encode()).decode()})
            return updated
        except urllib.error.HTTPError as error:
            if error.code not in (409, 422):
                raise
    raise ValueError("Ledger contention")


def verify_history(get, entries):
    """Branch never force pushed or recreated, and every past version is a prefix of the current one.

    A hash chain alone cannot show that newer entries were cut off.
    """
    ref = f"refs/heads/{BRANCH}"
    for kind in ("force_push", "branch_deletion"):
        require(get(f"repos/{REPO}/activity?ref={ref}&activity_type={kind}&per_page=1") == [],
                f"Ledger branch history was rewritten: {kind}")
    commits = []
    for page in range(1, 21):
        part = get(f"repos/{REPO}/commits?sha={BRANCH}&path={PATH}&per_page=100&page={page}")
        commits += part
        if len(part) < 100:
            break
    else:
        raise ValueError("Ledger history too long to verify")
    require(commits and len({c["sha"] for c in commits}) == len(commits), "Ledger history incomplete")
    newest = len(entries)
    for commit in commits:
        old = load(get, ref=commit["sha"])[0]
        require(len(old) <= newest and entries[:len(old)] == old, "Ledger was truncated or rewritten")
        newest = len(old)
