#!/usr/bin/env python3
"""Verifies an AI technical review published on GitHub by the reviewer's own application.

Authenticity comes from GitHub: only the reviewer application can set itself as the
author application of a comment, and the implementer holds no credential for it.
A valid verdict is a software review. It is not a human approval and it authorizes
nothing by itself. The owner's offline signature is a separate check.
"""
import base64
import hashlib
import json
import os
import re
import subprocess
import tempfile
import time
import urllib.request
from datetime import datetime
from pathlib import Path

HEADER = "MMBR_AI_REVIEW_V1"
SIGNOFF = "MMBR_GOVERNANCE_SIGNOFF_V1"
REPO = "contaos9999/mundo-magia-br-android"
ISSUE = 2
OWNER_ID = 351214136
REVIEWER_APP_ID = 1144995  # chatgpt-codex-connector
IMPLEMENTER_APP_ID = 1236702  # claude
BINDING = ("scope", "repo", "commit", "tree", "base", "candidate", "candidate_tree", "lock_sha256", "role")
SCOPES = ("code", "validation", "capture", "certify", "equivalence")
ROLES = ("primary", "security")
LIFETIME = 7 * 24 * 3600
MAX_BODY = 32768
PLACEHOLDER = re.compile(r"\[(descrever|informar|APPROVE|ACCEPT|preencher)|PREENCHER", re.I)


def require(ok, message):
    if not ok:
        raise ValueError(message)


def header(binding, decision="APPROVE"):
    require(set(binding) == set(BINDING), "Binding fields")
    require(binding["scope"] in SCOPES and binding["role"] in ROLES, "Unknown scope or role")
    require(decision in ("APPROVE", "REJECT"), "Unknown decision")
    require(all(isinstance(v, str) and re.fullmatch(r"[A-Za-z0-9_./-]+", v) for v in binding.values()),
            "Binding value")
    lines = [HEADER] + [f"{name}={binding[name]}" for name in BINDING]
    return "\n".join(lines + ["implementer=claude", "reviewer=chatgpt", f"decision={decision}"])


def parse(body):
    """(binding, decision, notes) for a well formed verdict, otherwise None."""
    if not isinstance(body, str) or len(body) > MAX_BODY:
        return None
    body = body.replace("\r\n", "\n")
    if not body.startswith(HEADER + "\n"):
        return None
    head, _, notes = body.partition("\n\n")
    pairs = [line.partition("=") for line in head.split("\n")[1:]]
    values = {name: value for name, _, value in pairs}
    try:
        binding = {name: values[name] for name in BINDING}
        if head != header(binding, values["decision"]):
            return None
    except (KeyError, ValueError):
        return None
    return binding, values["decision"], notes


def from_reviewer(comment, repo=REPO):
    return ((comment.get("performed_via_github_app") or {}).get("id") == REVIEWER_APP_ID
            and (comment.get("user") or {}).get("id") == OWNER_ID
            and comment.get("issue_url") == f"https://api.github.com/repos/{repo}/issues/{ISSUE}")


def stamp(text):
    return int(datetime.fromisoformat(text.replace("Z", "+00:00")).timestamp())


def verify(comments, comment_id, binding, now=None):
    """The chosen comment approves exactly this binding and nothing has superseded or refused it."""
    expected = header(binding)
    chosen = [c for c in comments if c.get("id") == comment_id]
    require(len(chosen) == 1, "Verdict not found")
    comment = chosen[0]
    require(from_reviewer(comment), "Not published by the reviewer application")
    require(comment.get("created_at") == comment.get("updated_at"), "Edited verdict")
    parsed = parse(comment.get("body"))
    require(parsed, "Malformed verdict")
    got, decision, notes = parsed
    require(got == binding, "Verdict belongs to another scope")
    require(decision == "APPROVE" and comment["body"].replace("\r\n", "\n").startswith(expected + "\n\n"),
            "Not approved")
    require("checks:\n- " in notes and "findings:\n- " in notes and not PLACEHOLDER.search(notes),
            "Review text is empty or still the template")
    require(not re.search(r"(?m)^- blocking:", notes), "Blocking finding")
    now = int(time.time()) if now is None else now
    require(0 <= now - stamp(comment["created_at"]) <= LIFETIME, "Expired or future verdict")
    for other in comments:
        later = parse(other.get("body")) if from_reviewer(other) else None
        if not later or later[0]["commit"] != binding["commit"]:
            continue
        require(later[1] != "REJECT", "This commit was rejected")
        require(not (later[0] == binding and other["id"] > comment_id), "A newer verdict exists")
    return True


def verify_signoff(comments, repo, commit, tree, purpose, public_pem, anchor_sha256):
    """The owner's offline Ed25519 signature over one exact commit. Who posts it is irrelevant."""
    message = f"{SIGNOFF}\nrepo={repo}\ncommit={commit}\ntree={tree}\npurpose={purpose}"
    with tempfile.TemporaryDirectory() as folder:
        root = Path(folder)
        (root / "key").write_bytes(public_pem)
        (root / "msg").write_bytes(message.encode("ascii"))
        der = subprocess.run(["openssl", "pkey", "-pubin", "-in", str(root / "key"), "-outform", "DER"],
                             capture_output=True)
        require(der.returncode == 0 and hashlib.sha256(der.stdout).hexdigest() == anchor_sha256,
                "Untrusted owner key")
        for comment in comments:
            text = (comment.get("body") or "").replace("\r\n", "\n").strip()
            if not text.startswith(message + "\nsignature="):
                continue
            try:
                raw = base64.b64decode(text[len(message + "\nsignature="):], validate=True)
            except ValueError:
                continue
            (root / "sig").write_bytes(raw)
            if not subprocess.run(["openssl", "pkeyutl", "-verify", "-rawin", "-pubin", "-inkey",
                                   str(root / "key"), "-in", str(root / "msg"), "-sigfile",
                                   str(root / "sig")], capture_output=True).returncode:
                return True
    raise ValueError("Owner signature absent or invalid")


def api(path, token=None):
    headers = {"Accept": "application/vnd.github+json", "X-GitHub-Api-Version": "2022-11-28"}
    token = token or os.environ.get("GH_TOKEN")
    if token:
        headers["Authorization"] = "Bearer " + token
    request = urllib.request.Request("https://api.github.com/" + path, headers=headers)
    with urllib.request.urlopen(request, timeout=30) as response:
        raw = response.read(8 * 1048576 + 1)
    require(len(raw) <= 8 * 1048576, "Oversized response")
    return json.loads(raw)


def fetch_comments(repo=REPO, get=api):
    comments = []
    for page in range(1, 51):
        rows = get(f"repos/{repo}/issues/{ISSUE}/comments?per_page=100&page={page}")
        comments += rows
        if len(rows) < 100:
            return comments
    raise ValueError("Too many comments to search for refusals")
