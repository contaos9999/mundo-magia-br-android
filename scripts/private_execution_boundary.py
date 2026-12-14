#!/usr/bin/env python3
"""Private hosted execution admission; external launcher and independent
review must enforce the boundary before mounting authorization.
This self-check does not replace independent controls."""
import json
import os
from pathlib import Path
import re
import stat
import subprocess

AUTH = Path("/mmbr-authority/authorization.json")
LAB = "contaos9999/mundo-magia-br-private-lab"
LAB_ID = "1495323712"
HEX40 = re.compile(r"[0-9a-f]{40}")
HEX64 = re.compile(r"[0-9a-f]{64}")
FIELDS = {"schema", "lab", "lab_id", "head", "tree", "base", "lab_commit",
          "review_lock_sha256", "review_comment_id"}
SECRET_NAMES = {"GITHUB_TOKEN", "GH_TOKEN", "ACTIONS_RUNTIME_TOKEN",
                "ACTIONS_ID_TOKEN_REQUEST_TOKEN", "MMBR_ED25519_PRIVATE_KEY",
                "MMBR_APP_PRIVATE_KEY", "LAB_READ_TOKEN", "MMBR_LAB_READ_TOKEN",
                "MMBR_P01_CANARY"}

def require(ok, message):
    if not ok:
        raise ValueError(message)

def unique(pairs):
    result = {}
    for k, v in pairs:
        require(k not in result, "Duplicate authorization field")
        result[k] = v
    return result

def validate_manifest(raw):
    require(0 < len(raw) <= 4096, "Invalid authorization size")
    obj = json.loads(raw, object_pairs_hook=unique)
    require(isinstance(obj, dict) and set(obj) == FIELDS, "Invalid authorization fields")
    require(type(obj["schema"]) is int and obj["schema"] == 1 and
            obj["lab"] == LAB and obj["lab_id"] == LAB_ID, "Wrong authorization scope")
    require(all(isinstance(obj[x], str) and HEX40.fullmatch(obj[x])
                for x in ("head", "tree", "base", "lab_commit")) and
            isinstance(obj["review_lock_sha256"], str) and HEX64.fullmatch(obj["review_lock_sha256"]) and
            type(obj["review_comment_id"]) is int and obj["review_comment_id"] > 0,
            "Missing immutable review identity")
    return obj

def git(repo, *args):
    return subprocess.check_output(["git", "-C", str(repo), *args], text=True, timeout=15).strip()

def private_execution_allowed():
    if os.environ.get("GITHUB_ACTIONS") != "true":
        return True
    try:
        require(os.getuid() == 21000 and os.getgid() == 21000 and
                os.environ.get("GITHUB_REPOSITORY") == LAB and
                os.environ.get("GITHUB_REPOSITORY_ID") == LAB_ID,
                "Wrong hosted producer identity")
        require(not SECRET_NAMES.intersection(os.environ), "Administrative credential present")
        status = dict(row.split(":", 1) for row in Path("/proc/self/status").read_text().splitlines() if ":" in row)
        require(status["NoNewPrivs"].strip() == "1" and
                all(int(status[k].strip(), 16) == 0 for k in ("CapEff", "CapPrm", "CapBnd", "CapAmb")),
                "Producer capability boundary absent")
        require({p.name for p in Path("/sys/class/net").iterdir()} == {"lo"}, "External interface present")
        require(not any(Path(p).exists() for p in ("/var/run/docker.sock", "/home/runner", "/host")),
                "Administrative mount present")
        st = AUTH.lstat()
        require(stat.S_ISREG(st.st_mode) and st.st_uid == 0 and not st.st_mode & 0o222 and
                not os.access(AUTH.parent, os.W_OK), "Authorization is not protected")
        rows = [row.split() for row in Path("/proc/self/mountinfo").read_text().splitlines()]
        require(any(len(row) > 6 and row[4] == str(AUTH) and "ro" in row[5].split(",") for row in rows),
                "Authorization must be an external read-only file mount")
        with AUTH.open("rb") as stream:
            obj = validate_manifest(stream.read(4097))
        root = Path(__file__).resolve().parents[1]
        require(git(root, "rev-parse", "HEAD") == obj["head"] and
                git(root, "rev-parse", "HEAD^{tree}") == obj["tree"],
                "Authorization belongs to another candidate")
        require(os.environ.get("MMB_GRADLE_OFFLINE") == "true", "Offline Gradle required")
        return True
    except (OSError, ValueError, KeyError, subprocess.SubprocessError):
        return False

if __name__ == "__main__":
    if not private_execution_allowed():
        raise SystemExit("Private hosted execution not authorized")
