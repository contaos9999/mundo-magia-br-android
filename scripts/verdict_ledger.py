#!/usr/bin/env python3
"""Hash chained record of every governance comment version, kept on a protected branch.

It is append only for the implementer, not immutable: a repository administrator can
rewrite the branch. An owner signed anchor of the head makes that detectable.
"""
import base64
import hashlib
import json
import urllib.error

from verify_ai_review import OWNER_ID, REPO, REVIEWER_APP_ID, REVOKE, require

BRANCH = "governance/ledger"
PATH = "ledger.jsonl"
FIELDS = ("action", "id", "body", "user", "performed_via_github_app", "issue_url", "created_at", "updated_at")


def digest(record):
    return hashlib.sha256(json.dumps(record, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


def relevant(comment):
    """Only the owner account's reviewer verdicts and revocations; outsiders cannot grow the ledger."""
    if (comment.get("user") or {}).get("id") != OWNER_ID:
        return False
    body = (comment.get("body") or "").lstrip()
    reviewer = (comment.get("performed_via_github_app") or {}).get("id") == REVIEWER_APP_ID
    return body.startswith(REVOKE) or (reviewer and body.startswith("MMBR_"))


def record(comment, action):
    slim = {name: comment.get(name) for name in FIELDS}
    slim["action"] = action
    for name in ("user", "performed_via_github_app"):
        slim[name] = {"id": slim[name]["id"]} if slim[name] else None
    return slim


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


def load(get, anchor=None):
    """(entries, blob sha). A missing ledger is an error, never an empty history."""
    try:
        data = get(f"repos/{REPO}/contents/{PATH}?ref={BRANCH}")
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
