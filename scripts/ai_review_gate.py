#!/usr/bin/env python3
"""Publishes the mmbr/ai-review check for a pull request head from the reviewer's verdict.

Runs only from the default branch. Never checks out or executes pull request code.
Without the gate application credentials it only reports what it would publish.
"""
import base64
import json
import os
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import verify_ai_review as ai

CHECK = "mmbr/ai-review"
# Changes here also need a second (security) verdict and the owner's offline signature.
CRITICAL_PREFIXES = (".github/", "scripts/ci_", "scripts/test_ci_")
CRITICAL_FILES = frozenset({
    "AGENTS.md", ".gitleaksignore", "scripts/ai_review_gate.py", "scripts/verify_ai_review.py",
    "scripts/test_ai_review_gate.py", "scripts/test_verify_ai_review.py", "scripts/private_media_receipt.py",
    "scripts/opencaster_receipt_scope.py", "scripts/private_execution_boundary.py",
    "scripts/publish_private_media_check.py"})


def critical(files):
    names = [n for f in files for n in (f["filename"], f.get("previous_filename")) if n]
    return any(n in CRITICAL_FILES or n.startswith(CRITICAL_PREFIXES) for n in names)


def pages(get, path):
    rows = []
    for page in range(1, 31):
        part = get(f"{path}?per_page=100&page={page}")
        rows += part
        if len(part) < 100:
            return rows
    raise ValueError("Too many files to classify")


def commit_of(comment):
    """The commit a new comment talks about, or None when the comment is not for this gate."""
    text = (comment.get("body") or "").replace("\r\n", "\n")
    if text.startswith(ai.SIGNOFF + "\n"):
        values = dict(line.partition("=")[::2] for line in text.split("\n")[1:])
        return values.get("commit") if values.get("repo") == ai.REPO else None
    parsed = ai.parse(text)
    if parsed and ai.from_reviewer(comment) and parsed[0]["scope"] == "code" and parsed[0]["repo"] == ai.REPO:
        return parsed[0]["commit"]
    return None


def evaluate(comment, comments, get, owner_pem, anchor, now=None):
    """(commit, conclusion, reason) for an open pull request to main, otherwise None."""
    commit = commit_of(comment)
    if not commit or len(commit) != 40 or set(commit) - set("0123456789abcdef"):
        return None
    pulls = [p for p in get(f"repos/{ai.REPO}/commits/{commit}/pulls")
             if p["state"] == "open" and p["head"]["sha"] == commit and p["base"]["ref"] == "main"]
    if len(pulls) != 1:
        return None
    pull = pulls[0]
    tree = get(f"repos/{ai.REPO}/git/commits/{commit}")["tree"]["sha"]
    files = pages(get, f"repos/{ai.REPO}/pulls/{pull['number']}/files")
    roles = ai.ROLES if critical(files) else ("primary",)
    try:
        for role in roles:
            binding = {"scope": "code", "repo": ai.REPO, "commit": commit, "tree": tree,
                       "base": pull["base"]["sha"], "candidate": "none", "candidate_tree": "none",
                       "lock_sha256": "none", "role": role}
            found = [c["id"] for c in comments if ai.from_reviewer(c)
                     and (ai.parse(c.get("body")) or (None,))[0] == binding]
            ai.require(found, f"No {role} verdict")
            ai.verify(comments, max(found), binding, now)
        if len(roles) > 1:
            ai.verify_signoff(comments, ai.REPO, commit, tree, "governance", owner_pem, anchor)
    except ValueError as error:
        return commit, "failure", str(error)
    return commit, "success", "AI technical review; not a human approval"


def app_token(app_id, key_pem):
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
    installation = ai.api(f"repos/{ai.REPO}/installation", jwt)["id"]
    return post(f"app/installations/{installation}/access_tokens", {"permissions": {"checks": "write"}}, jwt)["token"]


def post(path, payload, token):
    request = urllib.request.Request(
        "https://api.github.com/" + path, data=json.dumps(payload).encode(), method="POST",
        headers={"Authorization": "Bearer " + token, "Accept": "application/vnd.github+json"})
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.loads(response.read(1048576))


def main():
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    comments = ai.fetch_comments()
    # The event body is only a pointer: the comment is read again from GitHub.
    current = [c for c in comments if c["id"] == event["comment"]["id"]]
    owner_pem = os.environ.get("MMB_PRIVATE_MEDIA_PRODUCER_PEM", "").encode()
    anchor = os.environ["MMB_OWNER_KEY_SHA256"]
    result = evaluate(current[0], comments, ai.api, owner_pem, anchor) if current else None
    if not result:
        print("MMBR_AI_GATE_IGNORED")
        return
    commit, conclusion, reason = result
    print("MMBR_AI_GATE", commit, conclusion, reason)
    app_id, key = os.environ.get("MMB_GATE_APP_ID"), os.environ.get("MMB_GATE_APP_KEY")
    if not (app_id and key):
        print("MMBR_AI_GATE_SHADOW_MODE: nothing published")
        return
    post(f"repos/{ai.REPO}/check-runs", {"name": CHECK, "head_sha": commit, "status": "completed",
         "conclusion": conclusion, "output": {"title": CHECK, "summary": reason}}, app_token(app_id, key))


if __name__ == "__main__":
    main()
