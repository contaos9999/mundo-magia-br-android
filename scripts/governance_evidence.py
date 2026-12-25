#!/usr/bin/env python3
"""Criticality and CI evidence computed from GitHub data, never from reviewer or implementer text."""
import hashlib
import json
import re
from urllib.parse import quote

from verify_ai_review import REPO, require

ACTIONS_APP_ID = 15368


def tree(get, sha):
    data = get(f"repos/{REPO}/git/trees/{sha}?recursive=1")
    require(data.get("truncated") is False, "Truncated tree cannot be classified")
    return {e["path"]: (e["mode"], e["sha"]) for e in data["tree"] if e["type"] != "tree"}


def changed(before, after):
    """Renames appear as one removed and one added path; mode changes count."""
    return {path: (before.get(path), after.get(path))
            for path in set(before) | set(after) if before.get(path) != after.get(path)}


def classify(policy, delta):
    """(tier, paths). Sensitive or unmatched is governance; app code is security; the rest ordinary."""
    ordinary = [re.compile(p) for p in policy["ordinary_paths"]]
    security = [re.compile(p) for p in policy["security_paths"]]
    sensitive = re.compile(policy["sensitive_name"])
    ranks = ("ordinary", "security", "governance")
    worst, paths = 0, []
    for path, sides in delta.items():
        if any(side and side[0] != "100644" for side in sides) or sensitive.search(path):
            rank = 2
        elif any(p.fullmatch(path) for p in ordinary):
            rank = 0
        else:
            rank = 1 if any(p.fullmatch(path) for p in security) else 2
        worst = max(worst, rank)
        if rank:
            paths.append(path)
    return ranks[worst], sorted(paths)


def all_pages(get, path, field):
    rows = []
    for page in range(1, 11):
        part = get(f"{path}{'&' if '?' in path else '?'}per_page=100&page={page}")[field]
        rows += part
        if len(part) < 100:
            return rows
    raise ValueError("Too many results to inspect")


def one_clean_pull(get, pull):
    """A run for another base executes another branch's workflow file but reports the same commit."""
    owner, branch = REPO.split("/")[0], pull["head"]["ref"]
    others = get(f"repos/{REPO}/pulls?state=all&per_page=100&head={owner}:{quote(branch, safe='')}")
    require([p["number"] for p in others] == [pull["number"]], "Head branch was used by another pull request")
    for page in range(1, 11):
        events = get(f"repos/{REPO}/issues/{pull['number']}/timeline?per_page=100&page={page}")
        require(not any(str(e.get("event")).startswith(("base_ref", "automatic_base_change")) for e in events),
                "Base of the pull request was changed")
        if len(events) < 100:
            return
    raise ValueError("Too many results to inspect")


def ci_manifest(get, policy, pull):
    """Which pull_request runs of the expected workflow produced each required job."""
    commit = pull["head"]["sha"]
    one_clean_pull(get, pull)
    runs = {r["id"]: r for r in all_pages(get, f"repos/{REPO}/actions/runs?head_sha={commit}", "workflow_runs")}
    expected = policy["required_jobs"]
    wanted, workflows = set(expected), set(expected.values())
    found = {}
    for run in runs.values():
        for job in all_pages(get, f"repos/{REPO}/actions/runs/{run['id']}/jobs?filter=latest", "jobs"):
            if run["path"] in workflows:
                require(job["conclusion"] not in ("failure", "timed_out", "cancelled"),
                        f"Not successful: {job['name']} {job['conclusion']}")
            if job["name"] not in wanted or job["conclusion"] == "skipped":
                continue
            require(run["path"] == expected[job["name"]], f"Required job name used by another workflow: {job['name']}")
            require(run["head_sha"] == commit, "Run belongs to another commit")
            require(run["event"] == "pull_request", "Evidence must come from the pull request run")
            require(run["head_branch"] == pull["head"]["ref"], "Run belongs to another branch")
            require((run.get("head_repository") or {}).get("full_name") == REPO, "Run belongs to another repository")
            linked = run.get("pull_requests") or []
            require(linked and all(p["number"] == pull["number"] and p["base"]["ref"] == "main" for p in linked),
                    "Run belongs to another pull request")
            require(run["status"] == "completed" and job["status"] == "completed", f"Unfinished: {job['name']}")
            require(job["conclusion"] == "success", f"Not successful: {job['name']} {job['conclusion']}")
            found.setdefault(job["name"], []).append(
                {"run_id": run["id"], "attempt": run["run_attempt"], "event": run["event"], "job_id": job["id"]})
    require(set(found) == wanted, f"Missing required jobs: {sorted(wanted - set(found))}")
    used = sorted({item["run_id"] for items in found.values() for item in items})
    artifacts = []
    for run_id in used:
        for a in all_pages(get, f"repos/{REPO}/actions/runs/{run_id}/artifacts", "artifacts"):
            require(not a["expired"] and str(a.get("digest", "")).startswith("sha256:"),
                    "Artifact expired or without digest")
            artifacts.append([run_id, a["name"], a["digest"]])
    require(artifacts, "Required runs produced no artifacts")
    files = tree(get, commit)
    require(all(path in files for path in workflows), "Evidence workflow absent")
    return {"commit": commit, "workflows": {path: files[path][1] for path in sorted(workflows)},
            "jobs": {name: sorted(items, key=lambda i: i["job_id"]) for name, items in found.items()},
            "artifacts": sorted(artifacts)}


def digest(value):
    return hashlib.sha256(json.dumps(value, sort_keys=True, separators=(",", ":")).encode()).hexdigest()
