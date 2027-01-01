#!/usr/bin/env python3
"""Fetch only artifacts uploaded by the last actual successful producer in this run."""
import hashlib
import io
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from datetime import datetime, timedelta
from pathlib import Path, PurePosixPath
from evidence_http_retry import EvidenceHttpRetry

PRODUCERS = {"build": ("case-evidence-jvm",)}
for api in (31, 33, 34, 35):
    PRODUCERS[f"android-instrumented ({api})"] = (f"case-evidence-android-{api}", f"android-test-results-{api}")
LIMIT = 64 * 1024 * 1024


def require(condition, message):
    if not condition:
        raise ValueError(message)


def time(value):
    return datetime.fromisoformat(value.replace("Z", "+00:00"))


def signature(job):
    return (job["started_at"], job["completed_at"], job["status"], job["conclusion"], job["steps"])


def select_producers(history, run, head):
    selected = {}
    for attempt, jobs in enumerate(history, 1):
        seen = set()
        for job in jobs:
            name = job["name"]
            if name not in PRODUCERS:
                continue
            require(name not in seen, f"Duplicate producer {name} in attempt {attempt}")
            seen.add(name)
            require(str(job["run_id"]) == run and job["head_sha"] == head and job["run_attempt"] == attempt, "Unexpected job identity")
            require(job["started_at"] and job["completed_at"], "Producer not completed")
            require(time(job["started_at"]) <= time(job["completed_at"]), "Invalid producer timestamps")
            previous = selected.get(name)
            if previous and job["started_at"] == previous["started_at"]:
                require(signature(job) == signature(previous), "Inconsistent carried producer")
                continue  # GitHub can repeat the old job in a newer attempt with a new ID.
            if previous:
                require(time(job["started_at"]) > time(previous["completed_at"]), "Overlapping or stale producer")
            selected[name] = job
    require(set(selected) == set(PRODUCERS), "Missing producer")
    for name, job in selected.items():
        require(job["status"] == "completed" and job["conclusion"] == "success", f"Latest actual producer failed: {name}")
    return selected


def artifact_ids(job, log):
    windows = [(time(s["started_at"]), time(s["completed_at"]) + timedelta(seconds=1))
               for s in job["steps"] if s["name"] in ("Run actions/upload-artifact@v4", "Run actions/upload-artifact@v6")
               and s["status"] == "completed" and s["conclusion"] == "success"]
    result = {}
    for name in PRODUCERS[job["name"]]:
        pattern = re.compile(r"(\S+) Artifact " + re.escape(name) + r" has been successfully uploaded! Final size is (\d+) bytes\. Artifact ID is (\d+)")
        matches = [m for line in log.splitlines() if (m := pattern.fullmatch(line))]
        require(len(matches) == 1, f"Missing/duplicate upload record: {name}")
        stamp, size, identifier = matches[0].groups()
        require(any(start <= time(stamp) < end for start, end in windows), f"Upload outside successful step: {name}")
        result[name] = (int(identifier), int(size))
    require(len({identifier for identifier, _ in result.values()}) == len(result), "Reused artifact ID")
    return result


def verify_archive(meta, archive, name, identifier, size, job, run, head, repo_id):
    origin = meta["workflow_run"]
    require(meta["id"] == identifier and meta["name"] == name and not meta["expired"], "Wrong or expired artifact")
    require(str(origin["id"]) == run and origin["head_sha"] == head and origin["repository_id"] == repo_id, "Artifact from different run/repository/head")
    require(time(job["started_at"]) <= time(meta["created_at"]) <= time(job["completed_at"]) + timedelta(seconds=1), "Artifact outside producer execution")
    require(0 < size <= LIMIT and meta["size_in_bytes"] == size == len(archive), "Artifact size mismatch")
    digest = "sha256:" + hashlib.sha256(archive).hexdigest()
    require(meta["digest"] == digest, "Artifact digest mismatch")
    return digest


def extract(archive, destination):
    destination.mkdir(parents=True, exist_ok=False)
    with zipfile.ZipFile(io.BytesIO(archive)) as z:
        entries = z.infolist()
        require(len(entries) <= 10000 and sum(x.file_size for x in entries) <= 4 * LIMIT, "Archive exceeds limits")
        seen = set()
        for entry in entries:
            p = PurePosixPath(entry.filename)
            require(p.parts and not p.is_absolute() and ".." not in p.parts and "\\" not in entry.filename and ":" not in entry.filename, "Unsafe archive path")
            require((entry.external_attr >> 16) & 0o170000 in (0, 0o040000, 0o100000), "Unsafe archive type")
            require(p not in seen, "Duplicate archive path")
            seen.add(p)
            target = destination.joinpath(*p.parts)
            if entry.is_dir():
                target.mkdir(parents=True, exist_ok=True)
            else:
                target.parent.mkdir(parents=True, exist_ok=True)
                with target.open("xb") as out:
                    out.write(z.read(entry))


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def client(repo, token):
    require(re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", repo), "Invalid repository")
    require(bool(token), "Missing read-only Actions token")
    opener = urllib.request.build_opener(NoRedirect())
    retry = EvidenceHttpRetry()

    def get(path, binary=False):
        url = f"https://api.github.com/repos/{repo}/{path}"
        req = urllib.request.Request(url, headers={"Authorization": "Bearer " + token, "Accept": "application/vnd.github+json", "X-GitHub-Api-Version": "2022-11-28"})
        try:
            response = retry.open(opener.open, req, timeout=60)
        except urllib.error.HTTPError as error:
            if not binary or error.code not in (301, 302, 303, 307, 308):
                raise ValueError(f"GitHub API HTTP {error.code}") from None
            location = error.headers.get("Location", "")
            error.close()
            parsed = urllib.parse.urlsplit(location)
            require(parsed.scheme == "https" and parsed.hostname and not parsed.username and not parsed.password, "Unsafe artifact redirect")
            # Never forward Authorization to the signed storage URL, or print that URL.
            try:
                response = opener.open(urllib.request.Request(location), timeout=60)
            except urllib.error.URLError:
                raise ValueError("GitHub storage download failed") from None
        with response:
            data = response.read(LIMIT + 1)
        require(len(data) <= LIMIT, "GitHub response exceeds limit")
        return data if binary else json.loads(data)
    return get


def fetch(get, destination, identity, repo_id):
    run, head, attempt = identity["run"], identity["head"], int(identity["attempt"])
    require(1 <= attempt <= 20, "Attempt history outside bounded verification budget")
    history = []
    for n in range(1, attempt + 1):
        page = get(f"actions/runs/{run}/attempts/{n}/jobs?per_page=100")
        require(page["total_count"] == len(page["jobs"]), "Incomplete job inventory")
        history.append(page["jobs"])
    selected = select_producers(history, run, head)
    page = get(f"actions/runs/{run}/artifacts?per_page=100")
    require(page["total_count"] == len(page["artifacts"]), "Incomplete artifact inventory")
    inventory = {a["id"]: a for a in page["artifacts"]}
    require(len(inventory) == len(page["artifacts"]), "Duplicate inventory ID")
    destination.mkdir(parents=True, exist_ok=False)
    records = {}
    used = set()
    for job in selected.values():
        log = get(f"actions/jobs/{job['id']}/logs", binary=True).decode("utf-8", errors="replace")
        for name, (identifier, size) in artifact_ids(job, log).items():
            require(identifier not in used, "Artifact ID reused across producers")
            used.add(identifier)
            require(identifier in inventory, "Producer artifact missing from run inventory")
            meta = inventory[identifier]
            archive = get(f"actions/artifacts/{identifier}/zip", binary=True)
            digest = verify_archive(meta, archive, name, identifier, size, job, run, head, repo_id)
            extract(archive, destination / name)
            records[name] = {"job": job["name"], "jobId": job["id"], "attempt": str(job["run_attempt"]), "artifactId": identifier, "digest": digest}
    manifest = {**identity, "artifacts": records}
    # Recheck the original ZIP and source run independently of the API job.
    equivalents = {}
    for api_level in (31, 33, 34, 35):
        name = f"case-evidence-android-{api_level}"
        job = selected[f"android-instrumented ({api_level})"]
        if any(s.get("name") == "Resolve authenticated API evidence" for s in job.get("steps", [])):
            from ci_selective_evidence import audit_api
            receipts = list((destination / name).rglob("case-evidence-android.json"))
            require(len(receipts) == 1, "Missing API receipt")
            result = audit_api(get, api_level, json.loads(receipts[0].read_text()), job,
                               destination / f"android-test-results-{api_level}")
            if result is not None:
                equivalents[str(api_level)] = result
    if equivalents:
        manifest["equivalentApis"] = equivalents
    build_job = selected["build"]
    if any(s.get("name") == "Resolve authenticated build evidence" for s in build_job.get("steps", [])):
        from ci_selective_evidence import audit_build
        folder = destination / "case-evidence-jvm"
        receipts = list(folder.rglob("case-evidence-jvm.json"))
        require(len(receipts) == 1, "Missing JVM receipt")
        result = audit_build(get, json.loads(receipts[0].read_text()), build_job, folder)
        if result is not None:
            manifest["equivalentJvm"] = result
    (destination / "producer-provenance.json").write_text(json.dumps(manifest, indent=2) + "\n")
    return manifest


def receipt_attempt(manifest, identity, artifact, stage, api):
    require(all(manifest.get(k) == v for k, v in identity.items()), "Provenance identity mismatch")
    records = manifest["artifacts"]
    require(set(records) == {name for names in PRODUCERS.values() for name in names}, "Provenance inventory mismatch")
    require(len({r["artifactId"] for r in records.values()}) == len(records), "Duplicate provenance ID")
    expected = "build" if stage == "jvm" else f"android-instrumented ({api})"
    record = records[artifact]
    require(record["job"] == expected and isinstance(record["jobId"], int) and record["jobId"] > 0, "Wrong receipt producer")
    require(record["attempt"].isdigit() and 1 <= int(record["attempt"]) <= int(identity["attempt"]), "Invalid producer attempt")
    if stage == "android":
        raw = records[f"android-test-results-{api}"]
        require(all(raw[k] == record[k] for k in ("job", "jobId", "attempt")), "Receipt/XML from different producers")
    return record["attempt"]


def main():
    env = os.environ
    require(env.get("GITHUB_ACTIONS") == "true", "Only CI may retrieve authoritative provenance")
    checkout = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
    require(checkout == env["GITHUB_SHA"], "Checkout does not match event")
    identity = {"head": env["MMB_PR_HEAD"], "base": env["MMB_PR_BASE"], "testedCheckout": checkout, "eventSha": env["GITHUB_SHA"], "run": env["GITHUB_RUN_ID"], "attempt": env["GITHUB_RUN_ATTEMPT"]}
    get = client(env["GITHUB_REPOSITORY"], env["MMB_ACTIONS_TOKEN"])
    run = get(f"actions/runs/{identity['run']}")
    require(str(run["id"]) == identity["run"] and run["head_sha"] == identity["head"] and str(run["run_attempt"]) == identity["attempt"] and run["path"].split("@")[0] == ".github/workflows/android.yml", "Unexpected workflow run")
    fetch(get, Path(sys.argv[1]), identity, run["repository"]["id"])
    print("Verified artifact IDs and archive digests from five successful producers.")


if __name__ == "__main__":
    main()
