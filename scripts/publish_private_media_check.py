#!/usr/bin/env python3
"""Publish the independent PR receipt check from a separately trusted host."""
import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import stat
import subprocess
import time
import urllib.error
import urllib.request

from private_media_receipt import MAX_BYTES, REPO, canonical, fingerprint, hex_value, require, verify
from opencaster_receipt_scope import parse_policy

CHECK = "MMBR / signed media receipts"
SLUG = "mmbr-receipt-verification"
BASE_REF = "main"


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def api(path, token, payload=None, method=None):
    request = urllib.request.Request(
        "https://api.github.com" + path,
        data=None if payload is None else canonical(payload),
        headers={"Authorization": "Bearer " + token, "Accept": "application/vnd.github+json",
                 "Content-Type": "application/json", "X-GitHub-Api-Version": "2022-11-28"},
        method=method,
    )
    try:
        with urllib.request.build_opener(NoRedirect()).open(request, timeout=20) as response:
            raw = response.read(MAX_BYTES + 1)
    except urllib.error.HTTPError as error:
        raise ValueError(f"GitHub API refused {request.get_method()} {path} (HTTP {error.code})") from None
    require(len(raw) <= MAX_BYTES, "GitHub API response too large")
    return json.loads(raw)


def jwt(app_id, key):
    mode = key.lstat().st_mode
    require(stat.S_ISREG(mode) and not mode & 0o077 and key.stat().st_uid == os.getuid(),
            "App private key must be an owner-only regular file")

    def encode(raw):
        return base64.urlsafe_b64encode(raw).rstrip(b"=")

    now = int(time.time())
    body = encode(canonical({"alg": "RS256", "typ": "JWT"})) + b"." + encode(
        canonical({"iss": str(app_id), "iat": now - 60, "exp": now + 300}))
    signature = subprocess.run(["openssl", "dgst", "-sha256", "-sign", str(key)],
                               input=body, check=True, capture_output=True).stdout
    return (body + b"." + encode(signature)).decode("ascii")


def pull_identity(pull, get):
    pr = get(f"/repos/{REPO}/pulls/{pull}")
    require(pr["number"] == pull and pr["state"] == "open" and not pr["merged"],
            "Expected an open pull request")
    require(pr["base"]["repo"]["full_name"] == REPO and pr["base"]["ref"] == BASE_REF and
            pr["head"]["repo"]["full_name"] == REPO, "Expected an internal PR to main")
    head, base, merge = pr["head"]["sha"], pr["base"]["sha"], pr["merge_commit_sha"]
    require(all(hex_value(oid, 40) for oid in (head, base, merge)), "PR merge commit is not ready")
    merge_commit = get(f"/repos/{REPO}/git/commits/{merge}")
    head_commit = get(f"/repos/{REPO}/git/commits/{head}")
    tree = head_commit["tree"]["sha"]
    require(hex_value(tree, 40) and head_commit["sha"] == head and merge_commit["sha"] == merge and
            merge_commit["tree"]["sha"] == tree and
            [p["sha"] for p in merge_commit["parents"]] == [base, head],
            "Official merge commit does not match the candidate tree and parents")
    current = get(f"/repos/{REPO}/git/ref/heads/{BASE_REF}")
    require(current["object"]["sha"] == base, "The PR base changed or is out of date")
    return head, base, tree, merge


def publish(pull, raw, public_key, app_id, get, request, opencaster_policy=None):
    require(opencaster_policy is not None, "Official check requires trusted expanded-scope policy")
    head, base, tree, merge = identity = pull_identity(pull, get)
    verify(raw, public_key, head, base, tree, head, opencaster_policy)
    from ci_private_media_equivalence import historical_marker
    marker = historical_marker(raw)
    digest = hashlib.sha256(raw).hexdigest()
    path = f"/repos/{REPO}/check-runs"
    runs = get(f"/repos/{REPO}/commits/{merge}/check-runs?app_id={app_id}&per_page=100")
    require(runs["total_count"] == len(runs["check_runs"]), "Incomplete existing check inventory")
    matches = [r for r in runs["check_runs"] if r["name"] == CHECK]
    require(len(matches) <= 1, "Duplicate independent checks require review")
    prior = matches[0] if matches else None
    if prior:
        require(prior["app"]["id"] == app_id and prior["head_sha"] == merge,
                "Existing check has the wrong owner or commit")
    require(pull_identity(pull, get) == identity, "PR changed during verification")
    if prior and (prior["status"], prior["conclusion"], prior["external_id"]) == ("completed", "success", digest):
        check = prior
    else:
        payload = {"name": CHECK, "status": "completed", "conclusion": "success", "external_id": digest,
                   "output": {"title": "Signed historical equivalence authenticated (no new material PASS)" if marker else "Signed material evidence authenticated",
                              "summary": f"PR head `{head}`\n\nBase `{base}`\n\nTree `{tree}`\n\nReceipt SHA-256 `{digest}`" + (f"\n\nOriginal material HEAD `{marker['head']}`; no new material execution." if marker else "")}}
        if prior:
            check = request(f"{path}/{prior['id']}", payload, "PATCH")
        else:
            check = request(path, {**payload, "head_sha": merge}, "POST")
    require(check["app"]["id"] == app_id and check["head_sha"] == merge and
            check["name"] == CHECK and check["status"] == "completed" and
            check["conclusion"] == "success" and check["external_id"] == digest,
            "Independent check confirmation mismatch")
    require(pull_identity(pull, get) == identity, "PR changed after check publication")
    return check["html_url"]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--app-id", type=int, required=True)
    parser.add_argument("--app-key", type=Path, required=True)
    parser.add_argument("--producer-public-key", type=Path, required=True)
    parser.add_argument("--producer-fingerprint", required=True,
                        help="Expected fingerprint from trusted configuration, outside the PR")
    parser.add_argument("--pull", type=int, required=True)
    parser.add_argument("--receipt", type=Path, required=True)
    parser.add_argument("--opencaster-policy", type=Path, required=True,
                        help="Trusted configuration enrolled outside the candidate")
    args = parser.parse_args()
    with args.opencaster_policy.open("rb") as source:
        policy = parse_policy(source.read(16385))
    key = args.producer_public_key.read_bytes()
    require(fingerprint(key) == args.producer_fingerprint, "Producer key is not enrolled")
    require(args.pull > 0 and args.app_id > 0, "Invalid PR or App ID")
    with args.receipt.open("rb") as source:
        raw = source.read(MAX_BYTES + 1)
    require(len(raw) <= MAX_BYTES, "Oversized receipt")
    app_token = jwt(args.app_id, args.app_key)
    app = api("/app", app_token)
    require(app["id"] == args.app_id and app["slug"] == SLUG and not app["public"] and
            app["owner"]["login"] == REPO.split("/")[0],
            "Wrong App registration")
    installation = api(f"/repos/{REPO}/installation", app_token)
    require(installation["app_id"] == args.app_id and installation["repository_selection"] == "selected" and
            not installation.get("suspended_at"), "App must use an active, repository-scoped installation")
    perms = {"checks": "write", "pull_requests": "read", "contents": "read"}
    require(all(installation["permissions"].get(name) == level for name, level in perms.items()) and
            set(installation["permissions"]) <= {*perms, "metadata"}, "Unexpected installation permissions")
    # Inspect the full installation scope before writing. An explicitly narrowed
    # repository filter on the token would hide an overbroad installation.
    issued = api(f"/app/installations/{installation['id']}/access_tokens", app_token,
                 {"permissions": perms})
    token = issued["token"]

    def get(path):
        return api(path, token)

    installed = get("/installation/repositories?per_page=2")
    require(installed["total_count"] == 1 and [r["full_name"] for r in installed["repositories"]] == [REPO],
            "Unexpected repository in the scoped token")
    print(publish(args.pull, raw, key, args.app_id, get,
                  lambda path, payload, method: api(path, token, payload, method), policy))


if __name__ == "__main__":
    main()
