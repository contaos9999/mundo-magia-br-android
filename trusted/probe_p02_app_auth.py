#!/usr/bin/env python3
"""Non-publishing P02 probe. Run only in an independently approved protected environment."""
import argparse
from pathlib import Path
from publish_private_media_check import api, jwt, SLUG
from private_media_receipt import REPO, require

APP_ID = 6187431
INSTALLATION_ID = 192187778
PERMISSIONS = {"checks": "write", "contents": "read", "pull_requests": "read", "metadata": "read"}

def authenticate(app_token, request=api):
    app = request("/app", app_token)
    require(app["id"] == APP_ID and app["slug"] == SLUG and
            app["owner"]["login"] == REPO.split("/")[0], "Wrong private App registration")
    # The documented GET /app example omits public. Never infer privacy from absence.
    require("public" not in app or app["public"] is False, "App explicitly public or invalid visibility")
    visibility = "private_confirmed" if "public" in app else "not_reported"
    installation = request(f"/repos/{REPO}/installation", app_token)
    require(installation["id"] == INSTALLATION_ID and installation["app_id"] == APP_ID and
            installation["repository_selection"] == "selected" and not installation.get("suspended_at"),
            "Wrong or inactive installation")
    require(installation["permissions"] == PERMISSIONS, "Installation permission scope mismatch")
    # Request a token without repository narrowing; detect overbroad installation.
    issued = request(f"/app/installations/{INSTALLATION_ID}/access_tokens", app_token,
                     {"permissions": PERMISSIONS})
    token = issued["token"]
    require(issued["permissions"] == PERMISSIONS, "Issued token permission scope mismatch")
    repos = request("/installation/repositories?per_page=2", token)
    require(repos["total_count"] == 1 and [r["full_name"] for r in repos["repositories"]] == [REPO],
            "Installation covers unexpected repositories")
    repo = request(f"/repos/{REPO}", token)
    require(repo["full_name"] == REPO and repo["private"] is False, "Repository identity mismatch")
    # No checks, repo writes, deploys, or workflow dispatch. Never print tokens.
    return {"app_id": APP_ID, "installation_id": INSTALLATION_ID, "repository": REPO,
            "scope": "P02 authentication only", "permissions": PERMISSIONS, "authenticated": True,
            "app_visibility": visibility}

if __name__ == "__main__":
    import json
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--app-key", type=Path, required=True)
    args = p.parse_args()
    print(json.dumps(authenticate(jwt(APP_ID, args.app_key)), sort_keys=True))
